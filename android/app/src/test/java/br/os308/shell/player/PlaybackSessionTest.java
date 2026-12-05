package br.os308.shell.player;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.Test;

import br.os308.audiodsp.DspConfig;
import br.os308.audiodsp.DspPresets;

/** Laço decodificar -> DSP -> escrever com fakes (JVM, sem Android): bypass, EQ, reset em seek/pausa, fallback, alocação. */
public class PlaybackSessionTest {
    static final int RATE = 48000, CH = 2, CHUNK = 700;
    static final PcmFormat FMT = new PcmFormat(RATE, CH, PcmFormat.ENC_16BIT);

    static short sample(long frame, int c) {
        double v = Math.sin(frame * 0.0627 + c) * 9000 + Math.sin(frame * 0.0091) * 6000 + ((frame * 2654435761L >>> 13) & 0x3FF) - 512;
        return (short) v;
    }

    static short[] raw(long fromFrame, long frames) {
        short[] a = new short[(int) frames * CH];
        for (int i = 0; i < frames; i++) for (int c = 0; c < CH; c++) a[i * CH + c] = sample(fromFrame + i, c);
        return a;
    }

    // ---- fakes

    static final class FakeSource implements PcmIo.Source {
        final long total;
        final PcmFormat fmt;
        long idx;
        long lastSeekMs = -1;
        int seeks;
        long formatChangeAt = -1;
        PcmFormat afterChange;
        boolean released;
        int failAtRead = -1, reads;

        FakeSource(long total, PcmFormat fmt) { this.total = total; this.fmt = fmt; }

        PcmFormat cur() { return afterChange != null && formatChangeAt < 0 ? afterChange : fmt; }

        @Override public PcmFormat format() { return cur(); }

        @Override public int durationMs() { return (int) (total * 1000 / RATE); }

        @Override public int read(short[] dst) {
            if (failAtRead >= 0 && reads++ == failAtRead) throw new IllegalStateException("codec morreu");
            if (formatChangeAt >= 0 && idx >= formatChangeAt) { formatChangeAt = -1; return FORMAT_CHANGED; }
            if (idx >= total) return EOS;
            final int ch = cur().channels;
            int frames = (int) Math.min(Math.min(CHUNK, dst.length / ch), total - idx);
            for (int i = 0; i < frames; i++) for (int c = 0; c < ch; c++) dst[i * ch + c] = sample(idx + i, c);
            idx += frames;
            return frames * ch;
        }

        @Override public void seekToMs(long ms) { lastSeekMs = ms; seeks++; idx = ms * RATE / 1000; }

        @Override public void release() { released = true; }
    }

    static final class FakeSink implements PcmIo.Sink {
        final short[] out;
        int outLen, writes, plays, pauses, flushes, stops, releases;
        long head;
        final int[] flushMarks = new int[64];
        int flushCount;
        float gain = -1;
        int hookAt1 = -1, hookAt2 = -1;
        Runnable hook1, hook2;
        boolean resumeOnPause;      // pausa -> outra thread chama resume() depois de 30 ms
        PlaybackSession session;
        int failWriteAt = -1;

        FakeSink(int cap) { out = cap > 0 ? new short[cap] : null; }

        @Override public int write(short[] b, int off, int n) {
            writes++;
            if (failWriteAt == writes) return -6;
            if (out != null) System.arraycopy(b, off, out, outLen, n);
            outLen += n;
            head += n / CH;
            if (writes == hookAt1 && hook1 != null) hook1.run();
            if (writes == hookAt2 && hook2 != null) hook2.run();
            return n;
        }

        @Override public void play() { plays++; }

        @Override public void pause() {
            pauses++;
            if (resumeOnPause) {
                Thread t = new Thread(new Runnable() {
                    @Override public void run() { try { Thread.sleep(30); } catch (InterruptedException ignored) { } session.resume(); }
                });
                t.setDaemon(true);
                t.start();
            }
        }

        @Override public void flush() { flushes++; flushMarks[flushCount++] = outLen; head = 0; }

        @Override public void stop() { stops++; }

        @Override public void release() { releases++; }

        @Override public long headFrames() { return head; }

        @Override public int bufferFrames() { return 4096; }

        @Override public int underruns() { return 3; }

        @Override public void setGain(float g) { gain = g; }
    }

    static final class Rec implements PcmIo.Events {
        volatile boolean prepared, ended;
        volatile String fallbackReason;
        volatile int fallbackPos = -1;
        final CountDownLatch preparedLatch = new CountDownLatch(1);

        @Override public void onPrepared(int d, PcmFormat f) { prepared = true; preparedLatch.countDown(); }

        @Override public void onEnded() { ended = true; }

        @Override public void onFallback(String r, int p) { fallbackReason = r; fallbackPos = p; }
    }

    static PlaybackSession session(final FakeSource src, final FakeSink sink, final DspConfig cfg, Rec ev, final int[] sinkCreates) {
        PlaybackSession s = new PlaybackSession("fake.mp3", 0, new PcmIo.SourceFactory() {
            @Override public PcmIo.Source open(String p) { return src; }
        }, new PcmIo.SinkFactory() {
            @Override public PcmIo.Sink create(PcmFormat f) { if (sinkCreates != null) sinkCreates[0]++; return sink; }
        }, new PcmIo.DspFactory() {
            @Override public PcmIo.Dsp create(PcmFormat f) { return new ChainDspStage(f, cfg); }
        }, ev);
        sink.session = s;
        return s;
    }

    static DspConfig rock() { return DspPresets.get(DspPresets.ROCK); }

    static DspConfig bypass() { return rock().toBuilder().setBypass(true).build(); }

    static short[] refChain(DspConfig cfg, long fromFrame, long toFrame) {
        ChainDspStage st = new ChainDspStage(FMT, cfg);
        short[] all = new short[(int) (toFrame - fromFrame) * CH];
        int o = 0;
        for (long i = fromFrame; i < toFrame; ) {
            int n = (int) Math.min(CHUNK, toFrame - i);
            short[] blk = raw(i, n);
            st.process(blk, 0, n);
            System.arraycopy(blk, 0, all, o, blk.length);
            o += blk.length;
            i += n;
        }
        return all;
    }

    private static short[] run(DspConfig cfg) {
        FakeSource src = new FakeSource(RATE, FMT);
        FakeSink sink = new FakeSink(RATE * CH + 10);
        PlaybackSession s = session(src, sink, cfg, new Rec(), null);
        s.resume();
        s.run();
        return Arrays.copyOf(sink.out, sink.outLen);
    }

    // ---- testes

    @Test public void bypassKeepsPcmIdenticalAndEndsAfterDrain() {
        FakeSource src = new FakeSource(RATE, FMT);          // 1 s
        FakeSink sink = new FakeSink(RATE * CH + 10);
        Rec ev = new Rec();
        PlaybackSession s = session(src, sink, bypass(), ev, null);
        s.resume();
        s.run();
        assertTrue(ev.prepared);
        assertTrue(ev.ended);
        assertNull(ev.fallbackReason);
        assertEquals(RATE * CH, sink.outLen);
        assertArrayEquals(raw(0, RATE), Arrays.copyOf(sink.out, sink.outLen));
        assertTrue("stop() em stream drena o track", sink.stops >= 1);
        assertTrue(sink.plays >= 1);
        assertEquals(1, sink.releases);
        assertTrue(src.released);
    }

    @Test public void eqChangesPcmAndIsDeterministic() {
        short[] raw = raw(0, RATE);
        short[] a = run(rock());
        short[] b = run(rock());
        assertArrayEquals("determinístico", a, b);
        assertFalse("EQ muda o PCM", Arrays.equals(raw, a));
        int diff = 0;
        for (int i = 0; i < raw.length; i++) if (raw[i] != a[i]) diff++;
        assertTrue("diferenças=" + diff, diff > raw.length / 10);
        assertArrayEquals("igual à cadeia direta", refChain(rock(), 0, RATE), a);
        assertArrayEquals("bypass igual ao original", raw, run(bypass()));
    }

    @Test public void seekResetsFilterStateSoOutputEqualsAFreshChain() {
        final FakeSource src = new FakeSource(RATE, FMT);
        final FakeSink sink = new FakeSink(4 * RATE * CH);
        Rec ev = new Rec();
        final PlaybackSession s = session(src, sink, rock(), ev, null);
        sink.hookAt1 = 20;
        sink.hook1 = new Runnable() { @Override public void run() { s.seekTo(500); } };
        s.resume();
        s.run();
        assertTrue(ev.ended);
        assertEquals(1, src.seeks);
        assertEquals(500, src.lastSeekMs);
        assertEquals(1, sink.flushCount);
        int mark = sink.flushMarks[0];
        long from = 500L * RATE / 1000;
        short[] after = Arrays.copyOfRange(sink.out, mark, sink.outLen);
        assertArrayEquals("depois do seek = cadeia nova sobre o mesmo sinal", refChain(rock(), from, RATE), after);
        // controle negativo: uma cadeia que NÃO foi zerada daria outro resultado (o teste enxerga o efeito do reset)
        ChainDspStage cont = new ChainDspStage(FMT, rock());
        for (int i = 0; i < 20; i++) { short[] b = raw((long) i * CHUNK, CHUNK); cont.process(b, 0, CHUNK); }
        short[] blk = raw(from, CHUNK);
        cont.process(blk, 0, CHUNK);
        assertFalse(Arrays.equals(blk, Arrays.copyOf(after, CHUNK * CH)));
    }

    @Test public void pauseFlushesAndResumeReseeksToThePositionWithAFreshChain() {
        final FakeSource src = new FakeSource(RATE, FMT);
        final FakeSink sink = new FakeSink(4 * RATE * CH);
        sink.resumeOnPause = true;
        Rec ev = new Rec();
        final PlaybackSession s = session(src, sink, rock(), ev, null);
        sink.hookAt1 = 15;
        sink.hook1 = new Runnable() { @Override public void run() { s.pause(); } };
        s.resume();
        s.run();
        assertTrue(ev.ended);
        assertEquals(1, sink.flushCount);
        assertEquals(1, src.seeks);
        int mark = sink.flushMarks[0];
        long playedFrames = mark / CH;                           // o fake "toca" tudo na hora
        long posMs = playedFrames * 1000 / RATE;
        assertEquals(posMs, src.lastSeekMs);
        long from = posMs * RATE / 1000;
        short[] after = Arrays.copyOfRange(sink.out, mark, sink.outLen);
        assertArrayEquals(refChain(rock(), from, RATE), after);
        assertTrue(sink.pauses >= 1);
    }

    @Test public void seekWhilePausedIsAppliedOnResumeAndStartIsPaused() throws Exception {
        final FakeSource src = new FakeSource(RATE, FMT);
        final FakeSink sink = new FakeSink(4 * RATE * CH);
        Rec ev = new Rec();
        final PlaybackSession s = session(src, sink, bypass(), ev, null);
        Thread t = new Thread(s);
        t.start();
        assertTrue(ev.preparedLatch.await(5, TimeUnit.SECONDS));
        Thread.sleep(50);
        assertEquals("começa pausado: nada tocou", 0, sink.writes);
        assertFalse(s.isRunning());
        s.seekTo(250);
        Thread.sleep(50);
        assertEquals(0, sink.writes);
        assertEquals(250, s.positionMs());
        s.resume();
        t.join(5000);
        assertFalse(t.isAlive());
        assertTrue(ev.ended);
        assertEquals(250, src.lastSeekMs);
        assertArrayEquals(raw(250L * RATE / 1000, RATE - 250L * RATE / 1000), Arrays.copyOf(sink.out, sink.outLen));
    }

    @Test public void stopBeforePlayingEmitsNoEndAndReleasesEverything() throws Exception {
        final FakeSource src = new FakeSource(RATE, FMT);
        final FakeSink sink = new FakeSink(10);
        Rec ev = new Rec();
        final PlaybackSession s = session(src, sink, bypass(), ev, null);
        Thread t = new Thread(s);
        t.start();
        assertTrue(ev.preparedLatch.await(5, TimeUnit.SECONDS));
        s.stop();
        t.join(5000);
        assertFalse(t.isAlive());
        assertFalse(ev.ended);
        assertNull(ev.fallbackReason);
        assertEquals(1, sink.releases);
        assertTrue(src.released);
    }

    @Test public void fallbackWhenTheDecoderFailsToOpen() {
        Rec ev = new Rec();
        final int[] sinks = {0};
        PlaybackSession s = new PlaybackSession("x.mp3", 0, new PcmIo.SourceFactory() {
            @Override public PcmIo.Source open(String p) throws Exception { throw new java.io.IOException("sem decoder"); }
        }, new PcmIo.SinkFactory() {
            @Override public PcmIo.Sink create(PcmFormat f) { sinks[0]++; return new FakeSink(0); }
        }, new PcmIo.DspFactory() {
            @Override public PcmIo.Dsp create(PcmFormat f) { return new ChainDspStage(f, null); }
        }, ev);
        s.run();
        assertFalse(ev.prepared);
        assertNotNull(ev.fallbackReason);
        assertTrue(ev.fallbackReason, ev.fallbackReason.contains("IOException"));
        assertEquals(0, sinks[0]);
        // e o estado do player marca "DSP indisponível para esta faixa"
        PlayerStateMachine m = new PlayerStateMachine();
        m.begin(true);
        m.onDspFallback(ev.fallbackReason);
        assertFalse(m.dspActive());
        assertTrue(m.dspNote().startsWith("DSP indisponível para esta faixa"));
    }

    @Test public void fallbackForUnsupportedFormatBeforeCreatingTheSink() {
        FakeSource src = new FakeSource(1000, new PcmFormat(48000, 6, PcmFormat.ENC_16BIT));
        FakeSink sink = new FakeSink(0);
        Rec ev = new Rec();
        final int[] creates = {0};
        PlaybackSession s = session(src, sink, rock(), ev, creates);
        s.resume();
        s.run();
        assertFalse(ev.prepared);
        assertTrue(ev.fallbackReason.contains("6 canais"));
        assertEquals(0, creates[0]);
        assertTrue(src.released);
    }

    @Test public void midTrackCodecErrorFallsBackAtTheCurrentPosition() {
        FakeSource src = new FakeSource(RATE, FMT);
        src.failAtRead = 30;
        FakeSink sink = new FakeSink(4 * RATE * CH);
        Rec ev = new Rec();
        PlaybackSession s = session(src, sink, rock(), ev, null);
        s.resume();
        s.run();
        assertTrue(ev.prepared);
        assertFalse(ev.ended);
        assertTrue(ev.fallbackReason.contains("codec morreu"));
        long expectMs = 30L * CHUNK * 1000 / RATE;               // fake toca tudo na hora: posição = quadros escritos
        assertEquals(expectMs, ev.fallbackPos);
        assertEquals(1, sink.releases);
    }

    @Test public void writeErrorFallsBack() {
        FakeSource src = new FakeSource(RATE, FMT);
        FakeSink sink = new FakeSink(4 * RATE * CH);
        sink.failWriteAt = 5;
        Rec ev = new Rec();
        PlaybackSession s = session(src, sink, bypass(), ev, null);
        s.resume();
        s.run();
        assertTrue(ev.fallbackReason.contains("write"));
    }

    @Test public void formatChangeRebuildsSinkAndChainAndKeepsPlaying() {
        FakeSource src = new FakeSource(RATE, FMT);
        src.formatChangeAt = RATE / 2;
        src.afterChange = new PcmFormat(44100, 2, PcmFormat.ENC_16BIT);
        FakeSink sink = new FakeSink(4 * RATE * CH);
        Rec ev = new Rec();
        final int[] creates = {0};
        PlaybackSession s = session(src, sink, bypass(), ev, creates);
        s.resume();
        s.run();
        assertEquals(2, creates[0]);
        assertTrue(ev.ended);
        assertEquals(44100, s.format().sampleRate);
        assertEquals(2, sink.releases);
    }

    @Test public void formatChangeToUnsupportedFallsBack() {
        FakeSource src = new FakeSource(RATE, FMT);
        src.formatChangeAt = RATE / 2;
        src.afterChange = new PcmFormat(48000, 6, PcmFormat.ENC_16BIT);
        FakeSink sink = new FakeSink(4 * RATE * CH);
        Rec ev = new Rec();
        PlaybackSession s = session(src, sink, bypass(), ev, null);
        s.resume();
        s.run();
        assertTrue(ev.fallbackReason.contains("6 canais"));
        assertFalse(ev.ended);
    }

    @Test public void gainReachesSinkAndTelemetryIsReadable() {
        FakeSource src = new FakeSource(RATE / 2, FMT);
        FakeSink sink = new FakeSink(RATE * CH);
        Rec ev = new Rec();
        PlaybackSession s = session(src, sink, rock(), ev, null);
        s.setGain(0.42f);
        s.resume();
        s.run();
        assertEquals(0.42f, sink.gain, 0f);
        assertEquals(3, s.underruns());
        assertEquals(4096, s.bufferFrames());
        assertTrue("pico da cadeia > 0", s.peak() > 0.05f);
        assertEquals(FMT, s.format());
        assertEquals(500, s.durationMs());
        s.setGain(0.1f);
        assertEquals(0.1f, sink.gain, 0f);
    }

    @Test public void clippingIsCountedByTheChainAndMetersAccumulateAcrossReset() {
        DspConfig loud = rock().toBuilder().setAutoPreamp(false).setPreampDb(6).build();
        ChainDspStage st = new ChainDspStage(FMT, loud);
        short[] b = new short[2 * 4800];
        for (int i = 0; i < b.length; i++) b[i] = (short) ((i / 2 % 40 < 20) ? 32000 : -32000);
        for (int k = 0; k < 10; k++) st.process(b, 0, 4800);
        assertTrue(st.overCeilingCount() > 0 || st.clipCount() > 0);
        assertTrue(st.peak() > 0.5f);
        long before = st.overCeilingCount() + st.clipCount();
        st.reset();
        assertTrue("medidores acumulam entre cadeias", st.overCeilingCount() + st.clipCount() >= before);
    }

    @Test public void configChangeIsAppliedAndSurvivesReset() {
        ChainDspStage st = new ChainDspStage(FMT, bypass());
        short[] a = raw(0, 2000);
        short[] ref = a.clone();
        st.process(a, 0, 2000);
        assertArrayEquals("bypass", ref, a);
        st.onDspConfig(rock());
        st.reset();                                              // cadeia nova já nasce com a última config
        short[] b = raw(0, 2000);
        st.process(b, 0, 2000);
        assertFalse(Arrays.equals(ref, b));
        assertEquals(rock().toJson(), st.config().toJson());
    }

    /** Bytes alocados pela thread (JDK 17 do teste; o android.jar não expõe java.lang.management, então via reflexão). */
    private static final class AllocMeter {
        private final Object mx;
        private final java.lang.reflect.Method get;
        private final long id = Thread.currentThread().getId();

        AllocMeter() throws Exception {
            mx = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null);
            Class<?> sun = Class.forName("com.sun.management.ThreadMXBean");
            org.junit.Assume.assumeTrue(sun.isInstance(mx));
            org.junit.Assume.assumeTrue((Boolean) sun.getMethod("isThreadAllocatedMemorySupported").invoke(mx));
            sun.getMethod("setThreadAllocatedMemoryEnabled", boolean.class).invoke(mx, true);
            get = sun.getMethod("getThreadAllocatedBytes", long.class);
        }

        long bytes() {
            try { return (Long) get.invoke(mx, id); } catch (Exception e) { throw new IllegalStateException(e); }
        }
    }

    @Test public void noAllocationPerBlockInTheSteadyLoop() throws Exception {
        final AllocMeter m = new AllocMeter();
        for (int i = 0; i < 20; i++) m.bytes();          // aquece a reflexão
        final long[] mark = new long[2];
        FakeSource src = new FakeSource(RATE * 40L, FMT);
        FakeSink sink = new FakeSink(0);                 // sem gravar
        Rec ev = new Rec();
        PlaybackSession s = session(src, sink, rock(), ev, null);
        sink.hookAt1 = 300;                              // depois do aquecimento
        sink.hook1 = new Runnable() { @Override public void run() { mark[0] = m.bytes(); } };
        sink.hookAt2 = 1300;
        sink.hook2 = new Runnable() { @Override public void run() { mark[1] = m.bytes(); } };
        s.resume();
        s.run();
        assertTrue(ev.ended);
        assertTrue(sink.writes > 1300);
        long delta = mark[1] - mark[0];
        assertTrue("alocado em 1000 blocos: " + delta + " bytes", delta < 4096);
    }

    // ---- revisão: um codec por vez, stop durante open

    @Test public void stopDuringOpenReleasesSourceAndNeverStartsSink() throws Exception {
        final FakeSource src = new FakeSource(RATE, FMT);
        final CountDownLatch inOpen = new CountDownLatch(1), go = new CountDownLatch(1);
        final int[] sinkCreates = new int[1];
        Rec ev = new Rec();
        PlaybackSession s = new PlaybackSession("slow.mp3", 0, new PcmIo.SourceFactory() {
            @Override public PcmIo.Source open(String p) throws Exception { inOpen.countDown(); go.await(); return src; }
        }, new PcmIo.SinkFactory() {
            @Override public PcmIo.Sink create(PcmFormat f) { sinkCreates[0]++; return new FakeSink(0); }
        }, new PcmIo.DspFactory() {
            @Override public PcmIo.Dsp create(PcmFormat f) { return new ChainDspStage(f, bypass()); }
        }, ev);
        Thread t = new Thread(s);
        t.start();
        assertTrue(inOpen.await(2, TimeUnit.SECONDS));
        s.stop();
        go.countDown();
        t.join(2000);
        assertFalse(t.isAlive());
        assertTrue("fonte liberada", src.released);
        assertEquals("sem track/decoder para faixa descartada", 0, sinkCreates[0]);
        assertFalse(ev.prepared);
        assertNull(ev.fallbackReason);
        assertTrue(s.isFinished());
    }

    @Test public void successorWaitsForPredecessorBeforeOpening() throws Exception {
        final CountDownLatch go = new CountDownLatch(1);
        final boolean[] oldOpened = new boolean[1];
        final boolean[] newOpenedBeforeOldFinished = new boolean[1];
        final FakeSource srcOld = new FakeSource(RATE, FMT), srcNew = new FakeSource(RATE, FMT);
        final PlaybackSession[] holder = new PlaybackSession[1];
        PlaybackSession old = new PlaybackSession("old.mp3", 0, new PcmIo.SourceFactory() {
            @Override public PcmIo.Source open(String p) throws Exception { oldOpened[0] = true; go.await(); return srcOld; }
        }, new PcmIo.SinkFactory() {
            @Override public PcmIo.Sink create(PcmFormat f) { return new FakeSink(0); }
        }, new PcmIo.DspFactory() {
            @Override public PcmIo.Dsp create(PcmFormat f) { return new ChainDspStage(f, bypass()); }
        }, new Rec());
        PlaybackSession next = new PlaybackSession("new.mp3", 0, new PcmIo.SourceFactory() {
            @Override public PcmIo.Source open(String p) { newOpenedBeforeOldFinished[0] = !holder[0].isFinished(); return srcNew; }
        }, new PcmIo.SinkFactory() {
            @Override public PcmIo.Sink create(PcmFormat f) { return new FakeSink(0); }
        }, new PcmIo.DspFactory() {
            @Override public PcmIo.Dsp create(PcmFormat f) { return new ChainDspStage(f, bypass()); }
        }, new Rec());
        holder[0] = old;
        next.after(old, 5000);
        Thread to = new Thread(old);
        to.start();
        while (!oldOpened[0]) Thread.sleep(5);
        old.stop();
        Thread tn = new Thread(next);
        tn.start();
        Thread.sleep(150);
        assertFalse("nova não abre com a anterior ainda no open", srcNew.released || next.isFinished());
        go.countDown();
        to.join(2000);
        next.stop();                           // a nova segue parada/descartada; só interessa a ordem
        tn.join(2000);
        assertTrue(old.isFinished());
        assertFalse("nova abriu antes de a anterior liberar", newOpenedBeforeOldFinished[0]);
    }

    @Test public void predecessorWaitIsBoundedAndStopInterruptsIt() throws Exception {
        final CountDownLatch never = new CountDownLatch(1);
        PlaybackSession stuck = new PlaybackSession("stuck.mp3", 0, new PcmIo.SourceFactory() {
            @Override public PcmIo.Source open(String p) throws Exception { never.await(); return null; }
        }, null, null, new Rec());
        Thread ts = new Thread(stuck);
        ts.setDaemon(true);
        ts.start();
        final FakeSource src = new FakeSource(RATE, FMT);
        final boolean[] opened = new boolean[1];
        PlaybackSession waiter = new PlaybackSession("w.mp3", 0, new PcmIo.SourceFactory() {
            @Override public PcmIo.Source open(String p) { opened[0] = true; return src; }
        }, new PcmIo.SinkFactory() {
            @Override public PcmIo.Sink create(PcmFormat f) { return new FakeSink(0); }
        }, new PcmIo.DspFactory() {
            @Override public PcmIo.Dsp create(PcmFormat f) { return new ChainDspStage(f, bypass()); }
        }, new Rec());
        waiter.after(stuck, 60000);
        Thread tw = new Thread(waiter);
        tw.start();
        Thread.sleep(100);
        waiter.stop();                         // stop encerra a espera sem abrir fonte
        tw.join(2000);
        assertFalse(tw.isAlive());
        assertFalse(opened[0]);
        never.countDown();
        ts.join(2000);
    }
}
