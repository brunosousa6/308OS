package br.os308.shell.screens.audio;

import java.util.Locale;

/**
 * Matemática pura do Audio Studio (sem Android; testada em JVM): sliders de passo inteiro <-> dB/Hz, eixo logarítmico
 * 20 Hz–20 kHz, mapeamento dB <-> y, escolha do nó mais próximo ao toque e formatação em pt-BR.
 */
public final class StudioMath {
    private StudioMath() { }

    public static final double F_MIN = 20, F_MAX = 20000;
    /** Faixa vertical da curva (+-12 dB). */
    public static final double DB_RANGE = 12;
    public static final double GAIN_STEP_DB = 0.5;
    /** Passos do slider de ganho: 0..48 <-> -12..+12 dB em passos de 0,5 dB. */
    public static final int GAIN_STEPS = 48;

    // ---------------------------------------------------------------- sliders lineares

    static double clamp(double v, double lo, double hi) { return v < lo ? lo : (v > hi ? hi : v); }

    /** Valor linear -> passo inteiro (0..steps), arredondado e saturado. NaN vira 0. */
    public static int linToStep(double v, double lo, double stepSize, int steps) {
        if (!(v == v)) return 0;
        long s = Math.round((v - lo) / stepSize);
        return (int) Math.max(0, Math.min(steps, s));
    }

    public static double stepToLin(int step, double lo, double stepSize) { return lo + step * stepSize; }

    /** Ganho de banda (dB) -> passo do slider (0..48). */
    public static int gainToStep(double db) { return linToStep(db, -DB_RANGE, GAIN_STEP_DB, GAIN_STEPS); }

    public static double stepToGain(int step) { return stepToLin(Math.max(0, Math.min(GAIN_STEPS, step)), -DB_RANGE, GAIN_STEP_DB); }

    // ---------------------------------------------------------------- sliders de frequência (0 = desligado)

    /** Frequência arredondada "bonita" para exibição/gravação (2 algarismos significativos acima de 100 Hz). */
    public static double niceHz(double hz) {
        if (hz < 100) return Math.round(hz);
        if (hz < 1000) return Math.round(hz / 5.0) * 5.0;
        if (hz < 10000) return Math.round(hz / 50.0) * 50.0;
        return Math.round(hz / 500.0) * 500.0;
    }

    /** Passo 0 = desligado (hz <= 0); 1..steps espaçados em log entre lo e hi. */
    public static int hzToStep(double hz, double lo, double hi, int steps) {
        if (!(hz > 0)) return 0;
        if (steps <= 1) return steps;
        double pos = Math.log(clamp(hz, lo, hi) / lo) / Math.log(hi / lo);   // 0..1
        return 1 + (int) Math.max(0, Math.min(steps - 1, Math.round(pos * (steps - 1))));
    }

    public static double stepToHz(int step, double lo, double hi, int steps) {
        if (step <= 0) return 0;
        if (steps <= 1) return lo;
        double pos = (Math.min(step, steps) - 1) / (double) (steps - 1);
        return clamp(niceHz(lo * Math.pow(hi / lo, pos)), lo, hi);
    }

    // ---------------------------------------------------------------- eixo da curva

    /** Frequência -> x (eixo log 20 Hz..20 kHz) entre left e right. */
    public static float freqToX(double hz, float left, float right) {
        double f = clamp(hz, F_MIN, F_MAX);
        double t = Math.log(f / F_MIN) / Math.log(F_MAX / F_MIN);
        return (float) (left + t * (right - left));
    }

    public static double xToFreq(float x, float left, float right) {
        if (right <= left) return F_MIN;
        double t = clamp((x - left) / (double) (right - left), 0, 1);
        return F_MIN * Math.pow(F_MAX / F_MIN, t);
    }

    /** dB -> y (topo = +range). */
    public static float dbToY(double db, float top, float bottom, double range) {
        double t = (clamp(db, -range, range) + range) / (2 * range);   // 0 = embaixo
        return (float) (bottom - t * (bottom - top));
    }

    public static double yToDb(float y, float top, float bottom, double range) {
        if (bottom <= top) return 0;
        double t = clamp((bottom - y) / (double) (bottom - top), 0, 1);
        return -range + t * 2 * range;
    }

    /** Pontos de frequência (log, 20 Hz..20 kHz) para amostrar a curva. */
    public static double[] logFreqs(int n) {
        double[] f = new double[n];
        for (int i = 0; i < n; i++) f[i] = F_MIN * Math.pow(F_MAX / F_MIN, i / (double) (n - 1));
        return f;
    }

    /** Índice do nó mais próximo de (tx,ty) dentro do raio, ou -1. */
    public static int nearest(float[] xs, float[] ys, int n, float tx, float ty, float radius) {
        int best = -1;
        float bd = radius * radius;
        for (int i = 0; i < n; i++) {
            float dx = xs[i] - tx, dy = ys[i] - ty, d = dx * dx + dy * dy;
            if (d <= bd) { bd = d; best = i; }
        }
        return best;
    }

    // ---------------------------------------------------------------- passos do paramétrico

    /** Passo de 1/6 de oitava (12 %, maior que o arredondamento de {@link #niceHz}), saturado em 20 Hz..20 kHz. */
    public static double stepFreq(double hz, int dir) {
        return clamp(niceHz(hz * Math.pow(2.0, dir / 6.0)), F_MIN, F_MAX);
    }

    /** Q: passos de 0,1 até 2 e de 0,5 acima, limitado a 0,3..10. */
    public static double stepQ(double q, int dir) {
        double step = (dir > 0 ? q >= 2.0 - 1e-9 : q > 2.0 + 1e-9) ? 0.5 : 0.1;
        double v = Math.round((q + dir * step) * 10.0) / 10.0;
        return clamp(v, 0.3, 10);
    }

    // ---------------------------------------------------------------- formatação (vírgula decimal)

    private static String num(double v, int dec) { return String.format(Locale.US, "%." + dec + "f", v).replace('.', ','); }

    /** "+3,5 dB" / "-2,0 dB" / "0,0 dB". */
    public static String db(double v) {
        double r = Math.round(v * 10.0) / 10.0;
        if (r == 0) return "0,0 dB";
        return (r > 0 ? "+" : "-") + num(Math.abs(r), 1) + " dB";
    }

    /** "63 Hz", "1,25 kHz", "16 kHz". */
    public static String hz(double hz) {
        if (hz < 1000) return Math.round(hz) + " Hz";
        double k = hz / 1000.0;
        return (Math.abs(k - Math.round(k)) < 0.005 ? String.valueOf(Math.round(k)) : num(k, 2).replaceAll("0$", "")) + " kHz";
    }

    /** Curto, para cima dos sliders: "+3", "+3,5", "0", "-12". */
    public static String dbShort(double v) {
        double r = Math.round(v * 2.0) / 2.0;
        if (r == 0) return "0";
        String n = r == Math.rint(r) ? String.valueOf((long) Math.abs(r)) : num(Math.abs(r), 1);
        return (r > 0 ? "+" : "-") + n;
    }

    public static String q(double q) { return num(q, 1); }

    /** Rótulo curto de banda para o eixo: 31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k. */
    public static String bandLabel(double hz) {
        return hz >= 1000 ? String.valueOf(Math.round(hz / 1000.0)) + "k" : String.valueOf(Math.round(hz));
    }
}
