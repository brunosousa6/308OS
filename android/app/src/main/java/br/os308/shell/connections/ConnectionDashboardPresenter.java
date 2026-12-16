package br.os308.shell.connections;

import br.os308.shell.connections.NativeBackendStatus.Backend;
import br.os308.shell.connections.NativeBackendStatus.Health;
import br.os308.shell.connections.SafeActionGate.Action;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * Agregador puro (sem Android/UI) da tela Conexões: recebe observações com relógio monotônico ({@code nowMono}, ms) e produz um
 * {@link Snapshot} com um {@link ConnectionDevice} por papel (PHONE, MEDIA, OBD, AA), a situação dos backends NWD e as decisões
 * do {@link SafeActionGate} para os botões de risco.
 *
 * <p>Regras: estados independentes por papel (telefone CONNECTED com OBD SPP_STUCK é válido); sem observação = UNKNOWN (nunca "ok"
 * por omissão); MAC sempre mascarado por {@link ConnectionDevice}. O app NÃO enxerga os logs do nwdbt/GOC: o SPP_STUCK é uma
 * <b>heurística PROVÁVEL</b> (detailKey {@value #D_SPP_STUCK}), não um fato confirmado: OBD estava de pé, caiu perto de uma
 * (re)conexão do telefone (HFP/A2DP, janela {@link #PHONE_WINDOW_MS}) e depois houve {@link #STUCK_TIMEOUTS} timeouts de conexão.
 * Só sai desse estado com o OBD CONNECTED de novo ou com um presenter novo (reinício do app/central).
 *
 * <p>Thread-safe (métodos sincronizados). Instância nova = reinício limpo.
 */
public final class ConnectionDashboardPresenter {
    /** Limite de idade do último PID para o OBD deixar de ser ACTIVE e virar STALE. */
    public static final long PID_STALE_MS = 10_000L;
    /** Janela (antes/depois da queda do OBD) em que uma (re)conexão do telefone conta para a heurística SPP_STUCK. */
    public static final long PHONE_WINDOW_MS = 5_000L;
    /** Timeouts de conexão do OBD, depois da queda, que confirmam a heurística. */
    public static final int STUCK_TIMEOUTS = 2;
    /** Validade do estado de chamada: sem atualização por mais que isto, volta a desconhecido (o gate falha fechado). */
    public static final long CALL_TTL_MS = 10_000L;
    /** Depois disto o latch SPP_STUCK deixa de bloquear o botão: vira FAILED e o usuário pode tentar UMA conexão manual (sem laço automático). */
    public static final long STUCK_RETRY_MS = 600_000L;

    public static final String D_SPP_STUCK = "spp_preso_provavel";
    /** Latch SPP_STUCK com mais de {@link #STUCK_RETRY_MS}: uma tentativa manual está liberada. */
    public static final String D_SPP_STUCK_RETRY = "spp_preso_provavel_retomar";
    public static final String D_SPP_NO_DATA = "spp_ok_sem_dados";
    public static final String D_DATA_STALE = "dados_vencidos";
    public static final String D_CALL_BLOCKED = "bloqueado_em_chamada";
    public static final String D_BLOCKED = "bloqueado";
    public static final String D_OTHER_INSTANCE = "outra_instancia";
    public static final String D_BT_OFF = "bt_desligado";
    public static final String D_NO_PERMISSION = "permissao_ausente";
    public static final String D_PAUSED = "pausado";

    /** Enlace do telefone (HFP) como visto pelo app. */
    public enum PhoneLink { NOT_PAIRED, PAIRED, CONNECTING, CONNECTED }

    /** Enlace A2DP da mídia. */
    public enum MediaLink { DISCONNECTED, CONNECTING, CONNECTED }

    /** Sinal do enlace OBD (mapeado de ObdLinkState pelo chamador: STANDBY/WAITING_GOC/RECOVERING = DISCONNECTED etc.). */
    public enum ObdSignal { DISCONNECTED, CONNECTING, CONNECTED, CALL_ACTIVE, BLOCKED, OTHER_INSTANCE }

    /** Estado da projeção Android Auto. */
    public enum AaLink { USB_ABSENT, CONNECTING, CONNECTED, ERROR }

    /** Modo de apresentação do AA (espelha AaMode sem depender dele). */
    public enum AaView { MINIMIZED, SPLIT, FULL }

    /** Foto imutável para a UI. */
    public static final class Snapshot {
        public final long nowMono;
        /** true quando os dados vêm de simulação (a UI deve mostrar a faixa SIMULADO). */
        public final boolean simulated;
        /** null = desconhecido. */
        public final Boolean bluetoothOn;
        private final Map<ConnectionRole, ConnectionDevice> devices;
        public final Map<Backend, Health> backends;
        private final Map<Action, SafeActionGate.Decision> decisions;

        Snapshot(long nowMono, boolean simulated, Boolean bluetoothOn, Map<ConnectionRole, ConnectionDevice> devices,
                 Map<Backend, Health> backends, Map<Action, SafeActionGate.Decision> decisions) {
            this.nowMono = nowMono;
            this.simulated = simulated;
            this.bluetoothOn = bluetoothOn;
            this.devices = Collections.unmodifiableMap(devices);
            this.backends = Collections.unmodifiableMap(backends);
            this.decisions = Collections.unmodifiableMap(decisions);
        }

        public ConnectionDevice device(ConnectionRole r) { return devices.get(r); }
        public Map<ConnectionRole, ConnectionDevice> devices() { return devices; }
        public SafeActionGate.Decision decision(Action a) { return decisions.get(a); }
        public Map<Action, SafeActionGate.Decision> decisions() { return decisions; }
    }

    private static final Action[] BUTTONS = {
        Action.OBD_RECONNECT, Action.PHONE_DISCONNECT, Action.BT_SPP_INSTANCE_RELEASE, Action.BT_STACK_RESTART
    };

    private final SafeActionGate gate;
    private final boolean simulated;
    private final NativeBackendStatus backendStatus = new NativeBackendStatus();

    // --- observações ---
    private Boolean btOn;
    private boolean permissionMissing;
    private String phoneId, mediaId, obdId, aaId = "usb-aa";
    private PhoneLink phoneLink;          // null = nunca observado
    private Boolean callActive;           // null = nunca observado
    private long callAtMono = -1;         // quando callActive foi atualizado (TTL)
    private MediaLink mediaLink;
    private Boolean mediaPlaying;
    private ObdSignal obdSignal;
    private long lastPidMono = -1;        // PID da conexão atual (-1 = nenhum)
    private AaLink aaLink;
    private AaView aaView = AaView.MINIMIZED;

    // --- heurística SPP_STUCK ---
    private long lastPhoneEventMono = -1; // última transição para CONNECTED de HFP/A2DP
    private boolean obdWasUp;
    private long obdDropMono = -1;        // queda do OBD que abriu o candidato (-1 = nenhum)
    private boolean phoneNearDrop;
    private int timeoutsSinceTrigger;
    private boolean stuckLatched;
    private long lastEvalMono;
    private long stuckAtMono = -1;        // início da janela do latch (renovada por uma tentativa manual)

    // --- cache de mudança de estado ---
    private final EnumMap<ConnectionRole, ConnectionState> cachedState = new EnumMap<>(ConnectionRole.class);
    private final EnumMap<ConnectionRole, Long> changedAt = new EnumMap<>(ConnectionRole.class);

    public ConnectionDashboardPresenter() { this(SafeActionGate.production(), false); }

    public ConnectionDashboardPresenter(SafeActionGate gate, boolean simulated) {
        this.gate = gate == null ? SafeActionGate.production() : gate;
        this.simulated = simulated;
    }

    // ===================== entradas =====================

    public synchronized void onBluetoothEnabled(boolean on, long nowMono) { btOn = on; refreshAll(nowMono); }

    public synchronized void onPermissionMissing(boolean missing, long nowMono) { permissionMissing = missing; refreshAll(nowMono); }

    public synchronized void onPhoneLink(String addr, PhoneLink link, long nowMono) {
        if (link == null) return;
        if (addr != null) phoneId = addr;
        boolean toConnected = link == PhoneLink.CONNECTED && phoneLink != PhoneLink.CONNECTED;
        phoneLink = link;
        if (toConnected) onPhoneLinkEvent(nowMono);
        refreshAll(nowMono);
    }

    public synchronized void onCallActive(boolean active, long nowMono) { callActive = active; callAtMono = nowMono; refreshAll(nowMono); }

    /** Estado da chamada vigente em {@code now}: null (desconhecido) se nunca observado ou vencido (TTL). */
    private Boolean callAt(long now) {
        if (callActive == null || callAtMono < 0 || now - callAtMono > CALL_TTL_MS) return null;
        return callActive;
    }

    /**
     * O usuário tocou em Conectar/Retomar com o OBD no estado "preso (provável)" já liberado para nova tentativa (10 min): renova a janela
     * do latch. Sem isto não há laço: cada tentativa exige outro toque e outra espera de {@link #STUCK_RETRY_MS}. Conectar de verdade limpa o latch.
     */
    public synchronized void onObdManualRetry(long nowMono) {
        if (stuckLatched && nowMono - stuckAtMono >= STUCK_RETRY_MS) stuckAtMono = nowMono;
        refreshAll(nowMono);
    }

    public synchronized void onMediaLink(String addr, MediaLink link, long nowMono) {
        if (link == null) return;
        if (addr != null) mediaId = addr;
        boolean toConnected = link == MediaLink.CONNECTED && mediaLink != MediaLink.CONNECTED;
        mediaLink = link;
        if (link != MediaLink.CONNECTED) mediaPlaying = null;
        if (toConnected) onPhoneLinkEvent(nowMono);
        refreshAll(nowMono);
    }

    public synchronized void onMediaPlaying(boolean playing, long nowMono) { mediaPlaying = playing; refreshAll(nowMono); }

    public synchronized void onObdAddress(String addr) { if (addr != null) obdId = addr; }

    public synchronized void onObdSignal(ObdSignal s, long nowMono) {
        if (s == null) return;
        ObdSignal prev = obdSignal;
        obdSignal = s;
        if (s == ObdSignal.CONNECTED) {
            if (prev != ObdSignal.CONNECTED && prev != ObdSignal.CALL_ACTIVE) lastPidMono = -1;
            obdWasUp = true;
            clearStuckCandidate();               // OBD CONNECTED de novo: única saída do SPP_STUCK
        } else if (s == ObdSignal.CALL_ACTIVE) {
            // bloqueio de propósito: não é queda
        } else if (s == ObdSignal.DISCONNECTED || s == ObdSignal.BLOCKED || s == ObdSignal.OTHER_INSTANCE) {
            if (obdWasUp && !stuckLatched) openDropCandidate(nowMono);
            obdWasUp = false;
            lastPidMono = -1;
        }
        refreshAll(nowMono);
    }

    /** PID respondeu (dado real do carro). */
    public synchronized void onObdPid(long nowMono) {
        lastPidMono = nowMono;
        if (obdSignal != ObdSignal.CALL_ACTIVE && obdSignal != ObdSignal.BLOCKED && obdSignal != ObdSignal.OTHER_INSTANCE) {
            obdSignal = ObdSignal.CONNECTED;
            obdWasUp = true;
            clearStuckCandidate();
        }
        refreshAll(nowMono);
    }

    /** Uma tentativa de conexão do OBD terminou em timeout. */
    public synchronized void onObdConnectTimeout(long nowMono) {
        if (obdDropMono >= 0 && !stuckLatched) {
            timeoutsSinceTrigger++;
            lastEvalMono = nowMono;
            evaluateStuck();
        }
        refreshAll(nowMono);
    }

    public synchronized void onAa(AaLink link, AaView view, long nowMono) {
        if (link == null) return;
        aaLink = link;
        if (view != null) aaView = view;
        refreshAll(nowMono);
    }

    public synchronized void onBackend(Backend b, Health h) { backendStatus.observe(b, h); }

    // ===================== saída =====================

    /** Foto no instante {@code nowMono}; botões decididos com userConfirmed=false. */
    public synchronized Snapshot snapshot(long nowMono, Boolean driving, Boolean reverse) {
        return snapshot(nowMono, driving, reverse, false);
    }

    public synchronized Snapshot snapshot(long nowMono, Boolean driving, Boolean reverse, boolean userConfirmed) {
        refreshAll(nowMono);
        EnumMap<ConnectionRole, ConnectionDevice> devs = new EnumMap<>(ConnectionRole.class);
        devs.put(ConnectionRole.PHONE, phoneDevice(nowMono));
        devs.put(ConnectionRole.MEDIA, mediaDevice(nowMono));
        devs.put(ConnectionRole.OBD, obdDevice(nowMono));
        devs.put(ConnectionRole.AA, aaDevice(nowMono));
        SafeActionGate.Context ctx = new SafeActionGate.Context(driving, callAt(nowMono), reverse, userConfirmed,
                devs.get(ConnectionRole.OBD).state);
        EnumMap<Action, SafeActionGate.Decision> dec = new EnumMap<>(Action.class);
        for (Action a : BUTTONS) dec.put(a, gate.check(a, ctx));
        observeStale(devs);
        return new Snapshot(nowMono, simulated, btOn, devs, backendStatus.snapshot(), dec);
    }

    // ===================== blackbox (somente leitura) =====================

    private SppStaleReporter staleReporter;
    private br.os308.shell.diagnostics.BlackBoxBus staleBus;
    /** Teste/injeção explícita; em produção o repórter é criado sob demanda a partir do hub (se existir). */
    public synchronized void setStaleReporter(SppStaleReporter r) { staleReporter = r; staleBus = null; }

    private void observeStale(java.util.Map<ConnectionRole, ConnectionDevice> devs) {
        br.os308.shell.diagnostics.DiagnosticsHub h = br.os308.shell.diagnostics.DiagnosticsHub.peek();
        if (h != null && staleBus != h.bus()) { staleBus = h.bus(); staleReporter = new SppStaleReporter(staleBus); }
        if (h == null && staleBus != null) { staleBus = null; staleReporter = null; }   // hub encerrado: não publica em bus parado
        SppStaleReporter r = staleReporter;
        if (r == null) return;
        for (ConnectionDevice d : devs.values()) r.observe(d);
    }

    // ===================== heurística =====================

    private void onPhoneLinkEvent(long now) {
        lastPhoneEventMono = now;
        if (obdDropMono >= 0 && !stuckLatched && now - obdDropMono <= PHONE_WINDOW_MS) {
            phoneNearDrop = true;
            timeoutsSinceTrigger = 0;   // só contam os timeouts depois da (re)conexão do telefone
        }
    }

    private void openDropCandidate(long now) {
        obdDropMono = now;
        timeoutsSinceTrigger = 0;
        phoneNearDrop = lastPhoneEventMono >= 0 && now - lastPhoneEventMono <= PHONE_WINDOW_MS;
    }

    private void clearStuckCandidate() {
        obdDropMono = -1;
        phoneNearDrop = false;
        timeoutsSinceTrigger = 0;
        stuckLatched = false;
        stuckAtMono = -1;
    }

    private void evaluateStuck() {
        if (obdDropMono >= 0 && phoneNearDrop && timeoutsSinceTrigger >= STUCK_TIMEOUTS) {
            if (!stuckLatched) stuckAtMono = lastEvalMono;
            stuckLatched = true;
        }
    }

    // ===================== derivação =====================

    private boolean btOff() { return Boolean.FALSE.equals(btOn); }

    private ConnectionState phoneState(long now) {
        if (permissionMissing) return ConnectionState.UNKNOWN;
        if (btOff()) return ConnectionState.OFFLINE;
        if (phoneLink == null) return ConnectionState.UNKNOWN;
        switch (phoneLink) {
            case CONNECTED: return Boolean.TRUE.equals(callAt(now)) ? ConnectionState.ACTIVE : ConnectionState.CONNECTED;
            case CONNECTING: return ConnectionState.CONNECTING;
            case PAIRED: return ConnectionState.PAIRED;
            default: return ConnectionState.OFFLINE;
        }
    }

    private ConnectionState mediaState() {
        if (permissionMissing) return ConnectionState.UNKNOWN;
        if (btOff()) return ConnectionState.OFFLINE;
        if (mediaLink == null) return ConnectionState.UNKNOWN;
        switch (mediaLink) {
            case CONNECTED: return Boolean.TRUE.equals(mediaPlaying) ? ConnectionState.ACTIVE : ConnectionState.CONNECTED;
            case CONNECTING: return ConnectionState.CONNECTING;
            default: return ConnectionState.OFFLINE;
        }
    }

    private ConnectionState obdState(long now) {
        if (stuckLatched) return now - stuckAtMono >= STUCK_RETRY_MS ? ConnectionState.FAILED : ConnectionState.SPP_STUCK;
        if (btOff()) return ConnectionState.OFFLINE;
        if (obdSignal == null) return ConnectionState.UNKNOWN;
        switch (obdSignal) {
            case DISCONNECTED: return ConnectionState.OFFLINE;
            case CONNECTING: return ConnectionState.CONNECTING;
            case CALL_ACTIVE:
            case BLOCKED:
            case OTHER_INSTANCE: return ConnectionState.BLOCKED;
            default: // CONNECTED
                if (lastPidMono < 0) return ConnectionState.CONNECTED;
                return now - lastPidMono > PID_STALE_MS ? ConnectionState.STALE : ConnectionState.ACTIVE;
        }
    }

    private String obdDetail(ConnectionState st) {
        switch (st) {
            case SPP_STUCK: return D_SPP_STUCK;
            case FAILED: return stuckLatched ? D_SPP_STUCK_RETRY : null;
            case STALE: return D_DATA_STALE;
            case CONNECTED: return D_SPP_NO_DATA;
            case BLOCKED:
                return obdSignal == ObdSignal.CALL_ACTIVE ? D_CALL_BLOCKED
                        : obdSignal == ObdSignal.OTHER_INSTANCE ? D_OTHER_INSTANCE : D_BLOCKED;
            case OFFLINE: return btOff() ? D_BT_OFF : null;
            default: return null;
        }
    }

    private ConnectionState aaState() {
        if (aaLink == null) return ConnectionState.UNKNOWN;
        switch (aaLink) {
            case USB_ABSENT: return ConnectionState.OFFLINE;
            case CONNECTING: return ConnectionState.CONNECTING;
            case ERROR: return ConnectionState.FAILED;
            default: return aaView == AaView.MINIMIZED ? ConnectionState.CONNECTED : ConnectionState.ACTIVE;
        }
    }

    private ConnectionState compute(ConnectionRole r, long now) {
        switch (r) {
            case PHONE: return phoneState(now);
            case MEDIA: return mediaState();
            case OBD: return obdState(now);
            default: return aaState();
        }
    }

    private void refreshAll(long now) {
        for (ConnectionRole r : ConnectionRole.values()) {
            ConnectionState s = compute(r, now);
            if (cachedState.get(r) != s) {
                cachedState.put(r, s);
                changedAt.put(r, s == ConnectionState.STALE && lastPidMono >= 0 ? lastPidMono + PID_STALE_MS : now);
            }
        }
    }

    private long changed(ConnectionRole r, long now) {
        Long c = changedAt.get(r);
        return c == null ? now : c;
    }

    private String btDetail(ConnectionState st) {
        if (permissionMissing) return D_NO_PERMISSION;
        if (btOff() && st == ConnectionState.OFFLINE) return D_BT_OFF;
        return null;
    }

    private ConnectionDevice phoneDevice(long now) {
        ConnectionState st = cachedState.get(ConnectionRole.PHONE);
        EnumMap<LinkLayer, ConnectionState> l = new EnumMap<>(LinkLayer.class);
        if (phoneLink != null && !btOff() && !permissionMissing) {
            l.put(LinkLayer.HFP, phoneLink == PhoneLink.CONNECTED ? ConnectionState.CONNECTED
                    : phoneLink == PhoneLink.CONNECTING ? ConnectionState.CONNECTING
                    : phoneLink == PhoneLink.PAIRED ? ConnectionState.PAIRED : ConnectionState.OFFLINE);
        }
        return new ConnectionDevice(phoneId, ConnectionRole.PHONE, st, btDetail(st), changed(ConnectionRole.PHONE, now), l);
    }

    private ConnectionDevice mediaDevice(long now) {
        ConnectionState st = cachedState.get(ConnectionRole.MEDIA);
        EnumMap<LinkLayer, ConnectionState> l = new EnumMap<>(LinkLayer.class);
        if (mediaLink != null && !btOff() && !permissionMissing) {
            l.put(LinkLayer.A2DP, mediaLink == MediaLink.CONNECTED ? ConnectionState.CONNECTED
                    : mediaLink == MediaLink.CONNECTING ? ConnectionState.CONNECTING : ConnectionState.OFFLINE);
        }
        String d = btDetail(st);
        if (d == null && st == ConnectionState.CONNECTED && Boolean.FALSE.equals(mediaPlaying)) d = D_PAUSED;
        return new ConnectionDevice(mediaId != null ? mediaId : phoneId, ConnectionRole.MEDIA, st, d,
                changed(ConnectionRole.MEDIA, now), l);
    }

    private ConnectionDevice obdDevice(long now) {
        ConnectionState st = cachedState.get(ConnectionRole.OBD);
        EnumMap<LinkLayer, ConnectionState> l = new EnumMap<>(LinkLayer.class);
        if (st == ConnectionState.SPP_STUCK || (st == ConnectionState.FAILED && stuckLatched)) {
            // Padrão do bug de 15/12: a central acha a instância SPP conectada, mas não há socket local (PROVÁVEL).
            l.put(LinkLayer.SPP_INSTANCE, ConnectionState.CONNECTED);
            l.put(LinkLayer.LOCAL_SOCKET, ConnectionState.FAILED);
        } else if (obdSignal == ObdSignal.CONNECTED) {
            l.put(LinkLayer.LOCAL_SOCKET, ConnectionState.CONNECTED);
            l.put(LinkLayer.OBD_DATA, st == ConnectionState.ACTIVE ? ConnectionState.ACTIVE
                    : st == ConnectionState.STALE ? ConnectionState.STALE : ConnectionState.UNKNOWN);
        }
        String detail = obdDetail(st);
        if (st == ConnectionState.UNKNOWN && permissionMissing) detail = D_NO_PERMISSION;
        return new ConnectionDevice(obdId, ConnectionRole.OBD, st, detail, changed(ConnectionRole.OBD, now), l);
    }

    private ConnectionDevice aaDevice(long now) {
        ConnectionState st = cachedState.get(ConnectionRole.AA);
        EnumMap<LinkLayer, ConnectionState> l = new EnumMap<>(LinkLayer.class);
        String detail = null;
        if (aaLink != null) {
            l.put(LinkLayer.USB_PROJECTION, st);
            if (aaLink == AaLink.CONNECTED) {
                detail = aaView == AaView.SPLIT ? "dividido" : aaView == AaView.FULL ? "tela_cheia" : "minimizado";
            }
        }
        return new ConnectionDevice(aaId, ConnectionRole.AA, st, detail, changed(ConnectionRole.AA, now), l);
    }
}
