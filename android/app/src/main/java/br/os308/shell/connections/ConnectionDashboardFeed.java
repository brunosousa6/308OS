package br.os308.shell.connections;

import br.os308.shell.connections.ConnectionDashboardPresenter.AaLink;
import br.os308.shell.connections.ConnectionDashboardPresenter.AaView;
import br.os308.shell.connections.ConnectionDashboardPresenter.MediaLink;
import br.os308.shell.connections.ConnectionDashboardPresenter.ObdSignal;
import br.os308.shell.connections.ConnectionDashboardPresenter.PhoneLink;
import br.os308.shell.media.NwdMediaDecode;
import br.os308.shell.projection.AaMode;
import br.os308.shell.projection.ProjectionBackend;
import br.os308.shell.vehicle.CallState;
import br.os308.shell.vehicle.ObdCause;
import br.os308.shell.vehicle.ObdLinkState;

/**
 * Adaptador fino e PURO (sem android.*) entre o que o app já observa e o {@link ConnectionDashboardPresenter}. Só traduz tipos e
 * detecta bordas; a leitura de Settings/BluetoothAdapter/VehicleApi fica no chamador (BluetoothScreen), que passa valores simples.
 *
 * <p>Regras: leitura que falhou ou valor desconhecido NÃO alimenta o presenter (o papel fica UNKNOWN em vez de "ok" por omissão);
 * OBD em replay/transporte simulado nunca é apresentado como conexão real; o relógio é o monotônico do chamador.
 *
 * <p>Limite conhecido (PROVÁVEL, não verificado em campo): o app não tem um evento por tentativa de conexão do OBD. O timeout de
 * {@code open()} é inferido por borda de {@link ObdCause#CONNECT_TIMEOUT} entre amostras; duas tentativas entre dois polls
 * contam como uma (a heurística SPP_STUCK fica mais conservadora, nunca mais agressiva). Só observa enquanto alguém amostra.
 */
public final class ConnectionDashboardFeed {
    /** Depois de pedir a conexão de um aparelho, o telefone aparece CONECTANDO por este tempo se a central ainda não o mostra. */
    public static final long PHONE_CONNECT_PENDING_MS = 15_000L;

    private static final ConnectionDashboardFeed SHARED = new ConnectionDashboardFeed(new ConnectionDashboardPresenter());

    private final ConnectionDashboardPresenter presenter;
    private boolean attemptSeen;
    private ObdCause prevCause = ObdCause.UNKNOWN;
    private long phonePendingUntil = Long.MIN_VALUE;
    private int obdTimeoutsCounted;

    public ConnectionDashboardFeed(ConnectionDashboardPresenter presenter) { this.presenter = presenter; }

    /** Instância do processo: a tela é recriada na troca dia/noite e não pode zerar a heurística. */
    public static ConnectionDashboardFeed shared() { return SHARED; }

    public ConnectionDashboardPresenter presenter() { return presenter; }

    // ===================== mapeamentos puros =====================

    /** STANDBY/WAITING_GOC/RECOVERING = DISCONNECTED; VERIFYING_ELM = CONNECTING (socket aberto, adaptador ainda não confirmou). */
    public static ObdSignal mapObd(ObdLinkState s) {
        if (s == null) return null;
        switch (s) {
            case CONNECTING:
            case VERIFYING_ELM: return ObdSignal.CONNECTING;
            case CONNECTED: return ObdSignal.CONNECTED;
            case CALL_ACTIVE: return ObdSignal.CALL_ACTIVE;
            case BLOCKED: return ObdSignal.BLOCKED;
            case OTHER_INSTANCE: return ObdSignal.OTHER_INSTANCE;
            default: return ObdSignal.DISCONNECTED;   // STANDBY, WAITING_GOC, RECOVERING
        }
    }

    /** null = estado desconhecido (não alimentar). IDLE/DISCONNECTED/UNAVAILABLE = sem sessão (o app não enxerga o USB em si). */
    public static AaLink mapAa(ProjectionBackend.State s) {
        if (s == null) return null;
        switch (s) {
            case CONNECTING: return AaLink.CONNECTING;
            case CONNECTED: return AaLink.CONNECTED;
            case FAILED: return AaLink.ERROR;
            default: return AaLink.USB_ABSENT;
        }
    }

    public static AaView mapAaView(AaMode m) {
        if (m == AaMode.SPLIT) return AaView.SPLIT;
        if (m == AaMode.FULL) return AaView.FULL;
        return AaView.MINIMIZED;
    }

    // ===================== entradas =====================

    public synchronized void onBluetooth(Boolean on, boolean permissionMissing, long now) {
        presenter.onPermissionMissing(permissionMissing, now);
        if (on != null) presenter.onBluetoothEnabled(on, now);
    }

    /**
     * Estado do OBD. {@code replay}: transporte simulado, ignorado. {@code ecuResponding}: a ECU respondeu DATA recentemente
     * (ObdInfo.ecuResponding) é a única origem de "PID respondendo"; sem isso o OBD fica SPP sem dados / vencido.
     */
    public synchronized void onObd(ObdLinkState state, ObdCause cause, boolean ecuResponding, boolean replay, long now) {
        if (replay || state == null) return;
        presenter.onObdSignal(mapObd(state), now);
        if (state == ObdLinkState.CONNECTED && ecuResponding) presenter.onObdPid(now);
        if (state == ObdLinkState.CONNECTING || state == ObdLinkState.VERIFYING_ELM) attemptSeen = true;
        ObdCause c = cause == null ? ObdCause.UNKNOWN : cause;
        if (c == ObdCause.CONNECT_TIMEOUT && (prevCause != ObdCause.CONNECT_TIMEOUT || attemptSeen)) {
            attemptSeen = false;
            obdTimeoutsCounted++;
            presenter.onObdConnectTimeout(now);
        }
        prevCause = c;
    }

    public synchronized int obdTimeoutsCounted() { return obdTimeoutsCounted; }

    public synchronized void onObdAddress(String addr) { presenter.onObdAddress(addr); }

    /** O usuário tocou em "conectar" um aparelho: CONECTANDO até a central confirmar (ou o prazo vencer). */
    public synchronized void onPhoneConnectRequested(long now) { phonePendingUntil = now + PHONE_CONNECT_PENDING_MS; }

    /**
     * Leitura do Bluetooth da central ({@code btStatus}). {@code err != null}: a leitura falhou, nada é alimentado.
     * {@code bondedCount < 0}: lista de pareados indisponível (sem ela, "nenhum aparelho conectado" não diz pareado/despareado).
     */
    public synchronized void onBtStatus(String mac, boolean hfp, String err, int bondedCount, long now) {
        if (err != null) return;
        if (mac != null) {
            phonePendingUntil = Long.MIN_VALUE;
            presenter.onPhoneLink(mac, hfp ? PhoneLink.CONNECTED : PhoneLink.PAIRED, now);   // ACL sem HFP: não é telefone ligado
        } else if (now < phonePendingUntil) {
            presenter.onPhoneLink(null, PhoneLink.CONNECTING, now);
        } else if (bondedCount > 0) {
            presenter.onPhoneLink(null, PhoneLink.PAIRED, now);
        } else if (bondedCount == 0) {
            presenter.onPhoneLink(null, PhoneLink.NOT_PAIRED, now);
        }
    }

    /** Chamada: só leitura conhecida alimenta (UNKNOWN/ausente deixa o gate falhar fechado). */
    public synchronized void onCall(CallState s, boolean known, long now) {
        if (!known || s == null || s == CallState.UNKNOWN) return;
        presenter.onCallActive(s.isCall(), now);
    }

    /** {@code key_bt_a2dp_state} decodificado; UNKNOWN não alimenta. */
    public synchronized void onA2dp(NwdMediaDecode.A2dp a, String addr, long now) {
        if (a == null || a == NwdMediaDecode.A2dp.UNKNOWN) return;
        switch (a) {
            case CONNECTING: presenter.onMediaLink(addr, MediaLink.CONNECTING, now); break;
            case CONNECTED:
                presenter.onMediaLink(addr, MediaLink.CONNECTED, now);
                presenter.onMediaPlaying(false, now);
                break;
            case PLAYING:
                presenter.onMediaLink(addr, MediaLink.CONNECTED, now);
                presenter.onMediaPlaying(true, now);
                break;
            default: presenter.onMediaLink(addr, MediaLink.DISCONNECTED, now);
        }
    }

    /** Estado do backend de projeção ativo (null = nenhum backend: não alimenta). */
    public synchronized void onAa(ProjectionBackend.State s, AaMode mode, long now) {
        AaLink l = mapAa(s);
        if (l == null) return;
        presenter.onAa(l, mapAaView(mode), now);
    }
}
