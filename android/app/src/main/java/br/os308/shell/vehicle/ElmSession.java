package br.os308.shell.vehicle;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Sessão ELM327 sobre um {@link ElmTransport}: envio com retry, parse de respostas, init. Porta de toolkit/obd_elm.py.
 *
 * <p>PROPOSTA (NÃO implementada, NÃO verificada em hardware, FORA do caminho real; nada disto está na lista fechada da
 * {@link ObdGuard} e exigiria decisão do arquiteto + teste de campo): (1) ATWS (warm start, reinicia sem o atraso/baud do ATZ)
 * no lugar de ATZ no reinit por falha real; (2) ATPC (fechar o protocolo) antes de reabrir uma sessão suspeita.
 * IMPLEMENTADO, EXPERIMENTAL e DESLIGADO por padrão (0.5.8): fixar o protocolo com ATSPn depois de ler o ATDPN DEPOIS do 1º DATA
 * ({@link ObdProtocol}, {@link ObdProtocolMemory}); {@link #init(boolean, String)} troca o ATSP0 por ATSPn só com a guarda liberada
 * ({@link ObdGuard#FIXED_PROTO_LIST}). O caminho padrão usa só ATZ ... ATAT0, ATSTC8, ATSP0 e ATDPN (esta última só do adaptador).
 */
public final class ElmSession {
    /** Resposta limpa: sem eco/prompt/SEARCHING. status = DATA | OK | erro classificado | EMPTY | OTHER. */
    public static final class Reply {
        public final String cmd;
        public final List<String> lines;
        public final String status;
        /** O ELM respondeu SEARCHING... (busca de protocolo) nesta resposta. */
        public boolean searched;
        /** Tempo do comando (relógio da sessão), ms. */
        public long latencyMs;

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

    /**
     * Estado do protocolo ELM (um comando por vez; o prompt '>' fecha a transação):
     * IDLE (pode enviar) | WAITING_RESPONSE (enviado, nada chegou) | WAITING_PROMPT (chegou algo, falta o '>') |
     * DESYNCHRONIZED (a anterior terminou sem '>': NADA novo é enviado) | RECOVERING (só drenando até o '>', sem comando).
     * Um CR vazio NÃO é sonda: o ELM327 repete o último comando ao receber CR sozinho.
     */
    public enum State { IDLE, WAITING_RESPONSE, WAITING_PROMPT, DESYNCHRONIZED, RECOVERING }

    /** Teto do buffer de uma resposta (lixo/laço do adaptador); acima disso descarta até o '>' e devolve ERROR. */
    static final int MAX_BUF = 4096;
    /** Prazo máximo para drenar até o '>' sem enviar nada (ressincronização). */
    static final long RESYNC_MAX_MS = 1500;

    private final ElmTransport transport;
    private final long timeoutMs;
    private final int retries;
    private final long initTimeoutMs;
    private final MonoClock clock;
    private volatile State state = State.IDLE;
    private int resyncs;
    private boolean adapterVerified;
    /**
     * true (padrão, adaptador real): nunca uma requisição nova sem o '>' da anterior. false SÓ para transporte simulado
     * (replay de transcrição, sem fluxo de bytes real): reenvia após timeout como antes.
     */
    private boolean strictPrompt = true;
    public void setStrictPrompt(boolean on) { strictPrompt = on; }
    /** Prazo total de um comando quando o ELM responde SEARCHING... (busca de protocolo). */
    private long searchTimeoutMs = 15_000;
    public void setSearchTimeoutMs(long ms) { searchTimeoutMs = ms; }
    private String adapterId;
    private List<String> initWarnings = new ArrayList<>();

    public ElmSession(ElmTransport transport, long timeoutMs, int retries, long initTimeoutMs) {
        this(transport, timeoutMs, retries, initTimeoutMs, MonoClock.SYSTEM);
    }

    public ElmSession(ElmTransport transport, long timeoutMs, int retries, long initTimeoutMs, MonoClock clock) {
        this.transport = transport;
        this.timeoutMs = timeoutMs;
        this.retries = retries;
        this.initTimeoutMs = initTimeoutMs;
        this.clock = clock == null ? MonoClock.SYSTEM : clock;
    }

    public ElmSession(ElmTransport transport) { this(transport, 2000, 2, 5000); }

    public State state() { return state; }

    /** Quantas ressincronizações (drenagem até o '>') foram feitas. */
    public int resyncCount() { return resyncs; }

    /** O adaptador respondeu de forma verificável no último {@link #init()} (ident ELM no ATZ ou ao menos um OK nos AT). */
    public boolean adapterVerified() { return adapterVerified; }

    /** Socket novo: nada do enlace antigo vale (parser limpo). */
    public void resetLink() {
        state = State.IDLE;
        adapterVerified = false;
        oneReplyOk.clear();
        oneReplyFails = 0;
    }

    /** Observador de cada comando (diagnóstico em campo): status DATA/OK/.../TIMEOUT, latência e resposta crua. */
    public interface Tracer { void trace(String cmd, String status, long ms, String raw); }
    private volatile Tracer tracer;
    public void setTracer(Tracer t) { tracer = t; }

    private void emit(String cmd, String status, long t0, CharSequence raw) {
        Tracer t = tracer;
        if (t == null) return;
        String r = raw.toString().replace("\r", "\\r").replace("\n", "\\n");
        if (r.length() > 80) r = r.substring(0, 80) + "…";
        t.trace(cmd, status, clock.nowMs() - t0, r);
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

    /**
     * "Uma resposta" (010C1), medido em 22/12: AT responde em ~42 ms e todo PID só devolve o '>' após ~392 ms, com ou sem dado
     * (o adaptador espera mais respostas). Só vale para PID que já respondeu DATA em UMA linha na forma normal desta conexão;
     * {@link #ONE_REPLY_MAX_FAILS} falhas seguidas desligam até a próxima conexão, e cada falha é refeita na forma normal.
     */
    static final int ONE_REPLY_MAX_FAILS = 2;
    private final java.util.Set<String> oneReplyOk = new java.util.HashSet<>();
    private int oneReplyFails;
    boolean oneReplyDisabled() { return oneReplyFails >= ONE_REPLY_MAX_FAILS; }

    public Reply send(String cmd) {
        String norm = ObdGuard.check(cmd, transport.isExtendedDiag(), transport.isFixedProto(), transport.isAdaptiveTimingTrial());
        if (transport.isOneReply() && !oneReplyDisabled() && oneReplyOk.contains(norm)) {
            Reply r = null;
            try {
                r = exchange(norm, ObdGuard.oneReply(norm), timeoutMs, 0);
            } catch (ObdException.Timeout ex) {
                if (ex.isNothingSent()) throw ex;
            }
            if (r != null && "DATA".equals(r.status)) { oneReplyFails = 0; return r; }
            oneReplyFails++;
        }
        Reply r = send(norm, timeoutMs, retries);
        if ("DATA".equals(r.status) && r.lines.size() == 1 && ObdGuard.oneReply(norm) != null) oneReplyOk.add(norm);
        return r;
    }

    public Reply send(String cmd, long tmoMs, int nRetries) {
        String norm = ObdGuard.check(cmd, transport.isExtendedDiag(), transport.isFixedProto(),
                transport.isAdaptiveTimingTrial()); // guarda antes de qualquer E/S
        return exchange(norm, norm, tmoMs, nRetries);
    }

    /** Uma transação: {@code wire} é o que vai ao adaptador; {@code norm}, o comando lógico (parse da resposta). */
    private Reply exchange(String norm, String wire, long tmoMs, int nRetries) {
        int attempts = 1 + nRetries;
        String last = "sem resposta";
        for (int n = 0; n < attempts; n++) {
            // Nunca uma requisição nova enquanto a anterior não terminou em '>': só drena (sem comando) com prazo.
            if (state != State.IDLE && !resync(tmoMs)) {
                if (atzBypass && norm.equals("ATZ")) {
                    // ATZ isolado de recuperação (1º passo de init(true)): reinicia o ELM sem esperar um '>' que não vem
                    atzBypass = false;
                    state = State.IDLE;
                } else {
                    throw new ObdException.Timeout(norm + ": adaptador sem prompt '>' (nao sincronizado); nada foi enviado", true);
                }
            }
            long t0 = clock.nowMs();
            transport.sendLine(wire);
            state = State.WAITING_RESPONSE;
            StringBuilder buf = new StringBuilder();
            long deadline = t0 + tmoMs;
            boolean complete = false, searching = false, overflow = false;
            while (true) {
                long remMs = deadline - clock.nowMs();
                if (remMs <= 0) break;
                byte[] chunk = transport.read(remMs);
                if (chunk.length == 0) break; // leitura expirou
                state = State.WAITING_PROMPT;
                buf.append(new String(chunk, StandardCharsets.US_ASCII));
                if (!searching && buf.indexOf("SEARCHING") >= 0) {
                    // Busca automática de protocolo (ATSP0) leva vários segundos; reenviar no meio a interrompe
                    // (campo 2026-12-01: 2 s de timeout -> reenvio -> UNABLE TO CONNECT em laço).
                    searching = true;
                    deadline = Math.max(deadline, t0 + searchTimeoutMs);
                }
                if (endsWithPrompt(buf)) { complete = true; break; }
                if (buf.length() > MAX_BUF) {      // lixo/laço: descarta o conteúdo, segue até o '>'
                    overflow = true;
                    buf.delete(0, buf.length() - 1);
                }
            }
            if (!complete) {
                last = buf.length() > 0 ? "prompt '>' nao recebido" : "sem resposta";
                emit(wire, "TIMEOUT", t0, buf);
                if (!strictPrompt) {                // replay: sem fluxo de bytes; reenvia como o toolkit Python
                    state = State.IDLE;
                    if (n < attempts - 1) continue;
                    throw new ObdException.Timeout(norm + ": " + last + " apos " + attempts + " tentativa(s)");
                }
                state = State.DESYNCHRONIZED;
                // retentar só com o prompt da anterior confirmado (a resposta tardia dela é descartada, nunca usada)
                if (n < attempts - 1 && resync(tmoMs)) continue;
                throw new ObdException.Timeout(norm + ": " + last + " apos " + (n + 1) + " tentativa(s)");
            }
            state = State.IDLE;
            Reply reply = overflow ? new Reply(norm, new ArrayList<String>(java.util.Collections.singletonList("buffer excedido")), "ERROR")
                    : parseReply(buf.toString(), norm);
            reply.searched = searching;
            reply.latencyMs = clock.nowMs() - t0;
            emit(wire, reply.status, t0, buf);
            if ("STOPPED".equals(reply.status) && n < attempts - 1) continue;
            return reply;
        }
        throw new ObdException.Timeout(norm + ": " + last + " apos " + attempts + " tentativa(s)");
    }

    /**
     * Ressincronização: SÓ lê (nenhum byte é escrito) até aparecer o '>' ou o prazo acabar. O que chegar é a resposta
     * tardia do comando anterior e é descartado. true = prompt visto (IDLE).
     */
    private boolean resync(long tmoMs) {
        state = State.RECOVERING;
        resyncs++;
        long deadline = clock.nowMs() + Math.min(Math.max(tmoMs, 200L), RESYNC_MAX_MS);
        StringBuilder tail = new StringBuilder();
        while (true) {
            long rem = deadline - clock.nowMs();
            if (rem <= 0) break;
            byte[] chunk = transport.read(rem);
            if (chunk.length == 0) break;
            tail.append(new String(chunk, StandardCharsets.US_ASCII));
            if (tail.length() > 64) tail.delete(0, tail.length() - 64);
            if (endsWithPrompt(tail)) {
                state = State.IDLE;
                return true;
            }
        }
        state = State.DESYNCHRONIZED;
        return false;
    }

    private static boolean endsWithPrompt(CharSequence b) {
        int i = b.length() - 1;
        while (i >= 0 && (b.charAt(i) == 0 || b.charAt(i) == ' ' || b.charAt(i) == '\r' || b.charAt(i) == '\n' || b.charAt(i) == '\t')) i--;
        return i >= 0 && b.charAt(i) == '>';
    }

    /** Só o ATZ da recuperação pode dispensar o '>' da anterior (ver {@link #init(boolean)}). */
    private boolean atzBypass;

    public void init() { init(false); }

    /**
     * Init completo (ObdGuard.INIT_SEQUENCE: ATZ, ATAT0, ATSTC8...). {@code atzWhileDesync}: o PRIMEIRO comando (ATZ) pode ser
     * enviado mesmo com a sessão dessincronizada (sem '>' da anterior); o resto da sequência exige o '>' normalmente. Só o
     * provedor usa, depois de ≥ 5 s sem '>' e dentro do orçamento de recuperação; nenhum comando fora da lista fechada.
     */
    public void init(boolean atzWhileDesync) { init(atzWhileDesync, null); }

    /**
     * Como {@link #init(boolean)}, mas {@code fixedProto} ("1".."9"; null = automático) troca o ATSP0 final por ATSPn. O chamador só
     * passa não-nulo com a guarda liberada ({@link ElmTransport#setFixedProto}); sem estado guardado na sessão (cada init decide).
     */
    public void init(boolean atzWhileDesync, String fixedProto) {
        atzBypass = atzWhileDesync;
        try {
            initSequence(fixedProto);
        } finally {
            atzBypass = false;
        }
    }

    private void initSequence(String fixedProto) {
        initWarnings = new ArrayList<>();
        adapterVerified = false;
        boolean ident0 = false, anyOk = false;
        for (String step : ObdGuard.INIT_SEQUENCE) {
            String cmd;
            if (step.equals("ATAT0") && transport.isAdaptiveTimingTrial()) cmd = ObdGuard.ADAPTIVE_TIMING_TRIAL_CMD;   // substitui, nunca soma
            else if (step.equals("ATSP0") && fixedProto != null) cmd = "ATSP" + fixedProto;
            else cmd = step;
            Reply r = send(cmd, initTimeoutMs, retries);
            if (cmd.equals("ATZ")) {
                String ident = null;
                for (String ln : r.lines) if (ln.toUpperCase(Locale.ROOT).contains("ELM")) { ident = ln; break; }
                if (ident != null) { adapterId = ident; ident0 = true; }
                else if (r.status.equals("?") || r.status.equals("ERROR")) initWarnings.add("ATZ: " + r.status);
            } else if (!r.status.equals("OK")) {
                initWarnings.add(cmd + ": " + r.status + " " + r.lines);
            } else {
                anyOk = true;
            }
        }
        // Prompt '>' em todos os comandos do init (send só devolve com prompt) + identificação ELM ou ao menos um OK de AT.
        adapterVerified = ident0 || anyOk;
    }
}
