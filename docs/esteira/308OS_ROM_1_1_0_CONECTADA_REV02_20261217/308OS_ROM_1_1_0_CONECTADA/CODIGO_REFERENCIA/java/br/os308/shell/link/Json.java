package br.os308.shell.link;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** JSON mínimo (objeto, lista, texto, número, booleano, null), sem Android, com limite de profundidade. Entrada inválida lança exceção. */
public final class Json {
    private static final int MAX_DEPTH = 12;
    private final String s;
    private int i;

    private Json(String s) { this.s = s; }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> object(String text) {
        Json p = new Json(text);
        Object v = p.value(0);
        p.ws();
        if (p.i != text.length() || !(v instanceof Map)) throw new IllegalArgumentException("JSON: objeto esperado");
        return (Map<String, Object>) v;
    }

    private void ws() { while (i < s.length() && " \t\r\n".indexOf(s.charAt(i)) >= 0) i++; }

    private char next() {
        if (i >= s.length()) throw new IllegalArgumentException("JSON: fim inesperado");
        return s.charAt(i++);
    }

    private Object value(int depth) {
        if (depth > MAX_DEPTH) throw new IllegalArgumentException("JSON: profundidade");
        ws();
        char c = next();
        if (c == '"') return string();
        if (c == '{') {
            Map<String, Object> m = new LinkedHashMap<>();
            ws();
            if (i < s.length() && s.charAt(i) == '}') { i++; return m; }
            while (true) {
                ws();
                if (next() != '"') throw new IllegalArgumentException("JSON: chave");
                String k = string();
                ws();
                if (next() != ':') throw new IllegalArgumentException("JSON: ':'");
                m.put(k, value(depth + 1));
                ws();
                char e = next();
                if (e == '}') return m;
                if (e != ',') throw new IllegalArgumentException("JSON: objeto");
            }
        }
        if (c == '[') {
            List<Object> l = new ArrayList<>();
            ws();
            if (i < s.length() && s.charAt(i) == ']') { i++; return l; }
            while (true) {
                l.add(value(depth + 1));
                ws();
                char e = next();
                if (e == ']') return l;
                if (e != ',') throw new IllegalArgumentException("JSON: lista");
            }
        }
        i--;
        if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
        if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
        if (s.startsWith("null", i)) { i += 4; return null; }
        int b = i;
        while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
        if (b == i) throw new IllegalArgumentException("JSON: valor");
        String n = s.substring(b, i);
        if (n.indexOf('.') < 0 && n.indexOf('e') < 0 && n.indexOf('E') < 0) return Long.valueOf(n);
        return Double.valueOf(n);
    }

    private String string() {
        StringBuilder b = new StringBuilder();
        while (true) {
            char c = next();
            if (c == '"') return b.toString();
            if (c != '\\') { b.append(c); continue; }
            char e = next();
            switch (e) {
                case 'n': b.append('\n'); break;
                case 't': b.append('\t'); break;
                case 'r': b.append('\r'); break;
                case 'b': b.append('\b'); break;
                case 'f': b.append('\f'); break;
                case 'u':
                    if (i + 4 > s.length()) throw new IllegalArgumentException("JSON: \\u");
                    b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                    i += 4;
                    break;
                case '"': case '\\': case '/': b.append(e); break;
                default: throw new IllegalArgumentException("JSON: escape");
            }
        }
    }

    public static String write(Object v) {
        StringBuilder b = new StringBuilder();
        write(b, v);
        return b.toString();
    }

    private static void write(StringBuilder b, Object v) {
        if (v == null || v instanceof Boolean || v instanceof Number) { b.append(v); return; }
        if (v instanceof Map) {
            b.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> e : ((Map<?, ?>) v).entrySet()) {
                if (!first) b.append(',');
                first = false;
                write(b, String.valueOf(e.getKey()));
                b.append(':');
                write(b, e.getValue());
            }
            b.append('}');
            return;
        }
        if (v instanceof Iterable) {
            b.append('[');
            boolean first = true;
            for (Object o : (Iterable<?>) v) {
                if (!first) b.append(',');
                first = false;
                write(b, o);
            }
            b.append(']');
            return;
        }
        String t = String.valueOf(v);
        b.append('"');
        for (int k = 0; k < t.length(); k++) {
            char c = t.charAt(k);
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 0x20 || c == 0x2028 || c == 0x2029) b.append(String.format("\\u%04x", (int) c));
            else b.append(c);
        }
        b.append('"');
    }
}
