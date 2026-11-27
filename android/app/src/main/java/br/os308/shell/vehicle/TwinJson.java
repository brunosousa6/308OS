package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Parser JSON mínimo e ESTRITO para os cenários do Digital Twin (sem org.json: nos testes JVM o android.jar
 * devolve stubs). Mesmas regras do json.loads do Python usado em toolkit/twin.py:
 * inteiros (sem '.', 'e', 'E') viram Long; demais números, Double; NaN/Infinity e zeros à esquerda são erro;
 * chave duplicada: a última vence; caractere de controle cru em string é erro.
 * Resultado: Map (LinkedHashMap), List, String, Long, Double, Boolean ou null.
 */
public final class TwinJson {
    private final String s;
    private int i;

    private TwinJson(String s) { this.s = s; }

    public static Object parse(String text) {
        TwinJson p = new TwinJson(text);
        p.ws();
        Object v = p.value();
        p.ws();
        if (p.i != p.s.length()) throw p.err("texto após o valor");
        return v;
    }

    private TwinException err(String m) { return new TwinException("JSON inválido em " + i + ": " + m); }

    private void ws() {
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r') i++; else break;
        }
    }

    private Object value() {
        if (i >= s.length()) throw err("fim inesperado");
        char c = s.charAt(i);
        if (c == '{') return object();
        if (c == '[') return array();
        if (c == '"') return string();
        if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
        if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
        if (s.startsWith("null", i)) { i += 4; return null; }
        if (c == '-' || (c >= '0' && c <= '9')) return number();
        throw err("valor inesperado '" + c + "'");
    }

    private Map<String, Object> object() {
        Map<String, Object> m = new LinkedHashMap<>();
        i++;
        ws();
        if (i < s.length() && s.charAt(i) == '}') { i++; return m; }
        while (true) {
            ws();
            if (i >= s.length() || s.charAt(i) != '"') throw err("chave esperada");
            String k = string();
            ws();
            if (i >= s.length() || s.charAt(i) != ':') throw err("':' esperado");
            i++;
            ws();
            m.put(k, value());
            ws();
            if (i >= s.length()) throw err("fim inesperado");
            char c = s.charAt(i++);
            if (c == '}') return m;
            if (c != ',') throw err("',' ou '}' esperado");
        }
    }

    private List<Object> array() {
        List<Object> l = new ArrayList<>();
        i++;
        ws();
        if (i < s.length() && s.charAt(i) == ']') { i++; return l; }
        while (true) {
            ws();
            l.add(value());
            ws();
            if (i >= s.length()) throw err("fim inesperado");
            char c = s.charAt(i++);
            if (c == ']') return l;
            if (c != ',') throw err("',' ou ']' esperado");
        }
    }

    private String string() {
        StringBuilder b = new StringBuilder();
        i++;
        while (true) {
            if (i >= s.length()) throw err("string não terminada");
            char c = s.charAt(i++);
            if (c == '"') return b.toString();
            if (c < 0x20) throw err("caractere de controle em string");
            if (c != '\\') { b.append(c); continue; }
            if (i >= s.length()) throw err("escape incompleto");
            char e = s.charAt(i++);
            switch (e) {
                case '"': b.append('"'); break;
                case '\\': b.append('\\'); break;
                case '/': b.append('/'); break;
                case 'b': b.append('\b'); break;
                case 'f': b.append('\f'); break;
                case 'n': b.append('\n'); break;
                case 'r': b.append('\r'); break;
                case 't': b.append('\t'); break;
                case 'u':
                    if (i + 4 > s.length()) throw err("\\u incompleto");
                    try { b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); }
                    catch (NumberFormatException ex) { throw err("\\u inválido"); }
                    i += 4;
                    break;
                default: throw err("escape inválido");
            }
        }
    }

    private Object number() {
        int st = i;
        if (s.charAt(i) == '-') i++;
        if (i >= s.length()) throw err("número incompleto");
        if (s.charAt(i) == '0') {
            i++;
        } else if (s.charAt(i) >= '1' && s.charAt(i) <= '9') {
            while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
        } else {
            throw err("número inválido");
        }
        boolean isInt = true;
        if (i < s.length() && s.charAt(i) == '.') {
            isInt = false;
            i++;
            int d = i;
            while (i < s.length() && s.charAt(i) >= '0' && s.charAt(i) <= '9') i++;
            if (i == d) throw err("fração vazia");
        }
        if (i < s.length() && (s.charAt(i) == 'e' || s.charAt(i) == 'E')) {
            isInt = false;
            i++;
            if (i < s.length() && (s.charAt(i) == '+' || s.charAt(i) == '-')) i++;
            int d = i;
            while (i < s.length() && s.charAt(i) >= '0' && s.charAt(i) <= '9') i++;
            if (i == d) throw err("expoente vazio");
        }
        String t = s.substring(st, i);
        if (isInt) {
            try { return Long.valueOf(t); } catch (NumberFormatException ex) { return Double.valueOf(t); }
        }
        return Double.valueOf(t);
    }
}
