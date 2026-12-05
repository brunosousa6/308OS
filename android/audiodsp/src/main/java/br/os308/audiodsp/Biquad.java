package br.os308.audiodsp;

/**
 * Seção biquad (IIR de 2ª ordem) com estado por canal, para PCM intercalado (short 16 bits ou float).
 *
 * <p>Origem das fórmulas (licença): os coeficientes de peaking, low-shelf, high-shelf, LPF e HPF seguem as equações
 * publicadas no "Audio EQ Cookbook" de Robert Bristow-Johnson (domínio público como texto técnico; código escrito do
 * zero neste projeto). O desenho da API (seção + cascata, coeficientes normalizados por a0) foi inspirado, só como
 * referência de organização, na biblioteca iir1 (Bernd Porr, MIT). Nenhum código de JamesDSP / JDSP4Linux (GPL-3) foi
 * consultado ou copiado.
 *
 * <p>Decisão de projeto: coeficientes e estado ficam em {@code double} (Direct Form II transposta). Em float, um
 * filtro de 31 Hz a 48 kHz tem a1 próximo de -2 e o ganho derivaria; o custo em double é aceitável e o I/O continua
 * short/float. Nenhum método de processamento aloca memória. Estados denormais/não finitos são zerados ao fim de cada
 * chamada (proteção para o VFP do ARMv7, que fica lento com denormais).
 *
 * <p>Não é thread-safe: use a partir de um único thread de áudio.
 */
public final class Biquad {

    /** Tipos de filtro suportados (RBJ Cookbook). */
    public enum Type { PEAKING, LOW_SHELF, HIGH_SHELF, HIGH_PASS, LOW_PASS }

    public static final int MAX_CHANNELS = 8;
    /** Q de Butterworth de 2ª ordem (1/sqrt(2)). */
    public static final double Q_BUTTERWORTH_2 = 0.7071067811865476;
    /** Q das duas seções de um Butterworth de 4ª ordem: 1/(2cos(pi/8)) e 1/(2cos(3pi/8)). NÃO usar 0.7071 duas vezes (isso é Linkwitz-Riley, -6 dB em fc). */
    public static final double Q_BUTTERWORTH_4_A = 0.5411961001461970;
    public static final double Q_BUTTERWORTH_4_B = 1.3065629648763766;

    private static final double DENORMAL = 1e-25;
    private static final double BLOWUP = 1e12;

    private final int channels;
    private final double[] z1;
    private final double[] z2;
    private final double[] tmp = new double[5];
    // coeficientes normalizados (a0 = 1)
    private double b0 = 1, b1 = 0, b2 = 0, a1 = 0, a2 = 0;

    public Biquad(int channels) {
        if (channels < 1 || channels > MAX_CHANNELS) {
            throw new IllegalArgumentException("channels 1.." + MAX_CHANNELS);
        }
        this.channels = channels;
        this.z1 = new double[channels];
        this.z2 = new double[channels];
    }

    public int channels() { return channels; }

    /** Zera o estado de todos os canais. */
    public void reset() {
        for (int c = 0; c < channels; c++) { z1[c] = 0; z2[c] = 0; }
    }

    /** Define coeficientes já normalizados (a0 = 1). Não zera o estado. */
    public void setCoefficients(double b0, double b1, double b2, double a1, double a2) {
        this.b0 = b0; this.b1 = b1; this.b2 = b2; this.a1 = a1; this.a2 = a2;
    }

    /** Calcula e aplica os coeficientes do tipo pedido. Não aloca. Não zera o estado. */
    public void design(Type type, double fs, double freqHz, double gainDb, double q) {
        compute(type, fs, freqHz, gainDb, q, tmp, 0);
        setCoefficients(tmp[0], tmp[1], tmp[2], tmp[3], tmp[4]);
    }

    public double b0() { return b0; }
    public double b1() { return b1; }
    public double b2() { return b2; }
    public double a1() { return a1; }
    public double a2() { return a2; }

    /**
     * Coeficientes RBJ normalizados, escritos em out[off..off+4] = {b0, b1, b2, a1, a2}.
     * f é limitada a [1 Hz, 0,49 fs], q a [0,05, 50] e o ganho a +-40 dB (entradas inválidas/NaN viram valores seguros).
     */
    public static void compute(Type type, double fs, double freqHz, double gainDb, double q, double[] out, int off) {
        double f = freqHz;
        if (!(f >= 1.0)) f = 1.0;
        if (f > 0.49 * fs) f = 0.49 * fs;
        double qq = q;
        if (!(qq >= 0.05)) qq = 0.05;
        if (qq > 50.0) qq = 50.0;
        double g = gainDb;
        if (!(g == g)) g = 0;
        if (g > 40) g = 40;
        if (g < -40) g = -40;

        final double w0 = 2.0 * Math.PI * f / fs;
        final double cosw = Math.cos(w0);
        final double sinw = Math.sin(w0);
        final double alpha = sinw / (2.0 * qq);
        double nb0, nb1, nb2, na0, na1, na2;
        switch (type) {
            case PEAKING: {
                final double A = Math.pow(10.0, g / 40.0);
                nb0 = 1 + alpha * A;
                nb1 = -2 * cosw;
                nb2 = 1 - alpha * A;
                na0 = 1 + alpha / A;
                na1 = -2 * cosw;
                na2 = 1 - alpha / A;
                break;
            }
            case LOW_SHELF: {
                final double A = Math.pow(10.0, g / 40.0);
                final double s = 2 * Math.sqrt(A) * alpha;
                nb0 = A * ((A + 1) - (A - 1) * cosw + s);
                nb1 = 2 * A * ((A - 1) - (A + 1) * cosw);
                nb2 = A * ((A + 1) - (A - 1) * cosw - s);
                na0 = (A + 1) + (A - 1) * cosw + s;
                na1 = -2 * ((A - 1) + (A + 1) * cosw);
                na2 = (A + 1) + (A - 1) * cosw - s;
                break;
            }
            case HIGH_SHELF: {
                final double A = Math.pow(10.0, g / 40.0);
                final double s = 2 * Math.sqrt(A) * alpha;
                nb0 = A * ((A + 1) + (A - 1) * cosw + s);
                nb1 = -2 * A * ((A - 1) + (A + 1) * cosw);
                nb2 = A * ((A + 1) + (A - 1) * cosw - s);
                na0 = (A + 1) - (A - 1) * cosw + s;
                na1 = 2 * ((A - 1) - (A + 1) * cosw);
                na2 = (A + 1) - (A - 1) * cosw - s;
                break;
            }
            case HIGH_PASS:
                nb0 = (1 + cosw) / 2;
                nb1 = -(1 + cosw);
                nb2 = (1 + cosw) / 2;
                na0 = 1 + alpha;
                na1 = -2 * cosw;
                na2 = 1 - alpha;
                break;
            case LOW_PASS:
            default:
                nb0 = (1 - cosw) / 2;
                nb1 = 1 - cosw;
                nb2 = (1 - cosw) / 2;
                na0 = 1 + alpha;
                na1 = -2 * cosw;
                na2 = 1 - alpha;
                break;
        }
        final double inv = 1.0 / na0;
        out[off] = nb0 * inv;
        out[off + 1] = nb1 * inv;
        out[off + 2] = nb2 * inv;
        out[off + 3] = na1 * inv;
        out[off + 4] = na2 * inv;
    }

    /** |H(e^jw)| em dB para coeficientes {b0,b1,b2,a1,a2} em c[off..], avaliada diretamente no círculo unitário (resposta digital). */
    public static double magnitudeDb(double[] c, int off, double freqHz, double fs) {
        final double w = 2.0 * Math.PI * freqHz / fs;
        final double c1 = Math.cos(w), s1 = Math.sin(w);
        final double c2 = Math.cos(2 * w), s2 = Math.sin(2 * w);
        final double nr = c[off] + c[off + 1] * c1 + c[off + 2] * c2;
        final double ni = -(c[off + 1] * s1 + c[off + 2] * s2);
        final double dr = 1 + c[off + 3] * c1 + c[off + 4] * c2;
        final double di = -(c[off + 3] * s1 + c[off + 4] * s2);
        final double num = nr * nr + ni * ni;
        final double den = dr * dr + di * di;
        if (den <= 0) return 0;
        return 10.0 * Math.log10(Math.max(num, 1e-30) / den);
    }

    /** Resposta em dB desta seção na frequência dada. */
    public double magnitudeDb(double freqHz, double fs) {
        tmp[0] = b0; tmp[1] = b1; tmp[2] = b2; tmp[3] = a1; tmp[4] = a2;
        return magnitudeDb(tmp, 0, freqHz, fs);
    }

    /**
     * Inicializa o estado como se a seção estivesse em regime com saída == entrada no quadro {@code off} (o valor de
     * cada canal lido de {@code buf[off + c]}). Usado ao ligar uma seção "quase transparente" (ganho 0 dB, HPF a 1 Hz,
     * LPF perto de Nyquist) no meio do sinal, para não criar degrau com estado zerado.
     */
    public void primeTransparent(float[] buf, int off) {
        for (int c = 0; c < channels; c++) {
            final double x = buf[off + c];
            final double s2 = (b2 - a2) * x;
            z2[c] = s2;
            z1[c] = (b1 - a1) * x + s2;
        }
    }

    private static double flush(double v) {
        final double a = Math.abs(v);
        return (a >= DENORMAL && a < BLOWUP) ? v : 0.0;
    }

    /** Processa in-place PCM float intercalado a partir de {@code off}, {@code frames} quadros. */
    public void processFloat(float[] buf, int off, int frames) {
        final int ch = channels;
        final double cb0 = b0, cb1 = b1, cb2 = b2, ca1 = a1, ca2 = a2;
        for (int c = 0; c < ch; c++) {
            double s1 = z1[c], s2 = z2[c];
            int idx = off + c;
            for (int n = 0; n < frames; n++, idx += ch) {
                final double x = buf[idx];
                final double y = cb0 * x + s1;
                s1 = cb1 * x - ca1 * y + s2;
                s2 = cb2 * x - ca2 * y;
                buf[idx] = (float) y;
            }
            z1[c] = flush(s1);
            z2[c] = flush(s2);
        }
    }

    /** Processa in-place PCM 16 bits intercalado (arredonda e satura em 16 bits). */
    public void processShort(short[] buf, int off, int frames) {
        final int ch = channels;
        final double cb0 = b0, cb1 = b1, cb2 = b2, ca1 = a1, ca2 = a2;
        for (int c = 0; c < ch; c++) {
            double s1 = z1[c], s2 = z2[c];
            int idx = off + c;
            for (int n = 0; n < frames; n++, idx += ch) {
                final double x = buf[idx];
                final double y = cb0 * x + s1;
                s1 = cb1 * x - ca1 * y + s2;
                s2 = cb2 * x - ca2 * y;
                long r = Math.round(y);
                if (r > 32767) r = 32767;
                if (r < -32768) r = -32768;
                buf[idx] = (short) r;
            }
            z1[c] = flush(s1);
            z2[c] = flush(s2);
        }
    }
}
