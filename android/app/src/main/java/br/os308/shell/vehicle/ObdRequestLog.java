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
        /** P2-06: ordinal global (1 = primeiro já registrado), conexão RFCOMM e sequência de reinit vigentes ao registrar (0 = não informado). */
        public final long seq;
        public final int conn, reinit;

        Entry(String cmd, long startMs, long endMs, String raw, String cls, String protocol, String recovery, long seq, int conn, int reinit) {
            this.seq = seq;
            this.conn = conn;
            this.reinit = reinit;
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
    private long total, cleared;
    private int conn, reinit;
    private String pendingRecovery;

    /** Contexto aplicado às próximas entradas (P2-06): conexão RFCOMM (sobe a cada transport.open) e reinit do adaptador. */
    public synchronized void context(int conn, int reinit) {
        this.conn = conn;
        this.reinit = reinit;
    }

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

    /** Pedido de modo 09 (VIN 0902, calibração, CVN): a resposta carrega identificadores do veículo. Aceita espaços e minúsculas. */
    static boolean isMode09(String cmd) {
        if (cmd == null) return false;
        StringBuilder b = new StringBuilder(4);
        for (int i = 0; i < cmd.length() && b.length() < 2; i++) {
            char c = cmd.charAt(i);
            if (c != ' ') b.append(c);
        }
        return "09".contentEquals(b);
    }

    /**
     * Texto da resposta para guardar: respostas de MODO 09 (VIN em ISO-TP multiquadro só tem "4902" no 1º quadro, então a decisão é
     * pelo PEDIDO) com qualquer dígito (payload hex, com ou sem cabeçalho/linhas numeradas) viram um marcador sem conteúdo; status
     * do ELM sem dígito ("NO DATA", "?") ficam. Também mascara qualquer resposta que contenha 49 02 (VIN) mesmo a outro pedido
     * (pode haver falso positivo raro; é só diagnóstico).
     */
    static String mask(String cmd, String raw) {
        if (raw == null) return "";
        boolean digit = false;
        StringBuilder compact = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c >= '0' && c <= '9') digit = true;
            if (c != ' ' && c != (char) 13 && c != (char) 10) compact.append(Character.toUpperCase(c));
        }
        if ((isMode09(cmd) && digit) || compact.indexOf("4902") >= 0) return "[modo 09 omitido " + raw.length() + " car]";
        return sanitize(raw);
    }

    /** O próximo comando registrado leva este motivo (reinit, fechamento para reabrir, desync...). */
    public synchronized void recovery(String reason) { pendingRecovery = reason; }

    public synchronized void add(String cmd, long startMs, long endMs, String raw, String cls, String protocol) {
        Entry e = new Entry(cmd, startMs, endMs, mask(cmd, raw), cls, protocol == null ? "-" : protocol, pendingRecovery,
                total + 1, conn, reinit);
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

    /** Entradas que o anel descartou por estar cheio (NÃO inclui as apagadas por {@link #clear()}). */
    public synchronized long dropped() { return total - cleared - size; }

    /** Entradas apagadas por {@link #clear()} (perda declarada, distinta do descarte por teto). */
    public synchronized long cleared() { return cleared; }

    public synchronized void clear() {
        cleared += size;
        head = 0;
        size = 0;
        pendingRecovery = null;
        java.util.Arrays.fill(ring, null);
    }
}
