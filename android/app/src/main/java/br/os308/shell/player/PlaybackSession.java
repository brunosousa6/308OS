package br.os308.shell.player;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Uma faixa tocada pelo motor próprio: decodificar (Source) -> DSP -> AudioTrack (Sink) em UMA thread dedicada
 * ({@link #run()}). Puro (sem android.*): as fábricas trazem o Android. Controle (pause/resume/seek/stop) vem de
 * outras threads por flags sob lock; a thread de áudio os aplica entre blocos (latência de uma gravação, ~20 ms).
 *
 * <h3>Contratos</h3>
 * <ul>
 * <li>Começa PAUSADO: depois de abrir e chamar {@code onPrepared}, só toca após {@link #resume()} (o LocalPlayer decide
 *     por foco/ducking/telefone).</li>
 * <li>Pausa = pausar + flush do track + guardar a posição. Retomar = seek da fonte para essa posição + DSP.reset() + play.
 *     Um único caminho de reset, igual ao do seek: nenhum estado velho de filtro (nem áudio velho do buffer) sobrevive.</li>
 * <li>Seek tocando: pausa + flush + fonte.seek + DSP.reset(); o buffer é pré-enchido de novo antes do play().</li>
 * <li>Fim da faixa: drena o track (stop() em stream toca o que falta) antes de avisar {@code onEnded}.</li>
 * <li>Qualquer falha (abrir, formato não suportado, mudança de formato não suportada, erro de codec/escrita) vira
 *     {@code onFallback(motivo, posição)}: o MediaPlayer assume, sem DSP.</li>
 * <li>No máximo UMA sessão com codec aberto: {@link #after(PlaybackSession, long)} faz a nova esperar (na própria thread de
 *     áudio, nunca na main) a anterior terminar; e um {@link #stop()} que chega durante {@code sources.open} libera a fonte
 *     assim que o open volta, sem abrir decoder de hardware para uma faixa já descartada.</li>
 * <li>Laço sem alocação: um único short[] por formato; sem boxing, sem iteradores.</li>
 * </ul>
 */
public final class PlaybackSession implements Runnable {
    private static final long NONE = -1;
    private enum Exit { STOPPED, ENDED, FORMAT_CHANGED, FAILED }

    private final String path;
    private final long startMs;
    private final PcmIo.SourceFactory sources;
    private final PcmIo.SinkFactory sinks;
    private final PcmIo.DspFactory dsps;
    private final PcmIo.Events events;

    private final Object lock = new Object();
    private boolean pauseReq = true, stopReq;      // sob lock
    private long seekReq = NONE;                   // sob lock
    private final PlaybackClock clock = new PlaybackClock();

    private volatile PcmIo.Sink sink;
    private volatile PcmIo.Dsp dsp;
    private volatile PcmIo.Source source;
    private volatile PcmFormat format;
    private volatile float gain = 1f;
    private volatile int durationMs = -1;
    private String failReason;
    private final CountDownLatch finished = new CountDownLatch(1);   // run() terminou e a fonte foi liberada
    private volatile PlaybackSession predecessor;
    private volatile long predecessorWaitMs;

    public PlaybackSession(String path, long startMs, PcmIo.SourceFactory sources, PcmIo.SinkFactory sinks,
                           PcmIo.DspFactory dsps, PcmIo.Events events) {
        this.path = path;
        this.startMs = Math.max(0, startMs);
        this.sources = sources;
        this.sinks = sinks;
        this.dsps = dsps;
        this.events = events;
        clock.freeze(this.startMs);
    }

    // ---- controle (qualquer thread)

    /**
     * Serializa os codecs: {@link #run()} só abre a fonte depois que {@code prev} terminou (extractor/codec/track liberados),
     * esperando no máximo {@code maxWaitMs} (anterior travada num open de USB lento não trava a nova para sempre).
     * Chamar antes de iniciar a thread.
     */
    public PlaybackSession after(PlaybackSession prev, long maxWaitMs) {
        predecessor = prev == this ? null : prev;
        predecessorWaitMs = Math.max(0, maxWaitMs);
        return this;
    }

    /** true quando run() acabou e a fonte já foi liberada. */
    public boolean isFinished() { return finished.getCount() == 0; }

    private boolean stopRequested() { synchronized (lock) { return stopReq; } }

    /** Espera a sessão anterior em fatias curtas (um stop() próprio interrompe a espera). false = esta sessão foi parada. */
    private boolean awaitPredecessor() {
        PlaybackSession prev = predecessor;
        predecessor = null;                    // não encadeia sessões velhas na memória
        if (prev == null) return !stopRequested();
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(predecessorWaitMs);
        while (!prev.isFinished() && !stopRequested()) {
            long left = deadline - System.nanoTime();
            if (left <= 0) break;
            try {
                prev.finished.await(Math.min(50_000_000L, left), TimeUnit.NANOSECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return !stopRequested();
    }

    public void resume() { synchronized (lock) { pauseReq = false; lock.notifyAll(); } }

    public void pause() { synchronized (lock) { pauseReq = true; lock.notifyAll(); } }

    public void seekTo(long ms) { synchronized (lock) { seekReq = Math.max(0, ms); lock.notifyAll(); } }

    public void stop() { synchronized (lock) { stopReq = true; lock.notifyAll(); } }

    /** Ganho 0..1 (volume da fonte x ducking); vale para o track atual e para os próximos desta faixa. */
    public void setGain(float g) {
        gain = g;
        PcmIo.Sink s = sink;
        if (s != null) s.setGain(g);
    }

    /** Pedido de tocar em vigor (não pausado). */
    public boolean isRunning() { synchronized (lock) { return !pauseReq && !stopReq; } }

    public int positionMs() {
        PcmIo.Sink s = sink;
        return (int) clock.positionMs(s == null ? 0 : s.headFrames());
    }

    public int durationMs() { return durationMs; }

    public PcmFormat format() { return format; }

    // ---- telemetria (qualquer thread)

    public int underruns() { PcmIo.Sink s = sink; return s == null ? 0 : s.underruns(); }

    public int bufferFrames() { PcmIo.Sink s = sink; return s == null ? 0 : s.bufferFrames(); }

    public float peak() { PcmIo.Dsp d = dsp; return d == null ? 0f : d.peak(); }

    public long clipCount() { PcmIo.Dsp d = dsp; return d == null ? 0 : d.clipCount(); }

    public long overCeilingCount() { PcmIo.Dsp d = dsp; return d == null ? 0 : d.overCeilingCount(); }

    public float maxGainReductionDb() { PcmIo.Dsp d = dsp; return d == null ? 0f : d.maxGainReductionDb(); }

    // ---- thread de reprodução

    @Override public void run() {
        PcmIo.Source src = null;
        boolean first = true;
        try {
            if (!awaitPredecessor()) return;
            try {
                src = sources.open(path);
            } catch (Throwable t) {
                fallback("não abriu no decodificador: " + describe(t), (int) startMs);
                return;
            }
            // stop() durante o open (USB lento): a faixa já foi descartada; o finally libera a fonte agora
            if (stopRequested()) return;
            source = src;
            durationMs = src.durationMs();
            PcmFormat f = src.format();
            long carry = startMs;
            for (;;) {
                String why = f.unsupportedReason();
                if (why != null) { fallback(why, (int) carry); return; }
                PcmIo.Sink sk = null;
                PcmIo.Dsp ds = null;
                Exit exit;
                try {
                    sk = sinks.create(f);
                    ds = dsps.create(f);
                    sk.setGain(gain);
                    format = f;
                    sink = sk;
                    dsp = ds;
                    if (first) { first = false; events.onPrepared(durationMs, f); }
                    exit = pumpLoop(src, f, sk, ds, carry);
                } catch (InterruptedException e) {
                    exit = Exit.STOPPED;
                } catch (Throwable t) {
                    failReason = describe(t);
                    exit = Exit.FAILED;
                }
                long pos = clock.positionMs(sk == null ? 0 : sk.headFrames());
                // sink/dsp ficam publicados até o fim para a telemetria final; só liberam o recurso
                if (sk != null) quiet(sk);
                if (ds != null) ds.release();
                if (exit == Exit.STOPPED) return;
                if (exit == Exit.ENDED) { events.onEnded(); return; }
                if (exit == Exit.FAILED) { fallback(failReason == null ? "falha na reprodução" : failReason, (int) pos); return; }
                carry = pos;                 // FORMAT_CHANGED: segue com o mesmo codec e novo track/cadeia
                f = src.format();
            }
        } catch (Throwable t) {
            fallback(describe(t), 0);
        } finally {
            if (src != null) { try { src.release(); } catch (Throwable ignored) { /* já liberado */ } }
            finished.countDown();
        }
    }

    private void fallback(String reason, int posMs) {
        boolean stopped;
        synchronized (lock) { stopped = stopReq; }
        if (!stopped) events.onFallback(reason, posMs);
    }

    private static void quiet(PcmIo.Sink s) {
        try { s.release(); } catch (Throwable ignored) { /* AudioTrack já liberado */ }
    }

    private static String describe(Throwable t) {
        String m = t.getMessage();
        return t.getClass().getSimpleName() + (m == null ? "" : ": " + m);
    }

    /** Laço decodificar -> DSP -> escrever. Estado local por track; nada é alocado aqui dentro. */
    private Exit pumpLoop(PcmIo.Source src, PcmFormat f, PcmIo.Sink sk, PcmIo.Dsp ds, long carryMs) throws Exception {
        final int ch = f.channels, rate = f.sampleRate;
        final short[] buf = new short[f.blockFrames() * ch];
        final int prefill = PcmFormat.prefillFrames(sk.bufferFrames());
        int off = 0, len = 0;
        boolean eos = false, started = false, paused = true, needSeek = false;
        long pausedPos = carryMs, written = 0, headBase = sk.headFrames();
        clock.freeze(pausedPos);

        for (;;) {
            long seek;
            boolean wantPause;
            synchronized (lock) {
                if (stopReq) return Exit.STOPPED;
                seek = seekReq;
                seekReq = NONE;
                wantPause = pauseReq;
            }
            if (seek != NONE) {
                if (paused) {
                    pausedPos = seek;            // aplicado ao retomar
                    needSeek = true;
                    clock.freeze(seek);
                } else {
                    clock.freeze(seek);          // antes do flush: sem salto de posição na UI
                    sk.pause();
                    sk.flush();
                    src.seekToMs(seek);
                    ds.reset();
                    off = len = 0;
                    eos = false;
                    started = false;
                    written = 0;
                    headBase = sk.headFrames();
                    clock.rebase(seek, headBase, rate);
                }
            }
            if (wantPause) {
                if (!paused) {
                    pausedPos = clock.positionMs(sk.headFrames());
                    clock.freeze(pausedPos);     // antes do flush: a UI não lê cabeça 0 com a base antiga
                    sk.pause();
                    sk.flush();
                    paused = true;
                    needSeek = true;
                    off = len = 0;
                }
                synchronized (lock) {
                    while (pauseReq && !stopReq && seekReq == NONE) lock.wait();
                }
                continue;
            }
            if (paused) {                        // retomar
                if (needSeek) src.seekToMs(pausedPos);
                ds.reset();
                off = len = 0;
                eos = false;
                started = false;
                written = 0;
                needSeek = false;
                paused = false;
                headBase = sk.headFrames();
                clock.rebase(pausedPos, headBase, rate);
            }

            if (off >= len) {
                if (eos) {
                    if (!started) { sk.play(); started = true; }
                    sk.stop();
                    if (drain(sk, headBase, written)) return Exit.ENDED;
                    started = false;             // interrompido por pausa/seek/parada: o laço trata no topo
                    continue;
                }
                int n = src.read(buf);
                if (n == PcmIo.Source.EOS) { eos = true; continue; }
                if (n == PcmIo.Source.FORMAT_CHANGED) return Exit.FORMAT_CHANGED;
                n -= n % ch;
                if (n <= 0) continue;
                ds.process(buf, 0, n / ch);
                off = 0;
                len = n;
            }
            int w = sk.write(buf, off, len - off);
            if (w < 0) { failReason = "AudioTrack.write=" + w; return Exit.FAILED; }
            if (w == 0) {
                synchronized (lock) { if (!stopReq && seekReq == NONE && !pauseReq) lock.wait(3); }
                continue;
            }
            off += w;
            written += w / ch;
            if (!started && written >= prefill) { sk.play(); started = true; }
        }
    }

    /** Espera o track tocar tudo o que foi escrito. false se chegou pausa/seek/parada antes. */
    private boolean drain(PcmIo.Sink sk, long headBase, long written) throws InterruptedException {
        final long total = written;
        final long deadline = System.nanoTime() + (PcmFormat.framesToMs(sk.bufferFrames(), Math.max(1, format.sampleRate)) + 1500) * 1000000L;
        for (;;) {
            synchronized (lock) {
                if (stopReq || pauseReq || seekReq != NONE) return false;
            }
            long played = (sk.headFrames() - headBase) & 0xFFFFFFFFL;
            if (played >= total) return true;
            if (System.nanoTime() > deadline) return true;       // track travado: não prende a fila
            synchronized (lock) { lock.wait(8); }
        }
    }
}
