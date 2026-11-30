package br.os308.nwdsim.sim;

import java.util.Arrays;

/**
 * Estado SINTÉTICO do "carro" simulado: catálogo de chaves + vetor de valores (tudo double; booleano = 0/1).
 * Painel, replay e serviços falam só por estas chaves. Nada aqui vem de dado real de veículo.
 */
public final class SimState {
    public enum Kind { BOOL, NUM, ENUM }

    public static final int G_BODY = 0, G_ENGINE = 1, G_MEDIA = 2, G_SYSTEM = 3;

    /** Definição de uma chave do estado. {@code options} só para ENUM. */
    public static final class Def {
        public final String id, label, unit;
        public final int group;
        public final Kind kind;
        public final double min, max, step, bigStep, def;
        public final int decimals;
        public final int[] options;

        Def(String id, String label, int group, Kind kind, double min, double max, double step, double bigStep, double def,
            int decimals, String unit, int[] options) {
            this.id = id;
            this.label = label;
            this.group = group;
            this.kind = kind;
            this.min = min;
            this.max = max;
            this.step = step;
            this.bigStep = bigStep;
            this.def = def;
            this.decimals = decimals;
            this.unit = unit;
            this.options = options;
        }
    }

    private static Def b(String id, String label, int g, boolean def) {
        return new Def(id, label, g, Kind.BOOL, 0, 1, 1, 1, def ? 1 : 0, 0, "", null);
    }

    private static Def n(String id, String label, int g, double min, double max, double step, double big, double def,
                         int dec, String unit) {
        return new Def(id, label, g, Kind.NUM, min, max, step, big, def, dec, unit, null);
    }

    private static Def e(String id, String label, int g, int def, int... opts) {
        return new Def(id, label, g, Kind.ENUM, opts[0], opts[opts.length - 1], 1, 1, def, 0, "", opts);
    }

    /** Catálogo (ordem = ordem no painel). */
    public static final Def[] DEFS = {
        b("door_fl", "Porta diant. esq.", G_BODY, false),
        b("door_fr", "Porta diant. dir.", G_BODY, false),
        b("door_bl", "Porta tras. esq.", G_BODY, false),
        b("door_br", "Porta tras. dir.", G_BODY, false),
        b("trunk", "Porta-malas", G_BODY, false),
        b("hood", "Capô", G_BODY, false),
        b("reverse", "Marcha à ré", G_BODY, false),
        b("ill", "Faróis/ILL", G_BODY, false),
        b("acc", "ACC ligado", G_BODY, true),
        b("handbrake", "Freio de mão", G_BODY, false),
        b("turn_l", "Seta esquerda", G_BODY, false),
        b("turn_r", "Seta direita", G_BODY, false),
        b("belt_d", "Cinto motorista", G_BODY, false),
        b("belt_p", "Cinto passageiro", G_BODY, false),

        n("speed", "Velocidade", G_ENGINE, 0, 220, 1, 10, 0, 0, "km/h"),
        n("rpm", "Rotação", G_ENGINE, 0, 7000, 100, 1000, 0, 0, "rpm"),
        n("coolant", "Temp. líquido", G_ENGINE, 1, 130, 1, 10, 85, 0, "°C"),
        n("water", "Temp. água", G_ENGINE, 1, 130, 1, 10, 85, 0, "°C"),
        n("outside", "Temp. externa", G_ENGINE, -20, 50, 1, 5, 25, 0, "°C"),
        n("battery", "Bateria", G_ENGINE, 6, 16, 0.5, 1, 12, 1, "V"),
        n("odo", "Odômetro (bruto)", G_ENGINE, 0, 999999, 1, 100, 12345, 0, ""),
        n("range", "Autonomia (bruto)", G_ENGINE, 0, 900, 1, 50, 400, 0, ""),
        n("trip_a", "Trip A (bruto)", G_ENGINE, 0, 9999, 0.5, 10, 0, 1, ""),
        n("trip_b", "Trip B (bruto)", G_ENGINE, 0, 9999, 0.5, 10, 0, 1, ""),
        n("inst_oil", "Consumo inst. (bruto)", G_ENGINE, 0, 99, 0.5, 5, 0, 1, ""),
        n("avg_oil", "Consumo médio (bruto)", G_ENGINE, 0, 99, 0.5, 5, 0, 1, ""),
        n("avg_speed", "Veloc. média (bruto)", G_ENGINE, 0, 220, 1, 10, 0, 0, ""),

        e("source", "Fonte atual (mcu_current_source)", G_MEDIA, 0, 0, 4),
        e("a2dp", "A2DP (key_bt_a2dp_state)", G_MEDIA, 2, 0, 1, 2, 3),
        e("bt_call", "Chamada (key_bt_state)", G_MEDIA, 0, 0, 3, 4, 5),
        n("radio_freq", "Frequência (FM: 10 kHz; AM: kHz)", G_MEDIA, 520, 10800, 10, 100, 9770, 0, ""),
        e("radio_band", "Banda (0-2 FM, 3-5 AM)", G_MEDIA, 0, 0, 1, 2, 3, 4, 5),

        e("mcu_state", "Central ligada (mcu_state)", G_SYSTEM, 1, 0, 1),
        e("arm_ic", "EQ pelo ARM (arm_ctrl_ic)", G_SYSTEM, 1, 0, 1),
    };

    public static int indexOf(String id) {
        for (int i = 0; i < DEFS.length; i++) if (DEFS[i].id.equals(id)) return i;
        return -1;
    }

    public static Def def(String id) {
        int i = indexOf(id);
        return i < 0 ? null : DEFS[i];
    }

    private final double[] v = new double[DEFS.length];

    public SimState() { reset(); }

    public SimState(SimState o) { System.arraycopy(o.v, 0, v, 0, v.length); }

    public void reset() { for (int i = 0; i < v.length; i++) v[i] = DEFS[i].def; }

    public double get(String id) {
        int i = indexOf(id);
        if (i < 0) throw new IllegalArgumentException("chave desconhecida: " + id);
        return v[i];
    }

    public double at(int i) { return v[i]; }

    public boolean bool(String id) { return get(id) != 0; }

    public int intVal(String id) { return (int) Math.round(get(id)); }

    /** Valida e grava (NUM: limita à faixa; ENUM: só opções do catálogo; BOOL: 0/1). Devolve false se recusou/não mudou. */
    public boolean set(String id, double value) {
        int i = indexOf(id);
        if (i < 0) throw new IllegalArgumentException("chave desconhecida: " + id);
        Def d = DEFS[i];
        double x = value;
        if (Double.isNaN(x) || Double.isInfinite(x)) return false;
        switch (d.kind) {
            case BOOL: x = x != 0 ? 1 : 0; break;
            case ENUM: {
                boolean ok = false;
                int r = (int) Math.round(x);
                for (int o : d.options) if (o == r) ok = true;
                if (!ok) return false;
                x = r;
                break;
            }
            default: x = Math.max(d.min, Math.min(d.max, x));
        }
        if (v[i] == x) return false;
        v[i] = x;
        return true;
    }

    public SimState copy() { return new SimState(this); }

    @Override public boolean equals(Object o) { return o instanceof SimState && Arrays.equals(v, ((SimState) o).v); }

    @Override public int hashCode() { return Arrays.hashCode(v); }
}
