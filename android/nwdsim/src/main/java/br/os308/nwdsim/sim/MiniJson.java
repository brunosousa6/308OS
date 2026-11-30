package br.os308.nwdsim.sim;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Leitor JSON mínimo (sem org.json, que na JVM de teste é um stub): objetos -> LinkedHashMap, arrays -> ArrayList,
 * números -> Double, true/false -> Boolean, null -> null, texto -> String. Só para os roteiros de replay.
 */
public final class MiniJson {
    private final String s;
    private int p;

    private MiniJson(String s) { this.s = s; }

    public static Object parse(String text) {
        MiniJson j = new MiniJson(text);
        j.ws();
        Object v = j.value();
        j.ws();
        if (j.p != j.s.length()) throw j.err("conteúdo após o fim do JSON");
        return v;
    }

    private IllegalArgumentException err(String m) { return new IllegalArgumentException("JSON inválido (pos " + p + "): " + m); }

    private void ws() {
        while (p < s.length() && Character.isWhitespace(s.charAt(p))) p++;
    }

    private Object value() {
        if (p >= s.length()) throw err("fim inesperado");
        char c = s.charAt(p);
        if (c == '{') return object();
        if (c == '[') return array();
        if (c == '"') return string();
        if (s.startsWith("true", p)) { p += 4; return Boolean.TRUE; }
        if (s.startsWith("false", p)) { p += 5; return Boolean.FALSE; }
        if (s.startsWith("null", p)) { p += 4; return null; }
        return number();
    }

    private Map<String, Object> object() {
        Map<String, Object> m = new LinkedHashMap<>();
        p++;
        ws();
        if (p < s.length() && s.charAt(p) == '}') { p++; return m; }
        while (true) {
            ws();
            if (p >= s.length() || s.charAt(p) != '"') throw err("chave esperada");
            String k = string();
            ws();
            if (p >= s.length() || s.charAt(p) != ':') throw err("':' esperado");
            p++;
            ws();
            m.put(k, value());
            ws();
            if (p >= s.length()) throw err("fim inesperado");
            char c = s.charAt(p++);
            if (c == '}') return m;
            if (c != ',') throw err("',' ou '}' esperado");
        }
    }

    private List<Object> array() {
        List<Object> l = new ArrayList<>();
        p++;
        ws();
        if (p < s.length() && s.charAt(p) == ']') { p++; return l; }
        while (true) {
            ws();
            l.add(value());
            ws();
            if (p >= s.length()) throw err("fim inesperado");
            char c = s.charAt(p++);
            if (c == ']') return l;
            if (c != ',') throw err("',' ou ']' esperado");
        }
    }

    private String string() {
        StringBuilder b = new StringBuilder();
        p++;
        while (p < s.length()) {
            char c = s.charAt(p++);
            if (c == '"') return b.toString();
            if (c != '\\') { b.append(c); continue; }
            if (p >= s.length()) break;
            char e = s.charAt(p++);
            switch (e) {
                case 'n': b.append('\n'); break;
                case 't': b.append('\t'); break;
                case 'r': b.append('\r'); break;
                case 'b': b.append('\b'); break;
                case 'f': b.append('\f'); break;
                case 'u':
                    if (p + 4 > s.length()) throw err("escape \\u truncado");
                    try {
                        b.append((char) Integer.parseInt(s.substring(p, p + 4), 16));
                    } catch (NumberFormatException ex) {
                        throw err("escape \\u inválido");
                    }
                    p += 4;
                    break;
                default: b.append(e);
            }
        }
        throw err("string sem fim");
    }

    private Double number() {
        int st = p;
        while (p < s.length() && "+-0123456789.eE".indexOf(s.charAt(p)) >= 0) p++;
        if (st == p) throw err("valor inesperado '" + s.charAt(p) + "'");
        try {
            return Double.valueOf(Double.parseDouble(s.substring(st, p)));
        } catch (NumberFormatException e) {
            throw err("número inválido");
        }
    }
}
