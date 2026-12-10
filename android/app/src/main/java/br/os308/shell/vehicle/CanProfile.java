package br.os308.shell.vehicle;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Espelho SOMENTE LEITURA do perfil Info Car / CAN da NWD (marca, modelo, ano, variante, fornecedor e protocolo da caixa CAN),
 * como o {@code com.nwd.can.setting} o grava em {@code Settings.System} ({@code CanSettingTableKey}, decompilação em
 * {@code docs/research/NWD_CANSETTING_RE_2.md}) e, como complemento NÃO VERIFICADO, o {@code CanRuleConfig.xml} de fábrica da
 * partição {@code carconfig}. Parser puro (sem Android): o acesso vem de um {@link Source} injetado.
 *
 * <p>Regras: nenhuma escrita, nenhum broadcast, nenhuma oferta de trocar o protocolo (isso afeta ré, luzes, volante e portas).
 * Cada {@link Item} traz chave, origem, tipo, confiança e caminho de acesso. Valor ausente é {@code null} ("—"), nunca um valor
 * inventado nem zero. Se o perfil selecionado não é legível, o estado é {@link State#NAO_SUPORTADO} com o motivo real.
 *
 * <p>Confiança: CONFIRMADO = chave, formato e valor vistos numa captura real da central (2026-11-29, via shell) e coerentes com o
 * código decompilado; PROVAVEL = definido no código decompilado, sem valor visto na central; NAO_VERIFICADO = conteúdo/semântica
 * não confirmados. A leitura pelo UID do aplicativo NÃO foi verificada em campo (a captura foi feita com {@code settings get}).
 */
public final class CanProfile {
    public enum State { LIDO, PARCIAL, NAO_SUPORTADO }

    public enum Confidence { CONFIRMADO, PROVAVEL, NAO_VERIFICADO }

    public enum Type { TEXTO, INTEIRO, BOOLEANO }

    /** Acesso somente leitura aos dados. {@code null} = ausente ou ilegível (nunca zero). */
    public interface Source {
        /** Valor de {@code Settings.System} para a chave (null = ausente ou erro). */
        String setting(String key);

        /** Conteúdo de um arquivo de configuração (null = inexistente ou ilegível sem privilégio). */
        String file(String path);

        /** Último erro de acesso (ex.: SecurityException), para o motivo de NAO_SUPORTADO; null = nenhum. */
        String problem();

        /** true = dados de emulador/replay (nunca tratados como reais). */
        boolean simulated();
    }

    /** Um item do espelho. */
    public static final class Item {
        public final String key;
        public final String origin;
        public final Type type;
        public final Confidence confidence;
        /** Caminho de acesso (chave de Settings.System, com {@code #campo} para JSON; ou arquivo e elemento). */
        public final String path;
        /** Valor lido; null = ausente (nunca zero inventado). */
        public final String value;
        public final String note;

        Item(String key, String origin, Type type, Confidence confidence, String path, String value, String note) {
            this.key = key;
            this.origin = origin;
            this.type = type;
            this.confidence = confidence;
            this.path = path;
            this.value = value;
            this.note = note == null ? "" : note;
        }

        public boolean present() { return value != null; }
    }

    public static final String SCHEMA = "308os.can_profile/1";
    public static final String ORIGIN_SETTINGS = "Settings.System (NWD can.setting)";
    public static final String ORIGIN_FILE = "arquivo carconfig (padrão de fábrica)";
    public static final String CAVEAT = "Captura de referência feita por shell em 2026-11-29; leitura pelo UID do app não verificada em campo.";
    /** Gerente de CAN padrão da NWD = carro comum, sem caixa CAN (CanConfig.VALUE_DEFAULT_CAN_MANAGER_CLASSNAME). */
    static final String DEFAULT_MANAGER = "com.nwd.can.service.impl.carcase.wellcome.impl.WellcomeManager";

    static final String K_CARTYPE_JSON = "can_config_app_cartype_json";
    static final String K_CAR_MODE = "can_current_car_mode";
    static final String K_CARVERSION = "can_carversion_key";
    static final String K_DEBUG = "canapp_debug";
    /** Caminhos candidatos do CanRuleConfig.xml (ponto de montagem NÃO verificado; as duas cópias extraídas do firmware são idênticas). */
    static final String[] RULE_PATHS = {"/nwdappconfig/app/CanRuleConfig.xml", "/carconfig/app/CanRuleConfig.xml"};

    private static final String[][] SIMPLE = {
        // chave, tipo (T/I), confiança (C/P/N), observação
        {K_CAR_MODE, "T", "C", "Texto de modelo como a NWD o exibe: marca - modelo - [ano] - [variante]"},
        {K_CARVERSION, "T", "C", "Chave da variante escolhida na NWD"},
        {"can_provider_key", "T", "P", "Fornecedor da caixa CAN sem o prefixo canprovider_ (só no código decompilado)"},
        {"can_box_version", "T", "P", "Versão da caixa CAN (só no código decompilado)"},
        {"can_app_version", "T", "P", "Versão do aplicativo CAN da NWD (só no código decompilado)"},
        {"can_version_info", "T", "P", "Texto de versão da caixa CAN (só no código decompilado)"},
        {"can_config_speed", "I", "P", "Flag de recepção de velocidade pelo CAN (código decompilado)"},
        {"can_config_obd_speed", "I", "P", "Flag de velocidade vinda do OBD (código decompilado)"},
        {"can_config_speed_source", "I", "N", "Visto na central (valor 2), sem semântica verificada"},
        {K_DEBUG, "I", "C", "Diagnóstico: 1 pede o log CAN da NWD (CanLog), lido só ao iniciar o processo da NWD; o valor NÃO prova que o log está ativo. Só leitura"},
    };

    private static final String[][] JSON_FIELDS = {
        {"canManagerClassName", "T", "Classe do gerente CAN escolhida (define o protocolo/tratamento do carro)"},
        {"canProviderKey", "T", "Fornecedor da caixa (chave)"},
        {"canProviderName", "T", "Fornecedor da caixa (nome)"},
        {"canUartBitrate", "I", "Taxa da UART da caixa (bit/s)"},
        {"carBandKey", "T", "Marca (chave)"},
        {"carBandName", "T", "Marca"},
        {"carTypeKey", "T", "Modelo (chave)"},
        {"carTypeName", "T", "Modelo"},
        {"carYearKey", "T", "Geração/ano (chave)"},
        {"carYearName", "T", "Geração/ano"},
        {"carVersionKey", "T", "Variante (chave)"},
        {"carversionName", "T", "Variante"},
        {"carTypeCmd", "I", "Comando de tipo de carro (-1 = padrão)"},
        {"isCommonCarType", "B", "true = carro comum, sem caixa CAN"},
        {"hasAir", "B", "Tem ar-condicionado pelo CAN"},
    };

    private static final String[][] RULE_ELEMENTS = {{"version_settings", "T"}, {"can_customer", "T"}};
    private static final String[] RULE_ATTR_ELEMENTS = {"funtion_time", "funtion_display", "funtion_onoffs", "car_display"};

    private final State state;
    private final String reason;
    private final boolean simulated;
    private final String problem;
    private final List<Item> items;
    private final List<String[]> unsupported;
    private final Map<String, Item> byKey = new LinkedHashMap<>();

    private CanProfile(State state, String reason, boolean simulated, String problem, List<Item> items, List<String[]> unsupported) {
        this.problem = problem;
        this.state = state;
        this.reason = reason;
        this.simulated = simulated;
        this.items = Collections.unmodifiableList(items);
        this.unsupported = Collections.unmodifiableList(unsupported);
        for (Item i : items) byKey.put(i.key, i);
    }

    public State state() { return state; }

    /** Motivo do estado (sempre preenchido; para LIDO descreve a fonte). */
    public String reason() { return reason; }

    public boolean simulated() { return simulated; }

    public List<Item> items() { return items; }

    /** Itens que existem na NWD mas NÃO são legíveis sem novos privilégios: {chave, motivo}. */
    public List<String[]> unsupported() { return unsupported; }

    public Item get(String key) { return byKey.get(key); }

    /** Valor do item ou null. */
    public String value(String key) {
        Item i = byKey.get(key);
        return i == null ? null : i.value;
    }

    /** O perfil escolhido é o padrão "carro comum, sem caixa CAN". */
    public boolean noCanBox() {
        String m = value("cartype.canManagerClassName");
        return DEFAULT_MANAGER.equals(m) || "true".equals(value("cartype.isCommonCarType"));
    }

    /**
     * Valor LITERAL da chave {@code canapp_debug} (diagnóstico somente leitura): "1", "0", outro texto, "ausente", ou "não lido" (perfil
     * ilegível ou erro de acesso). Atenção: a NWD lê a chave uma única vez, ao iniciar o processo; ligar a chave com o processo já
     * em execução não gerou quadros em 2026-11-29. Portanto o valor é só o PEDIDO de log, nunca prova de log ativo.
     */
    public String logKeyValue() {
        if (state == State.NAO_SUPORTADO) return "não lido";
        String v = value(K_DEBUG);
        if (v != null) return v;
        Item it = byKey.get(K_DEBUG);
        if (it != null && "formato inesperado".equals(it.note)) return "formato inesperado";
        return problem != null ? "não lido (" + problem + ")" : "ausente";
    }

    /** "Peugeot 308 · 2012~2015 (1Gen.) · Salvar TELA Pequena · Raise(FD) · 38400 bit/s" ou o motivo do estado. */
    public String summary() {
        String p = simulated ? "SIMULADO " : "";
        if (state == State.NAO_SUPORTADO) return p + "NÃO SUPORTADO: " + reason;
        if (noCanBox()) return p + "sem caixa CAN selecionada (carro comum)";
        StringBuilder b = new StringBuilder();
        join(b, value("cartype.carBandName"));
        String t = value("cartype.carTypeName");
        if (t != null && !t.isEmpty()) b.append(b.length() > 0 ? " " : "").append(t);
        join2(b, value("cartype.carYearName"));
        join2(b, value("cartype.carversionName"));
        join2(b, value("cartype.canProviderName"));
        String br = value("cartype.canUartBitrate");
        if (br != null) join2(b, br + " bit/s");
        if (b.length() == 0) {
            String m = value(K_CAR_MODE);
            if (m != null) b.append(m);
        }
        return p + (b.length() == 0 ? "perfil sem texto de modelo" : b.toString());
    }

    /** Texto de várias linhas para a tela (só leitura): resumo, estado com motivo, log CAN da NWD e o aviso de que nada é alterado. */
    public String text() {
        StringBuilder b = new StringBuilder(summary());
        b.append("\nEstado: ").append(state.name());
        if (state != State.LIDO) b.append(" — ").append(reason);
        b.append("\nChave canapp_debug = ").append(logKeyValue())
                .append(" (a NWD só a lê ao iniciar o processo dela: não prova que o log está ativo; sem log não há quadros Raise no logcat)");
        return b.append("\nSomente leitura: o 308 OS não altera marca, modelo nem protocolo CAN.").toString();
    }

    private static void join(StringBuilder b, String v) { if (v != null && !v.isEmpty()) b.append(v); }

    private static void join2(StringBuilder b, String v) {
        if (v == null || v.isEmpty()) return;
        if (b.length() > 0) b.append(" · ");
        b.append(v);
    }

    // ---------------------------------------------------------------------------------------------------------- leitura

    /** Lê o perfil inteiro (Settings.System e CanRuleConfig.xml). Faz E/S de arquivo: não chamar na thread de UI. */
    public static CanProfile read(Source src) { return read(src, true); }

    /** {@code withFiles=false}: só Settings.System (sem E/S de disco; para a thread de UI). */
    public static CanProfile read(Source src, boolean withFiles) {
        if (src == null) return notSupported("sem fonte de leitura", false);
        List<Item> out = new ArrayList<>();
        List<String[]> uns = new ArrayList<>();
        boolean any = false;

        String json = safeSetting(src, K_CARTYPE_JSON);
        Map<String, String> fields = json == null ? null : parseFlatJson(json);
        any |= json != null;
        for (String[] f : JSON_FIELDS) {
            Type t = type(f[1]);
            String v = fields == null ? null : valid(t, fields.get(f[0]));
            out.add(new Item("cartype." + f[0], ORIGIN_SETTINGS, t, Confidence.CONFIRMADO, "Settings.System:" + K_CARTYPE_JSON + "#" + f[0], v,
                    fields == null ? (json == null ? "ausente" : "JSON do perfil ilegível") : f[2]));
        }
        for (String[] s : SIMPLE) {
            String raw = safeSetting(src, s[0]);
            any |= raw != null;
            Type t = type(s[1]);
            String v = valid(t, raw);
            out.add(new Item(s[0], ORIGIN_SETTINGS, t, "C".equals(s[2]) ? Confidence.CONFIRMADO : "P".equals(s[2]) ? Confidence.PROVAVEL : Confidence.NAO_VERIFICADO,
                    "Settings.System:" + s[0], v, raw != null && v == null ? "formato inesperado" : s[3]));
        }
        uns.add(new String[] {"canconfig.xml", "arquivo em /data da NWD (fora de carconfig); não coletado e sem acesso garantido ao UID do app"});
        uns.add(new String[] {"seleção de marca/modelo (troca)", "escrita: fora do escopo; o espelho nunca oferece mudar o protocolo"});
        if (withFiles) readRules(src, out);

        boolean simulated = src.simulated();
        if (!any) {
            String why = src.problem() != null ? "acesso recusado ou falhou: " + src.problem()
                    : "Settings.System sem nenhuma chave can_* (can.setting não inicializou ou a central não é a NWD)";
            return new CanProfile(State.NAO_SUPORTADO, why, simulated, src.problem(), out, uns);
        }
        if (json != null && fields == null) {
            boolean mode = value(out, K_CAR_MODE) != null;
            return new CanProfile(mode ? State.PARCIAL : State.NAO_SUPORTADO, "JSON de perfil (" + K_CARTYPE_JSON + ") ilegível"
                    + (mode ? "; só o texto do modelo está disponível" : ""), simulated, src.problem(), out, uns);
        }
        boolean full = value(out, "cartype.canManagerClassName") != null && value(out, "cartype.carBandKey") != null
                && value(out, "cartype.carTypeKey") != null;
        if (full) return new CanProfile(State.LIDO, "lido de Settings.System (" + K_CARTYPE_JSON + ")", simulated, src.problem(), out, uns);
        String missing = json == null ? "perfil JSON ausente em Settings.System" : "perfil JSON sem gerente CAN, marca ou modelo";
        return new CanProfile(State.PARCIAL, missing, simulated, src.problem(), out, uns);
    }

    private static CanProfile notSupported(String why, boolean simulated) {
        return new CanProfile(State.NAO_SUPORTADO, why, simulated, null, new ArrayList<Item>(), new ArrayList<String[]>());
    }

    private static String value(List<Item> l, String key) {
        for (Item i : l) if (i.key.equals(key)) return i.value;
        return null;
    }

    private static String safeSetting(Source s, String key) {
        try {
            String v = s.setting(key);
            return v == null || v.trim().isEmpty() ? null : v.trim();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static Type type(String t) { return "I".equals(t) ? Type.INTEIRO : "B".equals(t) ? Type.BOOLEANO : Type.TEXTO; }

    /** Valida pelo tipo; formato inesperado = null (nunca coerção para zero). */
    static String valid(Type t, String raw) {
        if (raw == null) return null;
        String v = raw.trim();
        if (v.isEmpty()) return null;
        if (t == Type.INTEIRO) {
            try {
                return String.valueOf(Long.parseLong(v));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        if (t == Type.BOOLEANO) {
            String l = v.toLowerCase(Locale.ROOT);
            return "true".equals(l) || "false".equals(l) ? l : null;
        }
        return v;
    }

    private static void readRules(Source src, List<Item> out) {
        String xml = null, used = RULE_PATHS[0];
        for (String p : RULE_PATHS) {
            try {
                xml = src.file(p);
            } catch (RuntimeException e) {
                xml = null;
            }
            if (xml != null) {
                used = p;
                break;
            }
        }
        Map<String, String> m = xml == null ? null : parseRuleConfig(xml);
        for (String[] e : RULE_ELEMENTS) {
            String k = "rule." + e[0];
            out.add(new Item(k, ORIGIN_FILE, Type.TEXTO, Confidence.NAO_VERIFICADO, used + "#" + e[0], m == null ? null : m.get(e[0]),
                    xml == null ? "arquivo ilegível ou inexistente sem privilégio" : "padrão de fábrica, não o estado atual"));
        }
        if (m == null) return;
        for (String el : RULE_ATTR_ELEMENTS) {
            String pre = el + ".";
            for (Map.Entry<String, String> en : m.entrySet()) {
                if (!en.getKey().startsWith(pre)) continue;
                String attr = en.getKey().substring(pre.length());
                out.add(new Item("rule." + el + "." + attr, ORIGIN_FILE, Type.INTEIRO, Confidence.NAO_VERIFICADO, used + "#" + el + "@" + attr,
                        valid(Type.INTEIRO, en.getValue()), "padrão de fábrica, não o estado atual; semântica do valor não verificada"));
            }
        }
    }

    // ------------------------------------------------------------------------------------------------------- parsers

    /**
     * Objeto JSON PLANO (valores texto, número, booleano ou null) para mapa campo-valor em texto. null = malformado. Sem org.json
     * (nos testes de JVM ele é um stub que devolve null em silêncio). Aninhamento é recusado.
     */
    static Map<String, String> parseFlatJson(String s) {
        if (s == null) return null;
        int[] p = {0};
        skipWs(s, p);
        if (!eat(s, p, '{')) return null;
        Map<String, String> m = new LinkedHashMap<>();
        skipWs(s, p);
        if (eat(s, p, '}')) return endOk(s, p) ? m : null;
        while (true) {
            skipWs(s, p);
            String k = str(s, p);
            if (k == null) return null;
            skipWs(s, p);
            if (!eat(s, p, ':')) return null;
            skipWs(s, p);
            String v;
            if (p[0] < s.length() && s.charAt(p[0]) == '"') {
                v = str(s, p);
                if (v == null) return null;
            } else {
                int st = p[0];
                while (p[0] < s.length() && ",}".indexOf(s.charAt(p[0])) < 0) {
                    char c = s.charAt(p[0]);
                    if (c == '{' || c == '[' || c == '"') return null;
                    p[0]++;
                }
                v = s.substring(st, p[0]).trim();
                if (v.isEmpty()) return null;
                if ("null".equals(v)) v = null;
            }
            if (v != null) m.put(k, v);
            skipWs(s, p);
            if (eat(s, p, ',')) continue;
            if (eat(s, p, '}')) return endOk(s, p) ? m : null;
            return null;
        }
    }

    private static boolean endOk(String s, int[] p) {
        skipWs(s, p);
        return p[0] == s.length();
    }

    private static void skipWs(String s, int[] p) {
        while (p[0] < s.length() && Character.isWhitespace(s.charAt(p[0]))) p[0]++;
    }

    private static boolean eat(String s, int[] p, char c) {
        if (p[0] < s.length() && s.charAt(p[0]) == c) {
            p[0]++;
            return true;
        }
        return false;
    }

    private static String str(String s, int[] p) {
        if (!eat(s, p, '"')) return null;
        StringBuilder b = new StringBuilder();
        while (p[0] < s.length()) {
            char c = s.charAt(p[0]++);
            if (c == '"') return b.toString();
            if (c != '\\') {
                b.append(c);
                continue;
            }
            if (p[0] >= s.length()) return null;
            char e = s.charAt(p[0]++);
            switch (e) {
                case '"': case '\\': case '/': b.append(e); break;
                case 'b': b.append('\b'); break;
                case 'f': b.append('\f'); break;
                case 'n': b.append('\n'); break;
                case 'r': b.append('\r'); break;
                case 't': b.append('\t'); break;
                case 'u':
                    if (p[0] + 4 > s.length()) return null;
                    try {
                        b.append((char) Integer.parseInt(s.substring(p[0], p[0] + 4), 16));
                    } catch (NumberFormatException ex) {
                        return null;
                    }
                    p[0] += 4;
                    break;
                default: return null;
            }
        }
        return null;
    }

    private static final Pattern COMMENT = Pattern.compile("<!--.*?-->", Pattern.DOTALL);
    private static final Pattern ELEMENT = Pattern.compile("<([A-Za-z_][A-Za-z0-9_]*)((?:\\s+[A-Za-z_][A-Za-z0-9_]*\\s*=\\s*\"[^\"]*\")*)\\s*(/?)>([^<]*)");
    private static final Pattern ATTR = Pattern.compile("([A-Za-z_][A-Za-z0-9_]*)\\s*=\\s*\"([^\"]*)\"");

    /**
     * CanRuleConfig.xml: texto dos elementos folha ({@code version_settings}, {@code can_customer}) e atributos como
     * {@code elemento.atributo}. Sem XmlPullParser (stub nos testes de JVM); tolera BOM e comentários (cheios de texto chinês).
     * null = não é a estrutura esperada ({@code FactoryRuleList}).
     */
    static Map<String, String> parseRuleConfig(String xml) {
        if (xml == null) return null;
        String t = xml.startsWith("\uFEFF") ? xml.substring(1) : xml;
        t = COMMENT.matcher(t).replaceAll("");
        if (!t.contains("<FactoryRuleList")) return null;
        Map<String, String> m = new LinkedHashMap<>();
        java.util.regex.Matcher e = ELEMENT.matcher(t);
        while (e.find()) {
            String name = e.group(1);
            if ("FactoryRuleList".equals(name)) continue;
            java.util.regex.Matcher a = ATTR.matcher(e.group(2));
            boolean hasAttr = false;
            while (a.find()) {
                hasAttr = true;
                m.put(name + "." + a.group(1), a.group(2));
            }
            String text = e.group(4).trim();
            if (!hasAttr && !text.isEmpty()) m.put(name, text);
        }
        return m;
    }

    // ----------------------------------------------------------------------------------------------------- saneamento

    private static final Pattern VIN = Pattern.compile("(?<![A-Za-z0-9])(?=[A-Za-z0-9]*[0-9])(?=[A-Za-z0-9]*[A-Za-z])[A-HJ-NPR-Za-hj-npr-z0-9]{17}(?![A-Za-z0-9])");
    private static final Pattern MAC = Pattern.compile("(?i)(?<![0-9a-f])[0-9a-f]{2}([:-])[0-9a-f]{2}(?:\\1[0-9a-f]{2}){4}(?![0-9a-f])");
    private static final Pattern IMEI = Pattern.compile("(?<![0-9])[0-9]{15}(?![0-9])");
    private static final Pattern SENSITIVE_KEY = Pattern.compile("(?i)(^|[._-])(vin|mac|imei|serial|sn|btaddr|bt_addr|wifi_mac|android_id|iccid|imsi|phone|plate|placa)([._-]|$)|bluetooth_address|serialno");
    public static final String REDACTED = "[REMOVIDO]";

    /** Remove VIN (17 caracteres sem I/O/Q com letra e dígito), MAC, IMEI (15 dígitos) e valores de chaves sensíveis. */
    public static String sanitize(String key, String value) {
        if (value == null) return null;
        if (key != null && SENSITIVE_KEY.matcher(key).find()) return REDACTED;
        String v = MAC.matcher(value).replaceAll(REDACTED);
        v = VIN.matcher(v).replaceAll(REDACTED);
        return IMEI.matcher(v).replaceAll(REDACTED);
    }

    /**
     * Snapshot JSON saneado (sem VIN/MAC/IMEI/serial), um item por chave com origem, tipo, confiança e caminho. Valor ausente é
     * {@code null}; estado NAO_SUPORTADO carrega o motivo. Nada aqui é enviado a lugar nenhum: é só texto para o usuário/diagnóstico.
     */
    public String snapshot() {
        StringBuilder b = new StringBuilder(2048);
        b.append("{\n  \"schema\": ").append(q(SCHEMA)).append(",\n  \"simulated\": ").append(simulated)
                .append(",\n  \"state\": ").append(q(state.name())).append(",\n  \"reason\": ").append(q(sanitize(null, reason)))
                .append(",\n  \"summary\": ").append(q(sanitize(null, summary()))).append(",\n  \"caveat\": ").append(q(CAVEAT))
                .append(",\n  \"readOnly\": true,\n  \"items\": [");
        boolean first = true;
        for (Item i : items) {
            b.append(first ? "\n" : ",\n");
            first = false;
            b.append("    {\"key\": ").append(q(i.key)).append(", \"origin\": ").append(q(i.origin)).append(", \"type\": ").append(q(i.type.name()))
                    .append(", \"confidence\": ").append(q(i.confidence.name())).append(", \"path\": ").append(q(i.path))
                    .append(", \"value\": ").append(q(sanitize(i.key, i.value))).append(", \"note\": ").append(q(sanitize(i.key, i.note))).append('}');
        }
        b.append("\n  ],\n  \"unsupported\": [");
        first = true;
        for (String[] u : unsupported) {
            b.append(first ? "\n" : ",\n");
            first = false;
            b.append("    {\"key\": ").append(q(u[0])).append(", \"reason\": ").append(q(u[1])).append('}');
        }
        return b.append("\n  ]\n}\n").toString();
    }

    private static String q(String s) {
        if (s == null) return "null";
        StringBuilder b = new StringBuilder(s.length() + 2).append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default:
                    if (c < 0x20) b.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    else b.append(c);
            }
        }
        return b.append('"').toString();
    }

    // -------------------------------------------------------------------------------------------------- fonte Android

    /** Fonte real: só {@code Settings.System.getString} e leitura de arquivo; nenhuma escrita. */
    public static final class AndroidSource implements Source {
        private static final int MAX_FILE = 64 * 1024;
        private final android.content.ContentResolver resolver;
        private final boolean emulator;
        private volatile String problem;

        public AndroidSource(android.content.ContentResolver resolver, boolean emulator) {
            this.resolver = resolver;
            this.emulator = emulator;
        }

        @Override public String setting(String key) {
            try {
                return android.provider.Settings.System.getString(resolver, key);
            } catch (RuntimeException e) {   // SecurityException/provider indisponível: vira NAO_SUPORTADO com o motivo
                problem = e.getClass().getSimpleName();
                return null;
            }
        }

        @Override public String file(String path) {
            File f = new File(path);
            if (!f.isFile() || !f.canRead() || f.length() > MAX_FILE) return null;
            try (InputStream in = new FileInputStream(f)) {
                byte[] buf = new byte[(int) f.length()];
                int n = 0, r;
                while (n < buf.length && (r = in.read(buf, n, buf.length - n)) > 0) n += r;
                return new String(buf, 0, n, "UTF-8");
            } catch (IOException | RuntimeException e) {
                return null;
            }
        }

        @Override public String problem() { return problem; }

        @Override public boolean simulated() { return emulator; }
    }
}
