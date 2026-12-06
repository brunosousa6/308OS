package br.os308.shell.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Exibição da central de notificações conforme o modo condução. Lógica pura. */
public final class NotificationPolicy {
    private NotificationPolicy() {}

    /** Com o modo ativo e a opção ligada, a lista vira só um resumo (sem título/texto/abrir app). */
    public static boolean collapsed(boolean driveActive, boolean hideInDrive) { return driveActive && hideInDrive; }

    public static String summary(int count) {
        if (count <= 0) return "Nenhuma notificação";
        return count + (count == 1 ? " notificação guardada" : " notificações guardadas") + " até o veículo parar";
    }

    /** Contagem por pacote, na ordem da primeira aparição. */
    public static Map<String, Integer> countByPackage(List<String> pkgs) {
        Map<String, Integer> m = new LinkedHashMap<>();
        if (pkgs == null) return m;
        for (String p : pkgs) {
            String k = p == null ? "" : p;
            Integer c = m.get(k);
            m.put(k, c == null ? 1 : c + 1);
        }
        return m;
    }

    /** Corpo exibido: vazio quando recolhido. Título curto: máx. 60 caracteres. */
    public static String body(String text, boolean collapsed) {
        return collapsed || text == null ? "" : text;
    }

    public static String shortTitle(String t) {
        if (t == null) return "";
        return t.length() <= 60 ? t : t.substring(0, 59) + "…";
    }

    public static List<String> limit(List<String> in, int max) {
        List<String> r = new ArrayList<>();
        if (in == null) return r;
        for (String s : in) { if (r.size() >= max) break; r.add(s); }
        return r;
    }
}
