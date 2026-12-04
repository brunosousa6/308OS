package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Perfil versionado do veículo de referência (assets/vehicle/*.json, schema "308os.vehicle-profile/1"). Fonte única dos
 * parâmetros do carro (cilindrada, tanque, combustível, limiares de consumo): a UI e o modelo leem daqui, nada de
 * número Peugeot espalhado. Cada fato do JSON traz {@code source} e {@code confidence} (oficial / confirmado / provavel /
 * nao_verificado). Lógica pura (sem Android, exceto {@link #load(android.content.Context)}), testada na JVM com
 * {@link TwinJson}. Perfil ausente, ilegível ou fora do schema => {@link #fallback()} embutido (confiança "fallback"),
 * nunca exceção para a UI.
 */
public final class VehicleProfile {
    public static final String SCHEMA = "308os.vehicle-profile/1";
    public static final String ASSET = "vehicle/peugeot_308_t71_ec5_flex_br_2015.json";
    public static final String CONF_FALLBACK = "fallback";

    /** Valores de confiança aceitos no JSON. */
    private static final String[] CONFIDENCES = {"oficial", "confirmado", "provavel", "nao_verificado"};

    /** Um fato do perfil: valor (Double, String, Boolean ou null) + unidade + origem + confiança. */
    public static final class Fact {
        public final Object value;
        public final String unit, source, confidence;

        Fact(Object value, String unit, String source, String confidence) {
            this.value = value;
            this.unit = unit;
            this.source = source;
            this.confidence = confidence;
        }

        /** Número finito ou null. */
        public Double number() {
            return value instanceof Double && !((Double) value).isNaN() && !((Double) value).isInfinite() ? (Double) value : null;
        }
    }

    /** Item de lista (módulo ou PID OBD). */
    public static final class Item {
        public final String id, name, status, source, confidence;

        Item(String id, String name, String status, String source, String confidence) {
            this.id = id;
            this.name = name;
            this.status = status;
            this.source = source;
            this.confidence = confidence;
        }
    }

    /**
     * Chaves numéricas OBRIGATÓRIAS e seus valores embutidos (fallback). O perfil carregado precisa ter todas, finitas e
     * dentro de {@link #inBounds}; senão é rejeitado inteiro (o fallback vale).
     */
    private static final Map<String, Double> DEFAULTS = new LinkedHashMap<>();
    static {
        DEFAULTS.put("engine.displacement_cc", 1587.0);
        DEFAULTS.put("engine.cylinders", 4.0);
        DEFAULTS.put("tank.nominal_l", 60.0);
        DEFAULTS.put("fuel.gasoline_a.afr", 14.7);
        DEFAULTS.put("fuel.gasoline_a.density_g_per_l", 740.0);
        DEFAULTS.put("fuel.ethanol.afr", 9.0);
        DEFAULTS.put("fuel.ethanol.density_g_per_l", 789.0);
        DEFAULTS.put("fuel.preset.gasoline_pct", 30.0);
        DEFAULTS.put("fuel.preset.mix_pct", 65.0);
        DEFAULTS.put("fuel.preset.ethanol_pct", 100.0);
        DEFAULTS.put("consumption.idle_speed_max_kmh", 2.0);
        DEFAULTS.put("consumption.engine_running_rpm_min", 400.0);
        DEFAULTS.put("consumption.cutoff_rpm_min", 1300.0);
        DEFAULTS.put("consumption.cutoff_map_max_kpa", 25.0);
        DEFAULTS.put("consumption.cutoff_throttle_max_pct", 2.0);
        DEFAULTS.put("consumption.cutoff_decel_min_kmh", 1.0);
        DEFAULTS.put("speed_density.ve_base", 0.80);
        DEFAULTS.put("speed_density.ve_factor_min", 0.75);
        DEFAULTS.put("speed_density.ve_factor_max", 1.25);
        DEFAULTS.put("calibration.min_interval_km", 100.0);
        DEFAULTS.put("calibration.min_estimate_coverage", 0.6);
        DEFAULTS.put("limits.rpm_gauge_max", 7000.0);
        DEFAULTS.put("limits.coolant_warn_c", 105.0);
        DEFAULTS.put("limits.coolant_max_plausible_c", 150.0);
    }

    private static boolean inBounds(String key, double v) {
        switch (key) {
            case "engine.displacement_cc": return v >= 800 && v <= 4000;
            case "engine.cylinders": return v >= 1 && v <= 12;
            case "tank.nominal_l": return v >= 20 && v <= 120;
            case "fuel.gasoline_a.afr":
            case "fuel.ethanol.afr": return v >= 5 && v <= 20;
            case "fuel.gasoline_a.density_g_per_l":
            case "fuel.ethanol.density_g_per_l": return v >= 600 && v <= 900;
            case "fuel.preset.gasoline_pct":
            case "fuel.preset.mix_pct":
            case "fuel.preset.ethanol_pct": return v >= 0 && v <= 100;
            case "speed_density.ve_base": return v >= 0.5 && v <= 1.0;
            case "speed_density.ve_factor_min": return v >= 0.5 && v <= 1.0;
            case "speed_density.ve_factor_max": return v >= 1.0 && v <= 1.5;
            case "calibration.min_estimate_coverage": return v > 0 && v <= 1;
            default: return v > 0;
        }
    }

    private static volatile VehicleProfile current;
    private static volatile String loadError;

    private final String id;
    private final int version;
    private final boolean fallback;
    private final Map<String, Fact> facts;
    private final List<Item> modules, pids;

    private VehicleProfile(String id, int version, boolean fallback, Map<String, Fact> facts, List<Item> modules, List<Item> pids) {
        this.id = id;
        this.version = version;
        this.fallback = fallback;
        this.facts = facts;
        this.modules = modules;
        this.pids = pids;
    }

    /** Perfil embutido, só com as chaves obrigatórias; confiança "fallback" (não é fonte de verdade, só rede de segurança). */
    public static VehicleProfile fallback() {
        Map<String, Fact> f = new LinkedHashMap<>();
        for (Map.Entry<String, Double> e : DEFAULTS.entrySet())
            f.put(e.getKey(), new Fact(e.getValue(), null, "padrão embutido (perfil não carregado)", CONF_FALLBACK));
        return new VehicleProfile("fallback", 0, true, f, Collections.<Item>emptyList(), Collections.<Item>emptyList());
    }

    /** Perfil atual (nunca null): o carregado por {@link #load}, ou o fallback. */
    public static VehicleProfile get() {
        VehicleProfile p = current;
        if (p == null) {
            p = fallback();
            current = p;
        }
        return p;
    }

    /** Define o perfil atual (testes e {@link #load}). */
    static void set(VehicleProfile p) { current = p; }

    /** Motivo da última falha de carga (null = carregado ou ainda não tentado). */
    public static String loadError() { return loadError; }

    /** Lê o asset do app; qualquer falha mantém o fallback e registra o motivo. */
    public static void load(android.content.Context c) {
        try (java.io.InputStream in = c.getAssets().open(ASSET)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            current = parse(new String(out.toByteArray(), "UTF-8"));
            loadError = null;
        } catch (Exception e) {
            loadError = String.valueOf(e.getMessage());
            current = fallback();
        }
    }

    /** Valida e carrega o JSON; IllegalArgumentException com o motivo se inválido. */
    @SuppressWarnings("unchecked")
    public static VehicleProfile parse(String json) {
        Object root;
        try {
            root = TwinJson.parse(json);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("JSON do perfil inválido: " + e.getMessage());
        }
        if (!(root instanceof Map)) throw new IllegalArgumentException("raiz do perfil não é objeto");
        Map<String, Object> m = (Map<String, Object>) root;
        if (!SCHEMA.equals(m.get("schema"))) throw new IllegalArgumentException("schema inesperado: " + m.get("schema"));
        Object pid = m.get("profile_id"), ver = m.get("profile_version");
        if (!(pid instanceof String) || ((String) pid).isEmpty()) throw new IllegalArgumentException("profile_id ausente");
        if (!(ver instanceof Long) || (Long) ver < 1) throw new IllegalArgumentException("profile_version inválida");
        Map<String, Fact> facts = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : m.entrySet()) {
            if (e.getValue() instanceof Map) walk(e.getKey(), (Map<String, Object>) e.getValue(), facts);
        }
        for (Map.Entry<String, Double> d : DEFAULTS.entrySet()) {
            Fact f = facts.get(d.getKey());
            Double v = f == null ? null : f.number();
            if (v == null) throw new IllegalArgumentException("fato numérico obrigatório ausente: " + d.getKey());
            if (!inBounds(d.getKey(), v)) throw new IllegalArgumentException("fora da faixa: " + d.getKey() + "=" + v);
        }
        if (facts.get("speed_density.ve_factor_min").number() >= facts.get("speed_density.ve_factor_max").number())
            throw new IllegalArgumentException("ve_factor_min >= ve_factor_max");
        return new VehicleProfile((String) pid, ((Long) ver).intValue(), false, facts,
                items(m.get("modules"), "id", "modules"), items(m.get("obd_pids"), "pid", "obd_pids"));
    }

    private static String confOf(Map<String, Object> o, String where) {
        Object src = o.get("source"), conf = o.get("confidence");
        if (!(src instanceof String) || ((String) src).isEmpty()) throw new IllegalArgumentException("sem source: " + where);
        for (String c : CONFIDENCES) if (c.equals(conf)) return c;
        throw new IllegalArgumentException("confidence inválida em " + where + ": " + conf);
    }

    @SuppressWarnings("unchecked")
    private static void walk(String path, Map<String, Object> node, Map<String, Fact> out) {
        if (node.containsKey("value")) {   // folha: fato
            String conf = confOf(node, path);
            Object v = node.get("value");
            if (v instanceof Long) v = Double.valueOf((Long) v);
            if (v != null && !(v instanceof Double) && !(v instanceof String) && !(v instanceof Boolean))
                throw new IllegalArgumentException("tipo de valor inválido: " + path);
            Object u = node.get("unit");
            out.put(path, new Fact(v, u instanceof String ? (String) u : null, (String) node.get("source"), conf));
            return;
        }
        for (Map.Entry<String, Object> e : node.entrySet()) {
            if (e.getValue() instanceof Map) walk(path + "." + e.getKey(), (Map<String, Object>) e.getValue(), out);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Item> items(Object o, String idKey, String where) {
        List<Item> out = new ArrayList<>();
        if (o == null) return Collections.unmodifiableList(out);
        if (!(o instanceof List)) throw new IllegalArgumentException(where + " não é lista");
        for (Object x : (List<Object>) o) {
            if (!(x instanceof Map)) throw new IllegalArgumentException(where + ": item inválido");
            Map<String, Object> it = (Map<String, Object>) x;
            Object id = it.get(idKey), name = it.get("name"), st = it.get("status");
            if (!(id instanceof String) || !(name instanceof String) || !(st instanceof String))
                throw new IllegalArgumentException(where + ": item sem " + idKey + "/name/status");
            out.add(new Item((String) id, (String) name, (String) st, (String) it.get("source"), confOf(it, where + "." + id)));
        }
        return Collections.unmodifiableList(out);
    }

    // ---- acesso

    public String id() { return id; }

    public int version() { return version; }

    public boolean isFallback() { return fallback; }

    public Fact fact(String path) { return facts.get(path); }

    /** Valor numérico do fato; chave obrigatória conhecida cai no valor embutido, qualquer outra ausente é erro de programação. */
    public double num(String path) {
        Fact f = facts.get(path);
        Double v = f == null ? null : f.number();
        if (v != null) return v;
        Double d = DEFAULTS.get(path);
        if (d == null) throw new IllegalArgumentException("chave desconhecida: " + path);
        return d;
    }

    /** Número opcional: o valor do fato ou {@code def} quando ausente/nulo (fatos que não são obrigatórios no perfil). */
    public double numOr(String path, double def) {
        Fact f = facts.get(path);
        Double v = f == null ? null : f.number();
        return v == null ? def : v;
    }

    /** Número opcional sem padrão: null quando ausente (ex.: intervalo de manutenção que o perfil não traz). */
    public Double numOrNull(String path) {
        Fact f = facts.get(path);
        return f == null ? null : f.number();
    }

    /** Booleano opcional; ausente ou de outro tipo = {@code def} (um sinal sem declaração NUNCA vale como validado). */
    public boolean bool(String path, boolean def) {
        Fact f = facts.get(path);
        return f != null && f.value instanceof Boolean ? (Boolean) f.value : def;
    }

    /** Texto opcional; ausente ou de outro tipo = {@code def}. */
    public String str(String path, String def) {
        Fact f = facts.get(path);
        return f != null && f.value instanceof String ? (String) f.value : def;
    }

    /** "oficial" / "confirmado" / "provavel" / "nao_verificado" / "fallback" ("nao_verificado" se o fato não existe). */
    public String confidence(String path) {
        Fact f = facts.get(path);
        return f == null ? "nao_verificado" : f.confidence;
    }

    public List<Item> modules() { return modules; }

    public List<Item> obdPids() { return pids; }

    /** PIDs OBD (valor numérico) com o status dado no perfil (ex.: "nunca_responde"). */
    public List<Integer> pidsWithStatus(String status) {
        List<Integer> out = new ArrayList<>();
        for (Item it : pids) {
            if (!status.equals(it.status)) continue;
            try {
                out.add(Integer.decode(it.id));
            } catch (NumberFormatException ignore) {
                // id fora do formato 0x..: ignorado
            }
        }
        return out;
    }

    // ---- atalhos usados pelo app

    public int displacementCc() { return (int) Math.round(num("engine.displacement_cc")); }

    public double tankL() { return num("tank.nominal_l"); }

    /** "1.6 (1587 cm³)": rótulo do botão de motor em Ajustes. */
    public String displacementLabel() {
        return String.format(java.util.Locale.US, "%.1f", displacementCc() / 1000.0) + " (" + displacementCc() + " cm³)";
    }

    private static double clampPct(double pct) { return Double.isNaN(pct) ? 0 : Math.max(0, Math.min(100, pct)); }

    /** Densidade (g/L) da mistura com {@code ethanolPct} % de etanol em volume (linear por volume). */
    public double fuelDensity(double ethanolPct) {
        double e = clampPct(ethanolPct) / 100.0;
        return (1 - e) * num("fuel.gasoline_a.density_g_per_l") + e * num("fuel.ethanol.density_g_per_l");
    }

    /**
     * AFR estequiométrico (kg ar/kg combustível) da mistura: a fração em volume vira fração em massa pela densidade e o
     * ar necessário é a soma ponderada por massa (não linear por volume). 0 % = gasolina A pura (premissa de projeto).
     */
    public double fuelAfr(double ethanolPct) {
        double e = clampPct(ethanolPct) / 100.0;
        double mg = (1 - e) * num("fuel.gasoline_a.density_g_per_l"), me = e * num("fuel.ethanol.density_g_per_l");
        double w = me / (mg + me);
        return (1 - w) * num("fuel.gasoline_a.afr") + w * num("fuel.ethanol.afr");
    }
}
