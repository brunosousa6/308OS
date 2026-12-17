package br.os308.shell.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Atalhos configuráveis da Início. Lista ordenada de ids: "s:&lt;tela&gt;" (tela do Shell) ou "a:&lt;pacote&gt;" (app instalado).
 * Guardada como CSV em uma preferência (por perfil). Lógica pura: ids desconhecidos/duplicados são descartados e a lista
 * é limitada a {@link #MAX}; preferência ausente = padrão seguro; preferência presente porém vazia = nenhum atalho.
 */
public final class Shortcuts {
    public static final String KEY = "home_shortcuts";
    public static final int MAX = 4;
    public static final String DEFAULT = "s:radio,s:bluetooth,s:parking,s:apps";

    /** Telas que podem virar atalho (chave do Shell -> rótulo). "settings"/"theme" ficam de fora (bloqueáveis ao dirigir). */
    private static final Map<String, String> SCREENS = new LinkedHashMap<>();
    static {
        String[][] t = {{"nav", "Mapa"}, {"music", "Mídia"}, {"radio", "Rádio"}, {"player", "Arquivos"}, {"bluetooth", "Telefone"},
                {"auto", "Android Auto"}, {"trip", "Carro"}, {"bordo", "Painel"}, {"tripab", "Computador original"},
                {"parking", "Estacionar"}, {"eq", "Som"}, {"maint", "Manutenção"}, {"history", "Minhas viagens"},
                {"tripcost", "Viagens e Custos"},
                {"cmdstatus", "Comandos (simulado)"},
                {"charts", "Gráficos"}, {"obd", "Motor"}, {"calib", "Calibração"}, {"blackbox", "Caixa-preta"},
                {"apps", "Apps"}, {"profiles", "Perfis"}};
        for (String[] e : t) SCREENS.put(e[0], e[1]);
    }

    private Shortcuts() {}

    public static List<String> screenKeys() { return new ArrayList<>(SCREENS.keySet()); }

    public static String screenLabel(String key) { String l = SCREENS.get(key); return l == null ? key : l; }

    public static boolean isApp(String id) { return id != null && id.startsWith("a:"); }

    public static boolean isScreen(String id) { return id != null && id.startsWith("s:"); }

    public static String target(String id) { return id == null || id.length() < 3 ? "" : id.substring(2); }

    public static String screenId(String key) { return "s:" + key; }

    public static String appId(String pkg) { return "a:" + pkg; }

    static boolean validPackage(String p) {
        if (p == null || p.length() < 3 || p.length() > 150 || p.indexOf('.') < 0) return false;
        for (int i = 0; i < p.length(); i++) {
            char c = p.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_' || c == '.')) return false;
        }
        return true;
    }

    public static boolean valid(String id) {
        if (isScreen(id)) return SCREENS.containsKey(target(id));
        if (isApp(id)) return validPackage(target(id));
        return false;
    }

    public static List<String> parse(String csv) {
        List<String> out = new ArrayList<>();
        if (csv == null) return out;
        for (String raw : csv.split(",")) {
            String id = raw.trim();
            if (valid(id) && !out.contains(id) && out.size() < MAX) out.add(id);
        }
        return out;
    }

    public static String serialize(List<String> ids) {
        StringBuilder sb = new StringBuilder();
        for (String id : parse(join(ids))) { if (sb.length() > 0) sb.append(','); sb.append(id); }
        return sb.toString();
    }

    private static String join(List<String> ids) {
        StringBuilder sb = new StringBuilder();
        if (ids != null) for (String s : ids) { if (sb.length() > 0) sb.append(','); sb.append(s); }
        return sb.toString();
    }

    public static List<String> defaults() { return new ArrayList<>(Arrays.asList(DEFAULT.split(","))); }

    public static List<String> load(KeyValueStore s) {
        String v = s.getString(KEY, null);
        return v == null ? defaults() : parse(v);
    }

    public static void save(KeyValueStore.Writable s, List<String> ids) { s.putString(KEY, serialize(ids)); }

    /** Devolve nova lista com o id no fim; igual à original se inválido, repetido ou cheia. */
    public static List<String> add(List<String> cur, String id) {
        List<String> r = new ArrayList<>(cur);
        if (valid(id) && !r.contains(id) && r.size() < MAX) r.add(id);
        return r;
    }

    public static List<String> remove(List<String> cur, String id) {
        List<String> r = new ArrayList<>(cur);
        r.remove(id);
        return r;
    }

    /** Move o item uma posição (dir -1 = para cima/esquerda, +1 = para baixo/direita); fora dos limites não muda. */
    public static List<String> move(List<String> cur, String id, int dir) {
        List<String> r = new ArrayList<>(cur);
        int i = r.indexOf(id), j = i + dir;
        if (i < 0 || j < 0 || j >= r.size()) return r;
        r.remove(i);
        r.add(j, id);
        return r;
    }
}
