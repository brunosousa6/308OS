package com.andrerinas.openheadunit.aap

import android.content.Context
import android.os.Handler
import android.os.Looper
import br.os308.aaengine.AaHost
import br.os308.aaengine.AaPhoneStatus
import com.andrerinas.openheadunit.aap.protocol.Channel
import com.andrerinas.openheadunit.decoder.audio.MicRecorder
import com.andrerinas.openheadunit.aap.protocol.proto.MediaPlayback
import com.andrerinas.openheadunit.utils.AppLog
import com.andrerinas.openheadunit.utils.Settings

internal class AapMessageHandlerType(
        private val transport: AapTransport,
        recorder: MicRecorder,
        private val aapAudio: AapAudio,
        private val aapVideo: AapVideo,
        settings: Settings,
        context: Context,
        onAaMediaMetadata: ((MediaPlayback.MediaMetaData, AaPresentationSession) -> Unit)? = null,
        onAaPlaybackStatus: ((MediaPlayback.MediaPlaybackStatus, AaPresentationSession) -> Unit)? = null,
        private val onAaPresentationClosed: ((AaPresentationSession) -> Unit)? = null,
        private val presentationSession: AaPresentationSession = AaPresentationSession(),
        private val presentation: PresentationQueue = mainPresentationQueue(),
        private val nightOverlayState: NightOverlayState? = null) : AapMessageHandler {

    init {
        nightOverlayState?.begin(presentationSession)
    }

    private val aapControl: AapControl = AapControlGateway(transport, recorder, aapAudio, settings, context)
    private val mediaPlayback = AapMediaPlayback(
        { meta ->
            if (presentationSession.isActive) {
                nightOverlayState?.metadata(presentationSession, meta)
                onAaMediaMetadata?.invoke(meta, presentationSession)
            }
        },
        { status ->
            if (presentationSession.isActive) {
                nightOverlayState?.playback(presentationSession, status)
                onAaPlaybackStatus?.invoke(status, presentationSession)
            }
        },
        presentation,
    )
    private val aapNavigation = AapNavigation(context, settings, presentation) { navigation ->
        nightOverlayState?.navigation(presentationSession, navigation)
    }

    override fun close() {
        presentationSession.retire()
        presentation.close {
            try { aapNavigation.close() }
            finally {
                nightOverlayState?.close(presentationSession)
                onAaPresentationClosed?.invoke(presentationSession)
            }
        }
    }

    private val dispatchMonitor = TransportDispatchMonitor()

    override fun onDroppedMediaData(channel: Int) {
        // Reassembly rejection is retired at LAST or a replacement FIRST, synchronously
        // on the reader before another session can be dispatched.
        // Return the credit without decoding or queuing the rejected payload.
        transport.captureMediaAck(channel)?.let { transport.sendMediaAck(channel, it) }
    }

    @Throws(AapMessageHandler.HandleException::class)
    override fun handle(message: AapMessage) {
        // Anything slow here is time the socket is not read, audio included. Video has its own
        // thread now, so this should stay near zero; videoQueue is where its backlog shows up.
        val dispatchStartMs = android.os.SystemClock.elapsedRealtime()
        try {
            dispatch(message)
        } finally {
            val finishedMs = android.os.SystemClock.elapsedRealtime()
            dispatchMonitor.onDispatch(
                message.channel, finishedMs - dispatchStartMs, finishedMs,
                transport.videoQueueDepth(), transport.videoShedCount()
            )
                ?.let { AppLog.i("AapTransport: %s", it) }
        }
    }

    private fun dispatch(message: AapMessage) {

        // Every decrypted inbound message passes through here, on every channel, which makes this
        // the one place that can say the link is alive rather than just that the picture is moving.
        // See AapTransport.lastMessageReceivedMs for why that distinction matters. The channel goes
        // with it so the media channels can be measured apart from the link: this fault stops video
        // and audio while leaving control running, and the three are one series here.
        transport.noteMessageReceived(message.channel, message.size)

        val msgType = message.type
        val flags = message.flags

        // 1. Each video channel goes to its own lane worker. DATA credit is returned after that worker
        // processes the complete message, not after MediaCodec renders it. The queue also has
        // an explicit bound for peers exceeding their window. This handoff keeps video work
        // off the shared receive thread so audio can continue to be read and acknowledged.
        if (Channel.isVideo(message.channel)) {
            // False means control traffic on the video channel, which falls through to step 5 as
            // it always has. The video thread still sees it either way.
            if (transport.dispatchVideo(message)) {
                return
            }
        }

        // 2. Try processing as Audio stream (Speech, System, Media)
        if (message.isAudio && AudioMediaPayload.isMedia(msgType)) {
            val ackSession = if (AudioMediaPayload.requiresAck(msgType)) transport.captureMediaAck(message.channel) else null
            try {
                aapAudio.process(message)
            } finally {
                // A complete DATA owns one credit even if PCM conversion/decoder handoff
                // rejects it. The reader catches processing exceptions and continues, so
                // returning only on success would leave that credit outstanding at the phone.
                // Android Auto 17.6/17.8 acquire permits for DATA, not CSD, and their timeout
                // recovery does not make a missing ACK harmless: it can delay later audio.
                // Reassembly drops never reach this dispatch; they use onDroppedMediaData.
                // ACK retires receipt, not speaker playback. Keep the receiving session id.
                if (ackSession != null) {
                    transport.sendMediaAck(message.channel, ackSession)
                }
            }
            return
        }

        // 3. Media Playback Status (separate channel)
        if (message.channel == Channel.ID_MPB && msgType > 31) {
            mediaPlayback.process(message)
            return
        }

        // 4. Navigation (turn-by-turn from any AA nav app)
        // Process only payload messages on NAV channel (>31).
        // Control/handshake messages on NAV channel must pass through to AapControl.
        if (message.channel == Channel.ID_NAV && msgType > 31) {
            if (aapNavigation.process(message)) {
                return
            }
        }

        // 4.5 PhoneStatus (C18, ADR-024): só 0x8001 no canal 12, ANTES do fallback de controle, que senão a
        // capturaria (0x8001 está na faixa dele). Cargas malformadas são ignoradas e contadas no decodificador;
        // nada é registrado aqui — o payload pode conter nome, número e foto. Nunca ENVIAMOS neste canal:
        // atender e recusar continuam no caminho Bluetooth já existente.
        if (message.channel == Channel.ID_PHONE && msgType == AaPhoneStatus.MESSAGE) {
            phoneStatus(message)?.let { status -> AaHost.dispatch { onPhoneStatus(status.current()) } }
            return
        }

        // 5. Control Message Fallback
        if (msgType in 0..31 || msgType in 32768..32799 || msgType in 65504..65535) {
            try {
                aapControl.execute(message)
            } catch (e: Exception) {
                AppLog.e(e)
                throw AapMessageHandler.HandleException(e)
            }
        } else {
            AppLog.e("Unknown msg_type: %d, flags: %d, channel: %d", msgType, flags, message.channel)
        }
    }

    /**
     * Payload PhoneStatus: cópia PRIVADA de dataOffset..size — o array recebido é emprestado pelo TLS e não pode ser
     * retido depois deste despacho. Os limites são explícitos porque copyOfRange preenche com zeros quando `size` passa
     * do array; qualquer intervalo inválido vira null e é contado como malformado pelo decodificador.
     */
    private fun phoneStatus(message: AapMessage): AaPhoneStatus? {
        val payload = try {
            if (message.dataOffset < 0 || message.size < message.dataOffset || message.size > message.data.size) null
            else java.util.Arrays.copyOfRange(message.data, message.dataOffset, message.size)
        } catch (_: Exception) {
            null
        }
        return AaPhoneStatus.parse(payload)
    }

    companion object {
        private fun mainPresentationQueue(): PresentationQueue {
            // Main serializes display effects with service teardown and artwork completion.
            // Protocol parsing and ACKs remain on the reader.
            val handler = Handler(Looper.getMainLooper())
            return PresentationQueue(
                post = { task, delay -> handler.postDelayed(task, delay) },
                cancel = { task -> handler.removeCallbacks(task) },
                onError = { error -> AppLog.e("AA presentation update failed", error) },
            )
        }
    }

}
