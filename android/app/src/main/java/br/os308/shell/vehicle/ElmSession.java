package br.os308.shell.vehicle;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Sessão ELM327 sobre um {@link ElmTransport}: envio com retry, parse de respostas, init. Porta de toolkit/obd_elm.py. */
public final class ElmSession {
    /** Resposta limpa: sem eco/prompt/SEARCHING. status = DATA | OK | erro classificado | EMPTY | OTHER. */
    public static final class Reply {
        public final String cmd;
        public final List<String> lines;
        public final String status;

        Reply(String cmd, List<String> lines, String status) {
            this.cmd = cmd;
            this.lines = lines;
            this.status = status;
        }

        @Override public String toString() { return "Reply(" + cmd + ", " + lines + ", " + status + ")"; }
    }

    private static final Pattern HEX = Pattern.compile("^[0-9A-F]+$");
    private static final String[][] STATUS_ORDER = {
        {"UNABLE TO CONNECT", "UNABLE TO CONNECT"}, {"NO DATA", "NO DATA"}, {"STOPPED", "STOPPED"},
        {"BUFFER FULL", "BUFFER FULL"}, {"CAN ERROR", "ERROR"}, {"BUS ERROR", "ERROR"}, {"DATA ERROR", "ERROR"},
        {"ERROR", "ERROR"},
    };

    private final ElmTransport transport;
    private final long timeoutMs;
    private final int retries;
    private final long initTimeoutMs;
    /** Prazo total de um comando quando o ELM responde SEARCHING... (busca de protocolo). */
    private long searchTimeoutMs = 15_000;
    public void setSearchTimeoutMs(long ms) { searchTimeoutMs = ms; }
    private String adapterId;
    private List<String> initWarnings = new ArrayList<>();

    public ElmSession(ElmTransport transport, long timeoutMs, int retries, long initTimeoutMs) {
        this.transport = transport;
        this.timeoutMs = timeoutMs;
        this.retries = retries;
        this.initTimeoutMs = initTimeoutMs;
    }

    public ElmSession(ElmTransport transport) { this(transport, 2000, 2, 5000); }

    /** Observador de cada comando (diagnóstico em campo): status DATA/OK/.../TIMEOUT, latência e resposta crua. */
    public interface Tracer { void trace(String cmd, String status, long ms, String raw); }
    private volatile Tracer tracer;
    public void setTracer(Tracer t) { tracer = t; }

    private void emit(String cmd, String status, long t0, CharSequence raw) {
        Tracer t = tracer;
        if (t == null) return;
        String r = raw.toString().replace("\r", "\\r").replace("\n", "\\n");
        if (r.length() > 80) r = r.substring(0, 80) + "…";
        t.trace(cmd, status, (System.nanoTime() - t0) / 1_000_000L, r);
    }

    public String adapterId() { return adapterId; }
    public List<String> initWarnings() { return initWarnings; }

    /** Normaliza uma linha de resposta (sem espaços, maiúsculas) se for hexadecimal par começando por 41 PID; senão null. */
    static String hexLineFor(String line, int pid) {
        String h = line.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
        String pref = String.format(Locale.ROOT, "41%02X", pid);
        if (HEX.matcher(h).matches() && h.length() % 2 == 0 && h.startsWith(pref)) return h;
        return null;
    }

    public static Reply parseReply(String raw, String cmd) {
        String cleaned = raw.replace("\u0000", "").replace('>', '\r');
        List<String> lines = new ArrayList<>();
        for (String part : cleaned.split("[\r\n]+")) {
            String ln = part.trim();
            if (ln.isEmpty() || ln.toUpperCase(Locale.ROOT).replace(" ", "").equals(cmd)
                    || ln.toUpperCase(Locale.ROOT).startsWith("SEARCHING")) continue;
            lines.add(ln);
        }
        if (lines.isEmpty()) return new Reply(cmd, lines, "EMPTY");
        if (cmd.startsWith("01")) {
            int pid = Integer.parseInt(cmd.substring(2), 16);
            for (String ln : lines) {
                String h = hexLineFor(ln, pid);
                if (h != null) {
                    if (h.length() / 2 - 2 >= Obd2Decoder.pidLen(pid)) return new Reply(cmd, lines, "DATA");
                    return new Reply(cmd, lines, "ERROR"); // curta demais
                }
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) sb.append(i == 0 ? "" : " | ").append(lines.get(i));
        String up = sb.toString().toUpperCase(Locale.ROOT);
        for (String[] kv : STATUS_ORDER) if (up.contains(kv[0])) return new Reply(cmd, lines, kv[1]);
        for (String ln : lines) if (ln.equals("?")) return new Reply(cmd, lines, "?");
        for (String ln : lines) if (ln.equalsIgnoreCase("OK")) return new Reply(cmd, lines, "OK");
        return new Reply(cmd, lines, "OTHER");
    }

    /** Reply(DATA) -> valor decodificado (fórmulas do Obd2Decoder, arredondado a 2 casas como no Python); senão null. */
    public static Obd2Decoder.Value decodeReply(Reply r) {
        if (!"DATA".equals(r.status)) return null;
        int pid = Integer.parseInt(r.cmd.substring(2), 16);
        for (String ln : r.lines) {
            String h = hexLineFor(ln, pid);
            if (h != null && h.length() / 2 - 2 >= Obd2Decoder.pidLen(pid)) {
                Obd2Decoder.Value v = Obd2Decoder.decode(h);
                if (v == null) return null;
                return new Obd2Decoder.Value(v.signal, Math.round(v.value * 100f) / 100f);
            }
        }
        return null;
    }

    public Reply send(String cmd) { return send(cmd, timeoutMs, retries); }

    public Reply send(String cmd, long tmoMs, int nRetries) {
        String norm = ObdGuard.check(cmd, transport.isExtendedDiag()); // guarda antes de qualquer E/S
        int attempts = 1 + nRetries;
        String last = "sem resposta";
        for (int n = 0; n < attempts; n++) {
            long t0 = System.nanoTime();
            transport.sendLine(norm);
            StringBuilder buf = new StringBuilder();
            long deadline = System.nanoTime() + tmoMs * 1_000_000L;
            boolean complete = false, searching = false;
            while (true) {
                long remMs = (deadline - System.nanoTime()) / 1_000_000L;
                if (remMs <= 0) break;
                byte[] chunk = transport.read(remMs);
                if (chunk.length == 0) break; // leitura expirou
                buf.append(new String(chunk, StandardCharsets.US_ASCII));
                if (!searching && buf.indexOf("SEARCHING") >= 0) {
                    // Busca automática de protocolo (ATSP0) leva vários segundos; reenviar no meio a interrompe
                    // (campo 2026-12-01: 2 s de timeout -> reenvio -> UNABLE TO CONNECT em laço).
                    searching = true;
                    deadline = Math.max(deadline, t0 + searchTimeoutMs * 1_000_000L);
                }
                if (endsWithPrompt(buf)) { complete = true; break; }
            }
            if (!complete) {
                last = buf.length() > 0 ? "prompt '>' nao recebido" : "sem resposta";
                emit(norm, "TIMEOUT", t0, buf);
                continue;
            }
            Reply reply = parseReply(buf.toString(), norm);
            emit(norm, reply.status, t0, buf);
            if ("STOPPED".equals(reply.status) && n < attempts - 1) continue;
            return reply;
        }
        throw new ObdException.Timeout(norm + ": " + last + " apos " + attempts + " tentativa(s)");
    }

    private static boolean endsWithPrompt(CharSequence b) {
        int i = b.length() - 1;
        while (i >= 0 && (b.charAt(i) == 0 || b.charAt(i) == ' ' || b.charAt(i) == '\r' || b.charAt(i) == '\n' || b.charAt(i) == '\t')) i--;
        return i >= 0 && b.charAt(i) == '>';
    }

    public void init() {
        initWarnings = new ArrayList<>();
        for (String cmd : ObdGuard.INIT_SEQUENCE) {
            Reply r = send(cmd, initTimeoutMs, retries);
            if (cmd.equals("ATZ")) {
                String ident = null;
                for (String ln : r.lines) if (ln.toUpperCase(Locale.ROOT).contains("ELM")) { ident = ln; break; }
                if (ident != null) adapterId = ident;
                else if (r.status.equals("?") || r.status.equals("ERROR")) initWarnings.add("ATZ: " + r.status);
            } else if (!r.status.equals("OK")) {
                initWarnings.add(cmd + ": " + r.status + " " + r.lines);
            }
        }
    }
}
