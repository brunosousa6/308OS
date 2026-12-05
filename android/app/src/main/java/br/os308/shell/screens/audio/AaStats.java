package br.os308.shell.screens.audio;

/**
 * Telemetria do DSP de mídia do motor Android Auto: {"v":1,"cfg":b,"bypass":b,"streams":n,"peak":0..1,"clip":n,"gr":dB}
 * (IAaEngine.getDspStats). Leitor tolerante sem org.json (é stub nos testes JVM do app): chaves ausentes ficam em zero/false.
 */
public final class AaStats {
    /** Config recebida pelo motor; motor em bypass; nº de fluxos de mídia ativos. */
    public final boolean cfg, bypass;
    public final int streams;
    public final float peak;
    public final long clip;
    public final float gr;

    public AaStats(boolean cfg, boolean bypass, int streams, float peak, long clip, float gr) {
        this.cfg = cfg; this.bypass = bypass; this.streams = streams; this.peak = peak; this.clip = clip; this.gr = gr;
    }

    /** null se o texto não parece um objeto de stats. */
    public static AaStats parse(String json) {
        if (json == null) return null;
        String s = json.trim();
        if (s.length() < 2 || s.charAt(0) != '{') return null;
        return new AaStats(bool(s, "cfg"), bool(s, "bypass"), (int) num(s, "streams"), (float) num(s, "peak"), (long) num(s, "clip"), (float) num(s, "gr"));
    }

    private static String raw(String s, String key) {
        String k = "\"" + key + "\"";
        int i = s.indexOf(k);
        if (i < 0) return null;
        i = s.indexOf(':', i + k.length());
        if (i < 0) return null;
        int j = i + 1;
        while (j < s.length() && s.charAt(j) == ' ') j++;
        int e = j;
        while (e < s.length() && s.charAt(e) != ',' && s.charAt(e) != '}') e++;
        return s.substring(j, e).trim();
    }

    private static boolean bool(String s, String key) {
        String r = raw(s, key);
        return "true".equals(r) || "1".equals(r);
    }

    private static double num(String s, String key) {
        String r = raw(s, key);
        if (r == null) return 0;
        try { double d = Double.parseDouble(r); return d == d && !Double.isInfinite(d) ? d : 0; } catch (NumberFormatException e) { return 0; }
    }
}
