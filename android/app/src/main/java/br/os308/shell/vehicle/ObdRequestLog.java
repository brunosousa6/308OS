package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Registro por requisição (OBD-01): anel com teto fixo ({@link #CAP}), só em memória, sem E/S. Cada entrada guarda
 * comando/PID, início/fim (relógio monotônico do provedor), resposta SANITIZADA (ASCII imprimível, CR/LF viram '|',
 * teto {@link #RAW_MAX}), classe do resultado, protocolo (ATDPN da conexão ou "-") e o motivo de recuperação que
 * precedeu o comando (só na 1ª entrada depois do motivo). Volume e retenção limitados: nada cresce com o tempo.
 */
public final class ObdRequestLog {
    public static final int CAP = 64;
    public static final int RAW_MAX = 48;

    public static final class Entry {
        public final String cmd, cls, raw, protocol, recovery;
        public final long startMs, endMs;

        Entry(String cmd, long startMs, long endMs, String raw, String cls, String protocol, String recovery) {
            this.cmd = cmd;
            this.startMs = startMs;
            this.endMs = endMs;
            this.raw = raw;
            this.cls = cls;
            this.protocol = protocol;
            this.recovery = recovery;
        }

        public long durationMs() { return endMs - startMs; }

        @Override public String toString() {
            return String.format(Locale.ROOT, "%d..%d %s %s p=%s '%s'%s", startMs, endMs, cmd, cls, protocol, raw,
                    recovery == null ? "" : " rec=" + recovery);
        }
    }

    private final Entry[] ring = new Entry[CAP];
    private int head, size;
    private long total;
    private String pendingRecovery;

    /** Texto seguro para log: só ASCII imprimível, quebras de linha viram '|', com teto. */
    public static String sanitize(String raw) {
        if (raw == null) return "";
        StringBuilder sb = new StringBuilder(Math.min(raw.length(), RAW_MAX + 1));
        for (int i = 0; i < raw.length() && sb.length() < RAW_MAX; i++) {
            char c = raw.charAt(i);
            if (c == '\r' || c == '\n') {
                if (sb.length() == 0 || sb.charAt(sb.length() - 1) != '|') sb.append('|');
            } else if (c >= 32 && c < 127) {
                sb.append(c);
            } else {
                sb.append('?');
            }
        }
        return sb.toString();
    }

    /** O próximo comando registrado leva este motivo (reinit, fechamento para reabrir, desync...). */
    public synchronized void recovery(String reason) { pendingRecovery = reason; }

    public synchronized void add(String cmd, long startMs, long endMs, String raw, String cls, String protocol) {
        Entry e = new Entry(cmd, startMs, endMs, sanitize(raw), cls, protocol == null ? "-" : protocol, pendingRecovery);
        pendingRecovery = null;
        ring[(head + size) % CAP] = e;
        if (size < CAP) size++;
        else head = (head + 1) % CAP;
        total++;
    }

    /** Mais antiga primeiro. */
    public synchronized List<Entry> snapshot() {
        List<Entry> out = new ArrayList<>(size);
        for (int i = 0; i < size; i++) out.add(ring[(head + i) % CAP]);
        return out;
    }

    public synchronized int size() { return size; }

    /** Total já registrado (inclui os que o anel descartou). */
    public synchronized long total() { return total; }

    public synchronized void clear() {
        head = 0;
        size = 0;
        pendingRecovery = null;
        java.util.Arrays.fill(ring, null);
    }
}
