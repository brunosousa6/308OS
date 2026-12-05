package br.os308.shell.screens.audio;

/**
 * Medidor de pico/clipping (lógica pura). O pico do player é máximo desde o início da faixa (sem reset exposto), por isso o
 * texto diz "pico da faixa"; o alerta de clipping acende pelo AUMENTO de clipCount desde a base e fica {@link #HOLD_MS}.
 */
public final class MeterModel {
    public static final long HOLD_MS = 3000;
    public static final double FLOOR_DB = -60.0;

    private float peak;
    private long last;
    private long clipUntil;
    private boolean valid;

    /** Sem medição (nada tocando pelo DSP). */
    public void clear() { valid = false; peak = 0; clipUntil = 0; }

    /** Apaga o alerta de clipping (toque no medidor). */
    public void rebase() { clipUntil = 0; }

    public void update(float peakLin, long clipCount, long nowMs) {
        peak = peakLin;
        if (!valid || clipCount < last) last = clipCount;              // 1ª leitura ou contador reiniciado (nova faixa): sem alerta
        else if (clipCount > last) clipUntil = nowMs + HOLD_MS;        // houve clipping desde a leitura anterior
        last = clipCount;
        valid = true;
    }

    public boolean valid() { return valid; }

    public boolean clipping(long nowMs) { return valid && nowMs < clipUntil; }

    public double peakDbfs() { return peak <= 1e-6f ? -120.0 : 20.0 * Math.log10(peak); }

    /** 0..1 na faixa -60..0 dBFS. */
    public float fraction() {
        if (!valid) return 0f;
        double d = peakDbfs();
        return (float) Math.max(0.0, Math.min(1.0, (d - FLOOR_DB) / -FLOOR_DB));
    }

    /** "-3,2 dBFS", "silêncio" ou "—" (sem medição). */
    public String value() {
        if (!valid) return "—";
        double d = peakDbfs();
        return d <= -100 ? "silêncio" : StudioMath.db(d).replace(" dB", " dBFS");
    }
}
