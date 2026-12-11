package br.os308.shell.media;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Perfil de referência de áudio do usuário (Peugeot 308 Active 2015, Audiophonic KC650 + JBL 5" + Taramps TS400x4).
 * É ORIENTAÇÃO para configuração MANUAL no app NWD: não é preset nativo validado e NÃO é enviado à central.
 *
 * <ul>
 *   <li>Carrega e valida exatamente {@value #BANDS} pontos (Hz, dB) em ordem estritamente crescente, 20..20000 Hz.
 *       Os pontos NÃO são convertidos em 32 bandas nem mapeados para as bandas nativas da NWD (contrato não confirmado).</li>
 *   <li>{@code native_auto_apply_allowed} do JSON é lido, mas {@link #canAutoApplyNative()} só libera com o contrato do app
 *       nativo confirmado em campo ({@link #NATIVE_CONTRACT_CONFIRMED}, hoje false): o app nunca aplica a curva sozinho.</li>
 *   <li>JSON inválido, truncado ou fora das faixas = perfil ausente (null), sem exceção para quem chama.</li>
 * </ul>
 * Sem android.* (JVM). O JSON é lido por um analisador mínimo próprio: org.json não existe nos testes JVM.
 */
public final class NwdReferenceProfile {
    /** Quantidade EXATA de pontos fornecidos pelo usuário (a central foi descrita como 32 bandas; isso não é convertido). */
    public static final int BANDS = 31;
    public static final double HZ_MIN = 20, HZ_MAX = 20000;
    public static final double DB_MIN = -12, DB_MAX = 12;
    /** Caminho do asset (assets/audio/). */
    public static final String ASSET = "audio/perfil_308_active_2015_referencia.json";
    /** Só passa a true quando o contrato do app nativo for identificado e validado no carro com "desfazer" (plano VC42, S4). */
    public static final boolean NATIVE_CONTRACT_CONFIRMED = false;

    private static final int MAX_BYTES = 64 * 1024;
    private static final int MAX_DEPTH = 8;

    private final String name, source, observations;
    private final double[] hz, db;
    private final boolean autoApplyFlag;
    private final Map<String, String> recommendations;

    private NwdReferenceProfile(String name, String source, String observations, double[] hz, double[] db,
                                boolean autoApplyFlag, Map<String, String> recommendations) {
        this.name = name; this.source = source; this.observations = observations;
        this.hz = hz; this.db = db; this.autoApplyFlag = autoApplyFlag; this.recommendations = recommendations;
    }

    public String name() { return name; }
    public String source() { return source; }
    public String observations() { return observations; }
    public int bandCount() { return hz.length; }
    public double hz(int i) { return hz[i]; }
    public double db(int i) { return db[i]; }

    /** Valor de {@code native_auto_apply_allowed} no JSON (ausente ou não booleano = false). */
    public boolean autoApplyFlag() { return autoApplyFlag; }

    /** SEMPRE false enquanto não houver contrato nativo confirmado: nenhuma curva é aplicada sem ação e validação do usuário. */
    public boolean canAutoApplyNative() { return autoApplyFlag && NATIVE_CONTRACT_CONFIRMED; }

    /** Recomendações do JSON ("other_recommendations"), em ordem, valores como texto. */
    public Map<String, String> recommendations() { return recommendations; }

    // ---- carga

    /** Lê o perfil do fluxo (fechado aqui); null se ilegível, grande demais ou inválido. */
    public static NwdReferenceProfile load(InputStream in) {
        if (in == null) return null;
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > MAX_BYTES) return null;
            }
            return parse(new String(out.toByteArray(), "UTF-8"));
        } catch (IOException | RuntimeException e) {
            return null;
        } finally {
            try { in.close(); } catch (IOException ignored) { }
        }
    }

    /** Valida e monta o perfil; null (perfil ausente) para qualquer defeito. Nunca lança. */
    public static NwdReferenceProfile parse(String json) {
        if (json == null || json.length() > MAX_BYTES) return null;
        try {
            Object root = new Json(json).parseDocument();
            if (!(root instanceof Map)) return null;
            Map<?, ?> m = (Map<?, ?>) root;
            Object bandsObj = m.get("bands");
            if (!(bandsObj instanceof List)) return null;
            List<?> bands = (List<?>) bandsObj;
            if (bands.size() != BANDS) return null;
            double[] hz = new double[BANDS], db = new double[BANDS];
            for (int i = 0; i < BANDS; i++) {
                Object b = bands.get(i);
                if (!(b instanceof Map)) return null;
                Object h = ((Map<?, ?>) b).get("hz"), d = ((Map<?, ?>) b).get("db");
                if (!(h instanceof Double) || !(d instanceof Double)) return null;
                hz[i] = (Double) h; db[i] = (Double) d;
                if (!(hz[i] >= HZ_MIN && hz[i] <= HZ_MAX)) return null;       // também rejeita NaN
                if (!(db[i] >= DB_MIN && db[i] <= DB_MAX)) return null;
                if (i > 0 && !(hz[i] > hz[i - 1])) return null;               // estritamente crescente
            }
            Map<String, String> rec = new LinkedHashMap<>();
            Object recObj = m.get("other_recommendations");
            if (recObj instanceof Map) {
                for (Map.Entry<?, ?> e : ((Map<?, ?>) recObj).entrySet()) {
                    if (e.getKey() instanceof String) rec.put((String) e.getKey(), text(e.getValue()));
                }
            }
            return new NwdReferenceProfile(str(m.get("name"), "Perfil de referência"), str(m.get("source"), ""),
                    str(m.get("observations"), ""), hz, db, Boolean.TRUE.equals(m.get("native_auto_apply_allowed")),
                    Collections.unmodifiableMap(rec));
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String str(Object o, String def) { return o instanceof String && !((String) o).isEmpty() ? (String) o : def; }

    private static String text(Object o) {
        if (o instanceof Double) return fmt((Double) o);
        return o == null ? "" : String.valueOf(o);
    }

    // ---- texto da tela (pt-BR)

    /** Frequência curta: 31,5 · 800 · 1k · 1,25k · 12,5k (sem unidade). */
    public static String hzLabel(double hz) {
        if (hz >= 1000) return fmt(hz / 1000) + "k";
        return fmt(hz);
    }

    /** Ganho com sinal: +3 · -6 · 0 (vírgula decimal). */
    public static String dbLabel(double db) {
        String s = fmt(db);
        return db > 0 ? "+" + s : s;
    }

    private static String fmt(double v) {
        if (v == Math.rint(v)) return String.valueOf((long) v);
        String s = String.valueOf(Math.rint(v * 100) / 100);
        return s.replace('.', ',');
    }

    /** Ponto i como "31,5 Hz: -4 dB". */
    public String bandText(int i) { return hzLabel(hz[i]) + " Hz: " + dbLabel(db[i]) + " dB"; }

    /** As 31 bandas em uma linha por grupo de {@code perLine}: "20: -6 · 25: -6 · ...". */
    public String bandsList(int perLine) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < hz.length; i++) {
            if (i > 0) b.append(perLine > 0 && i % perLine == 0 ? "\n" : "  ·  ");
            b.append(hzLabel(hz[i])).append(' ').append(dbLabel(db[i]));
        }
        return b.toString();
    }

    private static final String[][] REC_KEYS = {
            {"loudness", "Loudness"}, {"bass_boost", "Bass Boost"}, {"virtual_bass", "Virtual Bass"}, {"surround", "Surround"},
            {"balance", "Balanço"}, {"fader", "Fader"}};

    /** Recomendações de configuração MANUAL no app NWD (só as chaves presentes no JSON). */
    public List<String> recommendationLines() {
        List<String> out = new ArrayList<>();
        for (String[] k : REC_KEYS) {
            String v = recommendations.get(k[0]);
            if (v == null) continue;
            out.add(k[1] + ": " + value(k[0], v));
        }
        return out;
    }

    private static String value(String key, String v) {
        String low = v.trim().toLowerCase(java.util.Locale.ROOT);
        if (low.equals("off")) return "DESLIGADO";
        if (low.equals("on")) return "LIGADO";
        if (key.equals("balance") && low.equals("0")) return "0 (centro)";
        if (key.equals("fader") && low.equals("slightly front +1")) return "+1 (levemente para a frente)";
        return v;
    }

    /** Itens que são AJUSTE FÍSICO do amplificador: o Android não os define nem garante. */
    public List<String> hardwareLines() {
        List<String> out = new ArrayList<>();
        if (recommendations.containsKey("amplifier_hpf")) {
            out.add("HPF do amplificador: cerca de 90 Hz, se adequado à versão exata do TS400x4 (AJUSTE FÍSICO no módulo)");
        }
        out.add("Ganho do Taramps: AJUSTE FÍSICO no amplificador (fora do alcance do app)");
        return out;
    }

    // ---- JSON mínimo (objetos, listas, texto, número, booleano, null); recusa lixo no fim

    private static final class Json {
        private final String s;
        private int i;

        Json(String s) { this.s = s; }

        Object parseDocument() {
            Object v = value(0);
            ws();
            if (i != s.length()) throw new IllegalArgumentException("lixo após o JSON");
            return v;
        }

        private void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }

        private char peek() {
            if (i >= s.length()) throw new IllegalArgumentException("fim inesperado");
            return s.charAt(i);
        }

        private Object value(int depth) {
            if (depth > MAX_DEPTH) throw new IllegalArgumentException("aninhamento excessivo");
            ws();
            char c = peek();
            if (c == '{') return object(depth);
            if (c == '[') return array(depth);
            if (c == '"') return string();
            if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
            if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
            if (s.startsWith("null", i)) { i += 4; return null; }
            return number();
        }

        private Map<String, Object> object(int depth) {
            Map<String, Object> m = new LinkedHashMap<>();
            i++;
            ws();
            if (peek() == '}') { i++; return m; }
            while (true) {
                ws();
                if (peek() != '"') throw new IllegalArgumentException("chave esperada");
                String k = string();
                ws();
                if (peek() != ':') throw new IllegalArgumentException("':' esperado");
                i++;
                m.put(k, value(depth + 1));
                ws();
                char c = peek();
                i++;
                if (c == '}') return m;
                if (c != ',') throw new IllegalArgumentException("',' esperado");
            }
        }

        private List<Object> array(int depth) {
            List<Object> l = new ArrayList<>();
            i++;
            ws();
            if (peek() == ']') { i++; return l; }
            while (true) {
                l.add(value(depth + 1));
                ws();
                char c = peek();
                i++;
                if (c == ']') return l;
                if (c != ',') throw new IllegalArgumentException("',' esperado");
            }
        }

        private String string() {
            StringBuilder b = new StringBuilder();
            i++;
            while (true) {
                char c = peek();
                i++;
                if (c == '"') return b.toString();
                if (c != '\\') { b.append(c); continue; }
                char e = peek();
                i++;
                switch (e) {
                    case '"': case '\\': case '/': b.append(e); break;
                    case 'n': b.append('\n'); break;
                    case 't': b.append('\t'); break;
                    case 'r': b.append('\r'); break;
                    case 'b': b.append('\b'); break;
                    case 'f': b.append('\f'); break;
                    case 'u':
                        if (i + 4 > s.length()) throw new IllegalArgumentException("escape \\u truncado");
                        b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                        i += 4;
                        break;
                    default: throw new IllegalArgumentException("escape inválido");
                }
            }
        }

        private Double number() {
            int st = i;
            while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
            if (st == i) throw new IllegalArgumentException("valor inesperado");
            double d = Double.parseDouble(s.substring(st, i));
            if (Double.isNaN(d) || Double.isInfinite(d)) throw new IllegalArgumentException("número inválido");
            return d;
        }
    }
}
