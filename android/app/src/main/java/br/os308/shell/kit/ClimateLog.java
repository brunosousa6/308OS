package br.os308.shell.kit;

/**
 * Últimos 30 minutos das três temperaturas do ar (cabine e duas saídas) e a frase de resfriamento. Casas de 10 s; casa sem
 * leitura é buraco (NaN), nunca zero nem interpolação. Simulado e real não se misturam: trocou, o histórico é apagado.
 * Relógio monotônico. Sem Android.
 */
public final class ClimateLog {
    public static final int CABIN = 0, OUT_1 = 1, OUT_2 = 2, SERIES = 3;
    public static final long SLOT_MS = 10_000;
    public static final int SLOTS = 180;

    /** Queda menor que isto não vira frase. */
    static final float MIN_DROP_C = 5f;
    /** Saída que voltou a subir mais que isto reaqueceu: a frase some. */
    static final float REHEAT_C = 2f;
    /** Folga para "perto do máximo": a descida conta a partir daí. */
    static final float NEAR_C = 1f;
    /** Casas de patamar antes da queda para saber que ela foi vista desde o começo. */
    static final int PLATEAU_SLOTS = 3;

    private final float[][] val = new float[SERIES][SLOTS];
    private final long[][] slot = new long[SERIES][SLOTS];
    private boolean simulated, empty = true;

    public ClimateLog() { clear(); }

    public synchronized void clear() {
        for (int s = 0; s < SERIES; s++) java.util.Arrays.fill(slot[s], -1L);
        simulated = false;
        empty = true;
    }

    /**
     * Guarda uma leitura VIVA. {@code atMs} é o instante em que o módulo falou (agora menos a idade), não o da consulta:
     * assim o prazo de validade não estica o último valor para dentro do buraco, e repetir a consulta não muda nada.
     */
    public synchronized void add(int series, float v, long atMs, boolean sim) {
        if (Float.isNaN(v) || Float.isInfinite(v) || atMs < 0) return;
        if (!empty && sim != simulated) clear();
        simulated = sim;
        empty = false;
        long n = atMs / SLOT_MS;
        int i = (int) (n % SLOTS);
        if (slot[series][i] > n) return;
        slot[series][i] = n;
        val[series][i] = v;
    }

    /** true se o histórico guardado é simulado. */
    public synchronized boolean simulated() { return simulated; }

    /** Janela de 30 min terminando em {@code nowMs}, da mais antiga à mais nova; buraco = NaN. @return casas com dado. */
    public synchronized int window(int series, long nowMs, float[] out) {
        long end = nowMs / SLOT_MS;
        int valid = 0;
        for (int k = 0; k < SLOTS; k++) {
            float v = at(series, end - (SLOTS - 1 - k));
            out[k] = v;
            if (!Float.isNaN(v)) valid++;
        }
        return valid;
    }

    private float at(int series, long n) {
        if (n < 0) return Float.NaN;
        int i = (int) (n % SLOTS);
        return slot[series][i] == n ? val[series][i] : Float.NaN;
    }

    /**
     * "saída a 9 °C em 6 minutos", ou null quando não há o que afirmar. Olha só o trecho contínuo que chega até agora e a
     * última descida dele: do último ponto perto do máximo até a primeira chegada ao mínimo (em graus inteiros).
     */
    public synchronized String phrase(int series, long nowMs) {
        long now = nowMs / SLOT_MS, oldest = now - (SLOTS - 1);
        long end = Float.isNaN(at(series, now)) ? now - 1 : now;
        float current = at(series, end);
        if (Float.isNaN(current)) return null;
        // volta no tempo até um buraco ou até um período mais frio anterior (outro ciclo)
        long first = end, peakAt = end;
        float peak = current;
        boolean cut = true;                       // parou por buraco ou pelo fim da janela: o começo não foi visto
        while (first - 1 >= oldest) {
            float v = at(series, first - 1);
            if (Float.isNaN(v)) break;
            if (v < peak - REHEAT_C) {
                cut = false;
                break;
            }
            first--;
            if (v > peak) {
                peak = v;
                peakAt = first;
            }
        }
        float low = current;
        for (long n = peakAt; n <= end; n++) low = Math.min(low, at(series, n));
        if (peak - low < MIN_DROP_C || current > low + REHEAT_C) return null;
        long arrival = peakAt;
        while (Math.round(at(series, arrival)) > Math.round(low)) arrival++;
        long begin = arrival;
        while (at(series, begin) < peak - NEAR_C) begin--;
        // descida já em andamento quando a coleta (re)começou: o tempo sairia menor que o real
        if (cut && begin - first < PLATEAU_SLOTS) return null;
        long minutes = Math.max(1, Math.round((arrival - begin) * SLOT_MS / 60_000.0));
        return "saída a " + Math.round(low) + " °C em " + minutes + (minutes == 1 ? " minuto" : " minutos");
    }
}
