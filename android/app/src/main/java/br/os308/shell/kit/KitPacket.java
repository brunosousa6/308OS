package br.os308.shell.kit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import br.os308.shell.link.Json;

/**
 * Pacote do kit (contrato v4, ver CONTRATO_KIT_V4.md). Imutável, sem Android. Texto inválido, versão diferente ou campo
 * obrigatório ausente = exceção; quem recebe conta e descarta. Valor ausente ou fora da faixa NUNCA vira zero.
 */
public final class KitPacket {
    public static final int VERSION = 4, MAX_BYTES = 1400;

    /** Leitura de um pneu: pressão relativa em kPa, temperatura do sensor (°C), carga da pilha (%). Null = não veio. */
    public static final class Tyre {
        public final String id;
        public final Double kpa, tempC, batteryPct;
        /** Há quanto tempo o leitor ouviu este sensor (ms). */
        public final long ageMs;
        Tyre(String id, Double kpa, Double tempC, Double batteryPct, long ageMs) {
            this.id = id;
            this.kpa = kpa;
            this.tempC = tempC;
            this.batteryPct = batteryPct;
            this.ageMs = ageMs;
        }
    }

    /** Alvo do radar. {@code kmh} positivo = chegando; negativo = afastando. {@code side}: 'e', 'd' ou 'f'. */
    public static final class Target {
        public final char side;
        public final double meters, kmh, angleDeg;
        public Target(char side, double meters, double kmh, double angleDeg) {
            this.side = side;
            this.meters = meters;
            this.kmh = kmh;
            this.angleDeg = angleDeg;
        }
    }

    /** Módulo: can, radar_t, radar_f ou ar. */
    public final String node;
    /** Identificação do chip: letras e números, sem dado do carro. */
    public final String id;
    public final String firmware;
    /** Muda a cada vez que o módulo liga. */
    public final long boot;
    public final long seq;
    public final boolean simulated;
    /** Só os sinais que vieram NESTE pacote; valor null = o módulo diz "sem dado agora". */
    public final Map<KitSignal, Double> values;
    public final List<Tyre> tyres;
    /** Null = o pacote não fala de radar; lista vazia = o radar está vivo e não vê nada. */
    public final List<Target> targets;
    /** Estado das redes (texto curto por chave), só no pacote lento. */
    public final Map<String, String> status;
    /** Chaves desconhecidas e valores fora da faixa: contagem, para a tela do kit. */
    public final int unknownKeys, outOfRange;

    private KitPacket(String node, String id, String firmware, long boot, long seq, boolean simulated, Map<KitSignal, Double> values,
                      List<Tyre> tyres, List<Target> targets, Map<String, String> status, int unknownKeys, int outOfRange) {
        this.node = node;
        this.id = id;
        this.firmware = firmware;
        this.boot = boot;
        this.seq = seq;
        this.simulated = simulated;
        this.values = Collections.unmodifiableMap(values);
        this.tyres = Collections.unmodifiableList(tyres);
        this.targets = targets == null ? null : Collections.unmodifiableList(targets);
        this.status = Collections.unmodifiableMap(status);
        this.unknownKeys = unknownKeys;
        this.outOfRange = outOfRange;
    }

    public static KitPacket parse(String text) {
        if (text == null || text.length() > MAX_BYTES) throw new IllegalArgumentException("kit: tamanho");
        Map<String, Object> o = Json.object(text);
        if (integer(o, "v") != VERSION) throw new IllegalArgumentException("kit: versão");
        String node = text(o, "no"), id = text(o, "id");
        if (!node.matches("can|radar_t|radar_f|ar")) throw new IllegalArgumentException("kit: módulo");
        if (!id.matches("[0-9a-f]{4,12}")) throw new IllegalArgumentException("kit: id");
        long boot = integer(o, "boot"), seq = integer(o, "seq");
        if (seq < 0) throw new IllegalArgumentException("kit: seq");

        int unknown = 0, range = 0;
        Map<KitSignal, Double> v = new EnumMap<>(KitSignal.class);
        for (Map.Entry<String, Object> e : map(o.get("s")).entrySet()) {
            KitSignal s = KitSignal.byKey(e.getKey());
            if (s == null) { unknown++; continue; }
            Double d = number(e.getValue());
            if (d != null && (d < s.min || d > s.max || (s.bool() && d != 0 && d != 1))) { range++; d = null; }
            v.put(s, d);
        }

        List<Tyre> tyres = new ArrayList<>();
        for (Object x : list(o.get("pneus"))) {
            Map<String, Object> t = map(x);
            Object tid = t.get("id");
            if (!(tid instanceof String) || !((String) tid).matches("[0-9a-f]{4,12}")) { unknown++; continue; }
            Double kpa = number(t.get("kpa")), c = number(t.get("c")), b = number(t.get("pilha")), age = number(t.get("ha_ms"));
            if (kpa != null && (kpa < 0 || kpa > 700)) { range++; kpa = null; }
            if (c != null && (c < -40 || c > 125)) { range++; c = null; }
            if (b != null && (b < 0 || b > 100)) { range++; b = null; }
            if (tyres.size() < 8) tyres.add(new Tyre((String) tid, kpa, c, b, age == null || age < 0 ? 0 : age.longValue()));
        }

        List<Target> targets = null;
        if (o.get("alvos") instanceof List) {
            targets = new ArrayList<>();
            for (Object x : list(o.get("alvos"))) {
                List<Object> a = list(x);
                Object side = a.size() == 4 ? a.get(0) : null;
                Double m = a.size() == 4 ? number(a.get(1)) : null, k = a.size() == 4 ? number(a.get(2)) : null, g = a.size() == 4 ? number(a.get(3)) : null;
                boolean ok = ("e".equals(side) || "d".equals(side) || "f".equals(side)) && m != null && k != null && g != null
                        && m >= 0 && m <= 200 && Math.abs(k) <= 250 && Math.abs(g) <= 90;
                if (!ok) { range++; continue; }
                if (targets.size() < 16) targets.add(new Target(((String) side).charAt(0), m, k, g));
            }
        }

        Map<String, String> st = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, Object> e : map(o.get("rede")).entrySet())
            if (st.size() < 16 && e.getValue() != null) st.put(e.getKey(), clip(String.valueOf(e.getValue())));
        Object fw = o.get("fw");
        return new KitPacket(node, id, fw instanceof String ? clip((String) fw) : "", boot, seq, Boolean.TRUE.equals(o.get("sim")), v, tyres, targets,
                st, unknown, range);
    }

    private static String clip(String s) { return s.length() <= 24 ? s : s.substring(0, 24); }

    private static long integer(Map<String, Object> o, String k) {
        Object v = o.get(k);
        if (!(v instanceof Long)) throw new IllegalArgumentException("kit: " + k);
        return (Long) v;
    }

    private static String text(Map<String, Object> o, String k) {
        Object v = o.get(k);
        if (!(v instanceof String)) throw new IllegalArgumentException("kit: " + k);
        return (String) v;
    }

    static Double number(Object v) {
        if (!(v instanceof Number)) return null;
        double d = ((Number) v).doubleValue();
        return Double.isNaN(d) || Double.isInfinite(d) ? null : d;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object v) { return v instanceof Map ? (Map<String, Object>) v : Collections.<String, Object>emptyMap(); }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Object v) { return v instanceof List ? (List<Object>) v : Collections.emptyList(); }
}
