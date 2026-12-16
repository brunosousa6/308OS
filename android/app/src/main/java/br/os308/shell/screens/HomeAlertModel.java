package br.os308.shell.screens;

import br.os308.shell.vehicle.ObdCause;
import br.os308.shell.vehicle.ObdLinkState;

/**
 * Alerta discreto da Home (UX-05): falha de OBD ou de Bluetooth vira chip só depois de N amostras ruins SEGUIDAS e
 * some sozinho na primeira amostra boa; leitura sem sinal (UNKNOWN) não conta como falha nem como recuperação — nada
 * pisca por falta de leitura. O motivo do último ciclo ativo fica guardado para a tela Conexões ("último motivo").
 *
 * <p>Java puro (testável na JVM): quem amostra (a Home a cada {@code onVehicle}; a Conexões na própria amostra) lê
 * os sinais reais e chama {@link #sample}; a instância de processo ({@link #shared()}) mantém as duas telas coerentes.
 * Bluetooth desligado só é falha se o adaptador JÁ esteve ligado nesta sessão (queda); nunca ligado não é alerta.
 * Estados intencionais do OBD (espera/pós-ACC, chamada, outra instância, pausa pedida pelo usuário) nunca viram
 * falha: indisponibilidade declarada não é erro e "simulado nunca é real".
 */
public final class HomeAlertModel {
    /** Amostras em falha seguidas antes do chip aparecer (discrição: falha de 1 s não pisca na Home). */
    public static final int DEFAULT_FAILS_TO_SHOW = 3;

    /** Motivo da amostra Bluetooth FAILING passada pelas telas (adaptador desligado). */
    public static final String BT_OFF_REASON = "Bluetooth desligado";

    /** Sinal de uma amostra: OK = de pé (limpa), FAILING = falha (conta), UNKNOWN = sem leitura (mantém o estado). */
    public enum Signal { OK, FAILING, UNKNOWN }

    /** Foto imutável do alerta para as telas. */
    public static final class Alert {
        public static final Alert NONE = new Alert(false, false, "", "");
        public final boolean obd, bluetooth;
        /** Texto curto do chip da Home ("OBD sem resposta"). */
        public final String chipText;
        /** Motivo completo do que está ativo ("OBD: … · Bluetooth: …"); vazio quando nada ativo. */
        public final String reason;

        Alert(boolean obd, boolean bluetooth, String chipText, String reason) {
            this.obd = obd;
            this.bluetooth = bluetooth;
            this.chipText = chipText;
            this.reason = reason;
        }

        public boolean visible() { return obd || bluetooth; }
    }

    private static final HomeAlertModel SHARED = new HomeAlertModel(DEFAULT_FAILS_TO_SHOW);

    private final int failsToShow;
    private int obdFails, btFails;
    private boolean obdShown, btShown, btSeenOn, wasActive;
    private String obdReason = "", btReason = "";
    private String lastReason = "";
    private long recoveredAtMono = -1;

    public static HomeAlertModel shared() { return SHARED; }

    /** {@code failsToShow} menor que 1 vira 1 (uma falha confirmada nunca fica invisível para sempre). */
    public HomeAlertModel(int failsToShow) { this.failsToShow = Math.max(1, failsToShow); }

    /**
     * Uma amostra dos dois sinais, com o relógio monotônico da tela que amostrou. Retorna o alerta vigente depois
     * da amostra. UNKNOWN não move nada: sem leitura não é falha nem recuperação.
     */
    public synchronized Alert sample(Signal obd, String obdWhy, Signal bt, String btWhy, long nowMono) {
        if (obd == Signal.OK) { obdFails = 0; obdShown = false; }
        else if (obd == Signal.FAILING) { obdFails++; obdReason = safe(obdWhy); }
        if (bt == Signal.OK) { btSeenOn = true; btFails = 0; btShown = false; }
        else if (bt == Signal.FAILING && btSeenOn) { btFails++; btReason = safe(btWhy); }
        if (obdFails >= failsToShow) obdShown = true;
        if (btSeenOn && btFails >= failsToShow) btShown = true;
        boolean active = obdShown || btShown;
        if (active) lastReason = composeReason(obdShown, btShown);
        else if (wasActive) recoveredAtMono = nowMono;   // sumiu sozinho: guarda quando (o motivo segue o do ciclo)
        wasActive = active;
        return snapshot();
    }

    /** Alerta vigente agora. */
    public synchronized Alert alert() { return snapshot(); }

    /** Motivo do último ciclo ativo (vazio se nunca houve); sobrevive à recuperação para a tela Conexões. */
    public synchronized String lastReason() { return lastReason; }

    /** Relógio monotônico da amostra em que o último ciclo ativo SUMIU (-1 = ainda ativo ou nunca houve). */
    public synchronized long recoveredAtMono() { return recoveredAtMono; }

    private Alert snapshot() {
        boolean o = obdShown, b = btShown;
        if (!o && !b) return Alert.NONE;
        return new Alert(o, b, chipText(o, b), composeReason(o, b));
    }

    private String composeReason(boolean obd, boolean bt) {
        StringBuilder out = new StringBuilder();
        if (obd) out.append(obdReason.isEmpty() ? "OBD" : obdReason);
        if (bt) {
            if (out.length() > 0) out.append(" · ");
            out.append(btReason.isEmpty() ? "Bluetooth" : btReason);
        }
        return out.toString();
    }

    private static String chipText(boolean obd, boolean bt) {
        if (obd && bt) return "OBD e Bluetooth";
        return obd ? "OBD sem resposta" : "Bluetooth caiu";
    }

    private static String safe(String s) { return s == null ? "" : s; }

    /**
     * Estado fino do OBD ({@link ObdLinkState}) em sinal de alerta: de pé (socket aberto ou confirmando o adaptador)
     * = OK; falha de enlace/quarentena = FAILING; intencional (STANDBY, pós-ACC, conectando, chamada, outra
     * instância) ou pausa pedida pelo usuário = UNKNOWN. A pausa é escolha, não falha.
     */
    public static Signal obdSignal(ObdLinkState state, boolean released) {
        if (released || state == null) return Signal.UNKNOWN;
        switch (state) {
            case CONNECTED:
            case VERIFYING_ELM: return Signal.OK;
            case RECOVERING:
            case BLOCKED: return Signal.FAILING;
            default: return Signal.UNKNOWN;   // STANDBY, WAITING_GOC, CONNECTING, CALL_ACTIVE, OTHER_INSTANCE
        }
    }

    /** Adaptador Bluetooth: null = sem leitura (UNKNOWN); ligado = OK; desligado = FAILING (queda, ver sample()). */
    public static Signal btSignal(Boolean adapterOn) {
        return adapterOn == null ? Signal.UNKNOWN : adapterOn.booleanValue() ? Signal.OK : Signal.FAILING;
    }

    /** Motivo curto da falha atual do OBD, pela causa tipada (texto sempre começa por "OBD:"). */
    public static String obdReason(ObdCause cause) {
        if (cause == null) return "OBD: falha de enlace";
        switch (cause) {
            case CONNECT_TIMEOUT: return "OBD: tempo esgotado ao conectar";
            case WRITE_TIMEOUT:
            case ADAPTER_TIMEOUT: return "OBD: adaptador sem resposta";
            case ADAPTER_NOT_VERIFIED: return "OBD: adaptador não confirmou";
            case ECU_NO_DATA: return "OBD: ECU sem resposta";
            case ECU_UNABLE_TO_CONNECT: return "OBD: ECU inacessível";
            case PEER_CLOSED: return "OBD: central fechou o socket (reinício provável)";
            case EOF: return "OBD: conexão encerrada";
            case SLOT_STUCK: return "OBD: vaga SPP presa na central";
            default: return "OBD: falha de enlace";
        }
    }

    /** Idade curta do fim do último alerta ("há 30 s"); usada pela tela Conexões. */
    public static String ageText(long ageMs) {
        if (ageMs < 5_000L) return "agora";
        if (ageMs < 60_000L) return "há " + (ageMs / 1000L) + " s";
        if (ageMs < 3_600_000L) return "há " + (ageMs / 60_000L) + " min";
        return "há " + (ageMs / 3_600_000L) + " h";
    }
}
