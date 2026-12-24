package br.os308.shell.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import br.os308.shell.vehicle.TwinJson;

/**
 * Tema editável do 308 Shell (`schema: "308os.theme/1"`). Java puro (testável em JVM; usa o parser estrito TwinJson).
 * Regras: parse NUNCA lança e NUNCA devolve valor inválido: campo ausente/inválido → padrão daquele campo, números
 * limitados à faixa, listas sem id desconhecido/duplicado. Cores: "#RRGGBB" ou "#AARRGGBB" (ordem ARGB do Android).
 * Invariantes que o tema não pode quebrar: rótulo de simulação nunca vazio, ao menos 1 aba, 4 métricas no hero,
 * Ajustes sempre acessível (engrenagem fixa na barra superior, fora da lista de abas).
 */
public final class ThemeSpec {
    public static final String SCHEMA = "308os.theme/1";

    public static final String[] COLOR_KEYS = {"bg_top", "bg_bottom", "card", "border", "text", "text_dim", "accent", "accent_text", "warn", "ok", "bad", "glow", "bar"};
    public static final String[] TAB_IDS = {"home", "history", "nav", "music", "trip", "apps", "auto", "eq", "diag", "settings"};
    public static final String[] HOME_CARDS = {"nav", "media", "auto"};
    public static final String[] SPLIT_CARDS = {"map", "media", "car"};
    public static final String[] METRICS = {"speed", "range", "fuel", "coolant", "consumption_avg", "trip", "battery", "odometer", "rpm", "outside_temp", "mytrip_avg"};
    public static final String[] DOORS = {"driver", "passenger", "rear_left", "rear_right", "trunk", "hood"};
    public static final String[] TEXT_KEYS = {"brand", "home_title", "car_title", "split_title", "sim_label"};
    public static final int MAX_TABS = 6;
    /** Layout da Início: "classic" (padrão, Home atual) ou "cockpit_v2" (UI03/UI01). JSON antigo sem o campo = classic. */
    public static final String LAYOUT_CLASSIC = "classic", LAYOUT_V2 = "cockpit_v2";
    /** Destinos do dock no Cockpit V2 (spec: Início | Carro | Navegação | Mídia | Apps); o Clássico segue {@link #tabs}. */
    public static final String[] V2_TABS = {"home", "trip", "nav", "music", "apps"};

    public String name = "Padrão";
    public String layout = LAYOUT_CLASSIC;
    /** Revisão do visual do Cockpit V2 gravada no JSON ({@code v2_rev}); 2 = cockpit escuro (2026-12-11). */
    public int v2Rev = 0;
    public static final int V2_REV = 2;
    public final Map<String, Integer> night = new LinkedHashMap<>();
    public final Map<String, Integer> day = new LinkedHashMap<>();
    public int radiusDp = 18;
    public float borderDp = 1f, glow = 0.6f, fontScale = 1f;
    public final Map<String, String> texts = new LinkedHashMap<>();
    public final List<String> tabs = new ArrayList<>();
    public final List<String> homeCards = new ArrayList<>();
    public final List<String> splitCards = new ArrayList<>();
    public final List<String> heroMetrics = new ArrayList<>();
    /** Pontos normalizados (0..1, relativos à caixa do carro) do callout por porta. */
    public final Map<String, float[]> points = new LinkedHashMap<>();
    /** Linha da soleira (x1,y1,x2,y2) normalizada, relativa à caixa do carro, por porta (opcional). */
    public final Map<String, float[]> sill = new LinkedHashMap<>();
    /** Caixa delimitadora do carro em cada foto (l,t,r,b normalizados) para alinhar os quadros. */
    public float[] closedBox = {0.02f, 0.02f, 0.98f, 0.97f}, openBox = {0.02f, 0.03f, 0.98f, 0.98f};
    // leão no topo ligado por padrão (pedido do usuário em campo, 2026-12-04); sem pacote de marca não aparece nada
    public boolean logoTopbar = true, logoBoot = true, logoAbout = true, logoHome = false;
    /** Problemas achados no parse (só informativo para o editor/testes). */
    public final List<String> problems = new ArrayList<>();

    private ThemeSpec() {}

    // ------------------------------------------------------------------ padrão
    public static ThemeSpec defaults() {
        ThemeSpec t = new ThemeSpec();
        String[] n = {"#0B1220", "#04070C", "#9E182231", "#33FFFFFF", "#F2F5FA", "#9AA7B8", "#2EA8FF", "#0B1220", "#FFA21A", "#37D39A", "#FF7478", "#2EA8FF", "#CC0A1018"};
        String[] d = {"#EAF0F7", "#C9D5E4", "#CCFFFFFF", "#33000000", "#0E1116", "#4D5664", "#084DBF", "#FFFFFF", "#7D4800", "#08623C", "#A41E1E", "#0B63F6", "#E6FFFFFF"};
        for (int i = 0; i < COLOR_KEYS.length; i++) {
            t.night.put(COLOR_KEYS[i], parseColor(n[i]));
            t.day.put(COLOR_KEYS[i], parseColor(d[i]));
        }
        t.texts.put("brand", "308 OS");
        t.texts.put("home_title", "Meu 308");
        t.texts.put("car_title", "Veículo");
        t.texts.put("split_title", "Tela dividida");
        t.texts.put("sim_label", "Simulação");
        t.tabs.addAll(Arrays.asList("home", "history", "nav", "music", "trip"));
        t.homeCards.addAll(Arrays.asList(HOME_CARDS));
        t.splitCards.addAll(Arrays.asList(SPLIT_CARDS));
        t.heroMetrics.addAll(Arrays.asList("speed", "range", "mytrip_avg", "coolant"));   // emulador aprovado 2026-12-06: "Média viagem" (Minha viagem), não o nível
        t.points.put("driver", new float[] {0.68f, 0.45f});
        t.points.put("passenger", new float[] {0.80f, 0.45f});
        t.points.put("rear_left", new float[] {0.80f, 0.50f});
        t.points.put("rear_right", new float[] {0.88f, 0.40f});
        t.points.put("trunk", new float[] {0.93f, 0.35f});
        t.points.put("hood", new float[] {0.30f, 0.40f});
        t.sill.put("driver", new float[] {0.60f, 0.80f, 0.78f, 0.79f});
        return t;
    }

    public ThemeSpec copy() {
        ThemeSpec t = parse(toJson());
        t.problems.clear();
        return t;
    }

    /** Presets de aparência (aplicam só destaque/brilho sobre o padrão). */
    public static final String PRESET_V2 = "Cockpit V2";
    public static final String[] PRESETS = {"Padrão", "Âmbar", "Verde", "Grafite", PRESET_V2};

    public static ThemeSpec preset(String name) {
        if (PRESET_V2.equals(name)) return cockpitV2();
        ThemeSpec t = defaults();
        int accent;
        if ("Âmbar".equals(name)) accent = 0xFFFFB020;
        else if ("Verde".equals(name)) accent = 0xFF2ED47A;
        else if ("Grafite".equals(name)) accent = 0xFF8FA3BF;
        else return t;
        t.name = name;
        t.night.put("accent", accent);
        t.night.put("accent_text", bestTextOn(accent));
        t.night.put("glow", accent);
        int dayAccent = accent;   // C10: escurece até >= 4,5:1 contra a pior superfície clara (fundo inferior com faixa), como as notas de PID/origem
        for (int i = 0; i < 4 && contrast(dayAccent, 0xFFC1CDDB) < 4.5; i++) dayAccent = darken(dayAccent);
        t.day.put("accent", dayAccent);
        t.day.put("accent_text", bestTextOn(dayAccent));
        t.day.put("glow", darken(accent));
        return t;
    }

    /**
     * Preset Cockpit V2 "cockpit escuro" (pedido do usuário 2026-12-11): azul-marinho #0E1A2E -> #080F1D, cartões = branco a 8% SEM contorno
     * (border_dp 0), texto #EAF0FA (~92% branco), secundário #9FB2CE (~60%), acento #5CA2FF (texto/botão/anel) e brilho #3D8BFF, ok #3DDC97,
     * alerta #FFB020, erro #FF7B80, dock #F00E1829. Dia = noite (cockpit sempre escuro; o usuário edita os dois). Desvio medido: o azul
     * #3D8BFF puro dá 4,1:1 como TEXTO sobre o cartão clareado + halo, então o acento de texto é #5CA2FF (4,68:1, pior superfície) e o #3D8BFF
     * fica como brilho (glow). Texto do botão sobre o acento: #07101E (7,3:1; branco daria 2,6:1). Só cores e forma: abas, métricas e textos
     * do tema anterior não são tocados (o dock V2 usa {@link #V2_TABS}).
     */
    public static ThemeSpec cockpitV2() {
        ThemeSpec t = defaults();
        t.name = PRESET_V2;
        t.layout = LAYOUT_V2;
        t.v2Rev = V2_REV;
        String[] n = {"#0E1A2E", "#080F1D", "#14FFFFFF", "#1FFFFFFF", "#EAF0FA", "#9FB2CE", "#5CA2FF", "#07101E", "#FFB020", "#3DDC97", "#FF7B80", "#3D8BFF", "#F00E1829"};
        for (int i = 0; i < COLOR_KEYS.length; i++) {
            t.night.put(COLOR_KEYS[i], parseColor(n[i]));
            t.day.put(COLOR_KEYS[i], parseColor(n[i]));
        }
        t.radiusDp = 18;
        t.borderDp = 0f;   // cartões sem contorno (só o preenchimento translúcido)
        t.glow = 0.35f;    // sem neon excessivo
        return t;
    }

    /** Cores do cockpit, na ordem da tela; a primeira é a original. */
    public static final String[] COCKPIT_COLORS = {"Azul", "Âmbar", "Turquesa", "Gelo"};
    private static final String[] TINT_KEYS = {"bg_top", "bg_bottom", "text", "text_dim", "accent", "accent_text", "warn", "glow", "bar"};
    private static final String[][] TINTS = {
            {"#0E1A2E", "#080F1D", "#EAF0FA", "#9FB2CE", "#5CA2FF", "#07101E", "#FFB020", "#3D8BFF", "#F00E1829"},
            // no âmbar o alerta vai para laranja-avermelhado: com o #FFB020 original ele seria igual ao destaque
            {"#1E1810", "#0D0A06", "#FAF3E8", "#C9B89C", "#FFB020", "#1A1002", "#FF7F45", "#FF9A1F", "#F0181209"},
            {"#0C2024", "#061114", "#E8F7F8", "#9AC0C4", "#35D0D6", "#04191B", "#FFB020", "#1FB5BC", "#F00B1B1E"},
            {"#191D23", "#0B0D11", "#F2F5F9", "#AAB4C2", "#CBD8EA", "#10151C", "#FFB020", "#9FB4D0", "#F0151920"}};

    /**
     * Troca só as cores do cockpit neste tema: layout, forma, abas, textos e {@code v2_rev} ficam como estão. Dia = noite, como no preset
     * (o cockpit é sempre escuro). Nome desconhecido = nada muda.
     */
    public void tintCockpit(String color) {
        int i = Arrays.asList(COCKPIT_COLORS).indexOf(color);
        if (i < 0) return;
        for (int k = 0; k < TINT_KEYS.length; k++) {
            night.put(TINT_KEYS[k], parseColor(TINTS[i][k]));
            day.put(TINT_KEYS[k], parseColor(TINTS[i][k]));
        }
    }

    /** Dia e noite têm cores diferentes? No cockpit de fábrica são iguais, e a escolha Dia/Noite não teria efeito. */
    public boolean hasDayLook() { return !day.equals(night); }

    /** Cor do cockpit em uso, pelo destaque; null = cor própria do usuário. */
    public String cockpitColor() {
        for (int i = 0; i < TINTS.length; i++) if (parseColor(TINTS[i][4]).equals(night.get("accent"))) return COCKPIT_COLORS[i];
        return null;
    }

    /** Amostra (destaque) de uma cor do cockpit. */
    public static int cockpitSwatch(String color) {
        return parseColor(TINTS[Math.max(0, Arrays.asList(COCKPIT_COLORS).indexOf(color))][4]);
    }

    /**
     * Política de padrão de INSTALAÇÃO (spec 03: V2 é o padrão sem escolha explícita). Função pura, ainda NÃO ligada ao {@code ThemeStore}
     * (fora do escopo do agente D; o Opus revisa a migração): sem JSON salvo = Cockpit V2; qualquer JSON salvo (inclusive antigo, sem o
     * campo {@code layout}, ou Clássico escolhido) é respeitado como está, então quem já personalizou ou escolheu o Clássico não muda.
     * Ligação sugerida em {@code ThemeStore.load}: {@code return ThemeSpec.forStored(s);}.
     */
    public static ThemeSpec forStored(String savedJson) {
        if (savedJson == null || savedJson.isEmpty()) return cockpitV2();
        return upgradeV2(parse(savedJson));
    }

    /**
     * Migração única (2026-12-11, escolha do usuário "cockpit escuro"): tema salvo com layout Cockpit V2 de revisão anterior ({@code v2_rev}
     * ausente/menor que {@link #V2_REV}) recebe as cores e a forma do preset novo; abas, textos, métricas e carro ficam como estavam. Depois
     * de salvo com {@code v2_rev=2}, qualquer edição do usuário é respeitada. Clássico nunca muda.
     */
    static ThemeSpec upgradeV2(ThemeSpec t) {
        if (t == null || !t.isCockpitV2() || t.v2Rev >= V2_REV) return t;
        ThemeSpec n = cockpitV2();
        t.night.putAll(n.night);
        t.day.putAll(n.day);
        t.radiusDp = n.radiusDp;
        t.borderDp = n.borderDp;
        t.glow = n.glow;
        t.v2Rev = V2_REV;
        return t;
    }

    public boolean isCockpitV2() { return LAYOUT_V2.equals(layout); }

    /** Destinos do dock do layout ativo. */
    public List<String> dockTabs() { return isCockpitV2() ? Arrays.asList(V2_TABS) : tabs; }

    /** Escolhe texto escuro ou branco pelo maior contraste para acentos opacos dos presets. */
    private static int bestTextOn(int background) {
        return contrast(background, 0xFF0B1220) >= contrast(background, 0xFFFFFFFF) ? 0xFF0B1220 : 0xFFFFFFFF;
    }

    /** Razão de contraste WCAG 2.x entre duas cores (alfa ignorado; componha antes). */
    public static double contrast(int a, int b) {
        double x = luminance(a), y = luminance(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    private static double luminance(int color) {
        double r = linear(color >> 16 & 0xFF), g = linear(color >> 8 & 0xFF), b = linear(color & 0xFF);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double linear(int channel) {
        double c = channel / 255.0;
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static int darken(int c) {
        return 0xFF000000 | (((c >> 16 & 0xFF) * 3 / 4) << 16) | (((c >> 8 & 0xFF) * 3 / 4) << 8) | ((c & 0xFF) * 3 / 4);
    }

    // ------------------------------------------------------------------ cores
    /** "#RRGGBB" ou "#AARRGGBB" → int ARGB; qualquer outra coisa → null. */
    public static Integer parseColor(Object o) {
        if (!(o instanceof String)) return null;
        String s = (String) o;
        if (!s.startsWith("#") || (s.length() != 7 && s.length() != 9)) return null;
        for (int i = 1; i < s.length(); i++) if (Character.digit(s.charAt(i), 16) < 0) return null;
        long v = Long.parseLong(s.substring(1), 16);
        if (s.length() == 7) v |= 0xFF000000L;
        return (int) v;
    }

    public static String colorString(int c) {
        return (c >>> 24) == 0xFF ? String.format(Locale.US, "#%06X", c & 0xFFFFFF) : String.format(Locale.US, "#%08X", c);
    }

    // ------------------------------------------------------------------ parse
    @SuppressWarnings("unchecked")
    public static ThemeSpec parse(String json) {
        ThemeSpec t = defaults();
        Object root;
        try {
            root = TwinJson.parse(json);
        } catch (RuntimeException e) {
            t.problems.add("json: " + e.getMessage());
            return t;
        }
        if (!(root instanceof Map)) {
            t.problems.add("raiz não é objeto");
            return t;
        }
        Map<String, Object> m = (Map<String, Object>) root;
        if (!SCHEMA.equals(m.get("schema"))) {
            t.problems.add("schema inesperado");
            return t;
        }
        if (m.get("name") instanceof String && !((String) m.get("name")).trim().isEmpty()) t.name = clip((String) m.get("name"), 30);
        if (LAYOUT_V2.equals(m.get("layout"))) t.layout = LAYOUT_V2;
        if (m.get("v2_rev") instanceof Number) t.v2Rev = ((Number) m.get("v2_rev")).intValue();
        else if (m.containsKey("layout") && !LAYOUT_CLASSIC.equals(m.get("layout"))) t.problems.add("layout");
        readColors(t, m.get("colors"), t.night, "colors");
        readColors(t, m.get("colors_day"), t.day, "colors_day");
        Object sh = m.get("shape");
        if (sh instanceof Map) {
            Map<String, Object> s = (Map<String, Object>) sh;
            t.radiusDp = (int) Math.round(num(s.get("radius_dp"), t.radiusDp, 6, 32, t, "radius_dp"));
            t.borderDp = (float) num(s.get("border_dp"), t.borderDp, 0, 3, t, "border_dp");
            t.glow = (float) num(s.get("glow"), t.glow, 0, 1, t, "glow");
            t.fontScale = (float) num(s.get("font_scale"), t.fontScale, 0.85, 1.2, t, "font_scale");
        } else if (m.containsKey("shape")) {
            t.problems.add("shape");
        }
        Object tx = m.get("texts");
        if (tx instanceof Map) {
            Map<String, Object> s = (Map<String, Object>) tx;
            for (String k : TEXT_KEYS) {
                Object v = s.get(k);
                if (v instanceof String && !((String) v).trim().isEmpty()) t.texts.put(k, clip(((String) v).trim(), 40));
                else if (s.containsKey(k)) t.problems.add("texts." + k);
            }
        }
        List<String> tabs = idList(m.get("tabs"), TAB_IDS, MAX_TABS);
        if (!tabs.isEmpty()) { t.tabs.clear(); t.tabs.addAll(tabs); } else if (m.containsKey("tabs")) t.problems.add("tabs");
        Object cards = m.get("cards");
        if (cards instanceof Map) {
            Map<String, Object> c = (Map<String, Object>) cards;
            List<String> h = idList(c.get("home"), HOME_CARDS, HOME_CARDS.length);
            if (!h.isEmpty()) { t.homeCards.clear(); t.homeCards.addAll(h); } else if (c.containsKey("home")) t.problems.add("cards.home");
            List<String> sp = idList(c.get("split"), SPLIT_CARDS, SPLIT_CARDS.length);
            if (!sp.isEmpty()) { t.splitCards.clear(); t.splitCards.addAll(sp); } else if (c.containsKey("split")) t.problems.add("cards.split");
        }
        if (m.containsKey("hero_metrics")) {
            List<String> hm = idList(m.get("hero_metrics"), METRICS, 4);
            List<String> out = new ArrayList<>(hm);
            for (String d : defaults().heroMetrics) if (out.size() < 4 && !out.contains(d)) out.add(d);
            for (String d : METRICS) if (out.size() < 4 && !out.contains(d)) out.add(d);
            if (hm.size() != 4) t.problems.add("hero_metrics");
            t.heroMetrics.clear();
            t.heroMetrics.addAll(out);
        }
        Object car = m.get("car");
        if (car instanceof Map) {
            Map<String, Object> c = (Map<String, Object>) car;
            float[] b = box(c.get("closed_box"));
            if (b != null) t.closedBox = b; else if (c.containsKey("closed_box")) t.problems.add("car.closed_box");
            b = box(c.get("open_box"));
            if (b != null) t.openBox = b; else if (c.containsKey("open_box")) t.problems.add("car.open_box");
            if (c.get("points") instanceof Map) {
                Map<String, Object> p = (Map<String, Object>) c.get("points");
                for (String d : DOORS) {
                    float[] v = floats(p.get(d), 2, 0, 1);
                    if (v != null) t.points.put(d, v); else if (p.containsKey(d)) t.problems.add("car.points." + d);
                }
            }
            if (c.get("sill") instanceof Map) {
                Map<String, Object> p = (Map<String, Object>) c.get("sill");
                for (String d : DOORS) {
                    float[] v = floats(p.get(d), 4, 0, 1);
                    if (v != null) t.sill.put(d, v); else if (p.containsKey(d)) t.problems.add("car.sill." + d);
                }
            }
        }
        Object lg = m.get("logo");
        if (lg instanceof Map) {
            Map<String, Object> l = (Map<String, Object>) lg;
            t.logoTopbar = bool(l.get("topbar"), t.logoTopbar);
            t.logoBoot = bool(l.get("boot"), t.logoBoot);
            t.logoAbout = bool(l.get("about"), t.logoAbout);
            t.logoHome = bool(l.get("home"), t.logoHome);
        }
        return t;
    }

    private static void readColors(ThemeSpec t, Object o, Map<String, Integer> into, String where) {
        if (!(o instanceof Map)) return;
        @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) o;
        for (String k : COLOR_KEYS) {
            if (!m.containsKey(k)) continue;
            Integer c = parseColor(m.get(k));
            if (c != null) into.put(k, c); else t.problems.add(where + "." + k);
        }
    }

    private static double num(Object o, double dflt, double lo, double hi, ThemeSpec t, String field) {
        if (!(o instanceof Long) && !(o instanceof Double)) {
            if (o != null) t.problems.add("shape." + field);
            return dflt;
        }
        double v = ((Number) o).doubleValue();
        if (Double.isNaN(v) || Double.isInfinite(v)) { t.problems.add("shape." + field); return dflt; }
        return Math.max(lo, Math.min(hi, v));
    }

    private static boolean bool(Object o, boolean dflt) { return o instanceof Boolean ? (Boolean) o : dflt; }

    /** Lista de ids: remove desconhecidos e duplicados, preserva a ordem, limita ao máximo. */
    static List<String> idList(Object o, String[] allowed, int max) {
        List<String> out = new ArrayList<>();
        if (!(o instanceof List)) return out;
        List<String> ok = Arrays.asList(allowed);
        for (Object x : (List<?>) o) {
            if (x instanceof String && ok.contains(x) && !out.contains(x) && out.size() < max) out.add((String) x);
        }
        return out;
    }

    private static float[] floats(Object o, int n, double lo, double hi) {
        if (!(o instanceof List) || ((List<?>) o).size() != n) return null;
        float[] f = new float[n];
        for (int i = 0; i < n; i++) {
            Object x = ((List<?>) o).get(i);
            if (!(x instanceof Long) && !(x instanceof Double)) return null;
            double v = ((Number) x).doubleValue();
            if (Double.isNaN(v) || v < lo || v > hi) return null;
            f[i] = (float) v;
        }
        return f;
    }

    private static float[] box(Object o) {
        float[] f = floats(o, 4, 0, 1);
        return f != null && f[2] - f[0] >= 0.2f && f[3] - f[1] >= 0.2f ? f : null;
    }

    private static String clip(String s, int n) { return s.length() <= n ? s : s.substring(0, n); }

    // ------------------------------------------------------------------ regras públicas de ordem/visibilidade
    /** Move o item uma posição (dir=-1 sobe, +1 desce) numa lista de ordem; false se não houve mudança. */
    public static boolean move(List<String> l, String id, int dir) {
        int i = l.indexOf(id), j = i + dir;
        if (i < 0 || j < 0 || j >= l.size()) return false;
        l.set(i, l.get(j));
        l.set(j, id);
        return true;
    }

    /**
     * Liga/desliga um item (visibilidade = presença na lista). Não deixa a lista ficar vazia nem passar de max;
     * devolve false se a operação foi recusada.
     */
    public static boolean toggle(List<String> l, String id, String[] allowed, int max) {
        if (!Arrays.asList(allowed).contains(id)) return false;
        if (l.contains(id)) {
            if (l.size() <= 1) return false;
            l.remove(id);
            return true;
        }
        if (l.size() >= max) return false;
        l.add(id);
        return true;
    }

    public Map<String, Integer> colors(boolean isNight) { return isNight ? night : day; }

    public String text(String key) { return texts.get(key); }

    // ------------------------------------------------------------------ export
    public String toJson() {
        StringBuilder b = new StringBuilder("{\n");
        b.append("\"schema\":").append(q(SCHEMA)).append(",\n\"name\":").append(q(name)).append(",\n");
        if (isCockpitV2()) b.append("\"layout\":").append(q(layout)).append(",\n\"v2_rev\":").append(v2Rev).append(",\n");   // classic = campo omitido: JSON antigo idêntico
        colorsJson(b, "colors", night);
        b.append(",\n");
        colorsJson(b, "colors_day", day);
        b.append(",\n\"shape\":{\"radius_dp\":").append(radiusDp).append(",\"border_dp\":").append(f(borderDp))
                .append(",\"glow\":").append(f(glow)).append(",\"font_scale\":").append(f(fontScale)).append("},\n\"texts\":{");
        int i = 0;
        for (String k : TEXT_KEYS) b.append(i++ > 0 ? "," : "").append(q(k)).append(':').append(q(texts.get(k)));
        b.append("},\n\"tabs\":").append(strs(tabs)).append(",\n\"cards\":{\"home\":").append(strs(homeCards))
                .append(",\"split\":").append(strs(splitCards)).append("},\n\"hero_metrics\":").append(strs(heroMetrics))
                .append(",\n\"car\":{\"closed_box\":").append(fs(closedBox)).append(",\"open_box\":").append(fs(openBox)).append(",\"points\":{");
        i = 0;
        for (Map.Entry<String, float[]> e : points.entrySet()) b.append(i++ > 0 ? "," : "").append(q(e.getKey())).append(':').append(fs(e.getValue()));
        b.append("},\"sill\":{");
        i = 0;
        for (Map.Entry<String, float[]> e : sill.entrySet()) b.append(i++ > 0 ? "," : "").append(q(e.getKey())).append(':').append(fs(e.getValue()));
        b.append("}},\n\"logo\":{\"topbar\":").append(logoTopbar).append(",\"boot\":").append(logoBoot).append(",\"about\":").append(logoAbout)
                .append(",\"home\":").append(logoHome).append("}\n}\n");
        return b.toString();
    }

    private static void colorsJson(StringBuilder b, String key, Map<String, Integer> m) {
        b.append(q(key)).append(":{");
        int i = 0;
        for (String k : COLOR_KEYS) b.append(i++ > 0 ? "," : "").append(q(k)).append(':').append(q(colorString(m.get(k))));
        b.append('}');
    }

    private static String strs(List<String> l) {
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < l.size(); i++) b.append(i > 0 ? "," : "").append(q(l.get(i)));
        return b.append(']').toString();
    }

    private static String fs(float[] f) {
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < f.length; i++) b.append(i > 0 ? "," : "").append(f(f[i]));
        return b.append(']').toString();
    }

    private static String f(float v) { return String.format(Locale.US, "%.4f", v).replaceAll("0+$", "0").replaceAll("\\.0$", ".0"); }

    /** String JSON com escape de aspas, barra, controles e não-ASCII (\\uXXXX): seguro em qualquer charset. */
    static String q(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default:
                    if (c < 0x20 || c > 0x7E) b.append(String.format(Locale.US, "\\u%04x", (int) c)); else b.append(c);
            }
        }
        return b.append('"').toString();
    }
}
