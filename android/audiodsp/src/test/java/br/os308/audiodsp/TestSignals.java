package br.os308.audiodsp;

import java.util.Random;

/** Utilidades de teste: geradores e medidores (fora do código de produção). */
final class TestSignals {
    private TestSignals() { }

    static double dbToLin(double db) { return Math.pow(10.0, db / 20.0); }

    static double linToDb(double lin) { return 20.0 * Math.log10(Math.max(lin, 1e-30)); }

    /** Seno estéreo intercalado (mesma frequência, amplitude amp em L e R). */
    static float[] stereoSine(int fs, double f, double amp, int frames) {
        float[] b = new float[frames * 2];
        for (int n = 0; n < frames; n++) {
            float v = (float) (amp * Math.sin(2 * Math.PI * f * n / fs));
            b[2 * n] = v;
            b[2 * n + 1] = v;
        }
        return b;
    }

    /** Amplitude estimada de uma senoide de frequência f no canal ch (janela de Hann: vazamento desprezível). */
    static double toneAmplitude(float[] buf, int channels, int ch, int startFrame, int frames, int fs, double f) {
        double re = 0, im = 0, ws = 0;
        for (int n = 0; n < frames; n++) {
            double w = 0.5 - 0.5 * Math.cos(2 * Math.PI * (n + 0.5) / frames);
            double x = buf[(startFrame + n) * channels + ch];
            double ph = 2 * Math.PI * f * (startFrame + n) / fs;
            re += w * x * Math.cos(ph);
            im -= w * x * Math.sin(ph);
            ws += w;
        }
        return 2.0 * Math.sqrt(re * re + im * im) / ws;
    }

    /**
     * Ganho medido (dB) da cadeia para um tom: processa 2 s em blocos de 480 quadros, descarta o 1o segundo, mede o 2o.
     * Nível de entrada -20 dBFS (o limitador não atua).
     */
    static double measureGainDb(DspConfig cfg, int fs, double f) {
        DspChain chain = new DspChain(fs, 2);
        chain.setConfig(cfg);
        final double amp = dbToLin(-20);
        final int total = 2 * fs;
        float[] sig = stereoSine(fs, f, amp, total);
        processBlocks(chain, sig, 480);
        double a = toneAmplitude(sig, 2, 0, fs, fs, fs, f);
        return linToDb(a / amp);
    }

    static void processBlocks(DspChain chain, float[] interleaved, int blockFrames) {
        int ch = chain.channels();
        int frames = interleaved.length / ch;
        for (int pos = 0; pos < frames; pos += blockFrames) {
            int n = Math.min(blockFrames, frames - pos);
            chain.process(interleaved, pos * ch, n);
        }
    }

    /** Ruído rosa (Paul Kellet, "economy"), RMS normalizado para rms; semente fixa. */
    static float[] pinkNoise(int n, double rms, long seed) {
        Random r = new Random(seed);
        double b0 = 0, b1 = 0, b2 = 0;
        double[] x = new double[n];
        double sum2 = 0;
        for (int i = 0; i < n; i++) {
            double white = r.nextDouble() * 2 - 1;
            b0 = 0.99765 * b0 + white * 0.0990460;
            b1 = 0.96300 * b1 + white * 0.2965164;
            b2 = 0.57000 * b2 + white * 1.0526913;
            x[i] = b0 + b1 + b2 + white * 0.1848;
            sum2 += x[i] * x[i];
        }
        double k = rms / Math.sqrt(sum2 / n);
        float[] out = new float[n];
        for (int i = 0; i < n; i++) out[i] = (float) (x[i] * k);
        return out;
    }

    static boolean allFinite(float[] b) {
        for (float v : b) if (Float.isNaN(v) || Float.isInfinite(v)) return false;
        return true;
    }

    static double maxAbs(float[] b, int from, int to) {
        double m = 0;
        for (int i = from; i < to; i++) m = Math.max(m, Math.abs(b[i]));
        return m;
    }

    /** Maior |y[n]-y[n-1]| do canal 0 no intervalo de quadros [from,to). */
    static double maxStep(float[] b, int channels, int from, int to) {
        double m = 0;
        for (int n = from + 1; n < to; n++) {
            m = Math.max(m, Math.abs(b[n * channels] - b[(n - 1) * channels]));
        }
        return m;
    }
}
