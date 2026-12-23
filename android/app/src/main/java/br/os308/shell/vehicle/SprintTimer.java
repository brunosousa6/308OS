package br.os308.shell.vehicle;

/**
 * Mede arrancada (0 a N) e retomada (A a B) com as leituras de velocidade que o app já tem. Pura, relógio monotônico. Como o OBD relê
 * a velocidade a cada segundo, o resultado sai com a margem honesta: mínimo e máximo possíveis entre duas leituras, e o valor
 * estimado por interpolação. Freou, faltou leitura ou demorou demais: descarta.
 */
public final class SprintTimer {
    public static final class Result {
        public final int fromKmh, toKmh;
        public final double seconds, minSeconds, maxSeconds;
        Result(int from, int to, double seconds, double min, double max) {
            this.fromKmh = from;
            this.toKmh = to;
            this.seconds = seconds;
            this.minSeconds = min;
            this.maxSeconds = max;
        }
        /** Leituras espaçadas demais para o número dizer algo: a margem passa de um quarto do tempo. */
        public boolean rough() { return maxSeconds - minSeconds > 0.5 * seconds; }
    }

    static final long MAX_GAP_MS = 2500, MAX_RUN_MS = 60_000;
    static final double DROP_KMH = 3, STOPPED_KMH = 1;

    private final int from, to;
    private long lastAt = Long.MIN_VALUE, startLo, startHi;
    private double last, peak, start;
    private boolean running;

    public SprintTimer(int fromKmh, int toKmh) {
        if (fromKmh < 0 || toKmh <= fromKmh) throw new IllegalArgumentException("faixa");
        from = fromKmh;
        to = toKmh;
    }

    public boolean running() { return running; }

    /** @param kmh leitura REAL e nova; null = sem dado. Repetir a leitura anterior com carimbo novo estraga a medida: não faça. */
    public Result onSpeed(Double kmh, long atMs) {
        if (kmh == null || kmh.isNaN() || kmh < 0) { cancel(); return null; }
        if (lastAt != Long.MIN_VALUE && atMs <= lastAt) return null;
        boolean gap = lastAt == Long.MIN_VALUE || atMs - lastAt > MAX_GAP_MS;
        Result out = null;
        if (gap) running = false;
        else {
            if (running && (kmh < peak - DROP_KMH || atMs - startLo > MAX_RUN_MS)) running = false;
            boolean leaves = from == 0 ? last <= STOPPED_KMH && kmh > STOPPED_KMH : last < from && kmh >= from;
            if (!running && leaves) {
                running = true;
                startLo = lastAt;
                startHi = atMs;
                // saindo do zero a reta entre as leituras não diz a hora da saída: meio do intervalo
                start = from == 0 ? (lastAt + atMs) / 2.0 : cross(from, kmh, atMs);
                peak = kmh;
            }
            if (running) {
                peak = Math.max(peak, kmh);
                if (last < to && kmh >= to) {
                    double end = cross(to, kmh, atMs), min = Math.max(0, lastAt - startHi), max = atMs - startLo;
                    running = false;
                    if (end > start) out = new Result(from, to, (end - start) / 1000, min / 1000, max / 1000);
                }
            }
        }
        last = kmh;
        lastAt = atMs;
        return out;
    }

    private double cross(double target, double kmh, long atMs) { return lastAt + (atMs - lastAt) * (target - last) / (kmh - last); }

    public void cancel() { running = false; lastAt = Long.MIN_VALUE; }
}
