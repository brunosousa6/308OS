package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import br.os308.shell.core.KeyValueStore;

/**
 * Diagnóstico OBD AMPLIADO (EXPERIMENTAL, só leitura, chave "obd_ext_diag" DESLIGADA por padrão): ATDPN, modo 09
 * (PIDs 00/04/0A), modo 07 (DTC pendentes) e modo 0A (DTC permanentes), pelo mesmo {@link ElmSession} e passando pela
 * {@link ObdGuard}. Fórmulas/serviços SAE J1979: confirmado. Respostas reais da ECU Peugeot 308: NÃO VERIFICADO.
 * Tratamento: NRC (7F xx NN), NO DATA, timeout (sem reenvio), resposta malformada e limite de frequência.
 * Nunca envia 04 (apagar), 08, 2F, 22, 10 nem escrita: a guarda recusa.
 */
public final class ExtendedDiag {
    public static final String KEY = "obd_ext_diag";
    /** Intervalo mínimo entre ciclos de leitura de 07/0A (não inundar o barramento; igual ao do modo 03). */
    public static final long CYCLE_MS = 60_000;
    /** Pausa mínima entre dois comandos do ciclo. */
    public static final long GAP_MS = 250;
    public static final long CMD_TIMEOUT_MS = 2000;

    public interface Pause { void pause(long ms); }

    private static volatile String latest = "";
    /** Resumo do último ciclo para a tela (vazio enquanto a chave estiver desligada ou sem leitura). */
    public static String latestSummary() { return latest; }
    public static void clearLatest() { latest = ""; }

    private final KeyValueStore flag;
    private final KeyValueStore.Writable store;
    private final Pause pause;
    private final Map<String, DiagResult> results = new LinkedHashMap<>();
    private final Set<String> unsupported = new LinkedHashSet<>();
    private boolean oneShotDone;
    private long lastCycleMs = Long.MIN_VALUE / 2;
    private int sentLastRun;

    public ExtendedDiag(KeyValueStore flag, KeyValueStore.Writable store) { this(flag, store, null); }

    public ExtendedDiag(KeyValueStore flag, KeyValueStore.Writable store, Pause pause) {
        this.flag = flag;
        this.store = store;
        this.pause = pause != null ? pause : new Pause() {
            @Override public void pause(long ms) {
                try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            }
        };
    }

    public static boolean enabled(KeyValueStore kv) { return kv != null && kv.getBool(KEY, false); }

    public boolean enabled() { return enabled(flag); }

    /** Nova conexão com o adaptador: refaz ATDPN/modo 09 e o ciclo, e esquece "não suportado". */
    public synchronized void newConnection() {
        oneShotDone = false;
        lastCycleMs = Long.MIN_VALUE / 2;
        unsupported.clear();
        results.clear();
        queue.clear();
    }

    public synchronized Map<String, DiagResult> results() { return new LinkedHashMap<>(results); }

    /** Quantos comandos o último {@link #poll} enviou (testes de frequência). */
    public synchronized int sentLastRun() { return sentLastRun; }

    /** Registra no histórico os DTC do modo 03 já lidos pelo provedor (só com a chave ligada). */
    public void recordStored(List<String> codes, long nowMs, boolean simulated) {
        if (store != null && enabled()) DtcHistory.record(store, DtcHistory.Kind.STORED, codes, nowMs, DtcHistory.ORIGIN_ELM, simulated);
    }

    /** Comandos por passo quando chamado pelo provedor: o núcleo (velocidade/RPM) nunca espera mais que 1 comando ampliado. */
    public static final int MAX_CMDS_PER_STEP = 1;

    /** Comandos do ciclo ainda por enviar (o ciclo é retomado no passo seguinte) e 0x78 já relidos neste ciclo. */
    private final java.util.ArrayDeque<String> queue = new java.util.ArrayDeque<>();
    private final Set<String> retried = new LinkedHashSet<>();
    private int cycleTimeouts;

    /** Ciclo completo de uma vez (sem orçamento): usado por testes e leitores avulsos. */
    public synchronized void poll(ElmSession s, long nowMs, boolean simulated) {
        poll(s, nowMs, simulated, enabled(), Integer.MAX_VALUE);
    }

    /**
     * Um passo do diagnóstico ampliado. {@code on} é a chave lida UMA vez pelo chamador (a mesma que liberou a guarda do
     * transporte; evita corrida com {@link #enabled()}). Envia no máximo {@code maxCmds} comandos e retoma o ciclo na
     * chamada seguinte. Só inicia ciclo novo {@link #CYCLE_MS} após o anterior. Lança só {@link ObdException.Transport};
     * timeouts viram resultado TIMEOUT. NRC 0x78 (resposta pendente) é relido UMA vez no ciclo, respeitando o orçamento.
     */
    public synchronized void poll(ElmSession s, long nowMs, boolean simulated, boolean on, int maxCmds) {
        sentLastRun = 0;
        if (!on) { queue.clear(); return; }
        if (queue.isEmpty()) {
            if (nowMs < lastCycleMs) lastCycleMs = Long.MIN_VALUE / 2;   // relógio voltou (sem RTC): não travar o ciclo
            if (nowMs - lastCycleMs < CYCLE_MS) return;
            lastCycleMs = nowMs;
            cycleTimeouts = 0;
            retried.clear();
            if (!oneShotDone) { oneShotDone = true; queue.add("ATDPN"); queue.add("0900"); }
            for (String cmd : new String[] {"07", "0A"}) if (!unsupported.contains(cmd)) queue.add(cmd);
        }
        while (!queue.isEmpty() && sentLastRun < maxCmds) step(s, queue.poll(), nowMs, simulated);
        if (queue.isEmpty()) latest = summaryText(simulated);
    }

    private void step(ElmSession s, String cmd, long nowMs, boolean simulated) {
        DiagResult r = run(s, cmd);
        results.put(cmd, r);
        if (r.isPending() && retried.add(cmd)) { queue.addFirst(cmd); return; }
        if (cmd.equals("0900")) {
            if (r.isOk()) {
                Set<Integer> pids = supportedMode09(r);
                java.util.ArrayList<String> go = new java.util.ArrayList<>();
                for (int pid : new int[] {0x04, 0x0A}) {
                    String c = String.format(Locale.ROOT, "09%02X", pid);
                    if (pids.contains(pid)) go.add(c);
                    else results.put(c, DiagResult.of(DiagResult.Status.UNSUPPORTED, "PID não anunciado em 09 00"));
                }
                for (int i = go.size() - 1; i >= 0; i--) queue.addFirst(go.get(i));
            } else {
                String why = "modo 09 indisponível (" + r.status + ")";
                results.put("0904", DiagResult.of(DiagResult.Status.UNSUPPORTED, why));
                results.put("090A", DiagResult.of(DiagResult.Status.UNSUPPORTED, why));
            }
        } else if ((cmd.equals("07") || cmd.equals("0A")) && r.isOk() && store != null) {
            DtcHistory.record(store, cmd.equals("07") ? DtcHistory.Kind.PENDING : DtcHistory.Kind.PERMANENT, r.codes, nowMs,
                    DtcHistory.ORIGIN_ELM, simulated);
        }
    }

    /** Envia um comando (com pausa, timeout curto, SEM reenvio) e classifica a resposta. */
    private DiagResult run(ElmSession s, String cmd) {
        if (cycleTimeouts >= 2) return DiagResult.of(DiagResult.Status.TIMEOUT, "ciclo abortado após 2 timeouts seguidos");
        if (sentLastRun > 0) pause.pause(GAP_MS);
        sentLastRun++;
        ElmSession.Reply r;
        try {
            r = s.send(cmd, CMD_TIMEOUT_MS, 0);
        } catch (ObdException.Timeout ex) {
            cycleTimeouts++;
            return DiagResult.of(DiagResult.Status.TIMEOUT, ex.getMessage());
        }
        cycleTimeouts = 0;
        DiagResult d = classify(cmd, r);
        if (d.isNotSupported() || (d.status == DiagResult.Status.NO_DATA && cmd.startsWith("09"))) unsupported.add(cmd);
        return d;
    }

    // ------------------------------------------------------------------ parse (puro, testável)

    /** Classifica a resposta de um comando do conjunto ampliado. Nunca lança. */
    public static DiagResult classify(String cmd, ElmSession.Reply r) {
        if (cmd.equals("ATDPN")) return parseProtocol(r);
        int mode = Integer.parseInt(cmd.substring(0, 2), 16);
        DiagResult[] err = new DiagResult[1];
        List<int[]> data = dataMessages(r, mode, err);
        if (data == null) return err[0];
        if (mode == 0x07 || mode == 0x0A) return parseDtcs(data);
        return parseMode09(data, Integer.parseInt(cmd.substring(2), 16));
    }

    static DiagResult parseProtocol(ElmSession.Reply r) {
        if ("NO DATA".equals(r.status) || "?".equals(r.status)) return DiagResult.of(DiagResult.Status.UNSUPPORTED, "ATDPN sem resposta útil (" + r.status + ")");
        if ("EMPTY".equals(r.status)) return DiagResult.of(DiagResult.Status.MALFORMED, "resposta vazia");
        for (String ln : r.lines) {
            String t = ln.trim().toUpperCase(Locale.ROOT);
            boolean auto = t.startsWith("A") && t.length() == 2;
            String id = auto ? t.substring(1) : t;
            if (id.length() == 1 && Character.digit(id.charAt(0), 16) >= 0) {
                return DiagResult.ok((auto ? "automático, " : "") + protocolName(id.charAt(0)) + " [ELM " + t + "]", null, t);
            }
        }
        return DiagResult.of(DiagResult.Status.MALFORMED, "ATDPN inesperado: " + r.lines);
    }

    /** Tabela de protocolos do ELM327 (datasheet): confirmado. */
    static String protocolName(char c) {
        switch (c) {
            case '0': return "automático";
            case '1': return "SAE J1850 PWM";
            case '2': return "SAE J1850 VPW";
            case '3': return "ISO 9141-2";
            case '4': return "ISO 14230-4 (KWP, 5 baud)";
            case '5': return "ISO 14230-4 (KWP, rápido)";
            case '6': return "CAN 11 bits / 500 kbps";
            case '7': return "CAN 29 bits / 500 kbps";
            case '8': return "CAN 11 bits / 250 kbps";
            case '9': return "CAN 29 bits / 250 kbps";
            default: return "protocolo " + c + " (não documentado)";
        }
    }

    /** Mensagens de dados (sid = modo + 0x40) da resposta; null com {@code err[0]} preenchido se não houver dado. */
    static List<int[]> dataMessages(ElmSession.Reply r, int mode, DiagResult[] err) {
        String st = r.status;
        if ("NO DATA".equals(st)) { err[0] = DiagResult.of(DiagResult.Status.NO_DATA, "NO DATA"); return null; }
        if ("EMPTY".equals(st)) { err[0] = DiagResult.of(DiagResult.Status.MALFORMED, "resposta vazia"); return null; }
        if ("UNABLE TO CONNECT".equals(st) || "STOPPED".equals(st) || "BUFFER FULL".equals(st) || "ERROR".equals(st) || "?".equals(st)) {
            err[0] = DiagResult.of(DiagResult.Status.ERROR, st);
            return null;
        }
        List<int[]> msgs = DiagResult.messages(r.lines);
        if (msgs == null) { err[0] = DiagResult.of(DiagResult.Status.MALFORMED, "resposta não hexadecimal: " + r.lines); return null; }
        List<int[]> data = new ArrayList<>();
        int nrc = -1;
        boolean bad = false;
        for (int[] m : msgs) {
            if (m.length == 0) continue;
            if (m[0] == 0x7F) {
                if (m.length >= 3 && m[1] == mode) nrc = m[2];
                else bad = true;                       // 7F truncado ou de outro serviço
            } else if (m[0] == mode + 0x40) {
                data.add(m);
            }
        }
        if (!data.isEmpty()) return data;
        if (nrc >= 0) { err[0] = DiagResult.nrc(nrc); return null; }
        err[0] = DiagResult.of(DiagResult.Status.MALFORMED, bad ? "resposta negativa truncada" : "sem resposta " + String.format(Locale.ROOT, "%02X", mode + 0x40));
        return null;
    }

    /** DTC dos modos 07/0A (mesmo formato do 03): CAN = contagem + pares; não-CAN = pares (0000 = vazio). */
    static DiagResult parseDtcs(List<int[]> data) {
        List<String> codes = new ArrayList<>();
        for (int[] m : data) {
            int rest = m.length - 1, i = 1, limit = m.length;
            if (rest % 2 == 1) {
                int count = m[1];
                if (count * 2 > rest - 1) return DiagResult.of(DiagResult.Status.MALFORMED, "contagem " + count + " maior que os dados recebidos");
                i = 2;
                limit = 2 + count * 2;
            }
            for (; i + 1 < limit; i += 2) {
                if (m[i] == 0 && m[i + 1] == 0) continue;
                String c = Obd2Decoder.dtc(m[i], m[i + 1]);
                if (!codes.contains(c)) codes.add(c);
            }
        }
        return DiagResult.ok(codes.isEmpty() ? "nenhum" : null, codes, null);
    }

    static DiagResult parseMode09(List<int[]> data, int pid) {
        int[] m = null;
        for (int[] c : data) if (c.length >= 2 && c[1] == pid) { m = c; break; }
        if (m == null) return DiagResult.of(DiagResult.Status.MALFORMED, "PID de resposta diferente do pedido");
        if (pid == 0x00) {
            if (m.length < 6) return DiagResult.of(DiagResult.Status.MALFORMED, "mapa 09 00 curto (" + m.length + " bytes)");
            return DiagResult.ok(DiagResult.hex(m, 2, 6), null, DiagResult.hex(m, 2, 6));
        }
        int from = m.length > 2 && m[2] < 0x20 && m[2] != 0 ? 3 : 2;      // byte de contagem (NODI)
        StringBuilder cur = new StringBuilder();
        List<String> parts = new ArrayList<>();
        for (int i = from; i < m.length; i++) {
            int b = m[i];
            if (b == 0) { if (cur.length() > 0) { parts.add(cur.toString()); cur.setLength(0); } continue; }
            if (b < 0x20 || b > 0x7E) return DiagResult.of(DiagResult.Status.MALFORMED, "byte não ASCII em " + String.format(Locale.ROOT, "09%02X", pid));
            cur.append((char) b);
        }
        if (cur.length() > 0) parts.add(cur.toString());
        if (parts.isEmpty()) return DiagResult.of(DiagResult.Status.MALFORMED, "texto vazio");
        return DiagResult.ok(join(parts, ", "), null, DiagResult.hex(m, 2, m.length));
    }

    /** PIDs do modo 09 anunciados em 09 00 (bit 31 = PID 01 ... bit 0 = PID 20). */
    static Set<Integer> supportedMode09(DiagResult sup) {
        Set<Integer> s = new LinkedHashSet<>();
        String[] h = sup.hex.split(" ");
        for (int k = 0; k < 32 && k / 8 < h.length; k++) {
            if ((Integer.parseInt(h[k / 8], 16) >> (7 - k % 8) & 1) != 0) s.add(k + 1);
        }
        return s;
    }

    private static String join(List<String> l, String sep) {
        StringBuilder sb = new StringBuilder();
        for (String x : l) sb.append(sb.length() == 0 ? "" : sep).append(x);
        return sb.toString();
    }

    // ------------------------------------------------------------------ texto de tela

    private String line(String label, String cmd) {
        DiagResult r = results.get(cmd);
        if (r == null) return label + ": sem leitura";
        if (r.isOk()) {
            String v = r.codes.isEmpty() ? r.text : join(r.codes, "  ·  ");
            return label + ": " + (v == null ? "nenhum" : v);
        }
        return label + ": " + (r.status == DiagResult.Status.NRC ? r.text : r.status + (r.text != null ? " (" + r.text + ")" : ""));
    }

    private String summaryText(boolean simulated) {
        return (simulated ? "SIMULADO · " : "") + "Diagnóstico ampliado (experimental, não verificado em hardware)\n"
                + line("Protocolo", "ATDPN") + "\n" + line("Calibração (09 04)", "0904") + "\n" + line("ECU (09 0A)", "090A") + "\n"
                + line("DTC pendentes (07)", "07") + "\n" + line("DTC permanentes (0A)", "0A");
    }
}
