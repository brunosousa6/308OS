package br.os308.shell.connections;

import br.os308.shell.connections.NativeBackendStatus.Backend;
import br.os308.shell.connections.NativeBackendStatus.Health;
import br.os308.shell.connections.SafeActionGate.Action;
import br.os308.shell.connections.SafeActionGate.Decision;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Modelo de apresentação PURO da tela Conexões: converte um {@link ConnectionDashboardPresenter.Snapshot} (mais poucos fatos que só
 * a tela conhece, em {@link Extras}) em textos, tom e botões. Todo botão de risco vem da {@link Decision} do snapshot: negado =
 * desabilitado com o motivo legível; "exige confirmação" = habilitado com {@link Button#confirmText}. Nada aqui chama a central.
 */
public final class ConnectionsViewModel {
    public enum Tone { NEUTRAL, OK, WARN, BAD }

    public enum Id { PHONE_DISCONNECT, PHONE_DIAL, MEDIA_OPEN, OBD_CONNECT, OBD_PAUSE, OBD_DIAG, AA_OPEN, BT_RECOVER }

    /** Fatos fora do snapshot (todos opcionais; o padrão é o mais conservador). */
    public static final class Extras {
        /** O OBD foi liberado pelo usuário (VehicleApi.setObdReleased(true)): socket fechado e sem reconexão até retomar. */
        public boolean obdPaused;
        /** Há provedor OBD-II real (adaptador Bluetooth/SPP configurado) que a tela pode pausar/retomar (false = sem provedor, TCP ou replay). */
        public boolean obdAvailable = true;
        /** Motivo mostrado quando {@link #obdAvailable} é false; null = texto padrão. */
        public String obdUnavailableReason;
        /** Leitura de chamada confirmada (false = desconhecida: o Desconectar exige confirmação). */
        public boolean callKnown;
        public boolean aaSimulated;
        public String phoneName;
        public String profileName;
    }

    public static final class Button {
        public final Id id;
        public final String label;
        public final boolean enabled;
        /** Motivo legível do botão desabilitado (null quando habilitado). */
        public final String reason;
        /** Texto do diálogo quando a ação exige confirmação; null = sem confirmação. */
        public final String confirmText;
        /** Motivo que só repete o chip de estado do cartão ("OBD já conectado"): a tela não o mostra. */
        public final boolean quiet;

        Button(Id id, String label, boolean enabled, String reason, String confirmText) {
            this.id = id;
            this.label = label;
            this.enabled = enabled;
            this.reason = reason;
            this.confirmText = confirmText;
            this.quiet = reason != null && QUIET.contains(reason);
        }
    }

    public static final class Card {
        public final ConnectionRole role;
        public final String title;
        public final String stateLabel;
        public final Tone tone;
        /** Linha de apoio (id mascarado, motivo, "pausado"...). */
        public final String detail;
        public final boolean simulated;
        public final List<Button> buttons;
        /**
         * UMA linha de apoio por cartão (a tela é sem rolagem): prioridade = texto de OBD preso (detail), depois o motivo de
         * uma negação que NÃO repete o chip, depois o detalhe. Vazio = nada a mostrar.
         */
        public final String secondary;

        Card(ConnectionRole role, String title, String stateLabel, Tone tone, String detail, boolean simulated, List<Button> buttons) {
            this.role = role;
            this.title = title;
            this.stateLabel = stateLabel;
            this.tone = tone;
            this.detail = detail;
            this.simulated = simulated;
            this.buttons = Collections.unmodifiableList(buttons);
            this.secondary = pickSecondary(detail, this.buttons);
        }

        private static String pickSecondary(String detail, List<Button> bs) {
            if (OBD_STUCK_TEXT.equals(detail) || OBD_STUCK_RETRY_TEXT.equals(detail)) return detail;
            for (Button b : bs) if (!b.enabled && !b.quiet && b.reason != null && !b.reason.isEmpty()) return b.label + ": " + b.reason;
            return detail == null ? "" : detail;
        }

        public Button button(Id id) {
            for (Button b : buttons) if (b.id == id) return b;
            return null;
        }
    }

    public static final class Row {
        public final String label, value;
        public final Tone tone;

        Row(String label, String value, Tone tone) {
            this.label = label;
            this.value = value;
            this.tone = tone;
        }
    }

    private static final java.util.Set<String> QUIET = new java.util.HashSet<>(java.util.Arrays.asList(
            "OBD já conectado", "Conexão em andamento", "Em chamada", "Nenhum telefone conectado", "A2DP desconectado", "Já pausado"));

    public static final String OBD_STUCK_PAUSE_REASON = "OBD preso na central (provável): reinicie a central com o carro parado";
    public static final String SIMULATED_BANNER = "SIMULADO";
    public static final String OBD_STUCK_RETRY_TEXT = "OBD preso na central (provável): passaram 10 min, toque em Conectar para tentar uma vez";
    public static final String OBD_STUCK_TEXT = "OBD preso na central (provável) — reinicie a central com o carro parado";
    public static final String RECOVER_LABEL = "Recuperar Bluetooth";

    /** Faixa SIMULADO só quando o snapshot é simulado. */
    public final boolean simulated;
    public final String bluetoothLine;
    public final String aaLine;
    public final Card phone, media, obd, aa;
    public final List<Row> diagnostics;
    public final Button recover;

    private ConnectionsViewModel(boolean simulated, String bluetoothLine, String aaLine, Card phone, Card media, Card obd, Card aa,
                                 List<Row> diagnostics, Button recover) {
        this.simulated = simulated;
        this.bluetoothLine = bluetoothLine;
        this.aaLine = aaLine;
        this.phone = phone;
        this.media = media;
        this.obd = obd;
        this.aa = aa;
        this.diagnostics = Collections.unmodifiableList(diagnostics);
        this.recover = recover;
    }

    public Card card(ConnectionRole r) {
        switch (r) {
            case PHONE: return phone;
            case MEDIA: return media;
            case OBD: return obd;
            default: return aa;
        }
    }

    // ===================== construção =====================

    /**
     * @param s foto do presenter (botões decididos com userConfirmed=false)
     * @param x fatos extras; null = padrão conservador
     */
    public static ConnectionsViewModel of(ConnectionDashboardPresenter.Snapshot s, Extras x) {
        if (x == null) x = new Extras();
        ConnectionDevice ph = s.device(ConnectionRole.PHONE), me = s.device(ConnectionRole.MEDIA);
        ConnectionDevice ob = s.device(ConnectionRole.OBD), aa = s.device(ConnectionRole.AA);
        Card cPhone = phoneCard(s, ph, x);
        Card cMedia = mediaCard(me);
        Card cObd = obdCard(s, ob, x);
        Card cAa = aaCard(aa, x);
        String bt = s.bluetoothOn == null ? "Bluetooth: sem leitura" : s.bluetoothOn ? "Bluetooth ligado" : "Bluetooth desligado";
        String aaLine = "Android Auto: " + cAa.stateLabel;
        return new ConnectionsViewModel(s.simulated, bt, aaLine, cPhone, cMedia, cObd, cAa, diagnostics(s, ph, me, ob, aa),
                recoverButton(s));
    }

    private static Card phoneCard(ConnectionDashboardPresenter.Snapshot s, ConnectionDevice d, Extras x) {
        String label;
        Tone tone;
        switch (d.state) {
            case ACTIVE: label = "Em chamada"; tone = Tone.OK; break;
            case CONNECTED: label = "HFP conectado"; tone = Tone.OK; break;
            case CONNECTING: label = "Conectando…"; tone = Tone.WARN; break;
            case PAIRED: label = "Pareado, sem HFP"; tone = Tone.NEUTRAL; break;
            case OFFLINE: label = ConnectionDashboardPresenter.D_BT_OFF.equals(d.detailKey) ? "Bluetooth desligado" : "Sem telefone pareado";
                tone = Tone.NEUTRAL; break;
            default: label = ConnectionDashboardPresenter.D_NO_PERMISSION.equals(d.detailKey) ? "Sem permissão Bluetooth" : "Sem leitura";
                tone = Tone.NEUTRAL;
        }
        StringBuilder detail = new StringBuilder();
        if (x.phoneName != null && !x.phoneName.isEmpty()) detail.append(x.phoneName);
        else if (d.state != ConnectionState.UNKNOWN && d.state != ConnectionState.OFFLINE && hasId(d)) detail.append("ID ").append(d.id);
        if (x.profileName != null && !x.profileName.isEmpty()) detail.append(detail.length() > 0 ? " · " : "").append("perfil ").append(x.profileName);
        List<Button> b = new ArrayList<>();
        b.add(disconnectButton(s, d, x));
        b.add(new Button(Id.PHONE_DIAL, "Discador", true, null, null));
        return new Card(ConnectionRole.PHONE, "Telefone", label, tone, detail.toString(), false, b);
    }

    private static boolean hasId(ConnectionDevice d) { return d.id != null && !"?".equals(d.id); }

    private static Button disconnectButton(ConnectionDashboardPresenter.Snapshot s, ConnectionDevice d, Extras x) {
        Decision dec = s.decision(Action.PHONE_DISCONNECT);
        boolean linked = d.state == ConnectionState.CONNECTED || d.state == ConnectionState.ACTIVE;
        if (!linked) return new Button(Id.PHONE_DISCONNECT, "Desconectar", false, "Nenhum telefone conectado", null);
        if (dec == null) return new Button(Id.PHONE_DISCONNECT, "Desconectar", false, reason("gate_sem_contexto"), null);
        boolean inCall = d.state == ConnectionState.ACTIVE;
        if (dec.needsConfirmation && (dec.allowed || "confirmar_interrompe_chamada".equals(dec.reasonKey))) {
            return new Button(Id.PHONE_DISCONNECT, "Desconectar", true, null, "Isso interrompe a chamada em andamento. Desconectar o telefone?");
        }
        boolean unknownCall = dec.needsConfirmation && "confirmar_chamada_desconhecida".equals(dec.reasonKey);
        if (!dec.allowed && !unknownCall) return new Button(Id.PHONE_DISCONNECT, "Desconectar", false, reason(dec.reasonKey), null);
        // Chamada desconhecida (gate ou extras): falha fechado, pede confirmação.
        if (unknownCall || (!x.callKnown && !inCall)) {
            return new Button(Id.PHONE_DISCONNECT, "Desconectar", true, null,
                    "Não foi possível confirmar se há chamada em andamento. Desconectar o telefone mesmo assim?");
        }
        return new Button(Id.PHONE_DISCONNECT, "Desconectar", true, null, null);
    }

    private static Card mediaCard(ConnectionDevice d) {
        String label;
        Tone tone;
        switch (d.state) {
            case ACTIVE: label = "A2DP tocando"; tone = Tone.OK; break;
            case CONNECTED:
                label = ConnectionDashboardPresenter.D_PAUSED.equals(d.detailKey) ? "A2DP conectado · pausado" : "A2DP conectado";
                tone = Tone.OK;
                break;
            case CONNECTING: label = "A2DP conectando…"; tone = Tone.WARN; break;
            case OFFLINE: label = ConnectionDashboardPresenter.D_BT_OFF.equals(d.detailKey) ? "Bluetooth desligado" : "A2DP desconectado";
                tone = Tone.NEUTRAL; break;
            default: label = "Sem leitura"; tone = Tone.NEUTRAL;
        }
        List<Button> b = new ArrayList<>();
        boolean off = d.state == ConnectionState.OFFLINE;   // UNKNOWN continua habilitado: o comando existente já era assim
        b.add(new Button(Id.MEDIA_OPEN, "Música BT", !off, off ? "A2DP desconectado" : null, null));
        String detail = d.state == ConnectionState.UNKNOWN || off || !hasId(d) ? "" : "ID " + d.id;
        return new Card(ConnectionRole.MEDIA, "Mídia Bluetooth", label, tone, detail, false, b);
    }

    private static Card obdCard(ConnectionDashboardPresenter.Snapshot s, ConnectionDevice d, Extras x) {
        String label, detail = "";
        Tone tone;
        String key = d.detailKey;
        if (x.obdPaused && d.state != ConnectionState.SPP_STUCK) {
            label = "Pausado (SPP liberado)";
            tone = Tone.NEUTRAL;
            detail = "Você pausou o OBD. Toque em Retomar para reconectar.";
        } else {
            switch (d.state) {
                case ACTIVE: label = "PIDs respondendo"; tone = Tone.OK; detail = hasId(d) ? "ID " + d.id : ""; break;
                case CONNECTED: label = "SPP aberto, sem dados"; tone = Tone.WARN; detail = "Aguardando resposta da ECU"; break;
                case STALE: label = "Dados vencidos"; tone = Tone.WARN; detail = "Último PID há mais de 10 s"; break;
                case CONNECTING: label = "Conectando SPP…"; tone = Tone.WARN; break;
                case SPP_STUCK: label = "SPP preso (provável)"; tone = Tone.BAD; detail = OBD_STUCK_TEXT; break;
                case FAILED:
                    if (ConnectionDashboardPresenter.D_SPP_STUCK_RETRY.equals(key)) { label = "SPP preso (provável): nova tentativa liberada"; tone = Tone.WARN; detail = OBD_STUCK_RETRY_TEXT; }
                    else { label = "Falhou"; tone = Tone.BAD; }
                    break;
                case BLOCKED:
                    tone = Tone.WARN;
                    if (ConnectionDashboardPresenter.D_CALL_BLOCKED.equals(key)) { label = "Pausado: chamada ativa"; detail = "Volta sozinho ao fim da chamada"; }
                    else if (ConnectionDashboardPresenter.D_OTHER_INSTANCE.equals(key)) { label = "Em uso por outra instância"; detail = "Este app não abre o adaptador"; }
                    else { label = "Bloqueado"; detail = "Espera de segurança do socket"; }
                    break;
                case OFFLINE:
                    label = ConnectionDashboardPresenter.D_BT_OFF.equals(key) ? "Bluetooth desligado" : "Desconectado";
                    tone = Tone.NEUTRAL;
                    break;
                default:
                    label = ConnectionDashboardPresenter.D_NO_PERMISSION.equals(key) ? "Sem permissão Bluetooth" : "Sem leitura";
                    tone = Tone.NEUTRAL;
            }
        }
        List<Button> b = new ArrayList<>();
        b.add(obdConnectButton(s, d, x));
        b.add(pauseButton(d, x));
        b.add(new Button(Id.OBD_DIAG, "Diagnóstico", true, null, null));
        return new Card(ConnectionRole.OBD, "OBD2 (ELM327, SPP)", label, tone, detail, false, b);
    }

    /** Pausar libera o SPP: com SPP_STUCK deixaria o OBD sem saída (o gate nega Retomar), então fica desabilitado. */
    private static Button pauseButton(ConnectionDevice d, Extras x) {
        if (x.obdPaused) return new Button(Id.OBD_PAUSE, "Pausar", false, "Já pausado", null);
        if (!x.obdAvailable) return new Button(Id.OBD_PAUSE, "Pausar", false, unavailable(x), null);
        if (d.state == ConnectionState.SPP_STUCK) return new Button(Id.OBD_PAUSE, "Pausar", false, OBD_STUCK_PAUSE_REASON, null);
        return new Button(Id.OBD_PAUSE, "Pausar", true, null, null);
    }

    private static String unavailable(Extras x) {
        return x.obdUnavailableReason == null ? "OBD indisponível neste modo" : x.obdUnavailableReason;
    }

    private static Button obdConnectButton(ConnectionDashboardPresenter.Snapshot s, ConnectionDevice d, Extras x) {
        String label = x.obdPaused ? "Retomar" : "Conectar";
        Decision dec = s.decision(Action.OBD_RECONNECT);
        if (!x.obdAvailable) return new Button(Id.OBD_CONNECT, label, false, unavailable(x), null);
        if (dec == null) return new Button(Id.OBD_CONNECT, label, false, reason("gate_sem_contexto"), null);
        if (!dec.allowed) return new Button(Id.OBD_CONNECT, label, false, reason(dec.reasonKey), null);
        if (!x.obdPaused) {
            if (d.state == ConnectionState.CONNECTED || d.state == ConnectionState.ACTIVE) return new Button(Id.OBD_CONNECT, label, false, "OBD já conectado", null);
            if (d.state == ConnectionState.CONNECTING) return new Button(Id.OBD_CONNECT, label, false, "Conexão em andamento", null);
        }
        return new Button(Id.OBD_CONNECT, label, true, null, null);
    }

    private static Card aaCard(ConnectionDevice d, Extras x) {
        String label;
        Tone tone;
        switch (d.state) {
            case ACTIVE: label = "Conectado · " + ("tela_cheia".equals(d.detailKey) ? "tela cheia" : "dividido"); tone = Tone.OK; break;
            case CONNECTED: label = "Conectado · minimizado"; tone = Tone.OK; break;
            case CONNECTING: label = "Conectando…"; tone = Tone.WARN; break;
            case FAILED: label = "Erro"; tone = Tone.BAD; break;
            case OFFLINE: label = "Sem sessão"; tone = Tone.NEUTRAL; break;
            default: label = "Sem leitura"; tone = Tone.NEUTRAL;
        }
        List<Button> b = new ArrayList<>();
        b.add(new Button(Id.AA_OPEN, "Abrir", true, null, null));
        return new Card(ConnectionRole.AA, "Android Auto (USB)", label, tone, "", x.aaSimulated, b);
    }

    private static Button recoverButton(ConnectionDashboardPresenter.Snapshot s) {
        Decision dec = s.decision(Action.BT_STACK_RESTART);
        // Sem bridge homologada nesta versão: nunca habilitado, mesmo que o gate um dia permita.
        String why = dec == null || "metodo_nao_provado".equals(dec.reasonKey) ? "Método não comprovado"
                : reason(dec.reasonKey) + " · método não comprovado";
        return new Button(Id.BT_RECOVER, RECOVER_LABEL, false, why, null);
    }

    // ===================== diagnóstico =====================

    private static List<Row> diagnostics(ConnectionDashboardPresenter.Snapshot s, ConnectionDevice ph, ConnectionDevice me,
                                         ConnectionDevice ob, ConnectionDevice aa) {
        List<Row> r = new ArrayList<>();
        r.add(layer("Telefone (HFP)", ph.layer(LinkLayer.HFP)));
        r.add(layer("Mídia (A2DP)", me.layer(LinkLayer.A2DP)));
        r.add(layer("OBD: instância SPP", ob.layer(LinkLayer.SPP_INSTANCE)));
        r.add(layer("OBD: socket local", ob.layer(LinkLayer.LOCAL_SOCKET)));
        r.add(layer("OBD: dados (PID)", ob.layer(LinkLayer.OBD_DATA)));
        r.add(layer("Android Auto (USB)", aa.layer(LinkLayer.USB_PROJECTION)));
        r.add(backend("GOC (daemon BT)", s.backends.get(Backend.GOC_DAEMON)));
        r.add(backend("Serviço BT (nwdbt)", s.backends.get(Backend.BT_SERVICE)));
        r.add(backend("Ajustes NWD (áudio)", s.backends.get(Backend.SETTING_SERVICE)));
        r.add(backend("MCU/CAN (leitura)", s.backends.get(Backend.MCU_CAN)));
        return r;
    }

    private static Row layer(String label, ConnectionState st) {
        Tone t = st == ConnectionState.CONNECTED || st == ConnectionState.ACTIVE ? Tone.OK
                : st == ConnectionState.SPP_STUCK || st == ConnectionState.FAILED ? Tone.BAD
                : st == ConnectionState.STALE || st == ConnectionState.CONNECTING ? Tone.WARN : Tone.NEUTRAL;
        return new Row(label, stateWord(st), t);
    }

    private static Row backend(String label, Health h) {
        String v;
        Tone t = Tone.NEUTRAL;
        if (h == null) h = Health.UNKNOWN;
        switch (h) {
            case MISSING: v = "ausente"; t = Tone.WARN; break;
            case PRESENT: v = "presente"; break;
            case RESPONDING: v = "responde"; t = Tone.OK; break;
            case NOT_RESPONDING: v = "sem resposta"; t = Tone.BAD; break;
            default: v = "não verificado";
        }
        return new Row(label, v, t);
    }

    /** Palavra curta de uma camada; UNKNOWN = "não observado" (nunca "ok" por omissão). */
    public static String stateWord(ConnectionState st) {
        switch (st) {
            case OFFLINE: return "desligado";
            case PAIRED: return "pareado";
            case CONNECTING: return "conectando";
            case CONNECTED: return "conectado";
            case ACTIVE: return "ativo";
            case STALE: return "vencido";
            case BLOCKED: return "bloqueado";
            case SPP_STUCK: return "preso (provável)";
            case FAILED: return "falhou";
            default: return "não observado";
        }
    }

    /** Chave do {@link SafeActionGate} para texto legível. */
    public static String reason(String key) {
        if (key == null) return "Indisponível";
        switch (key) {
            case "ok": return "";
            case "obd_spp_preso_sem_laco": return "OBD preso na central (provável): sem reconexão automática. Reinicie a central com o carro parado";
            case "chamada_ativa": return "Em chamada";
            case "chamada_desconhecida": return "Estado da chamada desconhecido";
            case "conducao_desconhecida": return "Condução desconhecida";
            case "em_movimento": return "Carro em movimento";
            case "re_ativa": return "Ré engatada";
            case "re_desconhecida": return "Estado da ré desconhecido";
            case "metodo_nao_provado": return "Método não comprovado";
            case "confirmar": return "Exige confirmação";
            case "confirmar_interrompe_chamada": return "Interrompe a chamada";
            case "gate_sem_contexto": return "Sem contexto de segurança";
            default: return key;
        }
    }
}
