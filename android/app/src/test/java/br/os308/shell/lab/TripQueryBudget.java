package br.os308.shell.lab;

/** PoC A6b (SOMENTE TESTE): orçamento GLOBAL, janela deslizante de 10 s, 3 quadros. Reserva em bloco; nunca devolvida. */
public final class TripQueryBudget {
    public static final long WINDOW_MS = 10_000;
    public static final int MAX_FRAMES = 3;

    private final long[] stamps = new long[MAX_FRAMES];
    private int n;

    /** Reserva {@code frames} vagas de uma vez (tudo ou nada). */
    public synchronized boolean tryReserve(long nowMs, int frames) {
        int w = 0;
        for (int i = 0; i < n; i++) if (nowMs - stamps[i] < WINDOW_MS && nowMs >= stamps[i]) stamps[w++] = stamps[i];
        n = w;
        if (frames <= 0 || n + frames > MAX_FRAMES) return false;
        for (int i = 0; i < frames; i++) stamps[n++] = nowMs;
        return true;
    }
}
