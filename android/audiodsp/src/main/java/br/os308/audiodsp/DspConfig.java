package br.os308.audiodsp;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Configuração imutável da cadeia de áudio (um "perfil de motorista"). Todos os valores são saneados (limitados à
 * faixa segura) no {@link Builder#build()} e em {@link #fromJson(String)}; NaN vira o padrão.
 *
 * <p>Padrão = plano e conservador: ganho 0 dB, EQ plano, limitador ligado com teto -1 dBFS, bass boost 0 dB (máximo
 * +6 dB), pré-amp automática ligada (reduz o ganho quando as bandas sobem, ver {@link DspDesign}), sem HPF/LPF.
 *
 * <p>Serialização via org.json (disponível no Android; nos testes JVM usa-se a dependência de teste org.json:json).
 */
public final class DspConfig {

    public static final int GRAPHIC_BANDS = 10;
    /** Centros do EQ gráfico (Hz). */
    public static final double[] GRAPHIC_FREQS = {31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};
    public static final double GRAPHIC_Q = 1.41;
    public static final double GAIN_MAX_DB = 12.0;
    public static final double PREAMP_MIN_DB = -12.0;
    public static final double PREAMP_MAX_DB = 6.0;
    public static final double BASS_MAX_DB = 6.0;
    public static final int MAX_PARAMETRIC = 8;
    public static final double CEILING_DEFAULT_DB = -1.0;

    private final String name;
    private final boolean bypass;
    private final double preampDb;
    private final boolean autoPreamp;
    private final double[] graphicDb;
    private final int paramCount;
    private final double[] paramFreq;
    private final double[] paramGain;
    private final double[] paramQ;
    private final double bassBoostDb;
    private final double bassFreqHz;
    private final double hpfHz;
    private final int hpfOrder;
    private final double lpfHz;
    private final int lpfOrder;
    private final boolean limiterOn;
    private final double ceilingDb;
    private final double attackMs;
    private final double releaseMs;

    private DspConfig(Builder b) {
        name = b.name;
        bypass = b.bypass;
        preampDb = b.preampDb;
        autoPreamp = b.autoPreamp;
        graphicDb = b.graphicDb.clone();
        paramCount = b.paramCount;
        paramFreq = b.paramFreq.clone();
        paramGain = b.paramGain.clone();
        paramQ = b.paramQ.clone();
        bassBoostDb = b.bassBoostDb;
        bassFreqHz = b.bassFreqHz;
        hpfHz = b.hpfHz;
        hpfOrder = b.hpfOrder;
        lpfHz = b.lpfHz;
        lpfOrder = b.lpfOrder;
        limiterOn = b.limiterOn;
        ceilingDb = b.ceilingDb;
        attackMs = b.attackMs;
        releaseMs = b.releaseMs;
    }

    /** Configuração padrão (plana, conservadora, não bypass). */
    public static DspConfig defaults() { return new Builder().build(); }

    public Builder toBuilder() { return new Builder(this); }

    public String name() { return name; }
    public boolean bypass() { return bypass; }
    public double preampDb() { return preampDb; }
    public boolean autoPreamp() { return autoPreamp; }
    public double graphicDb(int band) { return graphicDb[band]; }
    public int parametricCount() { return paramCount; }
    public double parametricFreq(int i) { return paramFreq[i]; }
    public double parametricGainDb(int i) { return paramGain[i]; }
    public double parametricQ(int i) { return paramQ[i]; }
    public double bassBoostDb() { return bassBoostDb; }
    public double bassFreqHz() { return bassFreqHz; }
    /** 0 = desligado. */
    public double hpfHz() { return hpfHz; }
    public int hpfOrder() { return hpfOrder; }
    /** 0 = desligado. */
    public double lpfHz() { return lpfHz; }
    public int lpfOrder() { return lpfOrder; }
    public boolean limiterOn() { return limiterOn; }
    public double ceilingDb() { return ceilingDb; }
    public double attackMs() { return attackMs; }
    public double releaseMs() { return releaseMs; }

    // ---------------------------------------------------------------- JSON

    /** Serializa em JSON compacto (versão 1). */
    public String toJson() {
        try {
            JSONObject o = new JSONObject();
            o.put("v", 1);
            o.put("name", name);
            o.put("bypass", bypass);
            o.put("preamp", preampDb);
            o.put("auto", autoPreamp);
            JSONArray g = new JSONArray();
            for (int i = 0; i < GRAPHIC_BANDS; i++) g.put(graphicDb[i]);
            o.put("graphic", g);
            JSONArray p = new JSONArray();
            for (int i = 0; i < paramCount; i++) {
                JSONObject b = new JSONObject();
                b.put("f", paramFreq[i]);
                b.put("g", paramGain[i]);
                b.put("q", paramQ[i]);
                p.put(b);
            }
            o.put("param", p);
            o.put("bass", bassBoostDb);
            o.put("bassF", bassFreqHz);
            o.put("hpf", hpfHz);
            o.put("hpfN", hpfOrder);
            o.put("lpf", lpfHz);
            o.put("lpfN", lpfOrder);
            o.put("lim", limiterOn);
            o.put("ceil", ceilingDb);
            o.put("atk", attackMs);
            o.put("rel", releaseMs);
            return o.toString();
        } catch (JSONException e) {
            // só ocorre com NaN/Inf, que o Builder já sanitiza
            throw new IllegalStateException(e);
        }
    }

    /**
     * Lê um JSON de {@link #toJson()}. Tolerante: chaves ausentes ficam no padrão e valores fora de faixa são
     * limitados. Texto inválido (ou null) devolve {@link #defaults()}.
     */
    public static DspConfig fromJson(String json) {
        if (json == null) return defaults();
        try {
            JSONObject o = new JSONObject(json);
            Builder b = new Builder();
            b.setName(o.optString("name", ""));
            b.setBypass(o.optBoolean("bypass", false));
            b.setPreampDb(o.optDouble("preamp", 0));
            b.setAutoPreamp(o.optBoolean("auto", true));
            JSONArray g = o.optJSONArray("graphic");
            if (g != null) {
                for (int i = 0; i < GRAPHIC_BANDS && i < g.length(); i++) b.setGraphicDb(i, g.optDouble(i, 0));
            }
            JSONArray p = o.optJSONArray("param");
            if (p != null) {
                for (int i = 0; i < p.length() && i < MAX_PARAMETRIC; i++) {
                    JSONObject e = p.optJSONObject(i);
                    if (e != null) b.addParametric(e.optDouble("f", 1000), e.optDouble("g", 0), e.optDouble("q", 1.0));
                }
            }
            b.setBassBoost(o.optDouble("bassF", 90), o.optDouble("bass", 0));
            b.setHighPass(o.optDouble("hpf", 0), o.optInt("hpfN", 2));
            b.setLowPass(o.optDouble("lpf", 0), o.optInt("lpfN", 2));
            b.setLimiter(o.optBoolean("lim", true), o.optDouble("ceil", CEILING_DEFAULT_DB));
            b.setLimiterTimes(o.optDouble("atk", 0.5), o.optDouble("rel", 80));
            return b.build();
        } catch (JSONException e) {
            return defaults();
        }
    }

    // ---------------------------------------------------------------- Builder

    /** Construtor mutável (usar fora do thread de áudio). Cada setter satura o valor na faixa segura. */
    public static final class Builder {
        private String name = "";
        private boolean bypass = false;
        private double preampDb = 0;
        private boolean autoPreamp = true;
        private final double[] graphicDb = new double[GRAPHIC_BANDS];
        private int paramCount = 0;
        private final double[] paramFreq = new double[MAX_PARAMETRIC];
        private final double[] paramGain = new double[MAX_PARAMETRIC];
        private final double[] paramQ = new double[MAX_PARAMETRIC];
        private double bassBoostDb = 0;
        private double bassFreqHz = 90;
        private double hpfHz = 0;
        private int hpfOrder = 2;
        private double lpfHz = 0;
        private int lpfOrder = 2;
        private boolean limiterOn = true;
        private double ceilingDb = CEILING_DEFAULT_DB;
        private double attackMs = 0.5;
        private double releaseMs = 80;

        public Builder() { }

        private Builder(DspConfig c) {
            name = c.name; bypass = c.bypass; preampDb = c.preampDb; autoPreamp = c.autoPreamp;
            System.arraycopy(c.graphicDb, 0, graphicDb, 0, GRAPHIC_BANDS);
            paramCount = c.paramCount;
            System.arraycopy(c.paramFreq, 0, paramFreq, 0, MAX_PARAMETRIC);
            System.arraycopy(c.paramGain, 0, paramGain, 0, MAX_PARAMETRIC);
            System.arraycopy(c.paramQ, 0, paramQ, 0, MAX_PARAMETRIC);
            bassBoostDb = c.bassBoostDb; bassFreqHz = c.bassFreqHz;
            hpfHz = c.hpfHz; hpfOrder = c.hpfOrder; lpfHz = c.lpfHz; lpfOrder = c.lpfOrder;
            limiterOn = c.limiterOn; ceilingDb = c.ceilingDb; attackMs = c.attackMs; releaseMs = c.releaseMs;
        }

        public Builder setName(String n) { name = n == null ? "" : n; return this; }
        public Builder setBypass(boolean v) { bypass = v; return this; }
        public Builder setPreampDb(double db) { preampDb = clamp(db, PREAMP_MIN_DB, PREAMP_MAX_DB, 0); return this; }
        public Builder setAutoPreamp(boolean v) { autoPreamp = v; return this; }

        /** Ganho de uma banda do EQ gráfico (0..9), +-12 dB. */
        public Builder setGraphicDb(int band, double db) {
            if (band >= 0 && band < GRAPHIC_BANDS) graphicDb[band] = clamp(db, -GAIN_MAX_DB, GAIN_MAX_DB, 0);
            return this;
        }

        public Builder setGraphicDb(double[] gains) {
            for (int i = 0; i < GRAPHIC_BANDS; i++) setGraphicDb(i, gains != null && i < gains.length ? gains[i] : 0);
            return this;
        }

        public Builder clearParametric() { paramCount = 0; return this; }

        /** Adiciona banda paramétrica (f 20..20000 Hz, ganho +-12 dB, Q 0,3..10). Ignora além de 8 bandas. */
        public Builder addParametric(double freqHz, double gainDb, double q) {
            if (paramCount < MAX_PARAMETRIC) {
                paramFreq[paramCount] = clamp(freqHz, 20, 20000, 1000);
                paramGain[paramCount] = clamp(gainDb, -GAIN_MAX_DB, GAIN_MAX_DB, 0);
                paramQ[paramCount] = clamp(q, 0.3, 10, 1.0);
                paramCount++;
            }
            return this;
        }

        /** Bass boost: low-shelf em {@code freqHz} (40..250 Hz) com ganho 0..+6 dB (limite duro). */
        public Builder setBassBoost(double freqHz, double gainDb) {
            bassFreqHz = clamp(freqHz, 40, 250, 90);
            bassBoostDb = clamp(gainDb, 0, BASS_MAX_DB, 0);
            return this;
        }

        /** HPF Butterworth (ordem 2 ou 4). hz = 0 desliga; senão 20..400 Hz. */
        public Builder setHighPass(double hz, int order) {
            hpfHz = hz > 0 ? clamp(hz, 20, 400, 0) : 0;
            hpfOrder = order >= 4 ? 4 : 2;
            return this;
        }

        /** LPF Butterworth (ordem 2 ou 4). hz = 0 desliga; senão 2000..20000 Hz. */
        public Builder setLowPass(double hz, int order) {
            lpfHz = hz > 0 ? clamp(hz, 2000, 20000, 0) : 0;
            lpfOrder = order >= 4 ? 4 : 2;
            return this;
        }

        /** Limitador de pico; teto entre -6 e -0,1 dBFS (padrão -1). */
        public Builder setLimiter(boolean on, double ceilingDb) {
            limiterOn = on;
            this.ceilingDb = clamp(ceilingDb, -6.0, -0.1, CEILING_DEFAULT_DB);
            return this;
        }

        public Builder setLimiterTimes(double attackMs, double releaseMs) {
            this.attackMs = clamp(attackMs, 0.05, 10, 0.5);
            this.releaseMs = clamp(releaseMs, 10, 1000, 80);
            return this;
        }

        public DspConfig build() { return new DspConfig(this); }
    }

    static double clamp(double v, double lo, double hi, double dflt) {
        if (!(v == v) || Double.isInfinite(v)) return dflt;
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
