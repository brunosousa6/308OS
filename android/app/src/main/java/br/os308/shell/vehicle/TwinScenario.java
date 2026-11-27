package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Digital Twin — cenário `308os.twin-scenario/1` e motor de replay determinístico (SIMULADO, somente leitura).
 * Porta de toolkit/twin.py: o MESMO simulation/twin/expected.json é verificado nos dois (TwinParityTest / tests/test_twin.py).
 *
 * Semântica por sinal em state(t): no_data (nunca recebido) / unavailable (fonte declarou sem valor) /
 * stale (último valor mais velho que stale_ms; o valor é mantido mas marcado) / valid (inclusive ZERO).
 * O estado exposto é SEMPRE simulated (replay nunca é dado real ao vivo). `origin: "nwd"` é só um rótulo sintético.
 * Ordem de checagem dos eventos: bad_event, bad_t, unknown_signal, bad_state, bad_origin, bad_quality, bad_unit,
 * bad_type, out_of_range, out_of_order.
 */
public final class TwinScenario {
    public static final String SCHEMA = "308os.twin-scenario/1";
    public static final String SOURCE = "twin_replay";
    static final List<String> ORIGINS = Arrays.asList("simulated", "replay", "obd", "nwd");
    static final List<String> QUALITIES = Arrays.asList("good", "estimated", "suspect");
    static final List<String> STATES = Arrays.asList("valid", "unavailable");
    static final List<String> TYPES = Arrays.asList("float", "bool", "enum");
    static final String[] CHANNELS = {"media_volume", "projection"};
    static final List<String> PROJECTION = Arrays.asList("disconnected", "connecting", "connected");
    static final long DEFAULT_STALE_MS = 3000;   // vehicle_api.json rules.staleness_ms

    public static final class Reject {
        public final String list;
        public final int index;
        public final String reason;

        Reject(String list, int index, String reason) {
            this.list = list;
            this.index = index;
            this.reason = reason;
        }

        @Override public String toString() { return list + "[" + index + "]=" + reason; }
    }

    static final class Decl {
        String type, unit;
        long staleMs;
        double min, max;
        List<String> values;
    }

    static final class Ev {
        final long t;
        final boolean unavailable;
        final Object value;      // Double | Boolean | String | null
        final String origin, quality;

        Ev(long t, boolean unavailable, Object value, String origin, String quality) {
            this.t = t;
            this.unavailable = unavailable;
            this.value = value;
            this.origin = origin;
            this.quality = quality;
        }
    }

    /** Estado de um sinal em um instante. ageMs = -1 quando nunca recebido. */
    public static final class Sig {
        public final String status;      // valid | stale | unavailable | no_data
        public final Object value;       // Double | Boolean | String; null salvo valid/stale
        public final String unit, origin, quality;
        public final long ageMs;

        Sig(String status, Object value, String unit, String origin, String quality, long ageMs) {
            this.status = status;
            this.value = value;
            this.unit = unit;
            this.origin = origin;
            this.quality = quality;
            this.ageMs = ageMs;
        }

        public boolean valid() { return "valid".equals(status); }
        public Double num() { return value instanceof Double ? (Double) value : null; }
        public Boolean bool() { return value instanceof Boolean ? (Boolean) value : null; }
    }

    public static final class State {
        public final long tMs;
        public final boolean simulated = true;   // fixo: replay nunca é real
        public final Map<String, Sig> signals = new LinkedHashMap<>();
        public String steeringKey;               // última tecla do volante aceita (evento), ou null

        State(long tMs) { this.tMs = tMs; }
    }

    public static final class Adj {
        public final Object value;   // Long (media_volume) | String (projection)
        public final long tMs;

        Adj(Object value, long tMs) {
            this.value = value;
            this.tMs = tMs;
        }
    }

    /** OPEN/CLOSED SOMENTE com evidência válida (status valid e booleano); stale/unavailable/no_data/ausente = UNKNOWN. */
    public static String doorState(Sig sig) {
        if (sig == null || !sig.valid() || sig.bool() == null) return "UNKNOWN";
        return sig.bool() ? "OPEN" : "CLOSED";
    }

    public final String id;
    public final String description;
    public final long durationMs;
    public final List<Reject> rejects = new ArrayList<>();
    private final Map<String, Decl> decl = new LinkedHashMap<>();
    private final Map<String, List<Ev>> ev = new LinkedHashMap<>();
    private final Map<String, long[]> tt = new LinkedHashMap<>();
    private final Map<String, List<Ev>> adj = new LinkedHashMap<>();
    private final Map<String, long[]> adjT = new LinkedHashMap<>();

    public static TwinScenario parse(String text) {
        Object doc = TwinJson.parse(text);
        if (!(doc instanceof Map)) throw new TwinException("cenário deve ser um objeto JSON");
        @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) doc;
        return new TwinScenario(m);
    }

    private static Object get(Map<String, Object> m, String k, Object dflt) { return m.containsKey(k) ? m.get(k) : dflt; }

    private static boolean isInt(Object o) { return o instanceof Long; }

    private static boolean isNum(Object o) {
        if (o instanceof Long) return true;
        return o instanceof Double && !((Double) o).isNaN() && !((Double) o).isInfinite();
    }

    private static double dbl(Object o) { return ((Number) o).doubleValue(); }

    @SuppressWarnings("unchecked")
    private TwinScenario(Map<String, Object> doc) {
        if (!SCHEMA.equals(doc.get("schema"))) throw new TwinException("schema esperado " + SCHEMA);
        if (doc.containsKey("simulated") && !Boolean.TRUE.equals(doc.get("simulated")))
            throw new TwinException("cenário não pode declarar simulated:false (replay nunca é dado real)");
        Object o = doc.get("id");
        id = o instanceof String ? (String) o : "unnamed";
        o = doc.get("description");
        description = o instanceof String ? (String) o : "";
        Object ds = get(doc, "stale_timeout_ms", DEFAULT_STALE_MS);
        if (!isInt(ds) || (Long) ds <= 0) throw new TwinException("stale_timeout_ms inválido");
        long staleDefault = (Long) ds;
        Object od = get(doc, "origin", "simulated");
        if (!(od instanceof String) || !ORIGINS.contains(od)) throw new TwinException("origin padrão inválido");
        String defaultOrigin = (String) od;
        Object sigs = doc.get("signals"), evs = doc.get("events");
        if (!(sigs instanceof Map) || ((Map<String, Object>) sigs).isEmpty()) throw new TwinException("signals ausente");
        if (!(evs instanceof List)) throw new TwinException("events ausente");
        Object ad = get(doc, "adjacent_events", new ArrayList<Object>());
        if (!(ad instanceof List)) throw new TwinException("adjacent_events inválido");
        for (Map.Entry<String, Object> e : ((Map<String, Object>) sigs).entrySet())
            decl.put(e.getKey(), parseDecl(e.getKey(), e.getValue(), staleDefault));
        for (String ch : CHANNELS) adj.put(ch, new ArrayList<Ev>());

        long hw = 0;
        List<Object> el = (List<Object>) evs;
        for (int i = 0; i < el.size(); i++) {
            Object e = el.get(i);
            String r = check(e, hw);
            if (r != null) {
                rejects.add(new Reject("events", i, r));
                continue;
            }
            Map<String, Object> m = (Map<String, Object>) e;
            hw = (Long) m.get("t_ms");
            String sid = (String) m.get("signal");
            boolean un = "unavailable".equals(get(m, "state", "valid"));
            Object v = null;
            if (!un) {
                v = m.get("value");
                if (v instanceof Long) v = ((Long) v).doubleValue();
            }
            List<Ev> l = ev.get(sid);
            if (l == null) ev.put(sid, l = new ArrayList<>());
            l.add(new Ev(hw, un, v, (String) get(m, "origin", defaultOrigin), (String) get(m, "quality", "good")));
        }
        for (Map.Entry<String, List<Ev>> e : ev.entrySet()) {
            long[] a = new long[e.getValue().size()];
            for (int k = 0; k < a.length; k++) a[k] = e.getValue().get(k).t;
            tt.put(e.getKey(), a);
        }
        hw = 0;
        List<Object> al = (List<Object>) ad;
        for (int i = 0; i < al.size(); i++) {
            Object e = al.get(i);
            String r = checkAdj(e, hw);
            if (r != null) {
                rejects.add(new Reject("adjacent_events", i, r));
                continue;
            }
            Map<String, Object> m = (Map<String, Object>) e;
            hw = (Long) m.get("t_ms");
            adj.get((String) m.get("channel")).add(new Ev(hw, false, m.get("value"), (String) get(m, "origin", defaultOrigin), "good"));
        }
        for (String ch : CHANNELS) {
            List<Ev> l = adj.get(ch);
            long[] a = new long[l.size()];
            for (int k = 0; k < a.length; k++) a[k] = l.get(k).t;
            adjT.put(ch, a);
        }
        long last = 0;
        for (long[] a : tt.values()) last = Math.max(last, a[a.length - 1]);
        for (long[] a : adjT.values()) if (a.length > 0) last = Math.max(last, a[a.length - 1]);
        Object dm = get(doc, "duration_ms", last);
        if (!isInt(dm) || (Long) dm < 0) throw new TwinException("duration_ms inválido");
        durationMs = Math.max((Long) dm, last);
    }

    @SuppressWarnings("unchecked")
    private static Decl parseDecl(String sid, Object o, long staleDefault) {
        if (!(o instanceof Map)) throw new TwinException("declaração inválida do sinal " + sid);
        Map<String, Object> d = (Map<String, Object>) o;
        Object type = d.get("type"), unit = get(d, "unit", "");
        if (!(type instanceof String) || !TYPES.contains(type) || !(unit instanceof String))
            throw new TwinException("declaração inválida do sinal " + sid);
        Decl out = new Decl();
        out.type = (String) type;
        out.unit = (String) unit;
        Object st = get(d, "stale_ms", staleDefault);
        if (!isInt(st) || (Long) st <= 0) throw new TwinException("stale_ms inválido em " + sid);
        out.staleMs = (Long) st;
        if ("float".equals(out.type)) {
            if (!isNum(d.get("min")) || !isNum(d.get("max"))) throw new TwinException(sid + ": float exige min/max numéricos");
            out.min = dbl(d.get("min"));
            out.max = dbl(d.get("max"));
        }
        if ("enum".equals(out.type)) {
            Object vals = d.get("values");
            if (!(vals instanceof List) || ((List<?>) vals).isEmpty()) throw new TwinException(sid + ": enum exige values");
            out.values = new ArrayList<>();
            for (Object x : (List<?>) vals) {
                if (!(x instanceof String)) throw new TwinException(sid + ": enum exige values");
                out.values.add((String) x);
            }
        }
        return out;
    }

    /** null = aceito; senão o código de rejeição (mesma ordem de toolkit/twin.py). */
    @SuppressWarnings("unchecked")
    private String check(Object eo, long hw) {
        if (!(eo instanceof Map)) return "bad_event";
        Map<String, Object> e = (Map<String, Object>) eo;
        if (!e.containsKey("t_ms") || !e.containsKey("signal")) return "bad_event";
        Object t = e.get("t_ms");
        if (!isInt(t) || (Long) t < 0) return "bad_t";
        Object sid = e.get("signal");
        Decl d = sid instanceof String ? decl.get(sid) : null;
        if (d == null) return "unknown_signal";
        Object st = get(e, "state", "valid");
        if (!(st instanceof String) || !STATES.contains(st)) return "bad_state";
        if ("unavailable".equals(st) && (e.get("value") != null || "enum".equals(d.type))) return "bad_state";
        Object origin = get(e, "origin", "simulated");
        if (!(origin instanceof String) || !ORIGINS.contains(origin)) return "bad_origin";
        Object q = get(e, "quality", "good");
        if (!(q instanceof String) || !QUALITIES.contains(q)) return "bad_quality";
        if (e.containsKey("unit") && !d.unit.equals(e.get("unit"))) return "bad_unit";
        if ("valid".equals(st)) {
            Object v = e.get("value");
            if ("float".equals(d.type)) {
                if (!isNum(v)) return "bad_type";
                double x = dbl(v);
                if (x < d.min || x > d.max) return "out_of_range";
            } else if ("bool".equals(d.type)) {
                if (!(v instanceof Boolean)) return "bad_type";
            } else {
                if (!(v instanceof String)) return "bad_type";
                if (!d.values.contains(v)) return "out_of_range";
            }
        }
        if ((Long) t < hw) return "out_of_order";
        return null;
    }

    @SuppressWarnings("unchecked")
    private String checkAdj(Object eo, long hw) {
        if (!(eo instanceof Map)) return "bad_event";
        Map<String, Object> e = (Map<String, Object>) eo;
        if (!e.containsKey("t_ms") || !e.containsKey("channel")) return "bad_event";
        Object t = e.get("t_ms");
        if (!isInt(t) || (Long) t < 0) return "bad_t";
        Object ch = e.get("channel");
        if (!(ch instanceof String) || !adj.containsKey(ch)) return "unknown_signal";
        Object origin = get(e, "origin", "simulated");
        if (!(origin instanceof String) || !ORIGINS.contains(origin)) return "bad_origin";
        Object v = e.get("value");
        if ("media_volume".equals(ch)) {
            if (!isInt(v)) return "bad_type";
            if ((Long) v < 0 || (Long) v > 100) return "out_of_range";
        } else {
            if (!(v instanceof String)) return "bad_type";
            if (!PROJECTION.contains(v)) return "out_of_range";
        }
        if ((Long) t < hw) return "out_of_order";
        return null;
    }

    /** Índice do último evento com t <= tMs, ou -1 (equivalente a bisect_right - 1). */
    private static int idx(long[] a, long tMs) {
        int lo = 0, hi = a.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (a[mid] <= tMs) lo = mid + 1; else hi = mid;
        }
        return lo - 1;
    }

    public List<String> signalIds() { return Collections.unmodifiableList(new ArrayList<>(decl.keySet())); }

    /** Estado em tMs (relativo ao início). Função pura de tMs. */
    public State state(long tMs) {
        State st = new State(tMs);
        for (Map.Entry<String, Decl> e : decl.entrySet()) {
            String sid = e.getKey();
            if ("steering_key".equals(sid)) continue;
            Decl d = e.getValue();
            long[] a = tt.get(sid);
            int k = a == null ? -1 : idx(a, tMs);
            if (k < 0) {
                st.signals.put(sid, new Sig("no_data", null, d.unit, null, null, -1));
                continue;
            }
            Ev v = ev.get(sid).get(k);
            long age = tMs - v.t;
            String status;
            Object val = v.value;
            if (v.unavailable) { status = "unavailable"; val = null; }
            else if (age > d.staleMs) status = "stale";
            else status = "valid";
            st.signals.put(sid, new Sig(status, val, d.unit, v.origin, v.quality, age));
        }
        long[] a = tt.get("steering_key");
        if (a != null) {
            int k = idx(a, tMs);
            if (k >= 0) st.steeringKey = (String) ev.get("steering_key").get(k).value;
        }
        return st;
    }

    /** Canal adjacente (volume/projeção), SEPARADO da telemetria. Valor null = nenhum evento ainda. */
    public Map<String, Adj> adjacent(long tMs) {
        Map<String, Adj> out = new LinkedHashMap<>();
        for (String ch : CHANNELS) {
            long[] a = adjT.get(ch);
            int k = idx(a, tMs);
            out.put(ch, k < 0 ? null : new Adj(adj.get(ch).get(k).value, a[k]));
        }
        return out;
    }
}
