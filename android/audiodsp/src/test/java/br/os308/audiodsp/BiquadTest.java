package br.os308.audiodsp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BiquadTest {
    private static final double FS = 48000;

    private static double db(Biquad.Type t, double f0, double g, double q, double f) {
        double[] c = new double[5];
        Biquad.compute(t, FS, f0, g, q, c, 0);
        return Biquad.magnitudeDb(c, 0, f, FS);
    }

    @Test public void peakingGainNoCentro() {
        for (double g : new double[]{-12, -6, 6, 12}) {
            assertEquals(g, db(Biquad.Type.PEAKING, 1000, g, 1.41, 1000), 0.01);
        }
        assertEquals(0.0, db(Biquad.Type.PEAKING, 1000, 9, 1.41, 20), 0.2);
    }

    @Test public void shelves() {
        assertEquals(6.0, db(Biquad.Type.LOW_SHELF, 200, 6, Biquad.Q_BUTTERWORTH_2, 20), 0.1);
        assertEquals(0.0, db(Biquad.Type.LOW_SHELF, 200, 6, Biquad.Q_BUTTERWORTH_2, 10000), 0.1);
        assertEquals(-6.0, db(Biquad.Type.HIGH_SHELF, 4000, -6, Biquad.Q_BUTTERWORTH_2, 20000), 0.2);
        assertEquals(0.0, db(Biquad.Type.HIGH_SHELF, 4000, -6, Biquad.Q_BUTTERWORTH_2, 100), 0.1);
    }

    @Test public void butterworth2Menos3dBEmFc() {
        assertEquals(-3.0103, db(Biquad.Type.LOW_PASS, 1000, 0, Biquad.Q_BUTTERWORTH_2, 1000), 0.02);
        assertEquals(-3.0103, db(Biquad.Type.HIGH_PASS, 1000, 0, Biquad.Q_BUTTERWORTH_2, 1000), 0.02);
    }

    @Test public void butterworth4EmCascataMenos3dBEmFc() {
        // 4a ordem = duas seções com Q 0,5412 e 1,3066 -> -3,01 dB em fc (Q 0,7071 duas vezes daria -6 dB: Linkwitz-Riley)
        double a = db(Biquad.Type.LOW_PASS, 1000, 0, Biquad.Q_BUTTERWORTH_4_A, 1000)
                + db(Biquad.Type.LOW_PASS, 1000, 0, Biquad.Q_BUTTERWORTH_4_B, 1000);
        assertEquals(-3.0103, a, 0.02);
        double lr = 2 * db(Biquad.Type.LOW_PASS, 1000, 0, Biquad.Q_BUTTERWORTH_2, 1000);
        assertEquals(-6.02, lr, 0.05);
        // inclinação de 24 dB/oitava
        double s = db(Biquad.Type.LOW_PASS, 1000, 0, Biquad.Q_BUTTERWORTH_4_A, 2000)
                + db(Biquad.Type.LOW_PASS, 1000, 0, Biquad.Q_BUTTERWORTH_4_B, 2000);
        double s2 = db(Biquad.Type.LOW_PASS, 1000, 0, Biquad.Q_BUTTERWORTH_4_A, 4000)
                + db(Biquad.Type.LOW_PASS, 1000, 0, Biquad.Q_BUTTERWORTH_4_B, 4000);
        assertEquals(-24.0, s2 - s, 1.5);
    }

    @Test public void impulsoEstavelSemNanInf() {
        Biquad.Type[] ts = Biquad.Type.values();
        double[] fs = {1, 31, 1000, 16000, 23000};
        double[] qs = {0.05, 0.5, 1.41, 10, 50};
        for (Biquad.Type t : ts) for (double f : fs) for (double q : qs) for (double g : new double[]{-12, 0, 12}) {
            Biquad b = new Biquad(1);
            b.design(t, 48000, f, g, q);
            float[] x = new float[96000];
            x[0] = 1f;
            b.processFloat(x, 0, x.length);
            for (float v : x) assertTrue(!Float.isNaN(v) && !Float.isInfinite(v));
        }
    }

    @Test public void shortEFloatConsistentes() {
        Biquad a = new Biquad(2), b = new Biquad(2);
        a.design(Biquad.Type.PEAKING, FS, 1000, 6, 1.41);
        b.design(Biquad.Type.PEAKING, FS, 1000, 6, 1.41);
        short[] s = new short[2000];
        float[] f = new float[2000];
        for (int i = 0; i < s.length; i++) { s[i] = (short) (8000 * Math.sin(i * 0.05)); f[i] = s[i]; }
        a.processShort(s, 0, 1000);
        b.processFloat(f, 0, 1000);
        for (int i = 0; i < s.length; i++) assertEquals(f[i], s[i], 0.6);
    }

    @Test public void coeficientesInvalidosSaoSaneados() {
        double[] c = new double[5];
        Biquad.compute(Biquad.Type.PEAKING, FS, Double.NaN, Double.NaN, Double.NaN, c, 0);
        for (double v : c) assertTrue(!Double.isNaN(v) && !Double.isInfinite(v));
    }
}
