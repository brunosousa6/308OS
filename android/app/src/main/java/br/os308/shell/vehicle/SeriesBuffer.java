package br.os308.shell.vehicle;

/**
 * Buffer circular de UMA série de sensor: uma casa por segundo, arrays primitivos preenchidos uma vez (nenhuma alocação por
 * amostra nem por leitura). Cada casa guarda o segundo a que pertence: casa cujo segundo não confere é LACUNA (NaN) — dado
 * que não chegou nunca vira 0 nem é interpolado. Várias amostras no mesmo segundo: vale a última. Sem Android.
 */
public final class SeriesBuffer {
    /** Cobre a maior janela (15 min). */
    public static final int CAPACITY = 900;

    private final float[] val = new float[CAPACITY];
    private final long[] sec = new long[CAPACITY];
    private long lastSec = Long.MIN_VALUE;
    /** Relógio que volta mais que isto (central sem RTC) descarta a linha do tempo anterior. */
    static final long BACKWARD_TOLERANCE_S = 2;

    public SeriesBuffer() { clear(); }

    public synchronized void clear() {
        java.util.Arrays.fill(sec, Long.MIN_VALUE);
        java.util.Arrays.fill(val, Float.NaN);
        lastSec = Long.MIN_VALUE;
    }

    /** Guarda a amostra no segundo de {@code nowMs}. NaN/infinito é ignorado (a casa fica lacuna). Sem alocação. */
    public synchronized void push(long nowMs, float v) {
        if (Float.isNaN(v) || Float.isInfinite(v) || nowMs < 0) return;
        long s = nowMs / 1000;
        if (lastSec != Long.MIN_VALUE && lastSec - s > BACKWARD_TOLERANCE_S) clear();   // relógio voltou: nada "do futuro"
        if (s > lastSec) lastSec = s;
        int i = (int) (s % CAPACITY);
        val[i] = v;
        sec[i] = s;
    }

    /**
     * Copia a janela dos últimos {@code count} segundos (do mais antigo ao mais novo, terminando em {@code nowMs}) para
     * {@code out} (pré-alocado, tamanho &gt;= count); lacuna = NaN. @return amostras válidas copiadas. Sem alocação.
     */
    public synchronized int window(long nowMs, int count, float[] out) {
        int n = Math.min(count, Math.min(CAPACITY, out.length));
        long end = nowMs / 1000;
        int valid = 0;
        for (int k = 0; k < n; k++) {
            long s = end - (n - 1 - k);
            int i = (int) (((s % CAPACITY) + CAPACITY) % CAPACITY);
            if (sec[i] == s) {
                out[k] = val[i];
                valid++;
            } else {
                out[k] = Float.NaN;
            }
        }
        return valid;
    }

    /** Última amostra válida dentro dos últimos {@code maxAgeSec} s; NaN se nenhuma. Sem alocação. */
    public synchronized float latest(long nowMs, int maxAgeSec) {
        long end = nowMs / 1000;
        for (int a = 0; a <= Math.min(maxAgeSec, CAPACITY - 1); a++) {
            long s = end - a;
            int i = (int) (((s % CAPACITY) + CAPACITY) % CAPACITY);
            if (sec[i] == s) return val[i];
        }
        return Float.NaN;
    }
}
