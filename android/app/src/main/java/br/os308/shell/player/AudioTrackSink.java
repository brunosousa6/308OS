package br.os308.shell.player;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

import java.io.IOException;

/**
 * AudioTrack MODE_STREAM (USAGE_MEDIA / CONTENT_TYPE_MUSIC) com sessão de áudio fixa do player. Buffer >= 2x o mínimo do
 * sistema (e >= 200 ms). {@link #flush()} RECRIA o track (mesma sessão): AudioTrack.flush() no AOSP antigo zera a cabeça de
 * reprodução de forma assíncrona e algumas pilhas deixam resto no buffer; track novo tem cabeça 0 garantida.
 * API: AudioTrack.getUnderrunCount() e setVolume(float) existem no API 24/21 (minSdk 25).
 */
final class AudioTrackSink implements PcmIo.Sink {
    static final class Factory implements PcmIo.SinkFactory {
        private final int session;

        Factory(int session) { this.session = session; }

        @Override public PcmIo.Sink create(PcmFormat f) throws Exception { return new AudioTrackSink(f, session); }
    }

    private final PcmFormat f;
    private final int session;
    private final int bufferBytes;
    private volatile AudioTrack track;
    private volatile float gain = 1f;
    private volatile int underrunBase;      // contagem dos tracks já descartados
    private volatile int underrunLast;      // último valor lido (vale após release)

    AudioTrackSink(PcmFormat f, int session) throws IOException {
        this.f = f;
        this.session = session;
        int min = AudioTrack.getMinBufferSize(f.sampleRate, f.channelMask(), AudioFormat.ENCODING_PCM_16BIT);
        if (min <= 0) throw new IOException("getMinBufferSize=" + min + " para " + f);
        bufferBytes = f.trackBufferBytes(min);
        track = build();
    }

    private AudioTrack build() throws IOException {
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build();
        AudioFormat fmt = new AudioFormat.Builder()
                .setSampleRate(f.sampleRate)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(f.channelMask())
                .build();
        AudioTrack t = new AudioTrack(attrs, fmt, bufferBytes, AudioTrack.MODE_STREAM,
                session > 0 ? session : AudioManager.AUDIO_SESSION_ID_GENERATE);
        if (t.getState() != AudioTrack.STATE_INITIALIZED) {
            try { t.release(); } catch (RuntimeException ignored) { /* nada a liberar */ }
            throw new IOException("AudioTrack não inicializou (" + f + ")");
        }
        try { t.setVolume(gain); } catch (RuntimeException ignored) { /* ganho aplicado no próximo setGain */ }
        return t;
    }

    @Override public int write(short[] b, int off, int shorts) {
        AudioTrack t = track;
        return t == null ? AudioTrack.ERROR_INVALID_OPERATION : t.write(b, off, shorts);
    }

    @Override public void play() { AudioTrack t = track; if (t != null) t.play(); }

    @Override public void pause() { AudioTrack t = track; if (t != null) t.pause(); }

    /** Recria o track. Se o build falhar, {@code track} fica null (nunca aponta para o antigo já liberado) e lança. */
    @Override public void flush() {
        AudioTrack old = track;
        track = null;                        // invalida antes de liberar: ninguém escreve no track morto
        if (old != null) {
            absorbUnderruns(old);
            try { old.pause(); } catch (RuntimeException ignored) { /* já parado */ }
            try { old.release(); } catch (RuntimeException ignored) { /* já liberado */ }
        }
        try {
            track = build();
        } catch (IOException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }

    @Override public void stop() { AudioTrack t = track; if (t != null) t.stop(); }

    @Override public void release() {
        AudioTrack t = track;
        if (t == null) return;
        absorbUnderruns(t);
        try { t.release(); } catch (RuntimeException ignored) { /* já liberado */ }
    }

    private void absorbUnderruns(AudioTrack t) {
        try { underrunBase += t.getUnderrunCount(); } catch (RuntimeException ignored) { /* track inválido */ }
        underrunLast = underrunBase;
    }

    @Override public long headFrames() {
        AudioTrack t = track;
        if (t == null) return 0;
        try { return t.getPlaybackHeadPosition() & 0xFFFFFFFFL; } catch (RuntimeException e) { return 0; }
    }

    @Override public int bufferFrames() { return bufferBytes / f.frameBytes(); }

    @Override public int underruns() {
        AudioTrack t = track;
        if (t == null) return underrunLast;
        try { underrunLast = underrunBase + t.getUnderrunCount(); } catch (RuntimeException ignored) { /* usa o último */ }
        return underrunLast;
    }

    @Override public void setGain(float g) {
        gain = g;
        AudioTrack t = track;
        if (t == null) return;
        try { t.setVolume(g); } catch (RuntimeException ignored) { /* aplicado ao recriar */ }
    }
}
