package br.os308.shell.media;

import java.util.Locale;

/**
 * Matemática do rádio FM (pura): frequência em unidades de 10 kHz (8750 = 87,5 MHz, mesmo formato do broadcast
 * ACTION_SEND_RADIO_FREQUENCE_NEW e do pedido de sintonia do ADR-008), passo de 0,1 MHz, dial 87,5–108 MHz e as
 * 6 favoritas por perfil (texto "9850,,10230,..." na chave pessoal "radio_presets").
 */
public final class RadioMath {
    public static final int FM_MIN = 8750, FM_MAX = 10800, STEP = 10, PRESETS = 6;

    private RadioMath() { }

    public static boolean isFm(Integer band) { return band != null && band >= 0 && band <= 2; }

    public static boolean inFm(int f) { return f >= FM_MIN && f <= FM_MAX; }

    /** Próxima frequência na grade de 0,1 MHz (dir = +1/-1), limitada à faixa. */
    public static int step(int f, int dir) {
        int aligned = Math.round(f / (float) STEP) * STEP;
        int n = aligned == f ? f + dir * STEP : (dir > 0 ? (int) Math.ceil(f / (double) STEP) * STEP : (int) Math.floor(f / (double) STEP) * STEP);
        return Math.max(FM_MIN, Math.min(FM_MAX, n));
    }

    public static String fmText(Integer f) {
        if (f == null) return "—";
        return String.format(Locale.US, "%.1f", f / 100.0).replace('.', ',');
    }

    public static float frac(int f) { return Math.max(0f, Math.min(1f, (f - FM_MIN) / (float) (FM_MAX - FM_MIN))); }

    /** Posição no dial (0..1) → frequência na grade de 0,1. */
    public static int fromFrac(float x) {
        float c = Math.max(0f, Math.min(1f, x));
        int f = Math.round((FM_MIN + c * (FM_MAX - FM_MIN)) / STEP) * STEP;
        return Math.max(FM_MIN, Math.min(FM_MAX, f));
    }

    public static Integer[] parsePresets(String s) {
        Integer[] out = new Integer[PRESETS];
        if (s == null) return out;
        String[] parts = s.split(",", -1);
        for (int i = 0; i < PRESETS && i < parts.length; i++) {
            try {
                int f = Integer.parseInt(parts[i].trim());
                if (inFm(f)) out[i] = f;
            } catch (NumberFormatException ignored) { /* vazio/inválido = slot livre */ }
        }
        return out;
    }

    public static String formatPresets(Integer[] p) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < PRESETS; i++) {
            if (i > 0) b.append(',');
            if (p != null && i < p.length && p[i] != null) b.append(p[i]);
        }
        return b.toString();
    }

    /** Cópia com o slot gravado (frequência fora da faixa FM = slot livre). */
    public static Integer[] setPreset(Integer[] p, int slot, int f) {
        Integer[] q = new Integer[PRESETS];
        for (int i = 0; i < PRESETS; i++) q[i] = p != null && i < p.length ? p[i] : null;
        if (slot >= 0 && slot < PRESETS) q[slot] = inFm(f) ? Integer.valueOf(f) : null;
        return q;
    }
}
