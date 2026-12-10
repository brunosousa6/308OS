package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Regras de exibição do "Motor (OBD)": grade dos 16 PIDs do ObdScheduler, faixa de 6 chips da Início, coluna do dividido do AA,
 * cartão do adaptador e diagnóstico (PID 01/21). Lógica PURA sobre as linhas de {@link EngineInfo} (sem Android, sem E/S, sem
 * novos comandos ELM). Regra única: valor só aparece com leitura VIVA ({@link EngineInfo.State#LIVE}) e OBD não pausado por
 * chamada; vencido, sem leitura, pausado ou desligado = "—" (nunca o último valor, nunca zero). Os PIDs "declarados" (52 etanol,
 * 5C óleo, 1F tempo de motor) só têm valor se a ECU declarar suporte; o texto {@link #DECLARED_NOTE} acompanha o cartão sempre.
 */
public final class ObdEngineView {
    private ObdEngineView() { }

    public static final String DASH = "—";
    public static final String DECLARED_NOTE = "só se a ECU declarar suporte";

    // posição das linhas de EngineInfo.rows (mesma ordem de ObdMetrics.rows)
    static final int R_RPM = 0, R_LOAD = 1, R_COOLANT = 2, R_OIL = 3, R_INTAKE = 4, R_MAP = 5, R_MAF = 6, R_THROTTLE = 7,
            R_TIMING = 8, R_STFT = 9, R_LTFT = 10, R_ETHANOL = 11, R_BATTERY = 12, R_FUEL = 13, R_RUNTIME = 15, R_MIL_KM = 16,
            R_OUTSIDE = 18;

    /** Um cartão/chip/linha já formatado. {@code live} = há leitura viva exibida; {@code simulated} = origem simulada. */
    public static final class Item {
        public final String label, pid, value, unit, note;
        public final boolean declared, live, simulated;
        public final ObdMetrics.Tone tone;

        Item(String label, String pid, String value, String unit, String note, boolean declared, boolean live, boolean simulated,
             ObdMetrics.Tone tone) {
            this.label = label;
            this.pid = pid;
            this.value = value;
            this.unit = unit;
            this.note = note;
            this.declared = declared;
            this.live = live;
            this.simulated = simulated;
            this.tone = tone;
        }
    }

    private static final class Spec {
        final String label, pid;
        final int row;
        final boolean declared, signed;

        Spec(String label, String pid, int row, boolean declared, boolean signed) {
            this.label = label;
            this.pid = pid;
            this.row = row;
            this.declared = declared;
            this.signed = signed;
        }
    }

    /** Os 16 PIDs do ObdScheduler (FAST/MEDIUM/SLOW + declarados), na ordem da referência aprovada. */
    private static final Spec[] GRID = {
            new Spec("Rotação", "0C", R_RPM, false, false), new Spec("Carga do motor", "04", R_LOAD, false, false),
            new Spec("Borboleta", "11", R_THROTTLE, false, false), new Spec("Pressão coletor", "0B", R_MAP, false, false),
            new Spec("Arrefecimento", "05", R_COOLANT, false, false), new Spec("Ar admitido", "0F", R_INTAKE, false, false),
            new Spec("Fluxo de ar (MAF)", "10", R_MAF, false, false), new Spec("Avanço ignição", "0E", R_TIMING, false, false),
            new Spec("Correção curta", "06", R_STFT, false, true), new Spec("Correção longa", "07", R_LTFT, false, true),
            new Spec("Tensão módulo", "42", R_BATTERY, false, false), new Spec("Nível combustível", "2F", R_FUEL, false, false),
            new Spec("Temp. externa", "46", R_OUTSIDE, false, false), new Spec("Etanol no tanque", "52", R_ETHANOL, true, false),
            new Spec("Temp. do óleo", "5C", R_OIL, true, false), new Spec("Tempo de motor", "1F", R_RUNTIME, true, false)};

    public static int gridSize() { return GRID.length; }

    /** Linha com leitura viva exibível? (vivo, não pausado, e, se {@code obdOnly}, de origem OBD-II.) */
    static boolean shown(EngineInfo.Row r, boolean paused, boolean obdOnly) {
        if (r == null || paused || r.state != EngineInfo.State.LIVE || DASH.equals(r.value)) return false;
        return !obdOnly || (r.origin != null && (r.origin.endsWith("OBD-II") || "SIMULADO".equals(r.origin)));   // simulado sem tipo de fonte também entra (com selo)
    }

    static boolean isSimulated(EngineInfo.Row r) { return r != null && r.origin != null && r.origin.startsWith("SIMULADO"); }

    /** Correção de combustível mostra o sinal ("+1,6"): "—" e valores já negativos ficam como estão. */
    static String signed(String v) {
        return v == null || DASH.equals(v) || v.startsWith("-") || v.startsWith("+") || "0".equals(v) || "0,0".equals(v) ? v : "+" + v;
    }

    private static EngineInfo.Row at(List<EngineInfo.Row> rows, int i) { return rows != null && i < rows.size() ? rows.get(i) : null; }

    private static String noteFor(EngineInfo.Row r, boolean live, boolean paused, boolean declared) {
        if (declared) return DECLARED_NOTE;
        if (paused) return "pausado (chamada)";
        if (r == null) return "sem leitura";
        if (live) return isSimulated(r) ? "SIMULADO" : "OBD-II".equals(r.origin) ? "" : r.origin;
        switch (r.state) {
            case UNSUPPORTED: return "não suportado";
            case STALE: return "vencido";
            default: return "sem leitura";
        }
    }

    /** Grade dos 16 PIDs (mescla OBD-II e CAN; a origem aparece na nota). Sem leitura viva = "—". */
    public static List<Item> grid(List<EngineInfo.Row> rows, boolean paused) {
        List<Item> out = new ArrayList<>(GRID.length);
        for (Spec s : GRID) {
            EngineInfo.Row r = at(rows, s.row);
            boolean live = shown(r, paused, false);
            String unit = r == null ? "" : r.unit;
            out.add(new Item(s.label, s.pid, live ? (s.signed ? signed(r.value) : r.value) : DASH, live ? unit : "",
                    noteFor(r, live, paused, s.declared), s.declared, live, live && isSimulated(r),
                    live ? r.tone : ObdMetrics.Tone.NONE));
        }
        return out;
    }

    private static final int[] CHIP_ROWS = {R_RPM, R_LOAD, R_THROTTLE, R_BATTERY, R_INTAKE, R_FUEL};
    private static final String[] CHIP_LABELS = {"RPM", "Carga", "Borboleta", "Bateria", "Ar adm.", "Comb."};

    /** Faixa de 6 chips da Início (RPM, Carga, Borboleta, Bateria, Ar admitido, Combustível): só OBD-II vivo. */
    public static List<Item> chips(List<EngineInfo.Row> rows, boolean paused) {
        List<Item> out = new ArrayList<>(CHIP_ROWS.length);
        for (int i = 0; i < CHIP_ROWS.length; i++) {
            EngineInfo.Row r = at(rows, CHIP_ROWS[i]);
            boolean live = shown(r, paused, true);
            out.add(new Item(CHIP_LABELS[i], "", live ? r.value : DASH, live ? r.unit : "", "", false, live, live && isSimulated(r),
                    live ? r.tone : ObdMetrics.Tone.NONE));
        }
        return out;
    }

    private static final int[] TC_ROWS = {R_RPM, R_LOAD, R_COOLANT, R_INTAKE, R_BATTERY};
    private static final String[] TC_LABELS = {"Rotação", "Carga do motor", "Arrefecimento", "Ar admitido", "Bateria"};

    public static int tcSize() { return TC_ROWS.length; }

    /** Coluna "Motor (OBD)" do dividido do AA: rotação, carga, arrefecimento, ar admitido e bateria (só OBD-II vivo). */
    public static List<Item> tcColumn(List<EngineInfo.Row> rows, boolean paused) {
        List<Item> out = new ArrayList<>(TC_ROWS.length);
        for (int i = 0; i < TC_ROWS.length; i++) {
            EngineInfo.Row r = at(rows, TC_ROWS[i]);
            boolean live = shown(r, paused, true);
            out.add(new Item(TC_LABELS[i], "", live ? r.value : DASH, live ? r.unit : "", live ? (isSimulated(r) ? "SIMULADO" : "")
                    : paused ? "pausado (chamada)" : "sem dado", false, live, live && isSimulated(r), live ? r.tone : ObdMetrics.Tone.NONE));
        }
        return out;
    }

    /** Algum item exibido é simulado? (selo SIMULADO do cabeçalho/faixa). */
    public static boolean anySimulated(List<Item> items) {
        for (Item it : items) if (it.simulated) return true;
        return false;
    }

    // ------------------------------------------------------------------ adaptador

    /** Estado do enlace para o cartão: texto e se é "bom". {@code link == null} = OBD sem provedor/desligado. */
    public static final class AdapterState {
        public final String text;
        public final boolean good;

        AdapterState(String text, boolean good) {
            this.text = text;
            this.good = good;
        }
    }

    public static AdapterState adapterState(ObdLinkState link, ObdCause cause, boolean adapterSynced, boolean ecuResponding) {
        if (link == null) return new AdapterState("desligado", false);
        if (link == ObdLinkState.CALL_ACTIVE || cause == ObdCause.CALL_ACTIVE) return new AdapterState("pausado (chamada)", false);
        if (cause == ObdCause.SETTLING) return new AdapterState("retomando após a chamada", false);
        switch (link) {
            case STANDBY: return new AdapterState("em espera (ignição desligada)", false);
            case WAITING_GOC: return new AdapterState("aguardando o Bluetooth da central", false);
            case CONNECTING: return new AdapterState("conectando", false);
            case VERIFYING_ELM: return new AdapterState("verificando o adaptador", false);
            case CONNECTED:
                if (ecuResponding) return new AdapterState("ao vivo", true);
                return new AdapterState(adapterSynced ? "adaptador ok, ECU sem resposta" : "conectado, sem confirmação", false);
            case RECOVERING: return new AdapterState("recuperando o enlace", false);
            case BLOCKED: return new AdapterState("bloqueado (aguardando liberar)", false);
            default: return new AdapterState("sem comunicação", false);
        }
    }

    /** OBD pausado/retomando por chamada (mesma regra da tela Diagnóstico): nenhum valor é exibido. */
    public static boolean pausedByCall(ObdLinkState link, ObdCause cause) {
        return link == ObdLinkState.CALL_ACTIVE || cause == ObdCause.CALL_ACTIVE || cause == ObdCause.SETTLING;
    }

    /** Nome do protocolo pelo dígito do ATDPN (ELM327, datasheet). null para dígito fora de 1..9. */
    public static String protocolName(String digit) {
        if (digit == null || digit.length() != 1) return null;
        switch (digit.charAt(0)) {
            case '1': return "SAE J1850 PWM (1)";
            case '2': return "SAE J1850 VPW (2)";
            case '3': return "ISO 9141-2 (3)";
            case '4': return "ISO 14230-4 KWP 5 baud (4)";
            case '5': return "ISO 14230-4 KWP rápido (5)";
            case '6': return "ISO 15765-4 CAN 11/500 (6)";
            case '7': return "ISO 15765-4 CAN 29/500 (7)";
            case '8': return "ISO 15765-4 CAN 11/250 (8)";
            case '9': return "ISO 15765-4 CAN 29/250 (9)";
            default: return null;
        }
    }

    /** Protocolo confirmado por ATDPN após o 1º DATA: só com ECU respondendo e protocolo gravado; senão "—". */
    public static String protocolText(String digit, int confirmations, boolean ecuResponding) {
        String n = protocolName(digit);
        if (!ecuResponding || n == null) return DASH;
        return n + " · confirmado por ATDPN após o 1º DATA" + (confirmations > 1 ? " (" + confirmations + "×)" : "");
    }

    /** Comando de PID de SINAL do modo 01 (consultas de bitmap 0100/0120/0140... não entram na taxa). */
    static boolean isSignalCmd(String c) {
        if (c == null || c.length() != 4 || !c.startsWith("01")) return false;
        String e = c.substring(2).toUpperCase(Locale.ROOT);
        return !(e.equals("00") || e.equals("20") || e.equals("40") || e.equals("60") || e.equals("80") || e.equals("A0") || e.equals("C0"));
    }

    /** {tentativas, DATA válidas, PIDs distintos consultados} dos PIDs de sinal do modo 01 (acumulado das métricas). */
    public static long[] rateCounts(List<ObdPidMetrics.Row> rows) {
        long att = 0, ok = 0, pids = 0;
        if (rows != null) {
            for (ObdPidMetrics.Row r : rows) {
                if (r == null || !isSignalCmd(r.cmd)) continue;
                att += r.attempts;
                ok += r.data;
                if (r.attempts > 0) pids++;
            }
        }
        return new long[] {att, ok, pids};
    }

    /** Taxa de respostas válidas (DATA / tentativas) dos PIDs do modo 01, em %; -1 sem tentativas. Consultas 0100/0120... ficam fora. */
    public static int validRatePct(List<ObdPidMetrics.Row> rows) {
        long[] c = rateCounts(rows);
        return c[0] <= 0 ? -1 : (int) Math.round(100.0 * c[1] / c[0]);
    }

    /**
     * Linha completa da taxa (C04): percentual SEMPRE acompanhado de "N válidas / M tentativas" e do nº de PIDs consultados.
     * Zero tentativas = "sem amostra" (nunca 100%). O acumulado vai desde a criação do provedor (as métricas não são zeradas a cada conexão).
     */
    public static String rateLine(List<ObdPidMetrics.Row> rows) {
        long[] c = rateCounts(rows);
        if (c[0] <= 0) return "Respostas válidas: sem amostra (0 tentativas)";
        return "Respostas válidas: " + rateText(validRatePct(rows)) + " · " + c[1] + " válidas / " + c[0] + " tentativas · "
                + c[2] + (c[2] == 1 ? " PID consultado" : " PIDs consultados") + " (modo 01, acumulado do app)";
    }

    /** "18/21 · 86%" ou "sem amostra" (nunca 0% sem tentativas). */
    static String recentCounts(ObdPidMetrics.Recent r) {
        if (r == null || r.attempts == 0) return "sem amostra";
        return r.data + "/" + r.attempts + " · " + Math.round(100.0 * r.data / r.attempts) + "%";
    }

    /**
     * Taxa de DATA nas janelas recentes (60 s e 5 min) dos PIDs de sinal do modo 01; janela efetiva = até a janela, limitada às
     * últimas {@value ObdPidMetrics#RING} tentativas por PID. DECODER_ERROR conta como falha.
     */
    public static String recentLine(ObdPidMetrics.Recent w60, ObdPidMetrics.Recent w300) {
        return "60 s: " + recentCounts(w60) + " | 5 min: " + recentCounts(w300);
    }

    /** "RPM 010C 60 s: 18/21 · 86% · p90 410 ms"; p90 só com amostra (-1 = sem). */
    public static String recentPidLine(String label, String cmd, ObdPidMetrics.Recent w60, long p90Ms) {
        String s = label + " " + cmd + " 60 s: " + recentCounts(w60);
        if (w60 != null && w60.attempts > 0 && p90Ms >= 0) s += " · p90 " + p90Ms + " ms";
        return s;
    }

    /** Alerta de dado velho/truncado; vazio quando nada a avisar. Sem DATA recente nunca fica "ao vivo". */
    public static String recentAlert(ObdLayers layers, ObdPidMetrics.Recent w60) {
        String a = "";
        if (layers != null && layers.elmResponding && !layers.live) {
            a = layers.lastValidAgeMs < 0 ? "link sem DATA nesta sessão"
                    : "link sem DATA há " + (layers.lastValidAgeMs / 1000L) + " s";
        }
        if (w60 != null && w60.truncated) a = a.isEmpty() ? "amostra truncada" : a + " · amostra truncada";
        return a;
    }

    /**
     * Resumo da capacidade por PID (bitmap REAL da ECU + evidência de consulta). Quatro situações distintas: não anunciado pela
     * ECU, anunciado/consultado sem resposta, ainda não consultado e anunciado sem decoder. Sem bitmap lido = "bitmap ainda não lido".
     */
    public static String capabilityText(List<PidCapability> caps) {
        if (caps == null || caps.isEmpty()) return "PIDs da ECU: bitmap ainda não lido";
        int adv = 0, avail = 0, known = 0;
        StringBuilder notAdv = new StringBuilder(), unresp = new StringBuilder(), nodec = new StringBuilder();
        int notTested = 0;
        for (PidCapability c : caps) {
            if (c.bitmap != PidCapability.Bitmap.UNKNOWN) known++;
            if (c.bitmap == PidCapability.Bitmap.ADVERTISED) adv++;
            switch (c.availability) {
                case AVAILABLE: case STALE: avail++; break;
                case UNSUPPORTED_BY_ECU: appendPid(notAdv, c.pid); break;
                case UNRESPONSIVE: appendPid(unresp, c.pid); break;
                case NO_DECODER: appendPid(nodec, c.pid); break;
                default: notTested++;
            }
        }
        if (known == 0) return "PIDs da ECU: bitmap ainda não lido (sem conclusão de suporte)";
        // no máximo 2 linhas (1024x600): 1ª = o que a ECU anunciou/não anunciou; 2ª = sem resposta, sem decoder, não consultados
        StringBuilder sb = new StringBuilder("PIDs da ECU: ").append(adv).append(" anunciados · ").append(avail).append(" com resposta");
        if (notAdv.length() > 0) sb.append(" · não anunciados pela ECU: ").append(notAdv);
        StringBuilder l2 = new StringBuilder();
        if (unresp.length() > 0) l2.append("sem resposta: ").append(unresp);
        if (nodec.length() > 0) l2.append(l2.length() > 0 ? " · " : "").append("sem decoder no app: ").append(nodec);
        if (notTested > 0) l2.append(l2.length() > 0 ? " · " : "").append("ainda não consultados: ").append(notTested);
        if (l2.length() > 0) sb.append('\n').append(l2);
        return sb.toString();
    }

    private static void appendPid(StringBuilder sb, int pid) {
        if (sb.length() > 0) sb.append(' ');
        sb.append(String.format(Locale.ROOT, "%02X", pid));
    }

    public static String rateText(int pct) { return pct < 0 ? DASH : pct + "%"; }

    /** Estado do protocolo fixo (experimental, desligado por padrão). */
    public static String fixedText(boolean enabled, boolean active, int confirmations) {
        if (!enabled) return "desligado";
        if (active) return "ATIVO nesta conexão";
        return confirmations >= ObdProtocolMemory.MIN_CONFIRMATIONS ? "ligado · vale na próxima conexão"
                : "ligado · aguardando confirmações (" + Math.max(0, confirmations) + "/" + ObdProtocolMemory.MIN_CONFIRMATIONS + ")";
    }

    // ------------------------------------------------------------------ diagnóstico (PID 01 / 21), somente leitura

    public static String milText(Boolean milOn, boolean paused) {
        return paused || milOn == null ? DASH : milOn ? "ACESA" : "apagada";
    }

    public static String dtcText(Integer count, boolean paused) { return paused || count == null ? DASH : String.valueOf(count); }

    /** Km rodados com a MIL acesa (PID 21): "—" sem leitura viva. */
    public static String milKmText(List<EngineInfo.Row> rows, boolean paused) {
        EngineInfo.Row r = at(rows, R_MIL_KM);
        return shown(r, paused, false) ? r.value + " km" : DASH;
    }

    // ------------------------------------------------------------------ fontes ao vivo (cola fina com o VehicleApi; sem E/S)

    /** Provedor OBD-II do VehicleApi (sem criá-lo); null = nenhum. SÓ LEITURA. */
    public static Obd2VehicleProvider provider() {
        VehicleApi api = VehicleApi.peek();
        if (api == null) return null;
        for (VehicleProvider p : api.providers()) if (p instanceof Obd2VehicleProvider) return (Obd2VehicleProvider) p;
        return null;
    }

    /** OBD pausado/retomando por chamada agora? */
    public static boolean paused() {
        Obd2VehicleProvider p = provider();
        Obd2VehicleProvider.ObdInfo i = p == null ? null : p.lastInfo();
        return i != null && pausedByCall(i.linkState, i.cause);
    }

    /** Linhas de {@link EngineInfo} do instante: OBD-II (em paralelo ou ativo) primeiro, depois a fonte ativa (CAN). */
    public static List<EngineInfo.Row> currentRows() {
        VehicleApi api = VehicleApi.peek();
        if (api == null) return null;
        VehicleSnapshot active = api.last(), obd = api.lastObd();
        List<VehicleSnapshot> srcs = new ArrayList<>(2);
        if (obd != null) srcs.add(obd);
        if (active != null && active != obd) srcs.add(active);
        return EngineInfo.rows(srcs, System.currentTimeMillis(), VehicleProfile.get());
    }
}
