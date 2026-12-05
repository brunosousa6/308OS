package br.os308.audiodsp;

/**
 * "Projeto" imutável de uma {@link DspConfig} para uma taxa de amostragem: parâmetros-alvo das 23 seções biquad, ganho
 * total (pré-amp do usuário + pré-amp automática) e parâmetros do limitador. É construído no thread que publica a
 * configuração (pode alocar) e lido pelo thread de áudio sem alocação.
 *
 * <p>Também é a fonte da resposta em frequência analítica {@link #magnitudeDb(double)}: soma, em dB, das respostas
 * digitais |H(e^jw)| de cada seção ativa (avaliadas a partir dos coeficientes, não do protótipo analógico) e do ganho
 * total. É a curva para a futura tela Audio Studio e a referência dos testes (a cadeia em regime permanente a iguala).
 *
 * <p>Pré-amp automática (headroom): o pico positivo da resposta do EQ (10 Hz..20 kHz; grade log de 256 pontos + refinamento nos centros das bandas) é
 * compensado por ganho negativo, de modo que, com pré-amp do usuário 0 dB, nenhuma frequência ganha mais que ~0 dB.
 * O ganho total fica limitado a [-36, +6] dB. Desligável por {@link DspConfig#autoPreamp()}.
 */
public final class DspDesign {

    // layout fixo das seções (ordem de processamento)
    public static final int HPF0 = 0, HPF1 = 1, LPF0 = 2, LPF1 = 3, BASS = 4;
    public static final int GRAPH0 = 5;
    public static final int PARAM0 = GRAPH0 + DspConfig.GRAPHIC_BANDS;           // 15
    public static final int SLOTS = PARAM0 + DspConfig.MAX_PARAMETRIC;            // 23

    /** Frequência-reserva do HPF desligado (Hz); só preenche o slot, não é usada no processamento. */
    static final double HPF_NEUTRAL_HZ = 1.0;
    /** Idem para o LPF desligado (fração de fs). */
    static final double LPF_NEUTRAL_FRAC = 0.49;
    /** Frequências de projeto acima de 0,45 fs são saturadas (bandas além disso ficam inativas). */
    static final double MAX_FRAC = 0.45;

    static final Biquad.Type[] TYPES = new Biquad.Type[SLOTS];
    static {
        TYPES[HPF0] = Biquad.Type.HIGH_PASS;
        TYPES[HPF1] = Biquad.Type.HIGH_PASS;
        TYPES[LPF0] = Biquad.Type.LOW_PASS;
        TYPES[LPF1] = Biquad.Type.LOW_PASS;
        TYPES[BASS] = Biquad.Type.LOW_SHELF;
        for (int i = GRAPH0; i < SLOTS; i++) TYPES[i] = Biquad.Type.PEAKING;
    }

    public static boolean isFilterSlot(int i) { return i <= LPF1; }

    final int sampleRate;
    final DspConfig config;
    final boolean[] on = new boolean[SLOTS];
    final double[] freq = new double[SLOTS];
    final double[] gainDb = new double[SLOTS];
    final double[] q = new double[SLOTS];
    final double[] coef = new double[SLOTS * 5];
    final double autoPreampDb;
    final double totalGainDb;
    final boolean bypass;
    final boolean limiterOn;
    final double ceilingLin;
    final double attackMs;
    final double releaseMs;

    private DspDesign(DspConfig cfg, int fs) {
        sampleRate = fs;
        config = cfg;
        bypass = cfg.bypass();
        final double fmax = MAX_FRAC * fs;

        // HPF
        final boolean hpf = cfg.hpfHz() > 0;
        final boolean hpf4 = cfg.hpfOrder() >= 4;
        double hf = Math.min(Math.max(cfg.hpfHz(), 1.0), fmax);
        on[HPF0] = hpf;
        freq[HPF0] = hpf ? hf : HPF_NEUTRAL_HZ;
        q[HPF0] = hpf4 ? Biquad.Q_BUTTERWORTH_4_A : Biquad.Q_BUTTERWORTH_2;
        on[HPF1] = hpf && hpf4;
        freq[HPF1] = on[HPF1] ? hf : HPF_NEUTRAL_HZ;
        q[HPF1] = Biquad.Q_BUTTERWORTH_4_B;
        // LPF
        final boolean lpf = cfg.lpfHz() > 0;
        final boolean lpf4 = cfg.lpfOrder() >= 4;
        final double lneutral = LPF_NEUTRAL_FRAC * fs;
        double lf = Math.min(Math.max(cfg.lpfHz(), 1.0), fmax);
        on[LPF0] = lpf;
        freq[LPF0] = lpf ? lf : lneutral;
        q[LPF0] = lpf4 ? Biquad.Q_BUTTERWORTH_4_A : Biquad.Q_BUTTERWORTH_2;
        on[LPF1] = lpf && lpf4;
        freq[LPF1] = on[LPF1] ? lf : lneutral;
        q[LPF1] = Biquad.Q_BUTTERWORTH_4_B;
        // bass boost
        on[BASS] = cfg.bassBoostDb() > 1e-6;
        freq[BASS] = Math.min(cfg.bassFreqHz(), fmax);
        gainDb[BASS] = on[BASS] ? cfg.bassBoostDb() : 0;
        q[BASS] = Biquad.Q_BUTTERWORTH_2;
        // EQ gráfico
        for (int i = 0; i < DspConfig.GRAPHIC_BANDS; i++) {
            final int s = GRAPH0 + i;
            freq[s] = DspConfig.GRAPHIC_FREQS[i];
            q[s] = DspConfig.GRAPHIC_Q;
            final double g = cfg.graphicDb(i);
            on[s] = Math.abs(g) > 1e-6 && freq[s] <= fmax;
            gainDb[s] = on[s] ? g : 0;
        }
        // EQ paramétrico
        for (int i = 0; i < DspConfig.MAX_PARAMETRIC; i++) {
            final int s = PARAM0 + i;
            if (i < cfg.parametricCount()) {
                freq[s] = Math.min(cfg.parametricFreq(i), fmax);
                q[s] = cfg.parametricQ(i);
                final double g = cfg.parametricGainDb(i);
                on[s] = Math.abs(g) > 1e-6;
                gainDb[s] = on[s] ? g : 0;
            } else {
                freq[s] = 1000;
                q[s] = 1.0;
            }
        }
        for (int i = 0; i < SLOTS; i++) {
            Biquad.compute(TYPES[i], fs, freq[i], gainDb[i], q[i], coef, i * 5);
        }

        // pré-amp automática: compensa o maior ganho positivo do EQ
        double peak = 0;
        if (cfg.autoPreamp()) peak = Math.max(0.0, peakEqDb(10.0, Math.min(20000.0, fmax)));
        autoPreampDb = -peak;
        double total = cfg.preampDb() + autoPreampDb;
        if (total > DspConfig.PREAMP_MAX_DB) total = DspConfig.PREAMP_MAX_DB;
        if (total < -36.0) total = -36.0;
        totalGainDb = total;

        limiterOn = cfg.limiterOn();
        ceilingLin = Math.pow(10.0, cfg.ceilingDb() / 20.0);
        attackMs = cfg.attackMs();
        releaseMs = cfg.releaseMs();
    }

    /** Projeta a configuração para a taxa de amostragem dada (8000..192000 Hz). Pode alocar. */
    public static DspDesign of(DspConfig cfg, int sampleRate) {
        if (cfg == null) cfg = DspConfig.defaults();
        if (sampleRate < 8000 || sampleRate > 192000) throw new IllegalArgumentException("sampleRate " + sampleRate);
        return new DspDesign(cfg, sampleRate);
    }

    public DspConfig config() { return config; }
    public int sampleRate() { return sampleRate; }
    /** Pré-amp automática (dB, <= 0). */
    public double autoPreampDb() { return autoPreampDb; }
    /** Ganho total aplicado antes do EQ (pré-amp do usuário + automática, dB). */
    public double totalGainDb() { return totalGainDb; }

    /**
     * Maior ganho do EQ (sem pré-amp) entre lo e hi Hz. Grade log de 256 pontos + a frequência central de cada seção
     * ativa, e refinamento por seção áurea ao redor do melhor ponto da grade e de cada centro (bandas estreitas, Q alto,
     * caem entre dois pontos da grade e subestimariam o pico em vários dB).
     */
    private double peakEqDb(double lo, double hi) {
        final int pts = 256;
        final double r = Math.log(hi / lo) / (pts - 1);
        double best = -1e9, bestF = lo;
        for (int k = 0; k < pts; k++) {
            final double f = lo * Math.exp(r * k);
            final double h = eqDb(f);
            if (h > best) { best = h; bestF = f; }
        }
        final double step = Math.exp(r);
        best = Math.max(best, refine(bestF / step, Math.min(bestF * step, hi)));
        for (int i = 0; i < SLOTS; i++) {
            if (on[i] && gainDb[i] > 0 && freq[i] >= lo && freq[i] <= hi) {
                best = Math.max(best, eqDb(freq[i]));
                final double span = 1.0 + 1.5 / q[i];
                best = Math.max(best, refine(Math.max(lo, freq[i] / span), Math.min(hi, freq[i] * span)));
            }
        }
        return best;
    }

    /** Máximo local de eqDb em [a,b] (busca por seção áurea em ln f). */
    private double refine(double a, double b) {
        final double g = 0.6180339887498949;
        double x1 = Math.log(a), x4 = Math.log(b);
        double x2 = x4 - g * (x4 - x1), x3 = x1 + g * (x4 - x1);
        double f2 = eqDb(Math.exp(x2)), f3 = eqDb(Math.exp(x3));
        for (int it = 0; it < 40; it++) {
            if (f2 > f3) {
                x4 = x3; x3 = x2; f3 = f2;
                x2 = x4 - g * (x4 - x1);
                f2 = eqDb(Math.exp(x2));
            } else {
                x1 = x2; x2 = x3; f2 = f3;
                x3 = x1 + g * (x4 - x1);
                f3 = eqDb(Math.exp(x3));
            }
        }
        return Math.max(f2, f3);
    }

    private double eqDb(double f) {
        double sum = 0;
        for (int i = 0; i < SLOTS; i++) {
            if (on[i]) sum += Biquad.magnitudeDb(coef, i * 5, f, sampleRate);
        }
        return sum;
    }

    /** Resposta analítica |H(f)| da cadeia inteira em dB (ganho total + todas as seções ativas). Ignora o limitador e o bypass. */
    public double magnitudeDb(double freqHz) {
        return totalGainDb + eqDb(freqHz);
    }

    /** Preenche {@code out[i]} com a resposta em dB em {@code freqs[i]} (para desenhar a curva). */
    public void curveDb(double[] freqs, double[] out) {
        for (int i = 0; i < freqs.length; i++) out[i] = magnitudeDb(freqs[i]);
    }
}
