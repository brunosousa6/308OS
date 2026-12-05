package br.os308.audiodsp;

import static br.os308.audiodsp.TestSignals.allFinite;
import static br.os308.audiodsp.TestSignals.dbToLin;
import static br.os308.audiodsp.TestSignals.maxAbs;
import static br.os308.audiodsp.TestSignals.maxStep;
import static br.os308.audiodsp.TestSignals.measureGainDb;
import static br.os308.audiodsp.TestSignals.processBlocks;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import java.lang.reflect.Method;
import java.util.Random;
import org.junit.Test;

public class DspChainTest {

    // ------------------------------------------------------------------ ganho por banda vs analítico

    @Test public void ganhoMedidoPorBandaVsAnalitico() {
        StringBuilder log = new StringBuilder("\n[audiodsp] ganho medido x analitico (banda +6 dB, pre-amp auto ligada)\n");
        double worst = 0;
        for (int fs : new int[]{44100, 48000}) {
            for (int band = 0; band < 10; band++) {
                DspConfig cfg = new DspConfig.Builder().setGraphicDb(band, 6).build();
                DspDesign d = DspDesign.of(cfg, fs);
                double f = DspConfig.GRAPHIC_FREQS[band];
                double meas = measureGainDb(cfg, fs, f);
                double ana = d.magnitudeDb(f);
                worst = Math.max(worst, Math.abs(meas - ana));
                log.append(String.format("fs=%d f=%6.0f Hz medido=%7.3f dB analitico=%7.3f dB (auto %.2f dB)%n",
                        fs, f, meas, ana, d.autoPreampDb()));
                assertEquals("fs=" + fs + " f=" + f, ana, meas, 0.5);
                // sem pre-amp automatica, o centro da banda mede ~+6 dB
                DspConfig raw = cfg.toBuilder().setAutoPreamp(false).build();
                assertEquals("raw fs=" + fs + " f=" + f, 6.0, measureGainDb(raw, fs, f), 0.5);
            }
        }
        System.out.println(log + String.format("pior desvio = %.3f dB (tolerancia 0,5)", worst));
    }

    @Test public void ganhoMedidoDosPresetsEmVariasFrequencias() {
        double[] fr = {31, 62, 100, 250, 500, 1000, 2000, 3500, 6000, 10000, 16000};
        double worst = 0;
        for (int p = 0; p < DspPresets.COUNT; p++) {
            DspConfig cfg = DspPresets.get(p);
            DspDesign d = DspDesign.of(cfg, 48000);
            for (double f : fr) {
                double meas = measureGainDb(cfg, 48000, f);
                double ana = d.magnitudeDb(f);
                worst = Math.max(worst, Math.abs(meas - ana));
                assertEquals(DspPresets.name(p) + " @" + f, ana, meas, 0.5);
            }
        }
        System.out.println(String.format("[audiodsp] presets: pior desvio medido x analitico = %.3f dB", worst));
    }

    @Test public void hpfLpfBassEParametricoNaCadeia() {
        DspConfig cfg = new DspConfig.Builder().setHighPass(80, 4).setLowPass(12000, 4).setBassBoost(100, 6)
                .addParametric(3000, -6, 2.0).addParametric(400, 5, 0.7).build();
        DspDesign d = DspDesign.of(cfg, 48000);
        double worst = 0;
        for (double f : new double[]{30, 50, 80, 120, 400, 1000, 3000, 8000, 12000, 15000}) {
            double meas = measureGainDb(cfg, 48000, f);
            worst = Math.max(worst, Math.abs(meas - d.magnitudeDb(f)));
            assertEquals("@" + f, d.magnitudeDb(f), meas, 0.5);
        }
        System.out.println(String.format("[audiodsp] HPF4+LPF4+bass+2 parametricas: pior desvio = %.3f dB", worst));
    }

    // ------------------------------------------------------------------ sweep

    @Test public void sweepSegmentadoSegueAnalitico() {
        final int fs = 48000;
        final double f0 = 20, f1 = 18000, dur = 8.0;
        final int total = (int) (dur * fs);
        float[] x = new float[total * 2];
        double k = Math.log(f1 / f0) / dur;
        double phase = 0;
        for (int n = 0; n < total; n++) {
            double f = f0 * Math.exp(k * ((double) n / fs));
            phase += 2 * Math.PI * f / fs;
            float v = (float) (0.1 * Math.sin(phase));
            x[2 * n] = v;
            x[2 * n + 1] = v;
        }
        float[] in = x.clone();
        DspChain chain = new DspChain(fs, 2);
        chain.setConfig(DspPresets.get(DspPresets.ROCK));
        processBlocks(chain, x, 512);
        assertTrue(allFinite(x));
        DspDesign d = chain.design();
        final int win = 4800;
        double worst = 0;
        for (int s = (int) (1.4 * fs); s + win < total - fs / 2; s += win) {
            double ri = 0, ro = 0;
            for (int n = s; n < s + win; n++) {
                ri += in[2 * n] * in[2 * n];
                ro += x[2 * n] * x[2 * n];
            }
            double meas = 10 * Math.log10(ro / ri);
            double fc = f0 * Math.exp(k * ((s + win / 2.0) / fs));
            double ana = d.magnitudeDb(fc);
            worst = Math.max(worst, Math.abs(meas - ana));
            assertEquals("sweep @" + fc + " Hz", ana, meas, 1.0);
        }
        System.out.println(String.format("[audiodsp] sweep 20 Hz-18 kHz (Rock): pior desvio por janela = %.3f dB (tol. 1,0)", worst));
    }

    // ------------------------------------------------------------------ impulso / estabilidade

    @Test public void impulsoEstavelEmTodosOsPresetsEEmConfigExtrema() {
        DspConfig.Builder ex = new DspConfig.Builder().setHighPass(20, 4).setLowPass(2000, 4).setBassBoost(40, 6)
                .setGraphicDb(new double[]{12, -12, 12, -12, 12, -12, 12, -12, 12, -12}).setPreampDb(6)
                .addParametric(20, 12, 10).addParametric(20000, -12, 10).addParametric(1000, 12, 0.3)
                .setAutoPreamp(false);
        for (int p = 0; p <= DspPresets.COUNT; p++) {
            DspConfig cfg = p < DspPresets.COUNT ? DspPresets.get(p) : ex.build();
            for (int fs : new int[]{44100, 48000}) {
                DspChain chain = new DspChain(fs, 2);
                chain.setConfig(cfg);
                float[] x = new float[3 * fs * 2];
                x[0] = 0.5f;
                x[1] = -0.5f;
                processBlocks(chain, x, 480);
                assertTrue("preset " + p, allFinite(x));
                double tail = maxAbs(x, x.length - fs / 2, x.length);
                assertTrue("cauda preset " + p + " = " + tail, tail < 1e-4);
                assertTrue(maxAbs(x, 0, x.length) <= dbToLin(-1) * 1.0001);
            }
        }
    }

    @Test public void entradaComNanInfNaoContaminaOEstado() {
        DspChain chain = new DspChain(48000, 2);
        chain.setConfig(DspPresets.get(DspPresets.ROCK));
        float[] x = new float[4800 * 2];
        x[10] = Float.NaN;
        x[11] = Float.POSITIVE_INFINITY;
        x[20] = Float.NEGATIVE_INFINITY;
        processBlocks(chain, x, 480);
        assertTrue(allFinite(x));
        float[] y = TestSignals.stereoSine(48000, 1000, 0.1, 48000);
        processBlocks(chain, y, 480);
        assertTrue(allFinite(y));
        assertTrue(maxAbs(y, 24000, y.length) > 0.01);
    }

    // ------------------------------------------------------------------ ruído rosa

    @Test public void ruidoRosaSegueAnaliticoEPlanoETransparente() {
        final int fs = 48000;
        float[] mono = TestSignals.pinkNoise(10 * fs, dbToLin(-20), 1234L);
        float[] x = new float[mono.length * 2];
        for (int i = 0; i < mono.length; i++) {
            x[2 * i] = mono[i];
            x[2 * i + 1] = mono[i];
        }
        float[] in = x.clone();
        DspChain chain = new DspChain(fs, 2);
        chain.setConfig(DspPresets.get(DspPresets.ROCK));
        processBlocks(chain, x, 1024);
        assertTrue(allFinite(x));
        double ri = 0, ro = 0;
        for (int n = fs; n < mono.length; n++) {
            ri += in[2 * n] * in[2 * n];
            ro += x[2 * n] * x[2 * n];
        }
        double meas = 10 * Math.log10(ro / ri);
        // ganho de potência esperado para 1/f: média de |H|^2 em ln f entre 9 Hz e 23 kHz
        DspDesign d = chain.design();
        double lo = Math.log(9), hi = Math.log(23000);
        int pts = 4000;
        double acc = 0;
        for (int i = 0; i < pts; i++) {
            double f = Math.exp(lo + (hi - lo) * (i + 0.5) / pts);
            acc += Math.pow(10, d.magnitudeDb(f) / 10);
        }
        double ana = 10 * Math.log10(acc / pts);
        System.out.println(String.format("[audiodsp] ruido rosa Rock: ganho RMS medido=%.3f dB, analitico (1/f)=%.3f dB", meas, ana));
        assertEquals(ana, meas, 1.0);
        assertTrue(maxAbs(x, 0, x.length) <= dbToLin(-1) * 1.0001);

        // padrão (plano): saída == entrada
        float[] y = in.clone();
        DspChain flat = new DspChain(fs, 2);
        processBlocks(flat, y, 1024);
        assertArrayEquals(in, y, 0f);
    }

    // ------------------------------------------------------------------ estéreo

    @Test public void estereoCanaisIndependentesSemCrossTalk() {
        final int fs = 48000;
        DspConfig cfg = DspPresets.get(DspPresets.ROCK);
        // L com tom, R mudo -> R exatamente zero
        float[] x = new float[fs * 2];
        for (int n = 0; n < fs; n++) x[2 * n] = (float) (0.1 * Math.sin(2 * Math.PI * 1000.0 * n / fs));
        DspChain c1 = new DspChain(fs, 2);
        c1.setConfig(cfg);
        processBlocks(c1, x, 333);
        for (int n = 0; n < fs; n++) assertEquals(0f, x[2 * n + 1], 0f);
        assertTrue(maxAbs(x, 0, x.length) > 0.05);
        // sinais diferentes: cada canal bate bit a bit com uma cadeia mono do mesmo sinal
        float[] l = new float[fs], r = new float[fs];
        Random rnd = new Random(7);
        for (int n = 0; n < fs; n++) {
            l[n] = (float) (0.1 * Math.sin(2 * Math.PI * 440.0 * n / fs));
            r[n] = (float) (0.05 * (rnd.nextDouble() * 2 - 1));
        }
        float[] st = new float[fs * 2];
        for (int n = 0; n < fs; n++) {
            st[2 * n] = l[n];
            st[2 * n + 1] = r[n];
        }
        DspChain cs = new DspChain(fs, 2);
        cs.setConfig(cfg);
        DspChain cl = new DspChain(fs, 1);
        cl.setConfig(cfg);
        DspChain cr = new DspChain(fs, 1);
        cr.setConfig(cfg);
        processBlocks(cs, st, 480);
        processBlocks(cl, l, 480);
        processBlocks(cr, r, 480);
        for (int n = 0; n < fs; n++) {
            assertEquals(l[n], st[2 * n], 0f);
            assertEquals(r[n], st[2 * n + 1], 0f);
        }
    }

    // ------------------------------------------------------------------ limitador / clipping

    @Test public void limitadorMantemPicoNoTetoEContaClipping() {
        final int fs = 48000;
        final double ceil = dbToLin(-1);
        DspConfig cfg = new DspConfig.Builder().setPreampDb(6).setAutoPreamp(false).build();
        // 1) seno 0,9 com +6 dB -> ~1,8 antes do limitador
        DspChain c = new DspChain(fs, 2);
        c.setConfig(cfg);
        float[] x = TestSignals.stereoSine(fs, 997, 0.9, fs);
        processBlocks(c, x, 480);
        assertTrue("pico " + maxAbs(x, 0, x.length), maxAbs(x, 0, x.length) <= ceil * 1.00001);
        assertTrue(c.clipCount() > 0);
        assertTrue(c.overCeilingCount() >= c.clipCount());
        assertTrue(c.peak() <= ceil * 1.00001 && c.peak() > 0.8);
        assertTrue(c.maxGainReductionDb() > 4.0);
        c.resetMeters();
        c.process(new float[8], 4);   // o reset é executado no início do bloco seguinte
        assertEquals(0L, c.clipCount());
        assertEquals(0.0f, c.peak(), 0f);
        // 2) sem limitador: soft clip assintota em <= 1,0 e age só acima do teto
        DspConfig nolim = cfg.toBuilder().setLimiter(false, -1).build();
        DspChain c2 = new DspChain(fs, 2);
        c2.setConfig(nolim);
        float[] y = TestSignals.stereoSine(fs, 997, 0.9, fs);
        processBlocks(c2, y, 480);
        double pk = maxAbs(y, 0, y.length);
        assertTrue("sem limitador pico=" + pk, pk <= 1.0 && pk > ceil);
        assertTrue(c2.clipCount() > 0);
        // abaixo do teto o soft clip não toca: 0,3 com +6 dB (x1,9953) sai ~0,5986
        DspChain c3 = new DspChain(fs, 1);
        c3.setConfig(nolim);
        float[] z = new float[2000];
        for (int i = 0; i < z.length; i++) z[i] = 0.3f;
        c3.process(z, z.length);
        assertEquals(0.3f * 1.9952623f, z[1999], 1e-4);
        // 3) abaixo do teto: contadores zero, sem redução
        DspChain c4 = new DspChain(fs, 2);
        c4.setConfig(DspConfig.defaults());
        float[] w = TestSignals.stereoSine(fs, 1000, 0.5, 4800);
        c4.process(w, 4800);
        assertEquals(0L, c4.clipCount());
        assertEquals(0L, c4.overCeilingCount());
        assertEquals(0.0f, c4.maxGainReductionDb(), 1e-6);
        assertEquals(0.5, c4.peak(), 1e-3);
    }

    @Test public void limitadorEmPcm16() {
        final int fs = 44100;
        DspConfig cfg = DspPresets.get(DspPresets.LOUDNESS_LEVE).toBuilder().setPreampDb(6).setAutoPreamp(false).build();
        DspChain c = new DspChain(fs, 2);
        c.setConfig(cfg);
        short[] s = new short[fs * 2];
        for (int n = 0; n < fs; n++) {
            short v = (short) Math.round(32767 * Math.sin(2 * Math.PI * 60.0 * n / fs));
            s[2 * n] = v;
            s[2 * n + 1] = v;
        }
        for (int pos = 0; pos < fs; pos += 441) c.process(s, pos * 2, Math.min(441, fs - pos));
        int pk = 0;
        for (short v : s) pk = Math.max(pk, Math.abs((int) v));
        int teto = (int) Math.round(dbToLin(-1) * 32768);
        assertTrue("pico16=" + pk + " teto=" + teto, pk <= teto + 1);
        assertTrue(c.clipCount() > 0);
    }

    // ------------------------------------------------------------------ bypass

    @Test public void bypassBitExato() {
        final int fs = 48000;
        DspConfig bp = DspPresets.get(DspPresets.ROCK).toBuilder().setBypass(true).build();
        Random r = new Random(99);
        // short, incluindo extremos
        DspChain c = new DspChain(fs, 2);
        c.setConfig(bp);
        short[] a = new short[48000 * 2];
        for (int i = 0; i < a.length; i++) a[i] = (short) (r.nextInt(65536) - 32768);
        a[0] = Short.MIN_VALUE;
        a[1] = Short.MAX_VALUE;
        short[] ref = a.clone();
        for (int pos = 0; pos < 48000; pos += 777) c.process(a, pos * 2, Math.min(777, 48000 - pos));
        assertArrayEquals(ref, a);
        // float, inclusive fora de [-1,1]
        float[] f = new float[48000 * 2];
        for (int i = 0; i < f.length; i++) f[i] = (float) ((r.nextDouble() * 2 - 1) * 1.7);
        float[] fr = f.clone();
        processBlocks(c, f, 1000);
        assertArrayEquals(fr, f, 0f);
        for (int i = 0; i < f.length; i++) {
            assertEquals(Float.floatToIntBits(fr[i]), Float.floatToIntBits(f[i]));
        }
        // bypass ligado depois (após o crossfade de 10 ms) continua bit-exato; desligado volta a processar
        DspChain d = new DspChain(fs, 2);
        d.setConfig(DspPresets.get(DspPresets.ROCK));
        float[] t = TestSignals.stereoSine(fs, 100, 0.3, fs / 2);
        processBlocks(d, t, 480);
        d.setConfig(bp);
        float[] fade = TestSignals.stereoSine(fs, 100, 0.3, fs / 10);
        processBlocks(d, fade, 480);
        short[] s2 = new short[4000];
        for (int i = 0; i < s2.length; i++) s2[i] = (short) (r.nextInt(65536) - 32768);
        short[] s2r = s2.clone();
        d.process(s2, 2000);
        assertArrayEquals(s2r, s2);
        d.setConfig(DspPresets.get(DspPresets.ROCK));
        float[] on = TestSignals.stereoSine(fs, 60, 0.1, fs);
        float[] onr = on.clone();
        processBlocks(d, on, 480);
        boolean changed = false;
        for (int i = 0; i < on.length; i++) if (on[i] != onr[i]) { changed = true; break; }
        assertTrue(changed);
    }

    // ------------------------------------------------------------------ troca de parâmetros sem estalo

    /** Degrau máximo na troca from->to (tom de f Hz, 0,2) dividido pelo degrau de regime (antes/depois). */
    private static double stepRatio(DspConfig from, DspConfig to, double f) {
        final int fs = 48000;
        final double amp = 0.2;
        DspChain c = new DspChain(fs, 2);
        c.setConfig(from);
        float[] x = TestSignals.stereoSine(fs, f, amp, fs * 3);       // 3 s contínuos; troca em t = 1,5 s
        float[] a = java.util.Arrays.copyOfRange(x, 0, fs * 3);       // 1,5 s
        float[] post = java.util.Arrays.copyOfRange(x, fs * 3, fs * 6);
        processBlocks(c, a, 480);
        c.setConfig(to);
        processBlocks(c, post, 480);
        double before = maxStep(a, 2, fs, fs * 3 / 2);
        double after = maxStep(post, 2, fs * 5 / 4, fs * 3 / 2);
        double trans = maxStep(post, 2, 0, fs * 5 / 4);
        return trans / Math.max(before, after);
    }

    @Test public void trocaDeParametrosSemDescontinuidade() {
        DspConfig base = DspConfig.defaults();
        DspConfig rock = DspPresets.get(DspPresets.ROCK);
        DspConfig[] to = {
            base.toBuilder().setPreampDb(-12).build(),
            base.toBuilder().setPreampDb(6).setAutoPreamp(false).build(),
            base.toBuilder().setGraphicDb(2, 12).setGraphicDb(3, 12).build(),
            base.toBuilder().addParametric(200, 12, 4).build(),
            base.toBuilder().setBassBoost(120, 6).build(),
            base.toBuilder().setHighPass(400, 4).build(),
            base.toBuilder().setLowPass(2000, 4).build(),
            rock,
            base.toBuilder().setBypass(true).build(),
        };
        double worst = 0;
        StringBuilder log = new StringBuilder();
        // plano -> X e X -> plano (ligar e desligar cada seção)
        for (int k = 0; k < to.length; k++) {
            double r1 = stepRatio(base, to[k], 200);
            double r2 = stepRatio(to[k], base, 200);
            worst = Math.max(worst, Math.max(r1, r2));
            log.append(String.format("  cenario %d: plano->X %.3f, X->plano %.3f%n", k, r1, r2));
            assertTrue("plano->cenario " + k + " razao " + r1, r1 <= 1.5);
            assertTrue("cenario " + k + "->plano razao " + r2, r2 <= 1.5);
        }
        // mudança de parâmetro em seção JÁ ATIVA (coeficientes trocando com estado vivo)
        Object[][] live = {
            {"LPF4 18k->8k (tom 1 kHz)", base.toBuilder().setLowPass(18000, 4).build(), base.toBuilder().setLowPass(8000, 4).build(), 1000.0},
            {"LPF4 8k->18k (tom 1 kHz)", base.toBuilder().setLowPass(8000, 4).build(), base.toBuilder().setLowPass(18000, 4).build(), 1000.0},
            {"LPF2 20k->3k (tom 1 kHz)", base.toBuilder().setLowPass(20000, 2).build(), base.toBuilder().setLowPass(3000, 2).build(), 1000.0},
            {"parametrica Q10 1k->2k (tom 1 kHz)", base.toBuilder().addParametric(1000, 12, 10).build(), base.toBuilder().addParametric(2000, 12, 10).build(), 1000.0},
            {"parametrica Q10 +12 -> -12 (tom 1 kHz)", base.toBuilder().addParametric(1000, 12, 10).build(), base.toBuilder().addParametric(1000, -12, 10).build(), 1000.0},
            {"HPF 4a->2a ordem (tom 200 Hz)", base.toBuilder().setHighPass(200, 4).build(), base.toBuilder().setHighPass(200, 2).build(), 200.0},
            {"HPF2->HPF4 (tom 200 Hz)", base.toBuilder().setHighPass(200, 2).build(), base.toBuilder().setHighPass(200, 4).build(), 200.0},
            {"HPF 100->300 (tom 200 Hz)", base.toBuilder().setHighPass(100, 4).build(), base.toBuilder().setHighPass(300, 4).build(), 200.0},
            {"bass 60 Hz +6 -> 160 Hz +2 (tom 100 Hz)", base.toBuilder().setBassBoost(60, 6).build(), base.toBuilder().setBassBoost(160, 2).build(), 100.0},
            {"Rock -> Voz (tom 500 Hz)", rock, DspPresets.get(DspPresets.VOZ), 500.0},
            {"Rock -> bypass (tom 1 kHz)", rock, rock.toBuilder().setBypass(true).build(), 1000.0},
            {"bypass -> Rock (tom 1 kHz)", rock.toBuilder().setBypass(true).build(), rock, 1000.0},
            {"Rock -> bypass (tom 60 Hz)", rock, rock.toBuilder().setBypass(true).build(), 60.0},
            {"bypass -> Rock (tom 8 kHz)", rock.toBuilder().setBypass(true).build(), rock, 8000.0},
        };
        for (Object[] t : live) {
            double r = stepRatio((DspConfig) t[1], (DspConfig) t[2], (Double) t[3]);
            worst = Math.max(worst, r);
            log.append(String.format("  %s: %.3f%n", t[0], r));
            assertTrue(t[0] + " razao " + r, r <= 1.5);
        }
        System.out.println("[audiodsp] troca de parametros (degrau maximo na transicao / degrau de regime, limite 1,5):\n" + log
                + String.format("  pior = %.3f", worst));
    }

    // ------------------------------------------------------------------ thread-safety (smoke)

    @Test public void publicacaoDeConfigDeOutroThreadEhSegura() throws Exception {
        final int fs = 48000;
        final DspChain c = new DspChain(fs, 2);
        final java.util.concurrent.atomic.AtomicBoolean done = new java.util.concurrent.atomic.AtomicBoolean(false);
        final java.util.concurrent.atomic.AtomicReference<Throwable> err = new java.util.concurrent.atomic.AtomicReference<>();
        final java.util.concurrent.atomic.AtomicInteger swaps = new java.util.concurrent.atomic.AtomicInteger();
        Thread writer = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    Random r = new Random(5);
                    while (!done.get()) {
                        DspConfig.Builder b;
                        if (r.nextInt(4) == 0) {
                            b = DspPresets.get(r.nextInt(DspPresets.COUNT)).toBuilder();
                        } else {
                            b = new DspConfig.Builder();
                            for (int i = 0; i < 10; i++) b.setGraphicDb(i, r.nextDouble() * 24 - 12);
                            b.setPreampDb(r.nextDouble() * 18 - 12).setBassBoost(40 + r.nextInt(200), r.nextDouble() * 8);
                            if (r.nextBoolean()) b.setHighPass(20 + r.nextInt(380), r.nextBoolean() ? 2 : 4);
                            if (r.nextBoolean()) b.setLowPass(2000 + r.nextInt(18000), r.nextBoolean() ? 2 : 4);
                            for (int i = 0, n = r.nextInt(5); i < n; i++) {
                                b.addParametric(20 + r.nextInt(19000), r.nextDouble() * 24 - 12, 0.3 + r.nextDouble() * 9.7);
                            }
                        }
                        b.setBypass(r.nextInt(6) == 0);
                        c.setConfig(b.build());
                        swaps.incrementAndGet();
                        Thread.yield();
                    }
                } catch (Throwable t) {
                    err.set(t);
                }
            }
        });
        writer.start();
        double worstPeak = 0;
        try {
            float[] blk = new float[480 * 2];
            short[] sb = new short[480 * 2];
            for (int i = 0; i < 4000; i++) {          // 40 s de áudio
                for (int n = 0; n < 480; n++) {
                    float v = (float) (0.5 * Math.sin(2 * Math.PI * (200.0 + (i % 50) * 150) * (i * 480 + n) / fs));
                    blk[2 * n] = v;
                    blk[2 * n + 1] = -v;
                    sb[2 * n] = (short) (v * 16384);
                    sb[2 * n + 1] = (short) (-v * 16384);
                }
                c.process(blk, 480);
                c.process(sb, 480);
                assertTrue(allFinite(blk));
                worstPeak = Math.max(worstPeak, maxAbs(blk, 0, blk.length));
                if (err.get() != null) break;
            }
        } finally {
            done.set(true);
            writer.join();
        }
        if (err.get() != null) throw new AssertionError("thread de publicacao falhou", err.get());
        System.out.println("[audiodsp] thread-safety: " + swaps.get() + " configs publicadas durante 40 s de audio, pico maximo="
                + worstPeak + " (teto " + dbToLin(-1) + ")");
        assertTrue(swaps.get() > 10);
        assertTrue("pico " + worstPeak, worstPeak <= dbToLin(-1) * 1.0001);
    }

    // ------------------------------------------------------------------ zero alocação

    @Test public void caminhoDeAudioNaoAloca() {
        // o android.jar do classpath de compilacao nao tem java.lang.management: acesso por reflexao (so na JVM do teste)
        final Object mx;
        final Method allocated;
        try {
            Class<?> mf = Class.forName("java.lang.management.ManagementFactory");
            Object bean = mf.getMethod("getThreadMXBean").invoke(null);
            Class<?> sun = Class.forName("com.sun.management.ThreadMXBean");
            assumeTrue(sun.isInstance(bean));
            assumeTrue((Boolean) sun.getMethod("isThreadAllocatedMemorySupported").invoke(bean));
            sun.getMethod("setThreadAllocatedMemoryEnabled", boolean.class).invoke(bean, true);
            mx = bean;
            allocated = sun.getMethod("getThreadAllocatedBytes", long.class);
        } catch (Exception e) {
            assumeTrue("ThreadMXBean indisponivel: " + e, false);
            return;
        }
        final int fs = 48000;
        DspChain c = new DspChain(fs, 2);
        c.setConfig(DspPresets.get(DspPresets.ROCK).toBuilder().setHighPass(60, 4).setLowPass(15000, 4)
                .setBassBoost(90, 4).addParametric(3000, 4, 2).build());
        short[] s = new short[1024 * 2];
        float[] f = new float[1024 * 2];
        for (int i = 0; i < s.length; i++) {
            s[i] = (short) (20000 * Math.sin(i * 0.03));
            f[i] = (float) Math.sin(i * 0.03);
        }
        for (int i = 0; i < 300; i++) {
            c.process(s, 1024);
            c.process(f, 1024);
        }
        c.setConfig(DspPresets.get(DspPresets.LOUDNESS_LEVE));   // aloca aqui, fora da região medida
        long tid = Thread.currentThread().getId();
        long b0 = allocBytes(mx, allocated, tid);
        for (int i = 0; i < 2000; i++) {
            c.process(s, 1024);
            c.process(f, 1024);
            c.process(f, 7);
            c.peak();
            c.clipCount();
        }
        long delta = allocBytes(mx, allocated, tid) - b0;
        System.out.println("[audiodsp] bytes alocados no caminho de audio (2000 iteracoes, adocao de config + rampas): " + delta);
        assertTrue("alocou " + delta + " bytes", delta <= 1024);
    }

    private static long allocBytes(Object mx, Method m, long tid) {
        try {
            return (Long) m.invoke(mx, tid);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ benchmark (informativo)

    @Test public void benchmarkInformativo() {
        final int fs = 48000;
        DspChain c = new DspChain(fs, 2);
        c.setConfig(DspPresets.get(DspPresets.ROCK).toBuilder().setHighPass(60, 4).setLowPass(15000, 4)
                .setBassBoost(90, 4).addParametric(3000, 4, 2).addParametric(250, -3, 1).build());
        float[] f = new float[4096 * 2];
        for (int i = 0; i < f.length; i++) f[i] = (float) (0.2 * Math.sin(i * 0.01));
        float[] w = f.clone();
        for (int i = 0; i < 200; i++) {
            System.arraycopy(w, 0, f, 0, f.length);
            c.process(f, 4096);
        }
        long t0 = System.nanoTime();
        long frames = 0;
        for (int i = 0; i < 600; i++) {
            System.arraycopy(w, 0, f, 0, f.length);
            c.process(f, 4096);
            frames += 4096;
        }
        double s = (System.nanoTime() - t0) / 1e9;
        double fps = frames / s;
        System.out.println(String.format(
                "[audiodsp] BENCHMARK (JVM de desktop, INFORMATIVO, NAO vale para o ARMv7 do T3): %.1f Mframes/s estereo = %.0fx tempo real a 48 kHz (cadeia: HPF4+LPF4+bass+EQ10+2 parametricas)",
                fps / 1e6, fps / fs));
        assertTrue(fps > 0);
    }
}
