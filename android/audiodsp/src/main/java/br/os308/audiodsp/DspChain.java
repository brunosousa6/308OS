package br.os308.audiodsp;

/**
 * Cadeia de áudio do 308 OS: pré-amp -> HPF -> LPF -> bass boost -> EQ gráfico 10 bandas -> EQ paramétrico (até 8)
 * -> limitador de pico (-1 dBFS por padrão) -> soft clip de segurança. Processa blocos intercalados (estéreo ou mono)
 * em PCM 16 bits ou float, in-place.
 *
 * <h3>Thread-safety</h3>
 * {@link #setConfig(DspConfig)} pode ser chamado de qualquer thread (aloca; calcula o {@link DspDesign}); ele só
 * publica uma referência volátil. O thread de áudio adota a última configuração publicada no INÍCIO de cada chamada a
 * {@code process}. {@code process} deve ser chamado por um único thread de áudio por vez. Os medidores
 * ({@link #peak()}, {@link #clipCount()} ...) podem ser lidos de qualquer thread; o reset é pedido por flag e
 * executado pelo thread de áudio.
 *
 * <h3>Zero alocação no caminho de áudio</h3>
 * Todos os buffers são pré-alocados no construtor (blocos grandes são fatiados em pedaços de {@link #CHUNK_FRAMES}).
 * Só há aritmética, {@code Math.sin/cos/pow/exp/tanh} e acesso a arrays.
 *
 * <h3>Suavização (sem estalos)</h3>
 * Em sub-blocos de {@link #SUB_FRAMES} quadros, os parâmetros efetivos (ganho dB, log da frequência, Q) seguem os
 * alvos por filtro de 1 polo (tau ~ 20 ms) e os coeficientes são recalculados do zero a partir dos parâmetros
 * suavizados (mais robusto que interpolar coeficientes, que pode ficar instável). O ganho linear total é rampeado
 * amostra a amostra dentro do sub-bloco. Seções desligadas são puladas (custo zero); ligar/desligar HPF/LPF/bandas
 * passa por uma rampa do parâmetro até o ganho 0 dB (peaking/shelf) ou por um mix dry/wet de ~20 ms (HPF/LPF: trocar coeficientes com estado vivo perto de Nyquist gera toque). Ao ligar, o estado da seção é inicializado como "saída = entrada" (sem degrau). O bypass faz crossfade de 10 ms (cadeia -> sinal original).
 *
 * <h3>Bypass</h3>
 * Com {@link DspConfig#bypass()} estável, a saída é BIT-EXATA igual à entrada (o buffer não é tocado; nem conversão
 * short->float). Só os medidores continuam atualizando (pico de entrada).
 *
 * <h3>Limitador e clipping (definições)</h3>
 * Envelope por quadro (estéreo ligado: o maior |x| entre canais) com ataque/release exponenciais; o ganho aplicado é
 * {@code min(envelope, teto/|x|)}, logo o pico de saída nunca passa do teto (ataque efetivamente instantâneo; o
 * envelope só suaviza o final do ataque). Sem lookahead: ataque curto introduz distorção em picos muito acima do teto
 * (aceitável para proteção). O soft clip (tanh) age só acima do teto, assintota em 0 dBFS; com o limitador ligado
 * ele é só rede de segurança. {@link #clipCount()} conta amostras (por canal) cujo valor ANTES do limitador passou de
 * 1,0 (full scale), isto é, que teriam clipado; {@link #overCeilingCount()} conta as acima do teto.
 *
 * <p>Nota de desempenho/JNI: em Java/ART no ARMv7 este laço (23 biquads em double, estéreo) não foi medido no T3.
 * Só vale considerar JNI/NEON se um benchmark NO T3 mostrar uso de CPU relevante (referência: > ~15% de um núcleo para
 * 48 kHz estéreo com a cadeia cheia). Os números de {@code DspChainTest.benchmark} são de JVM de desktop e NÃO valem
 * para o ARMv7.
 */
public final class DspChain {

    public static final int SUB_FRAMES = 32;
    public static final int CHUNK_FRAMES = 512;
    private static final double SMOOTH_TAU_S = 0.020;
    private static final double BYPASS_FADE_S = 0.010;
    private static final double GAIN_SNAP_DB = 0.005;
    private static final double LF_SNAP = 1e-4;
    private static final double Q_SNAP = 1e-3;

    private final int fs;
    private final int ch;
    private final Biquad[] bq = new Biquad[DspDesign.SLOTS];
    // parâmetros-alvo (do design) e correntes (suavizados)
    private final boolean[] tOn = new boolean[DspDesign.SLOTS];
    private final double[] tLf = new double[DspDesign.SLOTS];
    private final double[] tG = new double[DspDesign.SLOTS];
    private final double[] tQ = new double[DspDesign.SLOTS];
    private final double[] cLf = new double[DspDesign.SLOTS];
    private final double[] cG = new double[DspDesign.SLOTS];
    private final double[] cQ = new double[DspDesign.SLOTS];
    private final boolean[] act = new boolean[DspDesign.SLOTS];
    private final boolean[] prime = new boolean[DspDesign.SLOTS];
    // HPF/LPF entram/saem por mix (dry/wet) em vez de rampa de frequência: perto de Nyquist a troca de coeficientes com estado vivo gera toque
    private final double[] mixA = new double[DspDesign.SLOTS];
    private final double[] mixB = new double[DspDesign.SLOTS];
    private final double mixStep;
    private final float[] slotDry;
    private final double[] coefTmp = new double[5];

    private final double smoothAlpha;
    private final float[] work;
    private final float[] dry;
    private final double bypassStep;

    // publicação de configuração
    private volatile DspDesign pending;
    private DspDesign applied;
    private volatile DspDesign latest;

    // estado do thread de áudio
    private int phase = 0;
    private double cGainDb, tGainDb;
    private double gA = 1.0, gB = 1.0;
    private boolean bypassTarget;
    private double bypassMix;
    private boolean parked;
    private boolean limiterOn = true;
    private float ceil = 0.8912509f;
    private double knee = 1.0 - 0.8912509;
    private double atkCoef, relCoef;
    private double env = 1.0;

    // medidores
    private double peakAcc;
    private double grMinAcc = 1.0;
    private long clipAcc;
    private long overAcc;
    private volatile float peakOut;
    private volatile float grOutDb;
    private volatile long clipOut;
    private volatile long overOut;
    private volatile boolean resetPeakReq;
    private volatile boolean resetCountReq;

    public DspChain(int sampleRate, int channels) {
        if (sampleRate < 8000 || sampleRate > 192000) throw new IllegalArgumentException("sampleRate " + sampleRate);
        if (channels < 1 || channels > Biquad.MAX_CHANNELS) throw new IllegalArgumentException("channels");
        fs = sampleRate;
        ch = channels;
        for (int i = 0; i < DspDesign.SLOTS; i++) {
            bq[i] = new Biquad(channels);
        }
        mixStep = SUB_FRAMES / (fs * SMOOTH_TAU_S);
        slotDry = new float[SUB_FRAMES * channels];
        smoothAlpha = 1.0 - Math.exp(-SUB_FRAMES / (fs * SMOOTH_TAU_S));
        work = new float[CHUNK_FRAMES * channels];
        dry = new float[CHUNK_FRAMES * channels];
        bypassStep = 1.0 / (fs * BYPASS_FADE_S);
        setConfig(DspConfig.defaults());
    }

    public int sampleRate() { return fs; }
    public int channels() { return ch; }

    /** Publica uma nova configuração (qualquer thread). Será aplicada no início do próximo bloco, com suavização. */
    public void setConfig(DspConfig cfg) {
        if (cfg == null) return;
        DspDesign d = DspDesign.of(cfg, fs);
        latest = d;
        pending = d;
    }

    /** Última configuração publicada. */
    public DspConfig getConfig() { return latest.config(); }

    /** Projeto (curvas/ganho automático) da última configuração publicada. */
    public DspDesign design() { return latest; }

    /** Resposta analítica da cadeia (dB) na frequência dada, para a última configuração publicada. */
    public double responseDb(double freqHz) { return latest.magnitudeDb(freqHz); }

    /** Curva de resposta analítica (dB) para um vetor de frequências. */
    public void responseCurveDb(double[] freqsHz, double[] outDb) { latest.curveDb(freqsHz, outDb); }

    // ------------------------------------------------------------------ medidores

    /** Maior |amostra| (0..~1) da saída desde o último {@link #resetMeters()}; no bypass, da entrada. */
    public float peak() { return peakOut; }
    /** Maior redução de ganho do limitador (dB, >= 0) desde o último reset. */
    public float maxGainReductionDb() { return grOutDb; }
    /** Amostras (por canal) que passariam de 1,0 antes do limitador desde o último reset. */
    public long clipCount() { return clipOut; }
    /** Amostras (por canal) acima do teto do limitador antes dele, desde o último reset. */
    public long overCeilingCount() { return overOut; }
    /** Pede zerar pico e redução máxima (executado no próximo bloco). */
    public void resetPeak() { resetPeakReq = true; }
    /** Pede zerar os contadores de clipping (executado no próximo bloco). */
    public void resetCounters() { resetCountReq = true; }
    public void resetMeters() { resetPeakReq = true; resetCountReq = true; }

    // ------------------------------------------------------------------ processamento

    /** Processa {@code frames} quadros PCM 16 bits intercalados in-place, a partir do índice 0. */
    public void process(short[] buf, int frames) { process(buf, 0, frames); }

    public void process(short[] buf, int off, int frames) {
        beginCall();
        if (bypassTarget && bypassMix >= 1.0) {
            park();
            peakOfShort(buf, off, frames);
            endCall();
            return;
        }
        int pos = 0;
        final int n = ch;
        while (pos < frames) {
            final int m = Math.min(CHUNK_FRAMES, frames - pos);
            final int cnt = m * n;
            int src = off + pos * n;
            for (int i = 0; i < cnt; i++) work[i] = buf[src + i] * (1.0f / 32768.0f);
            processChunk(work, 0, m);
            for (int i = 0; i < cnt; i++) {
                float v = work[i] * 32768.0f;
                v += v >= 0 ? 0.5f : -0.5f;
                int r = (int) v;
                if (r > 32767) r = 32767;
                if (r < -32768) r = -32768;
                buf[src + i] = (short) r;
            }
            pos += m;
        }
        endCall();
    }

    /** Processa {@code frames} quadros float intercalados in-place (nominal -1..1), a partir do índice 0. */
    public void process(float[] buf, int frames) { process(buf, 0, frames); }

    public void process(float[] buf, int off, int frames) {
        beginCall();
        if (bypassTarget && bypassMix >= 1.0) {
            park();
            final int cnt = frames * ch;
            double pk = peakAcc;
            for (int i = 0; i < cnt; i++) {
                final double a = Math.abs(buf[off + i]);
                if (a > pk) pk = a;
            }
            peakAcc = pk;
            endCall();
            return;
        }
        int pos = 0;
        while (pos < frames) {
            final int m = Math.min(CHUNK_FRAMES, frames - pos);
            processChunk(buf, off + pos * ch, m);
            pos += m;
        }
        endCall();
    }

    private void peakOfShort(short[] buf, int off, int frames) {
        final int cnt = frames * ch;
        int pk = 0;
        for (int i = 0; i < cnt; i++) {
            int a = buf[off + i];
            if (a < 0) a = -a;
            if (a > pk) pk = a;
        }
        final double p = pk / 32768.0;
        if (p > peakAcc) peakAcc = p;
    }

    private void beginCall() {
        if (resetPeakReq) { peakAcc = 0; grMinAcc = 1.0; resetPeakReq = false; }
        if (resetCountReq) { clipAcc = 0; overAcc = 0; resetCountReq = false; }
        final DspDesign d = pending;
        if (d != applied) adopt(d);
    }

    private void endCall() {
        peakOut = (float) peakAcc;
        grOutDb = (float) (-20.0 * Math.log10(grMinAcc));
        clipOut = clipAcc;
        overOut = overAcc;
    }

    // ------------------------------------------------------------------ adoção de configuração

    private void adopt(DspDesign d) {
        final boolean first = applied == null;
        applied = d;
        for (int i = 0; i < DspDesign.SLOTS; i++) {
            tOn[i] = d.on[i];
            tG[i] = d.on[i] ? d.gainDb[i] : 0.0;
            tQ[i] = d.q[i];
            tLf[i] = Math.log(d.freq[i]);
        }
        tGainDb = d.totalGainDb;
        limiterOn = d.limiterOn;
        ceil = (float) d.ceilingLin;
        knee = Math.max(1.0 - d.ceilingLin, 1e-6);
        atkCoef = 1.0 - Math.exp(-1.0 / (fs * d.attackMs * 1e-3));
        relCoef = 1.0 - Math.exp(-1.0 / (fs * d.releaseMs * 1e-3));
        if (!limiterOn) env = 1.0;
        bypassTarget = d.bypass;
        if (first) {
            bypassMix = d.bypass ? 1.0 : 0.0;
            snapAll();
        } else if (parked) {
            snapAll();
            if (!d.bypass) parked = false;
        }
    }

    /** Leva todos os parâmetros efetivos direto aos alvos e zera estados (sem rampa). Só em partida/bypass estacionado. */
    private void snapAll() {
        for (int i = 0; i < DspDesign.SLOTS; i++) {
            bq[i].reset();
            act[i] = tOn[i];
            prime[i] = false;
            cLf[i] = tLf[i];
            cG[i] = tG[i];
            cQ[i] = tQ[i];
            mixA[i] = mixB[i] = tOn[i] ? 1.0 : 0.0;
            if (act[i]) designSlot(i);
        }
        cGainDb = tGainDb;
        gA = gB = Math.pow(10.0, cGainDb / 20.0);
        env = 1.0;
    }

    private void park() {
        if (!parked) {
            parked = true;
            snapAll();
        }
    }

    private void designSlot(int i) {
        Biquad.compute(DspDesign.TYPES[i], fs, Math.exp(cLf[i]), cG[i], cQ[i], coefTmp, 0);
        bq[i].setCoefficients(coefTmp[0], coefTmp[1], coefTmp[2], coefTmp[3], coefTmp[4]);
    }

    // ------------------------------------------------------------------ núcleo

    /** Processa um pedaço (<= CHUNK_FRAMES) in-place com bypass/crossfade. */
    private void processChunk(float[] buf, int off, int frames) {
        final int cnt = frames * ch;
        final boolean xfade = bypassTarget || bypassMix > 0.0;
        if (xfade) System.arraycopy(buf, off, dry, 0, cnt);
        runChain(buf, off, frames);
        if (xfade) {
            double m = bypassMix;
            final double st = bypassTarget ? bypassStep : -bypassStep;
            int idx = off;
            int di = 0;
            for (int k = 0; k < frames; k++) {
                m += st;
                if (m > 1.0) m = 1.0;
                if (m < 0.0) m = 0.0;
                final float fm = (float) m;
                final float fw = 1.0f - fm;
                for (int c = 0; c < ch; c++, idx++, di++) buf[idx] = dry[di] * fm + buf[idx] * fw;
            }
            bypassMix = m;
        }
    }

    private void runChain(float[] buf, int off, int frames) {
        int pos = 0;
        while (pos < frames) {
            if (phase == 0) beginSubBlock();
            final int n = Math.min(frames - pos, SUB_FRAMES - phase);
            final int start = off + pos * ch;
            // 1) ganho total (rampa linear por amostra no sub-bloco)
            if (gA != 1.0 || gB != 1.0) {
                final double step = (gB - gA) / SUB_FRAMES;
                double g = gA + step * phase;
                int idx = start;
                for (int k = 0; k < n; k++) {
                    g += step;
                    final float gf = (float) g;
                    for (int c = 0; c < ch; c++, idx++) buf[idx] *= gf;
                }
            }
            // 2) seções ativas
            for (int i = 0; i < DspDesign.SLOTS; i++) {
                if (act[i]) {
                    if (prime[i]) {
                        bq[i].primeTransparent(buf, start);
                        prime[i] = false;
                    }
                    if (DspDesign.isFilterSlot(i) && (mixA[i] != 1.0 || mixB[i] != 1.0)) {
                        processMixed(i, buf, start, n);
                    } else {
                        bq[i].processFloat(buf, start, n);
                    }
                }
            }
            // 3) limitador + soft clip + medidor
            limit(buf, start, n);
            phase += n;
            if (phase >= SUB_FRAMES) phase = 0;
            pos += n;
        }
    }

    /** Seção de filtro com mix dry/wet rampeado (entrada/saída suave de HPF/LPF). */
    private void processMixed(int i, float[] buf, int start, int n) {
        final int cnt = n * ch;
        System.arraycopy(buf, start, slotDry, 0, cnt);
        bq[i].processFloat(buf, start, n);
        final double a = mixA[i];
        final double st = (mixB[i] - a) / SUB_FRAMES;
        double m = a + st * phase;
        int idx = 0;
        for (int k = 0; k < n; k++) {
            m += st;
            final float fm = (float) m;
            for (int c = 0; c < ch; c++, idx++) {
                final float d = slotDry[idx];
                buf[start + idx] = d + fm * (buf[start + idx] - d);
            }
        }
    }

    private void beginSubBlock() {
        final double al = smoothAlpha;
        // ganho total
        gA = gB;
        if (cGainDb != tGainDb) {
            double d = tGainDb - cGainDb;
            if (Math.abs(d) < GAIN_SNAP_DB) cGainDb = tGainDb; else cGainDb += d * al;
            gB = Math.pow(10.0, cGainDb / 20.0);
        }
        // seções
        for (int i = 0; i < DspDesign.SLOTS; i++) {
            final boolean filter = DspDesign.isFilterSlot(i);
            boolean dirty = false;
            if (!act[i]) {
                if (!tOn[i]) continue;
                // liga a seção: gain-type parte de 0 dB e rampa; HPF/LPF entram já na frequência-alvo, por mix 0 -> 1
                act[i] = true;
                prime[i] = true;
                bq[i].reset();
                cQ[i] = tQ[i];
                cG[i] = 0.0;
                cLf[i] = tLf[i];
                mixA[i] = mixB[i] = 0.0;
                dirty = true;
            }
            if (filter) {
                mixA[i] = mixB[i];
                final double goal = tOn[i] ? 1.0 : 0.0;
                if (mixB[i] != goal) {
                    final double d = goal - mixB[i];
                    mixB[i] = Math.abs(d) <= mixStep ? goal : mixB[i] + (d > 0 ? mixStep : -mixStep);
                }
                if (!tOn[i]) {
                    // saindo: congela f/Q e só leva o mix a 0
                    if (mixB[i] == 0.0 && mixA[i] == 0.0) {
                        act[i] = false;
                        bq[i].reset();
                        continue;
                    }
                    if (dirty) designSlot(i);
                    continue;
                }
            }
            final double goalG = tOn[i] ? tG[i] : 0.0;
            if (cG[i] != goalG) {
                final double d = goalG - cG[i];
                cG[i] = Math.abs(d) < GAIN_SNAP_DB ? goalG : cG[i] + d * al;
                dirty = true;
            }
            if (cLf[i] != tLf[i]) {
                final double d = tLf[i] - cLf[i];
                cLf[i] = Math.abs(d) < LF_SNAP ? tLf[i] : cLf[i] + d * al;
                dirty = true;
            }
            if (cQ[i] != tQ[i]) {
                final double d = tQ[i] - cQ[i];
                cQ[i] = Math.abs(d) < Q_SNAP ? tQ[i] : cQ[i] + d * al;
                dirty = true;
            }
            if (!filter && !tOn[i] && cG[i] == 0.0) {
                act[i] = false;
                bq[i].reset();
                continue;
            }
            if (dirty) designSlot(i);
        }
    }

    private void limit(float[] buf, int start, int n) {
        final int c = ch;
        final float ceilF = ceil;
        double pkAcc = peakAcc;
        double grMin = grMinAcc;
        long clips = clipAcc, overs = overAcc;
        double e = env;
        final boolean lim = limiterOn;
        int idx = start;
        for (int k = 0; k < n; k++, idx += c) {
            float pk = 0f;
            for (int j = 0; j < c; j++) {
                float x = buf[idx + j];
                float a = Math.abs(x);
                if (!(a <= 1.0e6f)) { // NaN, Inf ou absurdo: silencia
                    buf[idx + j] = 0f;
                    a = 0f;
                }
                if (a > 1.0f) clips++;
                if (a > ceilF) overs++;
                if (a > pk) pk = a;
            }
            double g = 1.0;
            if (lim) {
                final double need = pk > ceilF ? (double) ceilF / pk : 1.0;
                e += (need - e) * (need < e ? atkCoef : relCoef);
                g = e < need ? e : need;
                if (g < grMin) grMin = g;
            }
            for (int j = 0; j < c; j++) {
                float x = buf[idx + j];
                if (g != 1.0) x = (float) (x * g);
                float a = Math.abs(x);
                if (a > ceilF) {
                    // soft clip só acima do teto; assintota em 1,0 (0 dBFS)
                    final double s = ceilF + knee * Math.tanh((a - ceilF) / knee);
                    a = (float) s;
                    x = x < 0 ? -a : a;
                }
                buf[idx + j] = x;
                if (a > pkAcc) pkAcc = a;
            }
        }
        env = e;
        peakAcc = pkAcc;
        grMinAcc = grMin;
        clipAcc = clips;
        overAcc = overs;
    }
}
