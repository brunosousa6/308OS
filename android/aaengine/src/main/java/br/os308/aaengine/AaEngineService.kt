package br.os308.aaengine

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.hardware.usb.UsbDevice
import android.os.IBinder
import com.andrerinas.openheadunit.decoder.audio.MediaDsp
import android.os.RemoteCallbackList
import android.os.RemoteException
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import com.andrerinas.openheadunit.App
import com.andrerinas.openheadunit.AppComponent
import com.andrerinas.openheadunit.aap.AutomaticReconnect
import com.andrerinas.openheadunit.aap.protocol.messages.NightModeEvent
import com.andrerinas.openheadunit.aap.protocol.messages.TouchEvent
import com.andrerinas.openheadunit.aap.protocol.messages.VideoFocusEvent
import com.andrerinas.openheadunit.connection.CommManager
import com.andrerinas.openheadunit.connection.usb.UsbAccessoryMode
import com.andrerinas.openheadunit.connection.usb.UsbDeviceCompat
import com.andrerinas.openheadunit.connection.usb.UsbPermissionAsks
import com.andrerinas.openheadunit.connection.usb.UsbReceiver
import com.andrerinas.openheadunit.decoder.video.VideoSurfaceKind
import com.andrerinas.openheadunit.input.RemoteTouchPolicy
import com.andrerinas.openheadunit.input.TouchCoordinateMapper
import com.andrerinas.openheadunit.ssl.ConscryptInitializer
import com.andrerinas.openheadunit.utils.AppLog
import com.andrerinas.openheadunit.utils.HeadUnitScreenConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Serviço do motor Android Auto incorporado (ADR-016, Etapa B). Roda em android:process=":aa" (declarado no manifesto do módulo).
 * Substitui, de forma enxuta, o que no OHU era o AapService + UsbLauncherManager + AapProjectionActivity: liga o grafo do motor
 * ([App]), descobre o telefone USB (AOA), conduz o handshake de [CommManager], recebe a Surface do Shell e converte toque.
 * Só USB nesta etapa: nenhum Wi-Fi/Bluetooth/CarPlay. Nada aqui foi validado no carro (ver docs/decisions/ADR-016).
 *
 * Sequência derivada do OHU 388a2a2f: Connected -> startHandshake(); HandshakeComplete -> lockResolution() e startReading() SÓ com
 * a Surface pronta (setSurface precede o primeiro quadro); TransportStarted -> estado RUNNING.
 */
class AaEngineService : Service(), UsbReceiver.Listener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val callbacks = RemoteCallbackList<IAaEngineCallback>()
    private lateinit var app: AppComponent
    private val comm: CommManager get() = app.commManager

    private val lock = Any()                 // ordena attach/detach/toque (chegam em threads Binder)
    private var surface: Surface? = null
    private var surfaceW = 0
    private var surfaceH = 0
    private val touch = RemoteTouchPolicy()

    @Volatile private var desired = false    // o Shell quer sessão: ligado => reconecta com backoff
    @Volatile private var destroyed = false
    @Volatile private var night = false
    private val reasons = SuspendReasons(object : SuspendReasons.Gate {
        override fun setPresentationAudioSuspended(on: Boolean) = comm.setPresentationAudioSuspended(on)
    })
    private val suspendMask: Int get() = reasons.mask
    /** 0.6.0: estratégia da sessão sem Surface (EngineState.SURFACELESS_*), definida pelo Shell antes do connectUsb. */
    @Volatile private var surfaceless = EngineState.SURFACELESS_OFF
    /** Só sob [lock]: o startReading() do handshake já foi disparado nesta sessão (Surface tardia não o repete). */
    private var readStarted = false
    /** Supressão do foco de vídeo do modo minimizado (token do CommManager.deviceVideoControl); monitor próprio, nunca sob [lock]. */
    private val suppressLock = Any()
    private var videoSuppression: com.andrerinas.openheadunit.device.VideoSuppression? = null
    private val mediaThrottle = MediaThrottle()
    private var mediaKey = ""   // main: chave da faixa atual (AlbumArtLogic.trackKey)
    private lateinit var art: AlbumArtPipeline
    private var artExec: java.util.concurrent.ExecutorService? = null
    /** C18 (canal PhoneStatus): fila própria da foto da chamada — gravação fora do leitor/main, callbacks sem reordenar. */
    private val phoneQueueLock = Any()
    private var phoneExec: java.util.concurrent.ExecutorService? = null
    /** Só na thread "aa-phone": última foto entregue (uma por vez; a anterior sai só depois da entrega seguinte). */
    private var phonePhoto: java.io.File? = null
    @Volatile private var mediaTitle = ""
    @Volatile private var mediaArtist = ""
    @Volatile private var mediaDuration = -1
    @Volatile private var mediaPosition = -1
    @Volatile private var mediaState = EngineState.MEDIA_UNKNOWN
    private val updateHold get() = UpdateHold.shared   // do PROCESSO: sobrevive a stopSelf/recriação do serviço
    /** Durante prepareForUpdate o serviço NÃO pode dar stopSelf: um bind sem AUTO_CREATE não o mantém vivo e o onDestroy correria com o teardown. */
    @Volatile private var preparing = false
    @Volatile private var engineState = EngineState.IDLE
    @Volatile private var engineReason = ""
    private var attempt = 0
    private var usbReceiver: UsbReceiver? = null
    private var permReceiver: UsbReceiver? = null
    private lateinit var reconnect: AutomaticReconnect

    private val listener = object : AaSessionListener {
        override fun onMinimizeToHome() = broadcast { it.onHomeRequested(EngineState.HOME_LAUNCHER) }
        override fun onReturnToAppHome() = broadcast { it.onHomeRequested(EngineState.HOME_APP) }
        override fun onRequestNightModeUpdate() = sendNight()
        override fun onProjectionRequested() {
            // modo sem Surface (minimizado): o telefone pedir foco de vídeo não traz a tela do Shell; o usuário abre quando quiser
            if (SurfacelessPolicy.forwardPhoneProjectionRequest(surfaceless)) broadcast { it.onProjectionRequested() }
        }
        override fun onNavigationUpdate(actionText: String, distanceMeters: Int, road: String) =
            broadcast { it.onNavigation(actionText, distanceMeters, road) }
        override fun onNavigationEnded() = broadcast { it.onNavigationEnded() }
        override fun onNavigationRich(actionText: String, distanceMeters: Int, road: String, maneuverCode: Int, navStatus: Int, roundaboutExit: Int) =
            broadcast { it.onNavigationRich(actionText, distanceMeters, road, maneuverCode, navStatus, roundaboutExit) }
        // killOnDisconnect: o OHU matava o processo; aqui a decisão é do Shell (que religa sob demanda). Nada a fazer.
        override fun onKillOnDisconnectRequested(userExit: Boolean) { if (userExit) desired = false }
        // C18 (canal PhoneStatus): só agenda na fila própria; gravação e broadcast nunca na thread do leitor do motor.
        override fun onPhoneStatus(call: AaPhoneStatus.Call?) = queuePhone(Runnable { publishPhoneStatus(call) })
        // C20: chegada/distância total e faixas já vêm compactados do helper (números e textos curtos): repasso direto,
        // sem fila nem I/O — diferente da foto da chamada, aqui não há arquivo para gravar.
        override fun onNavigationTrip(etaText: String, totalDistanceMeters: Int, lanes: IntArray) =
            broadcast { it.onNavigationTrip(etaText, totalDistanceMeters, lanes) }
    }

    private val binder = object : IAaEngine.Stub() {
        override fun protocolVersion() = EngineState.PROTOCOL_VERSION

        override fun registerCallback(cb: IAaEngineCallback?) {
            cb ?: return
            callbacks.register(cb)
            try {
                cb.onState(engineState, engineReason); cb.onSuspended(suspendMask)
                if (mediaTitle.isNotEmpty() || mediaState != EngineState.MEDIA_UNKNOWN) cb.onMedia(mediaTitle, mediaArtist, mediaDuration, mediaPosition, mediaState)
                // Shell religado no meio da faixa: reenvia a capa atual (a chave a amarra à faixa que o onMedia acima acabou de entregar)
                val ref = art.current   // uma leitura só: chave e caminho sempre do mesmo par
                if (ref.path.isNotEmpty()) cb.onAlbumArt(ref.key, ref.path)
            } catch (_: RemoteException) {}
        }

        override fun unregisterCallback(cb: IAaEngineCallback?) { cb?.let { callbacks.unregister(it) } }

        override fun attachSurface(s: Surface?, width: Int, height: Int, dpi: Int) { if (s != null) doAttach(s, width, height) }

        override fun detachSurface() = doDetach()

        override fun sendTouch(action: Int, x: Float, y: Float, pointer: Int) =
            sendTouches(action, 0, intArrayOf(pointer), floatArrayOf(x), floatArrayOf(y))

        override fun sendTouches(action: Int, actionIndex: Int, ids: IntArray?, xs: FloatArray?, ys: FloatArray?) {
            if (ids == null || xs == null || ys == null) return
            doTouch(action, actionIndex, ids, xs, ys)
        }

        override fun sendKey(code: Int) = doKey(code)

        override fun sendWheelEvent(keyCode: Int, keyType: Int, monoMs: Long, source: Int, role: Int, provenance: Int, phase: Int, eventId: String?) =
            doWheel(keyCode, source, role, phase, monoMs, eventId ?: "")

        override fun setNightMode(mode: String?) { night = mode == "night"; sendNight() }

        override fun connectUsb() {
            scope.launch {
                // 308 OS: preparação para atualização ativa => nada reabre o USB (o Shell pode pedir connectUsb de novo)
                if (updateHold.isHeld(SystemClock.elapsedRealtime())) { AppLog.i("$TAG: connectUsb ignorado (preparação para atualização)"); return@launch }
                desired = true; attempt = 0; updateForeground(); scanUsb()
            }
        }

        override fun disconnect() { scope.launch { desired = false; reconnect.cancel(); endSessionPolitely(); updateForeground() } }

        override fun suspendForReverse(on: Boolean) = scope.launch { setSuspend(EngineState.SUSPEND_REVERSE, on) }.let { }

        override fun suspendForCall(on: Boolean) = scope.launch { setSuspend(EngineState.SUSPEND_CALL, on) }.let { }

        override fun isMicPermissionMissing() = micPermissionMissing()

        override fun setDspConfig(json: String?) {
            if (!MediaDsp.shared.setConfigJson(json)) AppLog.w("AaEngineService: setDspConfig ignorado (JSON vazio ou inválido)")
        }

        override fun getDspStats(): String = MediaDsp.shared.statsJson()

        override fun resetDspStats() = MediaDsp.shared.resetMeters()

        override fun prepareForUpdate(hold: Boolean, timeoutMs: Long): String = doPrepareForUpdate(hold, timeoutMs)

        override fun setSurfaceless(strategy: Int) {
            surfaceless = if (strategy == EngineState.SURFACELESS_RELEASE_FOCUS || strategy == EngineState.SURFACELESS_KEEP_FOCUS) strategy
                else EngineState.SURFACELESS_OFF
            AppLog.i("$TAG: sessão sem Surface = $surfaceless")
            scope.launch {
                applyVideoFocus(announce = false)   // minimizar/trocar RELEASE<->KEEP/sair do modo com a sessão em RUNNING
                kickSurfaceless()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onCreate() {
        super.onCreate()
        app = App.provide(this)
        reasons.onServiceCreated()   // o CommManager sobrevive ao serviço: sem razão herdada, o portão de PCM não fica preso
        if (ConscryptInitializer.isNeededForTls12()) ConscryptInitializer.initialize()
        AppLog.init(app.settings, this)
        AppLog.i("AaEngineService: criado (processo :aa)")
        AaHost.listener = listener
        reconnect = AutomaticReconnect(scope, { comm.connectionState.value }, { destroyed })
        try { UsbPermissionAsks.observeDetaches(this) } catch (e: Exception) { AppLog.w("observeDetaches: ${e.message}") }
        usbReceiver = UsbReceiver(this).also { registerReceiver(it, UsbReceiver.createFilter()) }
        permReceiver = UsbReceiver(this).also { registerReceiver(it, UsbReceiver.createPermissionFilter()) }
        observeConnection()
        wireMedia()
        wirePhoneStatus()
    }

    /**
     * Mídia do telefone (título/artista/posição/capa) para o cartão da Home. Os callbacks chegam na main (CommManager). A capa
     * (album_art) é validada, reduzida e gravada em cacheDir/aa_art numa thread própria ("aa-art"); só o caminho vai ao Shell
     * (onAlbumArt), de volta na main e só se a faixa ainda é a mesma. Não passa pelo [mediaThrottle].
     */
    private fun wireMedia() {
        val exec = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "aa-art").apply { isDaemon = true } }
        artExec = exec
        art = AlbumArtPipeline(
            cache = AlbumArtCache(java.io.File(cacheDir, "aa_art")),
            decode = AlbumArtDecoder::toThumbnailJpeg,
            runBg = { r -> try { exec.execute(r) } catch (_: java.util.concurrent.RejectedExecutionException) {} },
            runMain = { r -> scope.launch { r.run() } },
            publish = { key, path -> broadcast { it.onAlbumArt(key, path) } },
            alive = { !destroyed },
        )
        art.reset()   // órfãos (e .tmp) de um :aa que morreu no meio de uma sessão
        comm.onAaMediaMetadata = { meta, _ ->
            mediaTitle = meta.song ?: ""
            mediaArtist = meta.artist ?: ""
            mediaDuration = if (meta.hasDurationSeconds()) meta.durationSeconds else -1
            val key = AlbumArtLogic.trackKey(mediaTitle, mediaArtist, mediaDuration)
            // o limitador compara só título/estado: com artista/duração novos o onMedia tem de passar, senão o Shell fica com a chave velha
            if (key != mediaKey) { mediaKey = key; mediaThrottle.reset() }
            publishMedia()
            val artSize = if (meta.hasAlbumArt()) meta.albumArt.size() else 0
            art.onMetadata(key, artSize) { meta.albumArt.toByteArray() }
        }
        comm.onAaPlaybackStatus = { st, _ ->
            mediaState = MediaStateMap.of(st.state.number)
            mediaPosition = if (st.hasPlaybackSeconds()) st.playbackSeconds else -1
            publishMedia()
        }
    }

    private fun publishMedia() {
        if (!mediaThrottle.shouldSend(SystemClock.elapsedRealtime(), mediaTitle, mediaState)) return
        broadcast { it.onMedia(mediaTitle, mediaArtist, mediaDuration, mediaPosition, mediaState) }
    }

    private fun clearMedia() {
        mediaTitle = ""; mediaArtist = ""; mediaDuration = -1; mediaPosition = -1; mediaState = EngineState.MEDIA_UNKNOWN
        mediaThrottle.reset()
        mediaKey = ""
        broadcast { it.onMedia("", "", -1, -1, EngineState.MEDIA_UNKNOWN) }
        art.clear()   // fim de sessão/IDLE: apaga o cache de capas e manda caminho vazio
    }

    // ---- telefone (C18: canal PhoneStatus, ADR-024) ----------------------------------------------------------------------

    private fun wirePhoneStatus() {
        phoneExec = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "aa-phone").apply { isDaemon = true } }
        // órfãos (e .tmp) de um :aa que morreu no meio de uma sessão: mesma fila aa-phone — nenhum I/O de foto na main
        queuePhone(Runnable { deleteAllPhonePhotos() })
    }

    /**
     * Fila single-thread "aa-phone": a gravação/limpeza da foto sai do leitor do motor e da main, e os callbacks chegam ao
     * Shell na ordem em que as mensagens chegaram. Rejeição (fila já encerrada no onDestroy) é silenciosa: depois disso
     * nada precisa publicar.
     */
    private fun queuePhone(task: Runnable) {
        synchronized(phoneQueueLock) {
            val exec = phoneExec ?: return
            try { exec.execute(task) } catch (_: java.util.concurrent.RejectedExecutionException) {}
        }
    }

    /**
     * Thread aa-phone. [call] == null => nenhuma chamada: entrega PHONE_CALL_NONE e só então apaga a foto. O broadcast
     * BLOQUEIA até a entrega terminar, então a próxima mensagem não grava nem apaga nada antes de o Shell consumir o
     * callback anterior: todo photoPath existe até a própria entrega.
     */
    private fun publishPhoneStatus(call: AaPhoneStatus.Call?) {
        if (call == null) {
            publishPhone(EngineState.PHONE_CALL_NONE, 0, "", "", "")
            deletePhonePhoto()   // depois da entrega do NONE: o caminho da foto já foi consumido pelo Shell
            return
        }
        val previous = phonePhoto
        phonePhoto = null
        val path = writePhonePhoto(call.photo)
        // O ordinal de State espelha EngineState.PHONE_STATE_* (EngineLogicTest trava a correspondência).
        publishPhone(call.state.ordinal, call.seconds, call.name, call.number, path)
        // a foto anterior só sai DEPOIS da entrega do callback atual; mesmo hash/path => é o próprio arquivo atual, nunca apagar
        if (previous != null && previous != phonePhoto) try { previous.delete() } catch (_: Exception) {}
    }

    /**
     * Entrega o broadcast NA MAIN e ESPERA a conclusão: quem chama já está na thread aa-phone, então nem o leitor nem a
     * main bloqueiam — só a fila aa-phone aguarda, preservando a ordem. A espera usa o contexto do escopo do serviço
     * (Main + Job): com o escopo já cancelado (onDestroy) ela sai na hora em vez de pendurar aa-phone.
     */
    private fun publishPhone(state: Int, seconds: Int, name: String, number: String, path: String) {
        try {
            kotlinx.coroutines.runBlocking {
                kotlinx.coroutines.withContext(scope.coroutineContext) {
                    broadcast { it.onPhoneStatus(state, seconds, name, number, path) }
                }
            }
        } catch (_: kotlinx.coroutines.CancellationException) {
        } catch (_: Exception) {
        }
    }

    /**
     * Revalida <= [AaPhoneStatus.MAX_PHOTO] (defesa dupla: o parser já descarta acima disso) e grava atomicamente
     * (tmp + rename) em cacheDir/aa_phone; nome = hash do conteúdo (nunca nome/número). Mesmo hash => o arquivo atual
     * já está no disco (gravação sempre atômica: nunca incompleto): reutiliza, sem reescrever nem apagar o que o
     * callback atual referencia. "" = sem foto (vazia, grande demais ou falha). Nada é logado: os bytes podem ser a
     * foto de um contato.
     */
    private fun writePhonePhoto(photo: ByteArray?): String {
        if (photo == null || photo.isEmpty() || photo.size > AaPhoneStatus.MAX_PHOTO) return ""
        return try {
            val dir = java.io.File(cacheDir, PHONE_DIR)
            if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) return ""
            val dst = java.io.File(dir, photoName(photo))
            if (dst.isFile) { phonePhoto = dst; return dst.absolutePath }
            val tmp = java.io.File(dir, dst.name + ".tmp")
            java.io.FileOutputStream(tmp).use { it.write(photo); it.flush() }
            if (!tmp.renameTo(dst)) { dst.delete(); if (!tmp.renameTo(dst)) { tmp.delete(); return "" } }
            phonePhoto = dst
            dst.absolutePath
        } catch (_: Exception) { "" }
    }

    private fun photoName(photo: ByteArray): String {
        val d = java.security.MessageDigest.getInstance("SHA-256").digest(photo)
        val sb = StringBuilder(20)
        for (i in 0 until 8) sb.append(String.format("%02x", d[i].toInt() and 0xFF))
        return sb.append(".img").toString()
    }

    private fun deletePhonePhoto() {
        phonePhoto?.let { f -> try { f.delete() } catch (_: Exception) {} }
        phonePhoto = null
    }

    /** Thread aa-phone: apaga a foto corrente e todo o resto do diretório (órfãos e .tmp de um :aa morto no meio). */
    private fun deleteAllPhonePhotos() {
        phonePhoto = null
        try { java.io.File(cacheDir, PHONE_DIR).listFiles()?.forEach { try { it.delete() } catch (_: Exception) {} } }
        catch (_: Exception) {}
    }

    /** Fim de sessão (main): entra na fila atrás dos pendentes — mesma ordem e o mesmo estado NONE do publishPhoneStatus(null). */
    private fun clearPhoneStatus() { queuePhone(Runnable { publishPhoneStatus(null) }) }

    override fun onDestroy() {
        destroyed = true
        desired = false
        updateForeground()
        AaHost.listener = null
        unsuppressVideo()
        comm.onAaMediaMetadata = null
        comm.onAaPlaybackStatus = null
        artExec?.shutdownNow()
        if (::art.isInitialized) art.reset()   // sem notificar (callbacks.kill() logo abaixo): nenhuma capa sobrevive à sessão
        // C18: nenhuma foto/estado do PhoneStatus sobrevive ao :aa. Sem I/O de foto na main e sem shutdownNow disputando a
        // fila: a limpeza final entra na fila aa-phone (atrás dos pendentes) e o shutdown é gracioso. Como o scope.cancel
        // abaixo cancela o Job do escopo, um publishPhone pendente sai logo em vez de pendurar. Sob phoneQueueLock, a fila
        // é anulada antes da limpeza: nenhuma tarefa nova pode ser enfileirada depois dela.
        synchronized(phoneQueueLock) {
            val exec = phoneExec
            phoneExec = null
            if (exec != null) {
                try { exec.execute(Runnable { deleteAllPhonePhotos() }) } catch (_: java.util.concurrent.RejectedExecutionException) {}
                exec.shutdown()
            }
        }
        reconnect.cancel()
        usbReceiver?.let { try { unregisterReceiver(it) } catch (_: Exception) {} }
        permReceiver?.let { try { unregisterReceiver(it) } catch (_: Exception) {} }
        synchronized(lock) { app.videoDecoder.setSurface(null); surface = null }
        // Campo 2026-12-04: sessão não encerrada deixa o celular despejando vídeo velho. ByeByeRequest primeiro (janela curta),
        // só então destroy(): ele cancela o escopo do CommManager e o processo :aa pode morrer logo após o onDestroy.
        // ANR (revisão): disconnect() entra no transportLifecycleLock do CommManager e destroy() faz doDisconnect síncrono
        // (transport.stop/awaitTermination/videoDecoder.stop). Tudo isso vai para a thread "aa-shutdown"; a main espera
        // no máximo ByeByePolicy.MAIN_WAIT_MS pelo ByeBye e segue. O destroy() roda logo depois, na mesma thread.
        GracefulShutdown.start(
            ByeByePolicy.MAIN_WAIT_MS,
            polite = { endSessionPolitely(); awaitByeBye() },
            heavy = {
                try { comm.destroy() } catch (e: Exception) { AppLog.w("AaEngineService: destroy: ${e.message}") }
            },
        )
        callbacks.kill()
        scope.cancel()
        super.onDestroy()
    }

    // ---- encerramento (ByeByeRequest do AAP) ------------------------------------------------------------------------------

    /**
     * Encerra a sessão pedindo ao telefone que feche o lado dele: CommManager.disconnect(sendByeBye = true) manda o
     * ByeByeRequest (USER_SELECTION, o único motivo que o código do OHU usa aqui; ~150 ms de espera na AapTransport.stop).
     * Sem sessão não faz nada. Queda física (USB removido) NÃO passa por aqui: não há por onde enviar.
     */
    private fun endSessionPolitely() {
        try { comm.disconnect(sendByeBye = true, isUserExit = true, honorKillOnDisconnect = false) }
        catch (e: Exception) { AppLog.w("AaEngineService: encerrar sessão: ${e.message}") }
    }

    /** Espera curta e LIMITADA (<= ByeByePolicy.WAIT_MS) pelo ByeBye antes de destruir o CommManager (thread aa-shutdown). */
    private fun awaitByeBye() {
        try {
            kotlinx.coroutines.runBlocking {
                kotlinx.coroutines.withTimeoutOrNull(ByeByePolicy.WAIT_MS) { comm.awaitDisconnectComplete() }
            }
        } catch (e: Exception) { AppLog.w("AaEngineService: espera do ByeBye: ${e.message}") }
    }

    // ---- preparação para atualização (308 OS) ------------------------------------------------------------------------------

    /**
     * Binder (thread do pool, nunca a main do Shell). hold=true: ver [UpdatePrepare]. Não depende de onDestroy: a atualização
     * mata o processo :aa sem passar por ele. Quem chama é o [br.os308.shell.PrepareUpdateReceiver] (não exportado: só o próprio
     * app e root pelo `am broadcast -n`); o serviço em si não é exportado, então nenhum app de terceiros alcança este método.
     */
    private fun doPrepareForUpdate(hold: Boolean, timeoutMs: Long): String {
        if (!hold) {
            updateHold.release()
            val line = "aa=resumed;hold=off"
            android.util.Log.i(DIAG_TAG, "prepareForUpdate: $line")
            AppLog.i("$TAG: $line")
            return line
        }
        preparing = true
        val report = try {
            UpdatePrepare.prepare(
                timeoutMs = timeoutMs,
                now = SystemClock::elapsedRealtime,
                wasActive = { comm.connectionState.value !is CommManager.ConnectionState.Disconnected || connectPending },
                holdAutoConnect = {
                    updateHold.hold(SystemClock.elapsedRealtime())
                    // desired/reconnect são da thread principal (como no resto do serviço); espera curta e limitada.
                    // SEM updateForeground aqui: ele daria stopSelf no meio da preparação.
                    runOnMain(500) { desired = false; reconnect.cancel() }
                },
                endSession = { endSessionPolitely() },
                awaitEnded = { ms -> awaitTeardown(ms) },
                isDisconnected = { !connectPending && comm.connectionState.value is CommManager.ConnectionState.Disconnected },
                stateName = { comm.connectionState.value.javaClass.simpleName + "/" + stateLabel(engineState) },
            )
        } finally {
            preparing = false
            // devolve ao serviço a decisão normal de primeiro plano/stopSelf (suprimida durante a preparação)
            runOnMain(500) { updateForeground(); if (!foreground && !destroyed) try { stopSelf() } catch (_: Exception) {} }
        }
        val line = report.line()
        android.util.Log.i(DIAG_TAG, "prepareForUpdate: $line")
        AppLog.i("$TAG: $line")
        return line
    }

    /**
     * Espera LIMITADA ([ms]) o teardown do CommManager. Uma conexão USB em andamento ([connectPending], iniciada antes da
     * retenção) ainda não aparece no estado e o disconnect() inicial seria no-op: espera ela assentar e encerra de novo.
     * true só se terminou dentro do prazo (o estado final é conferido por UpdatePrepare via isDisconnected).
     */
    private fun awaitTeardown(ms: Long): Boolean = UpdatePrepare.awaitTeardown(
        ms = ms,
        now = SystemClock::elapsedRealtime,
        sleep = { SystemClock.sleep(it) },
        awaitJob = { left ->
            try {
                kotlinx.coroutines.runBlocking {
                    kotlinx.coroutines.withTimeoutOrNull(left) { comm.awaitDisconnectComplete(); true }
                } == true
            } catch (e: Exception) { AppLog.w("$TAG: espera do teardown: ${e.message}"); false }
        },
        isDisconnected = { comm.connectionState.value is CommManager.ConnectionState.Disconnected },
        isPending = { connectPending },
        endSession = { endSessionPolitely() },
    )

    private fun runOnMain(timeoutMs: Long, block: () -> Unit) {
        val done = java.util.concurrent.CountDownLatch(1)
        android.os.Handler(android.os.Looper.getMainLooper()).post { try { block() } finally { done.countDown() } }
        try { done.await(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
    }

    private fun stateLabel(state: Int) = when (state) {
        EngineState.IDLE -> "IDLE"
        EngineState.CONNECTING -> "CONNECTING"
        EngineState.RUNNING -> "RUNNING"
        EngineState.ERROR -> "ERROR"
        else -> "UNKNOWN($state)"
    }

    // ---- estado ----------------------------------------------------------------------------------------------------------

    private fun setState(state: Int, reason: String) {
        if (state == engineState && reason == engineReason) return
        engineState = state
        engineReason = reason
        broadcast { it.onState(state, reason) }
        updateForeground()
    }

    // ---- primeiro plano / microfone ---------------------------------------------------------------------------------------

    private var foreground = false

    /** Primeiro plano só com sessão ativa ([ForegroundPolicy]); sempre na thread principal (scope Main / callbacks do serviço). */
    private fun updateForeground() {
        val want = ForegroundPolicy.shouldRun(desired && !destroyed, engineState)
        if (want == foreground) return
        foreground = want
        try {
            if (want) {
                // startService mantém o serviço "iniciado" além do bind do Shell; stopSelf ao sair devolve ao modo só-bind
                try { startService(Intent(this, AaEngineService::class.java)) } catch (e: Exception) { AppLog.w("startService: ${e.message}") }
                startForeground(NOTIF_ID, buildNotification())
            } else {
                stopForeground(true)
                if (!preparing) stopSelf()
            }
        } catch (e: Exception) {
            // ex.: ROM que recuse startForeground; a sessão segue sem proteção contra o LMK
            foreground = false
            AppLog.w("AaEngineService: foreground ${if (want) "on" else "off"} falhou: ${e.message}")
        }
    }

    @Suppress("DEPRECATION")
    private fun buildNotification(): Notification {
        val b = if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Android Auto", NotificationManager.IMPORTANCE_MIN))
            }
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this).setPriority(Notification.PRIORITY_MIN)   // API 25: sem canal
        }
        return b.setSmallIcon(applicationInfo.icon).setContentTitle("Android Auto").setContentText("Sessão ativa")
            .setOngoing(true).build()
    }

    /** RECORD_AUDIO é perigosa (runtime) desde a API 23; o Shell precisa pedi-la. O motor segue sem microfone se faltar. */
    private fun micPermissionMissing(): Boolean {
        val granted = if (Build.VERSION.SDK_INT >= 23) checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            else checkCallingOrSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        return MicPermission.isMissing(granted)
    }

    private inline fun broadcast(crossinline call: (IAaEngineCallback) -> Unit) {
        val n = callbacks.beginBroadcast()
        try {
            for (i in 0 until n) try { call(callbacks.getBroadcastItem(i)) } catch (_: RemoteException) {}
        } finally { callbacks.finishBroadcast() }
    }

    private fun observeConnection() {
        // CommManager sobrevive ao serviço: ignora o terminal já presente na assinatura
        val initial = comm.connectionState.value as? CommManager.ConnectionState.Disconnected
        scope.launch {
            comm.connectionState.collect { st ->
                reconnect.onStateChanged()
                if (st === initial) return@collect
                when (st) {
                    is CommManager.ConnectionState.Connecting -> {
                        synchronized(lock) { readStarted = false }   // sessão nova: o startReading do handshake volta a valer
                        setState(EngineState.CONNECTING, "Abrindo o telefone (USB)")
                    }
                    is CommManager.ConnectionState.Connected -> {
                        setState(EngineState.CONNECTING, "Handshake com o telefone")
                        launchIo { comm.startHandshake() }
                    }
                    is CommManager.ConnectionState.StartingTransport -> setState(EngineState.CONNECTING, "Handshake com o telefone")
                    is CommManager.ConnectionState.HandshakeComplete -> {
                        handshakeComplete()
                    }
                    is CommManager.ConnectionState.TransportStarted -> {
                        attempt = 0
                        if (micPermissionMissing()) AppLog.w("AaEngineService: sem RECORD_AUDIO; sessão segue sem microfone")
                        setState(EngineState.RUNNING, "")
                        sendNight()
                        requestVideoOnSurface()
                        applyVideoFocus(announce = true)
                        // suspensão definida antes de o transporte nascer (ou reafirmada pelo Shell na sessão nova): setSuspend retornou
                        // cedo por causa do estado, então a pausa de vídeo/mic/áudio é aplicada aqui (o portão de PCM já nasceu fechado)
                        if (suspendMask != 0) comm.pauseForSleep()
                    }
                    is CommManager.ConnectionState.Error -> { synchronized(lock) { readStarted = false }; unsuppressVideo(); setState(EngineState.ERROR, st.message) }
                    is CommManager.ConnectionState.Disconnected -> onEnded(st)
                }
            }
        }
    }

    private fun launchIo(block: suspend () -> Unit) {
        scope.launch(Dispatchers.IO) { try { block() } catch (e: Exception) { AppLog.e("AaEngineService: ${e.message}", e) } }
    }

    /** HandshakeComplete: trava a resolução e lê o telefone (com Surface, ou sem ela no modo sem Surface), ou pede a tela ao Shell. */
    private fun handshakeComplete() {
        val hasSurface = synchronized(lock) { surface != null }
        // 0.6.0: sem Surface o discovery precisa da geometria inicializada (o doAttach não rodou): mesma init do doAttach
        if (SurfacelessPolicy.needsGeometryInit(hasSurface, surfaceless, HeadUnitScreenConfig.isResolutionLocked)) {
            HeadUnitScreenConfig.init(this, resources.displayMetrics, app.settings)
        }
        HeadUnitScreenConfig.lockResolution()
        applyVideoFocus(announce = false)   // supressão decidida sob o lock, relendo a Surface
        if (SurfacelessPolicy.startReadingAtHandshake(hasSurface, surfaceless)) startReadingOnce()
        else if (SurfacelessPolicy.askShellForProjection(hasSurface, surfaceless)) {
            setState(EngineState.CONNECTING, "Aguardando a tela do Shell")
            broadcast { it.onProjectionRequested() }   // o Shell mostra a AutoScreen e entrega a Surface
        }
    }

    /** O Shell passou para o modo sem Surface com o handshake já parado esperando a tela (ex.: minimizar durante a conexão). */
    private fun kickSurfaceless() {
        if (!SurfacelessPolicy.enabled(surfaceless) || destroyed) return
        if (comm.connectionState.value !is CommManager.ConnectionState.HandshakeComplete) return
        handshakeComplete()
    }

    private fun suppressVideo() {
        synchronized(suppressLock) {
            if (videoSuppression != null) return
            videoSuppression = comm.deviceVideoControl.acquireSuppression("308os: AA minimizado (sem Surface)")
        }
        AppLog.i("$TAG: foco de vídeo suprimido (sem Surface): NATIVE após o setup; áudio/mídia/navegação seguem")
    }

    private fun unsuppressVideo() {
        val t = synchronized(suppressLock) { videoSuppression.also { videoSuppression = null } } ?: return
        t.release()
        AppLog.i("$TAG: foco de vídeo liberado para o Shell")
    }

    /** startReading() uma única vez por sessão (Surface tardia e handshake sem Surface não o repetem). */
    private fun startReadingOnce() {
        val go = synchronized(lock) { if (readStarted) false else { readStarted = true; true } }
        if (go) launchIo { comm.startReading() }
    }

    /**
     * Aplica [VideoFocusPlan] sob o MESMO lock da Surface (attachLocked/doDetach), relendo surface == null aqui dentro: supressão e
     * envio do foco nunca se cruzam com um doAttach (que libera a supressão antes do gain=true). RELEASE: NATIVE guardado pelo
     * AapTransport e emitido depois do Config do vídeo (o TransportStarted vem ANTES do discovery). KEEP: concede o foco e o decoder
     * descarta os quadros.
     */
    private fun applyVideoFocus(announce: Boolean) = synchronized(lock) {
        val running = comm.connectionState.value is CommManager.ConnectionState.TransportStarted
        val suppressed = synchronized(suppressLock) { videoSuppression != null }
        val plan = VideoFocusPlan.plan(surface != null, surfaceless, suppressed, running, announce)
        if (plan.release) unsuppressVideo()
        if (plan.acquire) suppressVideo()
        if (plan.sendNative) comm.send(VideoFocusEvent(gain = false, unsolicited = false))
        if (plan.sendGain) comm.send(VideoFocusEvent(gain = true, unsolicited = true))
    }

    private fun onEnded(st: CommManager.ConnectionState.Disconnected) {
        synchronized(lock) { touch.recognise(); readStarted = false }
        unsuppressVideo()   // a supressão é por sessão: a próxima (com Surface) não pode herdá-la
        clearMedia()
        clearPhoneStatus()   // C18: nenhuma chamada/foto do canal PhoneStatus sobrevive à sessão
        if (st.isUserExit) desired = false
        // V3-04: a razão (ré/chamada) é física e a autoridade é o Shell: fim de sessão NÃO zera a máscara nem abre o portão de PCM
        // (o transporte novo nasce fechado e o TransportStarted aplica pauseForSleep). Só a liberação explícita do Shell solta.
        reasons.onSessionEnded()
        setState(EngineState.IDLE, if (st.isUserExit) "Sessão encerrada" else "Sessão terminou")
        if (desired && !destroyed) scheduleRetry(st)
    }

    /** Backoff 2, 3, 5, 8 e 10 s (teto); o ATTACHED do USB antecipa a tentativa. */
    private fun scheduleRetry(ended: Any) {
        val d = ReconnectBackoff.delayMs(attempt)
        attempt++
        reconnect.schedule(ended, d, ownsCheck = { desired && comm.connectionState.value === ended }) { scanUsb() }
    }

    // ---- USB -------------------------------------------------------------------------------------------------------------

    /** Acessório (AOA) com permissão => connect; telefone comum => troca para AOA e espera o ATTACHED; sem aparelho => tenta de novo. */
    @Volatile private var connectPending = false

    private fun scanUsb() {
        if (!desired || destroyed || updateHold.isHeld(SystemClock.elapsedRealtime())) return
        val st = comm.connectionState.value
        if (st !is CommManager.ConnectionState.Disconnected && st !is CommManager.ConnectionState.Error) return
        // campo 2026-12-04: onResume + ATTACHED quase juntos abriam dois handshakes no mesmo USB (Invalid cleartext header)
        if (connectPending) { AppLog.i("AaEngineService: scanUsb ignorado (conexão já em andamento)"); return }
        val um = UsbDeviceCompat.usbManager(this) ?: run { setState(EngineState.ERROR, "USB indisponível"); return }
        val devices = try { um.deviceList.values.toList() } catch (e: Exception) { emptyList() }
        val acc = devices.firstOrNull { UsbDeviceCompat.isInAccessoryMode(it) && UsbDeviceCompat.isConnectable(this, it) }
        if (acc != null) {
            if (um.hasPermission(acc)) { connectPending = true; launchIo { try { comm.connect(acc) } finally { connectPending = false } } }
            else askPermission(um, acc)
            return
        }
        val phone = devices.firstOrNull { UsbDeviceCompat.isConnectable(this, it) }
        if (phone == null) {
            setState(EngineState.IDLE, "Nenhum telefone USB encontrado")
            scheduleRetry(comm.connectionState.value)
            return
        }
        if (!um.hasPermission(phone)) { askPermission(um, phone); return }
        setState(EngineState.CONNECTING, "Pedindo modo acessório ao telefone")
        connectPending = true
        launchIo {
            val ok = try { UsbAccessoryMode(um).connectAndSwitch(phone, app.settings.useLibusb) } finally { connectPending = false }
            if (!ok) scope.launch { setState(EngineState.ERROR, "O telefone recusou o modo acessório"); scheduleRetry(comm.connectionState.value) }
            // sucesso: o telefone reenumera e o ATTACHED (onUsbAttach) chama scanUsb() de novo
        }
    }

    private fun askPermission(um: android.hardware.usb.UsbManager, device: UsbDevice) {
        setState(EngineState.CONNECTING, "Aguardando permissão USB (confirme na tela da central)")
        try {
            um.requestPermission(device, UsbReceiver.createPermissionPendingIntent(this, UsbPermissionAsks.newToken()))
        } catch (e: Exception) { setState(EngineState.ERROR, "Permissão USB falhou: ${e.message}") }
    }

    override fun onUsbAttach(device: UsbDevice) {
        if (desired) scope.launch { delay(500); scanUsb() }
    }

    override fun onUsbDetach(device: UsbDevice) {
        if (comm.isConnectedToUsbDevice(device)) {
            comm.disconnect(sendByeBye = false, isUserExit = false, honorKillOnDisconnect = false,
                endedBy = CommManager.EndCause.DETACHED)
        }
    }

    override fun onUsbAccessoryDetach() { AppLog.i("AaEngineService: ACCESSORY_DETACHED") }

    override fun onUsbPermission(granted: Boolean, connect: Boolean, device: UsbDevice) {
        if (granted && desired) scope.launch { scanUsb() }
        else if (!granted) setState(EngineState.ERROR, "Permissão USB negada")
    }

    // ---- vídeo -----------------------------------------------------------------------------------------------------------

    private fun doAttach(s: Surface, w: Int, h: Int) = synchronized(lock) {
        unsuppressVideo()   // 0.6.0: sob o lock; a interface voltou e o gain=true abaixo não pode ser derrubado pela supressão
        surface = s; surfaceW = w; surfaceH = h
        val dec = app.videoDecoder
        if (!HeadUnitScreenConfig.isResolutionLocked) HeadUnitScreenConfig.init(this, resources.displayMetrics, app.settings)
        val moved = HeadUnitScreenConfig.updateSurfaceDimensions(w, h)
        dec.setSurface(s, VideoSurfaceKind.DIRECT_DISPLAY)
        when (comm.connectionState.value) {
            is CommManager.ConnectionState.HandshakeComplete -> startReadingOnce()
            is CommManager.ConnectionState.TransportStarted -> {
                if (suspendMask == 0) {
                    if (moved) reannounceMargins()
                    comm.send(VideoFocusEvent(gain = true, unsolicited = true))   // novo alvo => pede quadro-chave
                }
            }
            else -> {}
        }
        dec.notifyVideoDimensions()
    }

    /**
     * Campo 2026-12-04 (T3): com a Surface entregue ANTES do handshake, o service discovery recalcula a geometria para a
     * tela inteira e ninguém reaplica a área real nem pede vídeo -> o telefone manda só áudio (vídeo 0 kB/s, tela preta).
     * Ao entrar em TransportStarted, repete o que o doAttach faz numa Surface nova: área real, margens e foco de vídeo.
     */
    private fun requestVideoOnSurface() = synchronized(lock) {
        val s = surface ?: return@synchronized
        if (suspendMask != 0) return@synchronized
        val moved = HeadUnitScreenConfig.updateSurfaceDimensions(surfaceW, surfaceH)
        reannounceMargins()   // no-op até o service discovery anunciar a geometria real
        comm.send(VideoFocusEvent(gain = true, unsolicited = true))
        app.videoDecoder.notifyVideoDimensions()
        AppLog.i("AaEngineService: vídeo pedido ao entrar em RUNNING (surface ${surfaceW}x$surfaceH, moved=$moved, s=${s.isValid})")
    }

    private fun reannounceMargins() {
        if (!MarginSendPolicy.shouldSend(HeadUnitScreenConfig.hasAnnouncement(), HeadUnitScreenConfig.marginsMatchAnnounced())) return
        comm.sendUpdateUiConfigRequest(HeadUnitScreenConfig.getLeftMargin(), HeadUnitScreenConfig.getTopMargin(),
            HeadUnitScreenConfig.getRightMargin(), HeadUnitScreenConfig.getBottomMargin())
        HeadUnitScreenConfig.recordAnnouncedMargins(HeadUnitScreenConfig.getWidthMargin(), HeadUnitScreenConfig.getHeightMargin())
    }

    /** Síncrono: o Shell chama dentro de surfaceDestroyed; a Surface não pode ser tocada depois de retornar. */
    private fun doDetach() {
        // Seção síncrona mínima: o Shell está BLOQUEADO na thread principal (surfaceDestroyed) até aqui retornar. O que o contrato da
        // Surface exige é soltá-la do decodificador e do `surface`. O aviso de perda de foco de vídeo ao telefone sai FORA do `lock`
        // (que doTouch segura enquanto monta e envia o toque), mas ainda ANTES de retornar: o attachSurface seguinte (oneway) só
        // existe depois deste retorno, então um ganho de foco nunca é ultrapassado por uma perda atrasada (tela preta).
        val sendFocusLoss = synchronized(lock) {
            val s = surface ?: return
            val wasStreaming = comm.connectionState.value is CommManager.ConnectionState.TransportStarted
            app.videoDecoder.detachSurfaceIfCurrent(s, "shell-surface-destroyed")
            surface = null
            wasStreaming
        }
        if (sendFocusLoss) comm.send(VideoFocusEvent(gain = false, unsolicited = false))
    }

    // ---- entrada ---------------------------------------------------------------------------------------------------------

    private fun doTouch(action: Int, actionIndex: Int, ids: IntArray, xs: FloatArray, ys: FloatArray) {
        val local = when (action) {
            MotionEvent.ACTION_DOWN -> RemoteTouchPolicy.Local.DOWN
            MotionEvent.ACTION_POINTER_DOWN -> RemoteTouchPolicy.Local.POINTER_DOWN
            MotionEvent.ACTION_MOVE -> RemoteTouchPolicy.Local.MOVE
            MotionEvent.ACTION_POINTER_UP -> RemoteTouchPolicy.Local.POINTER_UP
            MotionEvent.ACTION_UP -> RemoteTouchPolicy.Local.UP
            MotionEvent.ACTION_CANCEL -> RemoteTouchPolicy.Local.CANCEL
            else -> return
        }
        if (suspendMask != 0) return                      // ré/chamada: nada vai ao telefone
        val n = minOf(ids.size, xs.size, ys.size)
        val pointers = List(n) { RemoteTouchPolicy.Pointer(ids[it], xs[it], ys[it]) }
        val vw = HeadUnitScreenConfig.getNegotiatedWidth()
        val vh = HeadUnitScreenConfig.getNegotiatedHeight()
        synchronized(lock) {
            if (vw <= 0 || vh <= 0 || surfaceW <= 0 || surfaceH <= 0) return
            val sends = touch.onEvent(local, actionIndex, pointers, false, false, 8f)
            val ts = SystemClock.elapsedRealtime()
            for (send in sends) {
                val data = send.pointers.map { p ->
                    val c = TouchCoordinateMapper.map(p.x, p.y, surfaceW.toFloat(), surfaceH.toFloat(), vw, vh,
                        HeadUnitScreenConfig.getWidthMargin().toFloat(), HeadUnitScreenConfig.getHeightMargin().toFloat(),
                        app.settings.videoFitMode, app.settings.hudMirroring)
                    Triple(p.id, c.x, c.y)
                }
                comm.send(TouchEvent(ts, TouchEvent.pointerAction(send.action), send.actionIndex, data))
            }
        }
    }

    private fun doKey(code: Int) {
        if (suspendMask != 0) return
        if (code == KeyEvent.KEYCODE_VOICE_ASSIST || code == KeyEvent.KEYCODE_SEARCH) { comm.sendToggleVoiceAssistant(); return }
        comm.sendKey(code, true, null, "shell")
        comm.sendKey(code, false, null, "shell")
    }

    /** T04: admite o evento de volante tipado e o entrega à MESMA política do motor (sem segundo controle remoto). Log sem dado pessoal. */
    private fun doWheel(keyCode: Int, source: Int, role: Int, phase: Int, monoMs: Long, eventId: String) {
        val plan = WheelEventAdapter.plan(keyCode, source, role, phase, monoMs, app.settings.wheelDoubleTapAsTwo)
        if (plan.accepted && suspendMask != 0) {
            broadcast { it.onWheelEventResult(eventId, WheelEventContract.DECISION_REJECTED, "SUSPENSO") }
            return
        }
        AppLog.i("$TAG: wheel key=${plan.keyCode} src=$source role=$role phase=${plan.effectivePhase} -> ${plan.mode} (${plan.reason})")
        broadcast { it.onWheelEventResult(eventId, if (plan.accepted) WheelEventContract.DECISION_ACCEPTED else WheelEventContract.DECISION_REJECTED, plan.reason) }
        val code = plan.keyCode
        when (plan.mode) {
            WheelEventAdapter.Mode.REJECT -> Unit
            WheelEventAdapter.Mode.CLICK -> {
                if (code == KeyEvent.KEYCODE_VOICE_ASSIST || code == KeyEvent.KEYCODE_SEARCH) { comm.sendToggleVoiceAssistant(); return }
                comm.sendKey(code, true, plan.downTime, WHEEL_SRC)
                comm.sendKey(code, false, plan.downTime, WHEEL_SRC)
            }
            WheelEventAdapter.Mode.PRESS -> comm.sendKey(code, true, plan.downTime, WHEEL_SRC)
            WheelEventAdapter.Mode.RELEASE -> comm.sendKey(code, false, null, WHEEL_SRC)
        }
    }

    private fun sendNight() { comm.send(NightModeEvent(night)) }

    // ---- ré / chamada ----------------------------------------------------------------------------------------------------

    /** Pausa/retoma vídeo e áudio sem derrubar a sessão, com o mesmo par que o OHU usa em tela apagada/despertar. */
    private fun setSuspend(bit: Int, on: Boolean) {
        val before = reasons.set(bit, on)   // máscara + portão de PCM sob o mesmo lock; -1 = sem mudança
        if (before < 0) return
        val mask = reasons.mask
        broadcast { it.onSuspended(mask) }
        if (comm.connectionState.value !is CommManager.ConnectionState.TransportStarted) return
        if (before == 0) comm.pauseForSleep()
        else if (suspendMask == 0) synchronized(lock) {
            surface?.let { s -> app.videoDecoder.setSurface(null); app.videoDecoder.setSurface(s, VideoSurfaceKind.DIRECT_DISPLAY) }
            // 0.6.0: minimizado (sem Surface) não devolve o foco de vídeo: não há onde mostrá-lo
            if (SurfacelessPolicy.retakeVideoFocusOnResume(surface != null, surfaceless)) comm.retakeVideoFocusForKeyframe()
        }
    }

    private companion object {
        const val TAG = "AaEngineService"
        const val WHEEL_SRC = "carkey-wheel"   // origem física (respeita "ignorar"/volume local), distinta de "shell"
        const val DIAG_TAG = "308os.aa"
        const val NOTIF_ID = 3081
        const val CHANNEL_ID = "aa_engine"
        const val PHONE_DIR = "aa_phone"   // C18: foto da chamada (cache privado, uma por vez)
    }
}
