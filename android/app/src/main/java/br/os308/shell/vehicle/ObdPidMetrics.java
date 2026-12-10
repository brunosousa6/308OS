package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Métricas por PID/comando (latência p50/p90/p99 sobre as últimas {@value #RING} tentativas, sucesso, NO DATA, timeout,
 * idade do último DATA e causa da última falha). Pura e sincronizada; alimentada pela thread de coleta. A exportação é
 * SANITIZADA: só comandos da lista fechada da {@link ObdGuard}, números e rótulos fixos (nunca MAC, nome, texto de erro).
 * (ObdMetrics continua sendo o formatador de linhas da UI; esta classe é separada para não mexer nas assinaturas dele.)
 */
public final class ObdPidMetrics {
    public static final int RING = 256;
    private static final int MAX_KEYS = 96;

    /** DECODER_ERROR: resposta DATA do adaptador que o decoder local rejeitou (soma em errors; nunca atualiza lastDataAt). */
    public enum Outcome { DATA, NO_DATA, TIMEOUT, ERROR, UNABLE_TO_CONNECT, DECODER_ERROR }

    public static Outcome outcomeOf(String replyStatus) {
        if ("DATA".equals(replyStatus) || "OK".equals(replyStatus)) return Outcome.DATA;
        if ("NO DATA".equals(replyStatus)) return Outcome.NO_DATA;
        if ("UNABLE TO CONNECT".equals(replyStatus)) return Outcome.UNABLE_TO_CONNECT;
        return Outcome.ERROR;
    }

    /** Linha de métricas de um comando. latências em ms, -1 = sem amostra; ageMs = desde o último DATA (-1 = nunca). */
    public static final class Row {
        public final String cmd;
        public final long attempts, data, noData, timeouts, errors;
        public final long p50, p90, p99, ageMs;
        public final Outcome last;

        Row(String cmd, long attempts, long data, long noData, long timeouts, long errors, long p50, long p90, long p99,
            long ageMs, Outcome last) {
            this.cmd = cmd;
            this.attempts = attempts;
            this.data = data;
            this.noData = noData;
            this.timeouts = timeouts;
            this.errors = errors;
            this.p50 = p50;
            this.p90 = p90;
            this.p99 = p99;
            this.ageMs = ageMs;
            this.last = last;
        }

        /** Fração de tentativas com DATA (0..1; 0 sem tentativas). */
        public double successRate() { return attempts == 0 ? 0 : (double) data / attempts; }
    }

    private static final class Stat {
        final long[] lat = new long[RING];
        int n, head;
        long attempts, data, noData, timeouts, errors, lastDataAt = Long.MIN_VALUE;
        Outcome last;
    }

    private final Map<String, Stat> stats = new TreeMap<>();

    public synchronized void record(String cmd, Outcome o, long latencyMs, long now) {
        Stat s = stats.get(cmd);
        if (s == null) {
            if (stats.size() >= MAX_KEYS) return;       // lista fechada: nunca cresce sem limite
            s = new Stat();
            stats.put(cmd, s);
        }
        s.attempts++;
        s.lat[s.head] = Math.max(0L, latencyMs);
        s.head = (s.head + 1) % RING;
        if (s.n < RING) s.n++;
        s.last = o;
        switch (o) {
            case DATA: s.data++; s.lastDataAt = now; break;
            case NO_DATA: s.noData++; break;
            case TIMEOUT: s.timeouts++; break;
            default: s.errors++; break;
        }
    }

    public synchronized void clear() { stats.clear(); }

    public synchronized Row row(String cmd, long now) {
        Stat s = stats.get(cmd);
        return s == null ? null : toRow(cmd, s, now);
    }

    public synchronized List<Row> rows(long now) {
        List<Row> out = new ArrayList<>();
        for (Map.Entry<String, Stat> e : stats.entrySet()) out.add(toRow(e.getKey(), e.getValue(), now));
        return Collections.unmodifiableList(out);
    }

    private static Row toRow(String cmd, Stat s, long now) {
        long[] c = Arrays.copyOf(s.lat, s.n);
        Arrays.sort(c);
        return new Row(cmd, s.attempts, s.data, s.noData, s.timeouts, s.errors, pct(c, 50), pct(c, 90), pct(c, 99),
                s.lastDataAt == Long.MIN_VALUE ? -1 : Math.max(0L, now - s.lastDataAt), s.last);
    }

    /** Percentil por posto mais próximo; -1 sem amostras. */
    static long pct(long[] sorted, int p) {
        if (sorted.length == 0) return -1;
        int idx = (int) Math.ceil(p / 100.0 * sorted.length) - 1;
        return sorted[Math.max(0, Math.min(sorted.length - 1, idx))];
    }

    /** Exportação sanitizada em texto (uma linha por comando). */
    public synchronized String export(long now) {
        StringBuilder sb = new StringBuilder();
        for (Row r : rows(now)) {
            sb.append(String.format(Locale.ROOT, "%s n=%d ok=%d nodata=%d timeout=%d err=%d p50=%d p90=%d p99=%d age=%d last=%s%n",
                    r.cmd, r.attempts, r.data, r.noData, r.timeouts, r.errors, r.p50, r.p90, r.p99, r.ageMs,
                    r.last == null ? "-" : r.last.name()));
        }
        return sb.toString();
    }

    /** Exportação sanitizada em JSON (sem dependências). */
    public synchronized String exportJson(long now) {
        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        for (Row r : rows(now)) {
            if (!first) sb.append(',');
            first = false;
            sb.append(String.format(Locale.ROOT,
                    "{\"cmd\":\"%s\",\"attempts\":%d,\"data\":%d,\"no_data\":%d,\"timeouts\":%d,\"errors\":%d,"
                            + "\"p50\":%d,\"p90\":%d,\"p99\":%d,\"age_ms\":%d,\"last\":\"%s\"}",
                    r.cmd, r.attempts, r.data, r.noData, r.timeouts, r.errors, r.p50, r.p90, r.p99, r.ageMs,
                    r.last == null ? "-" : r.last.name()));
        }
        return sb.append(']').toString();
    }
}
