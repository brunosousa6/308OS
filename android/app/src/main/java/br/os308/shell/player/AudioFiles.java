package br.os308.shell.player;

import java.util.Locale;

/**
 * Filtros de nome para a varredura de áudio local/USB (puro). Extensões que o Android 7.1 decodifica nativamente
 * (mp3, aac/m4a, ogg, flac, wav, amr, mid); lista fechada: nada de bibliotecas novas. Metadados ID3 NÃO são lidos
 * (varredura só por nome de arquivo); o título exibido vem do nome.
 */
public final class AudioFiles {
    private static final String[] EXT = {"mp3", "m4a", "aac", "ogg", "oga", "flac", "wav", "amr", "mid"};
    public static final int MAX_DEPTH = 6, MAX_FILES = 5000;

    private AudioFiles() { }

    public static boolean isAudio(String name) {
        if (name == null) return false;
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || dot == name.length() - 1 || name.startsWith(".")) return false;
        String e = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        for (String x : EXT) if (x.equals(e)) return true;
        return false;
    }

    /** Pastas que não valem a varredura (ocultas, do Android, lixeira do USB). */
    public static boolean skipDir(String name) {
        if (name == null || name.isEmpty()) return true;
        return name.startsWith(".") || name.equalsIgnoreCase("Android") || name.equalsIgnoreCase("LOST.DIR")
                || name.equalsIgnoreCase("System Volume Information") || name.startsWith("$");
    }

    /** "03 - Nome da música.mp3" -> "03 - Nome da música". */
    public static String titleOf(String path) {
        if (path == null) return "";
        int slash = Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\'));
        String n = slash >= 0 ? path.substring(slash + 1) : path;
        int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(0, dot) : n;
    }

    /** "mm:ss" (ou "—" se desconhecido). */
    public static String clock(int ms) {
        if (ms < 0) return "—";
        int s = ms / 1000;
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }
}
