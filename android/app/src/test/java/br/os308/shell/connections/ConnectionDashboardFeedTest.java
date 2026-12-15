package br.os308.shell.connections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import br.os308.shell.connections.ConnectionDashboardPresenter.AaLink;
import br.os308.shell.connections.ConnectionDashboardPresenter.AaView;
import br.os308.shell.connections.ConnectionDashboardPresenter.ObdSignal;
import br.os308.shell.connections.ConnectionDashboardPresenter.Snapshot;
import br.os308.shell.connections.SafeActionGate.Action;
import br.os308.shell.media.NwdMediaDecode.A2dp;
import br.os308.shell.projection.AaMode;
import br.os308.shell.projection.ProjectionBackend;
import br.os308.shell.vehicle.CallState;
import br.os308.shell.vehicle.ObdCause;
import br.os308.shell.vehicle.ObdLinkState;
import org.junit.Test;

/** R09-06: adaptador fino que liga as fontes do app ao presenter (mapeamentos e bordas). */
public class ConnectionDashboardFeedTest {
    private static final String PHONE = "AA:BB:CC:DD:33:20";

    private static ConnectionDashboardFeed feed() { return new ConnectionDashboardFeed(new ConnectionDashboardPresenter()); }

    private static Snapshot snap(ConnectionDashboardFeed f, long now) { return f.presenter().snapshot(now, false, false); }

    private static ConnectionState st(Snapshot s, ConnectionRole r) { return s.device(r).state; }

    @Test public void obdStateMapping() {
        assertEquals(ObdSignal.DISCONNECTED, ConnectionDashboardFeed.mapObd(ObdLinkState.STANDBY));
        assertEquals(ObdSignal.DISCONNECTED, ConnectionDashboardFeed.mapObd(ObdLinkState.WAITING_GOC));
        assertEquals(ObdSignal.DISCONNECTED, ConnectionDashboardFeed.mapObd(ObdLinkState.RECOVERING));
        assertEquals(ObdSignal.CONNECTING, ConnectionDashboardFeed.mapObd(ObdLinkState.CONNECTING));
        assertEquals(ObdSignal.CONNECTING, ConnectionDashboardFeed.mapObd(ObdLinkState.VERIFYING_ELM));
        assertEquals(ObdSignal.CONNECTED, ConnectionDashboardFeed.mapObd(ObdLinkState.CONNECTED));
        assertEquals(ObdSignal.CALL_ACTIVE, ConnectionDashboardFeed.mapObd(ObdLinkState.CALL_ACTIVE));
        assertEquals(ObdSignal.BLOCKED, ConnectionDashboardFeed.mapObd(ObdLinkState.BLOCKED));
        assertEquals(ObdSignal.OTHER_INSTANCE, ConnectionDashboardFeed.mapObd(ObdLinkState.OTHER_INSTANCE));
        assertNull(ConnectionDashboardFeed.mapObd(null));
        for (ObdLinkState s : ObdLinkState.values()) assertTrue(s.name(), ConnectionDashboardFeed.mapObd(s) != null);
    }

    @Test public void aaMapping() {
        assertEquals(AaLink.USB_ABSENT, ConnectionDashboardFeed.mapAa(ProjectionBackend.State.IDLE));
        assertEquals(AaLink.USB_ABSENT, ConnectionDashboardFeed.mapAa(ProjectionBackend.State.DISCONNECTED));
        assertEquals(AaLink.USB_ABSENT, ConnectionDashboardFeed.mapAa(ProjectionBackend.State.UNAVAILABLE));
        assertEquals(AaLink.CONNECTING, ConnectionDashboardFeed.mapAa(ProjectionBackend.State.CONNECTING));
        assertEquals(AaLink.CONNECTED, ConnectionDashboardFeed.mapAa(ProjectionBackend.State.CONNECTED));
        assertEquals(AaLink.ERROR, ConnectionDashboardFeed.mapAa(ProjectionBackend.State.FAILED));
        assertNull(ConnectionDashboardFeed.mapAa(null));
        assertEquals(AaView.SPLIT, ConnectionDashboardFeed.mapAaView(AaMode.SPLIT));
        assertEquals(AaView.FULL, ConnectionDashboardFeed.mapAaView(AaMode.FULL));
        assertEquals(AaView.MINIMIZED, ConnectionDashboardFeed.mapAaView(AaMode.MINIMIZED));
        assertEquals(AaView.MINIMIZED, ConnectionDashboardFeed.mapAaView(null));
    }

    @Test public void nothingFedMeansUnknown() {
        Snapshot s = snap(feed(), 0);
        for (ConnectionRole r : ConnectionRole.values()) assertEquals(r.name(), ConnectionState.UNKNOWN, st(s, r));
    }

    @Test public void obdPidOnlyFromEcuResponding() {
        ConnectionDashboardFeed f = feed();
        f.onObd(ObdLinkState.CONNECTING, ObdCause.UNKNOWN, false, false, 1_000);
        f.onObd(ObdLinkState.VERIFYING_ELM, ObdCause.UNKNOWN, false, false, 2_000);
        assertEquals(ConnectionState.CONNECTING, st(snap(f, 2_000), ConnectionRole.OBD));
        f.onObd(ObdLinkState.CONNECTED, ObdCause.UNKNOWN, false, false, 3_000);
        assertEquals(ConnectionState.CONNECTED, st(snap(f, 3_000), ConnectionRole.OBD));   // SPP aberto, sem PID
        f.onObd(ObdLinkState.CONNECTED, ObdCause.UNKNOWN, true, false, 4_000);
        assertEquals(ConnectionState.ACTIVE, st(snap(f, 4_000), ConnectionRole.OBD));
        f.onObd(ObdLinkState.CONNECTED, ObdCause.UNKNOWN, false, false, 20_000);   // ECU parou de responder
        assertEquals(ConnectionState.STALE, st(snap(f, 20_000), ConnectionRole.OBD));
    }

    @Test public void obdReplayNeverShownAsReal() {
        ConnectionDashboardFeed f = feed();
        f.onObd(ObdLinkState.CONNECTED, ObdCause.UNKNOWN, true, true, 1_000);
        assertEquals(ConnectionState.UNKNOWN, st(snap(f, 1_000), ConnectionRole.OBD));
    }

    @Test public void obdBlockedStatesMap() {
        ConnectionDashboardFeed f = feed();
        f.onObd(ObdLinkState.CALL_ACTIVE, ObdCause.CALL_ACTIVE, false, false, 1_000);
        assertEquals(ConnectionDashboardPresenter.D_CALL_BLOCKED, snap(f, 1_000).device(ConnectionRole.OBD).detailKey);
        f.onObd(ObdLinkState.OTHER_INSTANCE, ObdCause.OTHER_INSTANCE, false, false, 2_000);
        assertEquals(ConnectionDashboardPresenter.D_OTHER_INSTANCE, snap(f, 2_000).device(ConnectionRole.OBD).detailKey);
        f.onObd(ObdLinkState.BLOCKED, ObdCause.QUARANTINE, false, false, 3_000);
        assertEquals(ConnectionDashboardPresenter.D_BLOCKED, snap(f, 3_000).device(ConnectionRole.OBD).detailKey);
    }

    @Test public void connectTimeoutCountedOncePerEdge() {
        ConnectionDashboardFeed f = feed();
        f.onObd(ObdLinkState.CONNECTING, ObdCause.UNKNOWN, false, false, 1_000);
        f.onObd(ObdLinkState.RECOVERING, ObdCause.CONNECT_TIMEOUT, false, false, 2_000);
        f.onObd(ObdLinkState.RECOVERING, ObdCause.CONNECT_TIMEOUT, false, false, 3_000);   // mesma amostra repetida
        f.onObd(ObdLinkState.RECOVERING, ObdCause.CONNECT_TIMEOUT, false, false, 4_000);
        assertEquals(1, f.obdTimeoutsCounted());
        f.onObd(ObdLinkState.CONNECTING, ObdCause.CONNECT_TIMEOUT, false, false, 5_000);   // nova tentativa
        f.onObd(ObdLinkState.RECOVERING, ObdCause.CONNECT_TIMEOUT, false, false, 6_000);
        assertEquals(2, f.obdTimeoutsCounted());
        f.onObd(ObdLinkState.RECOVERING, ObdCause.SLOT_STUCK, false, false, 7_000);        // outra causa não conta
        assertEquals(2, f.obdTimeoutsCounted());
    }

    /** O mesmo cenário do bug de 15/12, alimentado só pelo adaptador (telefone segue conectado, OBD preso). */
    @Test public void stuckSequenceThroughFeed() {
        ConnectionDashboardFeed f = feed();
        f.onBluetooth(true, false, 0);
        f.onBtStatus(PHONE, true, null, 1, 1_000);
        f.onObd(ObdLinkState.CONNECTING, ObdCause.UNKNOWN, false, false, 2_000);
        f.onObd(ObdLinkState.CONNECTED, ObdCause.UNKNOWN, true, false, 3_000);
        f.onBtStatus(null, false, null, 1, 99_000);         // telefone cai e volta
        f.onBtStatus(PHONE, true, null, 1, 100_000);
        f.onObd(ObdLinkState.RECOVERING, ObdCause.PEER_CLOSED, false, false, 102_000);
        f.onObd(ObdLinkState.CONNECTING, ObdCause.PEER_CLOSED, false, false, 110_000);
        f.onObd(ObdLinkState.RECOVERING, ObdCause.CONNECT_TIMEOUT, false, false, 120_000);
        f.onObd(ObdLinkState.CONNECTING, ObdCause.CONNECT_TIMEOUT, false, false, 130_000);
        f.onObd(ObdLinkState.RECOVERING, ObdCause.CONNECT_TIMEOUT, false, false, 140_000);
        Snapshot s = snap(f, 141_000);
        assertEquals(ConnectionState.SPP_STUCK, st(s, ConnectionRole.OBD));
        assertEquals(ConnectionState.CONNECTED, st(s, ConnectionRole.PHONE));
        assertFalse(s.decision(Action.OBD_RECONNECT).allowed);
        assertEquals("obd_spp_preso_sem_laco", s.decision(Action.OBD_RECONNECT).reasonKey);
    }

    @Test public void phoneMapping() {
        ConnectionDashboardFeed f = feed();
        f.onBtStatus(PHONE, true, null, 1, 100);
        assertEquals(ConnectionState.CONNECTED, st(snap(f, 100), ConnectionRole.PHONE));
        f.onBtStatus(PHONE, false, null, 1, 200);                       // ACL sem HFP: não é telefone ligado
        assertEquals(ConnectionState.PAIRED, st(snap(f, 200), ConnectionRole.PHONE));
        f.onBtStatus(null, false, null, 0, 300);
        assertEquals(ConnectionState.OFFLINE, st(snap(f, 300), ConnectionRole.PHONE));
        f.onBtStatus(null, false, null, 2, 400);
        assertEquals(ConnectionState.PAIRED, st(snap(f, 400), ConnectionRole.PHONE));
        f.onPhoneConnectRequested(500);
        f.onBtStatus(null, false, null, 2, 600);
        assertEquals(ConnectionState.CONNECTING, st(snap(f, 600), ConnectionRole.PHONE));
        f.onBtStatus(null, false, null, 2, 500 + ConnectionDashboardFeed.PHONE_CONNECT_PENDING_MS + 1);   // prazo vencido
        assertEquals(ConnectionState.PAIRED, st(snap(f, 20_000), ConnectionRole.PHONE));
    }

    @Test public void phoneReadFailureAndUnavailableBondedListFeedNothing() {
        ConnectionDashboardFeed f = feed();
        f.onBtStatus(PHONE, true, "RemoteException", 1, 100);
        assertEquals(ConnectionState.UNKNOWN, st(snap(f, 100), ConnectionRole.PHONE));
        f.onBtStatus(null, false, null, -1, 200);
        assertEquals(ConnectionState.UNKNOWN, st(snap(f, 200), ConnectionRole.PHONE));
    }

    @Test public void a2dpMapping() {
        ConnectionDashboardFeed f = feed();
        f.onA2dp(A2dp.UNKNOWN, PHONE, 100);
        assertEquals(ConnectionState.UNKNOWN, st(snap(f, 100), ConnectionRole.MEDIA));
        f.onA2dp(A2dp.CONNECTING, PHONE, 200);
        assertEquals(ConnectionState.CONNECTING, st(snap(f, 200), ConnectionRole.MEDIA));
        f.onA2dp(A2dp.CONNECTED, PHONE, 300);
        assertEquals(ConnectionState.CONNECTED, st(snap(f, 300), ConnectionRole.MEDIA));
        assertEquals(ConnectionDashboardPresenter.D_PAUSED, snap(f, 300).device(ConnectionRole.MEDIA).detailKey);
        f.onA2dp(A2dp.PLAYING, PHONE, 400);
        assertEquals(ConnectionState.ACTIVE, st(snap(f, 400), ConnectionRole.MEDIA));
        f.onA2dp(A2dp.DISCONNECTED, PHONE, 500);
        assertEquals(ConnectionState.OFFLINE, st(snap(f, 500), ConnectionRole.MEDIA));
    }

    @Test public void callOnlyWhenKnown() {
        ConnectionDashboardFeed f = feed();
        f.onBtStatus(PHONE, true, null, 1, 100);
        f.onCall(CallState.UNKNOWN, true, 150);
        f.onCall(CallState.ACTIVE, false, 160);
        assertEquals(ConnectionState.CONNECTED, st(snap(f, 200), ConnectionRole.PHONE));
        f.onCall(CallState.RINGING, true, 300);
        assertEquals(ConnectionState.ACTIVE, st(snap(f, 300), ConnectionRole.PHONE));
        f.onCall(CallState.IDLE, true, 400);
        assertEquals(ConnectionState.CONNECTED, st(snap(f, 400), ConnectionRole.PHONE));
    }

    @Test public void aaFeed() {
        ConnectionDashboardFeed f = feed();
        f.onAa(null, AaMode.FULL, 100);
        assertEquals(ConnectionState.UNKNOWN, st(snap(f, 100), ConnectionRole.AA));
        f.onAa(ProjectionBackend.State.CONNECTED, AaMode.SPLIT, 200);
        assertEquals(ConnectionState.ACTIVE, st(snap(f, 200), ConnectionRole.AA));
        assertEquals("dividido", snap(f, 200).device(ConnectionRole.AA).detailKey);
        f.onAa(ProjectionBackend.State.CONNECTED, AaMode.MINIMIZED, 300);
        assertEquals(ConnectionState.CONNECTED, st(snap(f, 300), ConnectionRole.AA));
        f.onAa(ProjectionBackend.State.FAILED, AaMode.MINIMIZED, 400);
        assertEquals(ConnectionState.FAILED, st(snap(f, 400), ConnectionRole.AA));
    }

    @Test public void bluetoothOffAndPermissionMissing() {
        ConnectionDashboardFeed f = feed();
        f.onBluetooth(false, false, 100);
        f.onBtStatus(null, false, null, -1, 110);
        assertEquals(ConnectionState.OFFLINE, st(snap(f, 200), ConnectionRole.PHONE));
        f.onBluetooth(null, true, 300);
        assertEquals(ConnectionState.UNKNOWN, st(snap(f, 300), ConnectionRole.PHONE));
    }
}
