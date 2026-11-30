package br.os308.nwdsim.sim;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Roteiro de replay SINTÉTICO (JSON em assets): lista de quadros-chave {@code {"t": segundos, "set": {chave: valor}}}.
 * Chaves = ids de {@link SimState}; booleanos podem ser true/false. Entre quadros-chave, as chaves de {@link #LERP} são
 * interpoladas linearmente; as demais mantêm o último valor (degrau). O roteiro deve declarar {@code "synthetic": true}.
 */
public final class ReplayScript {
    /** Chaves contínuas (interpoladas). */
    private static final String[] LERP = {"speed", "rpm", "coolant", "water", "outside", "battery", "odo", "range", "trip_a",
        "trip_b", "inst_oil", "avg_oil", "avg_speed"};

    public final String name;
    public final boolean loop;
    private final double[] t;
    private final List<Map<String, Double>> sets;

    private ReplayScript(String name, boolean loop, double[] t, List<Map<String, Double>> sets) {
        this.name = name;
        this.loop = loop;
        this.t = t;
        this.sets = sets;
    }

    private static boolean isLerp(String k) {
        for (String x : LERP) if (x.equals(k)) return true;
        return false;
    }

    @SuppressWarnings("unchecked")
    public static ReplayScript parse(String json) {
        Object root = MiniJson.parse(json);
        if (!(root instanceof Map)) throw new IllegalArgumentException("roteiro: objeto esperado");
        Map<String, Object> m = (Map<String, Object>) root;
        if (!Boolean.TRUE.equals(m.get("synthetic"))) throw new IllegalArgumentException("roteiro precisa declarar synthetic=true");
        Object kf = m.get("keyframes");
        if (!(kf instanceof List) || ((List<Object>) kf).isEmpty()) throw new IllegalArgumentException("roteiro sem keyframes");
        List<Object> l = (List<Object>) kf;
        double[] t = new double[l.size()];
        List<Map<String, Double>> sets = new ArrayList<>();
        double prev = -1;
        for (int i = 0; i < l.size(); i++) {
            Object o = l.get(i);
            if (!(o instanceof Map)) throw new IllegalArgumentException("keyframe " + i + " inválido");
            Map<String, Object> k = (Map<String, Object>) o;
            if (!(k.get("t") instanceof Double)) throw new IllegalArgumentException("keyframe " + i + " sem t");
            t[i] = ((Double) k.get("t")).doubleValue();
            if (t[i] < 0 || t[i] <= prev && i > 0) throw new IllegalArgumentException("t não crescente no keyframe " + i);
            prev = t[i];
            Object so = k.get("set");
            if (!(so instanceof Map)) throw new IllegalArgumentException("keyframe " + i + " sem set");
            Map<String, Double> set = new LinkedHashMap<>();
            for (Map.Entry<String, Object> e : ((Map<String, Object>) so).entrySet()) {
                if (SimState.indexOf(e.getKey()) < 0) throw new IllegalArgumentException("chave desconhecida: " + e.getKey());
                Object v = e.getValue();
                if (v instanceof Boolean) set.put(e.getKey(), Double.valueOf(((Boolean) v) ? 1 : 0));
                else if (v instanceof Double) set.put(e.getKey(), (Double) v);
                else throw new IllegalArgumentException("valor inválido em " + e.getKey());
            }
            sets.add(set);
        }
        Object nm = m.get("name");
        return new ReplayScript(nm instanceof String ? (String) nm : "roteiro", Boolean.TRUE.equals(m.get("loop")), t, sets);
    }

    public double duration() { return t[t.length - 1]; }

    public int keyframes() { return t.length; }

    /** Valores no instante {@code sec} (só chaves já definidas por algum quadro-chave até esse instante). */
    public Map<String, Double> at(double sec) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (SimState.Def d : SimState.DEFS) {
            int prev = -1, next = -1;
            for (int i = 0; i < t.length; i++) {
                if (!sets.get(i).containsKey(d.id)) continue;
                if (t[i] <= sec) prev = i;
                else { next = i; break; }
            }
            if (prev < 0) continue;
            double a = sets.get(prev).get(d.id).doubleValue();
            if (next >= 0 && isLerp(d.id)) {
                double b = sets.get(next).get(d.id).doubleValue();
                double f = (sec - t[prev]) / (t[next] - t[prev]);
                a = a + (b - a) * f;
            }
            out.put(d.id, Double.valueOf(a));
        }
        return out;
    }
}
