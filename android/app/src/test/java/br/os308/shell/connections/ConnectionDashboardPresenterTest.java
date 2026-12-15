package br.os308.shell.connections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import br.os308.shell.connections.ConnectionDashboardPresenter.AaLink;
import br.os308.shell.connections.ConnectionDashboardPresenter.AaView;
import br.os308.shell.connections.ConnectionDashboardPresenter.MediaLink;
import br.os308.shell.connections.ConnectionDashboardPresenter.ObdSignal;
import br.os308.shell.connections.ConnectionDashboardPresenter.PhoneLink;
import br.os308.shell.connections.ConnectionDashboardPresenter.Snapshot;
import br.os308.shell.connections.NativeBackendStatus.Backend;
import br.os308.shell.connections.NativeBackendStatus.Health;
import br.os308.shell.connections.SafeActionGate.Action;
import java.util.EnumSet;
import org.junit.Test;

/** R09-05: agregador puro da tela Conexões (05_TELA_CONEXOES.md "Testes"). */
public class ConnectionDashboardPresenterTest {
    private static final String PHONE = "AA:BB:CC:DD:33:20";
    private static final String OBD = "AA:BB:CC:DD:8D:C5";

    private static Snapshot snap(ConnectionDashboardPresenter p, long now) {
        return p.snapshot(now, false, false);
    }

    private static ConnectionState st(Snapshot s, ConnectionRole r) { return s.device(r).state; }

    /** Sequência do bug de 15/12: OBD ACTIVE -> telefone reconecta -> OBD cai -> 2 timeouts. */
    private static ConnectionDashboardPresenter stuckSequence() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter();
        p.onBluetoothEnabled(true, 0);
        p.onPhoneLink(PHONE, PhoneLink.CONNECTED, 1_000);
        p.onObdSignal(ObdSignal.CONNECTING, 2_000);
        p.onObdSignal(ObdSignal.CONNECTED, 3_000);
        p.onObdPid(4_000);
        // telefone reconecta
        p.onPhoneLink(PHONE, PhoneLink.PAIRED, 99_000);
        p.onPhoneLink(PHONE, PhoneLink.CONNECTED, 100_000);
        // OBD cai 2 s depois
        p.onObdSignal(ObdSignal.DISCONNECTED, 102_000);
        p.onObdSignal(ObdSignal.CONNECTING, 110_000);
        p.onObdConnectTimeout(120_000);
        p.onObdSignal(ObdSignal.CONNECTING, 130_000);
        p.onObdConnectTimeout(140_000);
        return p;
    }

    @Test public void callStateExpiresToUnknownAndGateFailsClosed() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter();
        p.onBluetoothEnabled(true, 0);
        p.onPhoneLink(PHONE, PhoneLink.CONNECTED, 1_000);
        p.onCallActive(false, 2_000);
        Snapshot fresh = snap(p, 2_000 + ConnectionDashboardPresenter.CALL_TTL_MS);
        assertTrue(fresh.decision(Action.OBD_RECONNECT).allowed);
        assertFalse(fresh.decision(Action.PHONE_DISCONNECT).needsConfirmation);
        Snapshot old = snap(p, 2_001 + ConnectionDashboardPresenter.CALL_TTL_MS);          // sem atualização: desconhecido
        assertEquals("chamada_desconhecida", old.decision(Action.OBD_RECONNECT).reasonKey);
        assertTrue(old.decision(Action.PHONE_DISCONNECT).needsConfirmation);
        // chamada ativa vencida também vira desconhecida (não segue "em chamada" para sempre)
        p.onCallActive(true, 50_000);
        assertEquals(ConnectionState.ACTIVE, st(snap(p, 50_001), ConnectionRole.PHONE));
        assertEquals(ConnectionState.CONNECTED, st(snap(p, 50_001 + ConnectionDashboardPresenter.CALL_TTL_MS), ConnectionRole.PHONE));
        p.onCallActive(false, 100_000);
        assertTrue(snap(p, 100_001).decision(Action.OBD_RECONNECT).allowed);
    }

    @Test public void sppStuckLatchGetsOneManualRetryAfterTenMinutesWithoutLoop() {
        ConnectionDashboardPresenter p = stuckSequence();
        p.onCallActive(false, 140_001);
        long t = 140_000 + ConnectionDashboardPresenter.STUCK_RETRY_MS;
        p.onCallActive(false, t - 1);
        Snapshot before = snap(p, t - 1);
        assertEquals(ConnectionState.SPP_STUCK, st(before, ConnectionRole.OBD));
        assertFalse(before.decision(Action.OBD_RECONNECT).allowed);
        p.onCallActive(false, t);
        Snapshot after = snap(p, t);
        assertEquals(ConnectionState.FAILED, st(after, ConnectionRole.OBD));
        assertEquals("spp_preso_provavel_retomar", after.device(ConnectionRole.OBD).detailKey);
        assertTrue(after.decision(Action.OBD_RECONNECT).allowed);
        // o toque manual renova a janela: volta a "preso" e exige outra espera (sem laço)
        p.onObdManualRetry(t + 1_000);
        p.onCallActive(false, t + 1_001);
        assertEquals(ConnectionState.SPP_STUCK, st(snap(p, t + 1_001), ConnectionRole.OBD));
        // conectar de verdade limpa o latch
        p.onObdSignal(ObdSignal.CONNECTED, t + 2_000);
        p.onCallActive(false, t + 2_001);
        assertEquals(ConnectionState.CONNECTED, st(snap(p, t + 2_001), ConnectionRole.OBD));
    }

    @Test public void unknownAtStart() {
        Snapshot s = snap(new ConnectionDashboardPresenter(), 0);
        for (ConnectionRole r : ConnectionRole.values()) {
            assertEquals(r.name(), ConnectionState.UNKNOWN, st(s, r));
            assertFalse(s.device(r).state.isLinked());
        }
        assertNull(s.bluetoothOn);
        for (Health h : s.backends.values()) assertEquals(Health.UNKNOWN, h);
    }

    @Test public void twoDevicesSimultaneously() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter();
        p.onBluetoothEnabled(true, 0);
        p.onPhoneLink(PHONE, PhoneLink.CONNECTED, 100);
        p.onMediaLink(PHONE, MediaLink.CONNECTED, 110);
        p.onMediaPlaying(true, 120);
        p.onObdAddress(OBD);
        p.onObdSignal(ObdSignal.CONNECTED, 130);
        p.onObdPid(140);
        Snapshot s = snap(p, 1_000);
        assertEquals(ConnectionState.CONNECTED, st(s, ConnectionRole.PHONE));
        assertEquals(ConnectionState.ACTIVE, st(s, ConnectionRole.MEDIA));
        assertEquals(ConnectionState.ACTIVE, st(s, ConnectionRole.OBD));
        assertEquals("…3320", s.device(ConnectionRole.PHONE).id);
        assertEquals("…8DC5", s.device(ConnectionRole.OBD).id);
        assertEquals(ConnectionState.CONNECTED, s.device(ConnectionRole.PHONE).layer(LinkLayer.HFP));
        assertEquals(ConnectionState.UNKNOWN, st(s, ConnectionRole.AA));
    }

    @Test public void phoneReconnectKeepsObdActive() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter();
        p.onBluetoothEnabled(true, 0);
        p.onPhoneLink(PHONE, PhoneLink.CONNECTED, 100);
        p.onObdSignal(ObdSignal.CONNECTED, 200);
        p.onObdPid(300);
        p.onPhoneLink(PHONE, PhoneLink.PAIRED, 400);
        assertEquals(ConnectionState.PAIRED, st(snap(p, 500), ConnectionRole.PHONE));
        p.onPhoneLink(PHONE, PhoneLink.CONNECTING, 600);
        assertEquals(ConnectionState.CONNECTING, st(snap(p, 650), ConnectionRole.PHONE));
        p.onPhoneLink(PHONE, PhoneLink.CONNECTED, 700);
        p.onObdPid(750);
        Snapshot s = snap(p, 800);
        assertEquals(ConnectionState.CONNECTED, st(s, ConnectionRole.PHONE));
        assertEquals(700, s.device(ConnectionRole.PHONE).changedMono);
        assertEquals(ConnectionState.ACTIVE, st(s, ConnectionRole.OBD));
    }

    @Test public void onlyObdFailsPhoneStaysUp() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter();
        p.onBluetoothEnabled(true, 0);
        p.onPhoneLink(PHONE, PhoneLink.CONNECTED, 100);
        p.onObdSignal(ObdSignal.CONNECTED, 200);
        p.onObdPid(300);
        // OBD cai sem evento do telefone por perto, 2 timeouts: NÃO é SPP_STUCK.
        p.onObdSignal(ObdSignal.DISCONNECTED, 50_000);
        p.onObdConnectTimeout(60_000);
        p.onObdConnectTimeout(70_000);
        p.onCallActive(false, 70_500);   // estado de chamada recente: sem ele a reconexão é negada (fail-closed)
        Snapshot s = snap(p, 71_000);
        assertEquals(ConnectionState.CONNECTED, st(s, ConnectionRole.PHONE));
        assertEquals(ConnectionState.OFFLINE, st(s, ConnectionRole.OBD));
        assertTrue(s.decision(Action.OBD_RECONNECT).allowed);
    }

    @Test public void obdStatesMapping() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter();
        p.onObdSignal(ObdSignal.DISCONNECTED, 0);
        assertEquals(ConnectionState.OFFLINE, st(snap(p, 1), ConnectionRole.OBD));
        p.onObdSignal(ObdSignal.CONNECTING, 10);
        assertEquals(ConnectionState.CONNECTING, st(snap(p, 11), ConnectionRole.OBD));
        p.onObdSignal(ObdSignal.CONNECTED, 20);
        Snapshot s = snap(p, 21);
        assertEquals(ConnectionState.CONNECTED, st(s, ConnectionRole.OBD));
        assertEquals("spp_ok_sem_dados", s.device(ConnectionRole.OBD).detailKey);
        p.onObdPid(1_000);
        assertEquals(ConnectionState.ACTIVE, st(snap(p, 1_500), ConnectionRole.OBD));
        s = snap(p, 1_000 + ConnectionDashboardPresenter.PID_STALE_MS);
        assertEquals(ConnectionState.ACTIVE, st(s, ConnectionRole.OBD));
        s = snap(p, 1_001 + ConnectionDashboardPresenter.PID_STALE_MS);
        assertEquals(ConnectionState.STALE, st(s, ConnectionRole.OBD));
        assertEquals("dados_vencidos", s.device(ConnectionRole.OBD).detailKey);
        assertEquals(1_000 + ConnectionDashboardPresenter.PID_STALE_MS, s.device(ConnectionRole.OBD).changedMono);
        p.onObdPid(20_000);
        assertEquals(ConnectionState.ACTIVE, st(snap(p, 20_100), ConnectionRole.OBD));
        p.onObdSignal(ObdSignal.BLOCKED, 21_000);
        assertEquals(ConnectionState.BLOCKED, st(snap(p, 21_001), ConnectionRole.OBD));
        p.onObdSignal(ObdSignal.OTHER_INSTANCE, 22_000);
        s = snap(p, 22_001);
        assertEquals(ConnectionState.BLOCKED, st(s, ConnectionRole.OBD));
        assertEquals("outra_instancia", s.device(ConnectionRole.OBD).detailKey);
    }

    @Test public void sppStuckSequenceOfDec15() {
        ConnectionDashboardPresenter p = stuckSequence();
        Snapshot s = snap(p, 141_000);
        assertEquals(ConnectionState.SPP_STUCK, st(s, ConnectionRole.OBD));
        assertEquals("spp_preso_provavel", s.device(ConnectionRole.OBD).detailKey);
        assertEquals(ConnectionState.CONNECTED, s.device(ConnectionRole.OBD).layer(LinkLayer.SPP_INSTANCE));
        assertEquals(ConnectionState.FAILED, s.device(ConnectionRole.OBD).layer(LinkLayer.LOCAL_SOCKET));
        // telefone independente
        assertEquals(ConnectionState.CONNECTED, st(s, ConnectionRole.PHONE));
        // gate nega laço de reconexão
        assertFalse(s.decision(Action.OBD_RECONNECT).allowed);
        assertEquals("obd_spp_preso_sem_laco", s.decision(Action.OBD_RECONNECT).reasonKey);
        // tentativas extras ou CONNECTING não tiram do estado
        p.onObdSignal(ObdSignal.CONNECTING, 150_000);
        p.onObdConnectTimeout(160_000);
        assertEquals(ConnectionState.SPP_STUCK, st(snap(p, 161_000), ConnectionRole.OBD));
        assertEquals(ConnectionState.CONNECTED, st(snap(p, 161_000), ConnectionRole.PHONE));
    }

    @Test public void sppStuckWhenPhoneReconnectsAfterDrop() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter();
        p.onBluetoothEnabled(true, 0);
        p.onObdSignal(ObdSignal.CONNECTED, 1_000);
        p.onObdPid(2_000);
        p.onObdSignal(ObdSignal.DISCONNECTED, 100_000);
        p.onObdConnectTimeout(101_000);              // antes do evento do telefone: não conta
        p.onPhoneLink(PHONE, PhoneLink.CONNECTED, 103_000);   // dentro de 5 s depois da queda
        p.onObdConnectTimeout(110_000);
        assertEquals(ConnectionState.OFFLINE, st(snap(p, 111_000), ConnectionRole.OBD));
        p.onObdConnectTimeout(120_000);
        assertEquals(ConnectionState.SPP_STUCK, st(snap(p, 121_000), ConnectionRole.OBD));
    }

    @Test public void phoneEventOutsideWindowIsNotStuck() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter();
        p.onPhoneLink(PHONE, PhoneLink.CONNECTED, 1_000);
        p.onObdSignal(ObdSignal.CONNECTED, 2_000);
        p.onObdPid(3_000);
        p.onObdSignal(ObdSignal.DISCONNECTED, 1_000 + ConnectionDashboardPresenter.PHONE_WINDOW_MS + 1);
        p.onObdConnectTimeout(20_000);
        p.onObdConnectTimeout(30_000);
        p.onObdConnectTimeout(40_000);
        assertEquals(ConnectionState.OFFLINE, st(snap(p, 41_000), ConnectionRole.OBD));
    }

    @Test public void stuckLeavesOnlyWithObdConnected() {
        ConnectionDashboardPresenter p = stuckSequence();
        p.onObdSignal(ObdSignal.DISCONNECTED, 150_000);
        assertEquals(ConnectionState.SPP_STUCK, st(snap(p, 151_000), ConnectionRole.OBD));
        p.onObdSignal(ObdSignal.CONNECTED, 200_000);
        p.onCallActive(false, 200_500);  // estado de chamada recente: sem ele a reconexão é negada (fail-closed)
        Snapshot s = snap(p, 201_000);
        assertEquals(ConnectionState.CONNECTED, st(s, ConnectionRole.OBD));
        assertTrue(s.decision(Action.OBD_RECONNECT).allowed);
    }

    @Test public void newPresenterIsCleanRestart() {
        ConnectionDashboardPresenter old = stuckSequence();
        assertEquals(ConnectionState.SPP_STUCK, st(snap(old, 141_000), ConnectionRole.OBD));
        ConnectionDashboardPresenter fresh = new ConnectionDashboardPresenter();
        Snapshot s = snap(fresh, 141_000);
        assertEquals(ConnectionState.UNKNOWN, st(s, ConnectionRole.OBD));
        assertEquals(ConnectionState.UNKNOWN, st(s, ConnectionRole.PHONE));
        assertFalse(s.device(ConnectionRole.OBD).state.isProblem());
    }

    @Test public void callDuringObd() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter();
        p.onBluetoothEnabled(true, 0);
        p.onPhoneLink(PHONE, PhoneLink.CONNECTED, 100);
        p.onObdSignal(ObdSignal.CONNECTED, 200);
        p.onObdPid(300);
        p.onCallActive(true, 400);
        p.onObdSignal(ObdSignal.CALL_ACTIVE, 410);
        Snapshot s = snap(p, 500);
        assertEquals(ConnectionState.ACTIVE, st(s, ConnectionRole.PHONE));
        assertEquals(ConnectionState.BLOCKED, st(s, ConnectionRole.OBD));
        assertEquals("bloqueado_em_chamada", s.device(ConnectionRole.OBD).detailKey);
        assertFalse(s.decision(Action.OBD_RECONNECT).allowed);
        assertEquals("chamada_ativa", s.decision(Action.OBD_RECONNECT).reasonKey);
        // desconectar telefone em chamada exige confirmação
        assertTrue(s.decision(Action.PHONE_DISCONNECT).needsConfirmation);
        assertFalse(s.decision(Action.PHONE_DISCONNECT).allowed);
        // bloqueio por chamada não é queda: fim da chamada volta sem SPP_STUCK
        p.onCallActive(false, 600);
        p.onObdSignal(ObdSignal.CONNECTED, 610);
        s = snap(p, 620);
        assertEquals(ConnectionState.CONNECTED, st(s, ConnectionRole.PHONE));
        // socket foi mantido durante a chamada; PID de 300 ainda dentro do limite
        assertEquals(ConnectionState.ACTIVE, st(s, ConnectionRole.OBD));
    }

    @Test public void aaWithoutBluetooth() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter();
        p.onBluetoothEnabled(false, 0);
        p.onAa(AaLink.CONNECTED, AaView.SPLIT, 100);
        Snapshot s = snap(p, 200);
        assertEquals(ConnectionState.ACTIVE, st(s, ConnectionRole.AA));
        assertEquals("dividido", s.device(ConnectionRole.AA).detailKey);
        assertEquals(ConnectionState.OFFLINE, st(s, ConnectionRole.PHONE));
        p.onAa(AaLink.CONNECTED, AaView.MINIMIZED, 300);
        s = snap(p, 301);
        assertEquals(ConnectionState.CONNECTED, st(s, ConnectionRole.AA));
        assertEquals("minimizado", s.device(ConnectionRole.AA).detailKey);
        p.onAa(AaLink.CONNECTED, AaView.FULL, 400);
        assertEquals("tela_cheia", snap(p, 401).device(ConnectionRole.AA).detailKey);
        p.onAa(AaLink.CONNECTING, null, 500);
        assertEquals(ConnectionState.CONNECTING, st(snap(p, 501), ConnectionRole.AA));
        p.onAa(AaLink.ERROR, null, 600);
        assertEquals(ConnectionState.FAILED, st(snap(p, 601), ConnectionRole.AA));
        p.onAa(AaLink.USB_ABSENT, null, 700);
        assertEquals(ConnectionState.OFFLINE, st(snap(p, 701), ConnectionRole.AA));
    }

    @Test public void bluetoothOff() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter();
        p.onBluetoothEnabled(true, 0);
        p.onPhoneLink(PHONE, PhoneLink.CONNECTED, 100);
        p.onMediaLink(PHONE, MediaLink.CONNECTED, 110);
        p.onObdSignal(ObdSignal.CONNECTED, 120);
        p.onBluetoothEnabled(false, 500);
        Snapshot s = snap(p, 600);
        assertEquals(Boolean.FALSE, s.bluetoothOn);
        assertEquals(ConnectionState.OFFLINE, st(s, ConnectionRole.PHONE));
        assertEquals("bt_desligado", s.device(ConnectionRole.PHONE).detailKey);
        assertEquals(ConnectionState.OFFLINE, st(s, ConnectionRole.MEDIA));
        assertEquals(ConnectionState.OFFLINE, st(s, ConnectionRole.OBD));
        assertEquals("bt_desligado", s.device(ConnectionRole.OBD).detailKey);
        assertEquals(500, s.device(ConnectionRole.PHONE).changedMono);
    }

    @Test public void permissionMissingIsUnknownNotOk() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter();
        p.onBluetoothEnabled(true, 0);
        p.onPermissionMissing(true, 10);
        Snapshot s = snap(p, 20);
        assertEquals(ConnectionState.UNKNOWN, st(s, ConnectionRole.PHONE));
        assertEquals("permissao_ausente", s.device(ConnectionRole.PHONE).detailKey);
    }

    @Test public void mediaPausedAndPlaying() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter();
        p.onBluetoothEnabled(true, 0);
        p.onMediaLink(PHONE, MediaLink.CONNECTED, 100);
        assertEquals(ConnectionState.CONNECTED, st(snap(p, 101), ConnectionRole.MEDIA));
        p.onMediaPlaying(true, 200);
        assertEquals(ConnectionState.ACTIVE, st(snap(p, 201), ConnectionRole.MEDIA));
        p.onMediaPlaying(false, 300);
        Snapshot s = snap(p, 301);
        assertEquals(ConnectionState.CONNECTED, st(s, ConnectionRole.MEDIA));
        assertEquals("pausado", s.device(ConnectionRole.MEDIA).detailKey);
        p.onMediaLink(PHONE, MediaLink.DISCONNECTED, 400);
        assertEquals(ConnectionState.OFFLINE, st(snap(p, 401), ConnectionRole.MEDIA));
    }

    @Test public void recoveryNeverAllowedInProduction() {
        ConnectionDashboardPresenter p = stuckSequence();
        p.onCallActive(false, 141_000);
        // parado, sem chamada, sem ré, confirmado: ainda negado (método não provado)
        Snapshot s = p.snapshot(142_000, false, false, true);
        assertFalse(s.decision(Action.BT_SPP_INSTANCE_RELEASE).allowed);
        assertEquals("metodo_nao_provado", s.decision(Action.BT_SPP_INSTANCE_RELEASE).reasonKey);
        assertFalse(s.decision(Action.BT_STACK_RESTART).allowed);
        assertEquals("metodo_nao_provado", s.decision(Action.BT_STACK_RESTART).reasonKey);
        // contexto desconhecido: também negado
        s = p.snapshot(142_000, null, null, true);
        assertFalse(s.decision(Action.BT_SPP_INSTANCE_RELEASE).allowed);
        assertFalse(s.decision(Action.BT_STACK_RESTART).allowed);
        assertNotNull(s.decision(Action.PHONE_DISCONNECT));
        assertEquals(4, s.decisions().size());
    }

    @Test public void backendsAndSimulatedFlag() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter(SafeActionGate.withProven(EnumSet.noneOf(Action.class)), true);
        p.onBackend(Backend.GOC_DAEMON, Health.RESPONDING);
        Snapshot s = snap(p, 0);
        assertTrue(s.simulated);
        assertEquals(Health.RESPONDING, s.backends.get(Backend.GOC_DAEMON));
        assertEquals(Health.UNKNOWN, s.backends.get(Backend.BT_SERVICE));
        assertFalse(snap(new ConnectionDashboardPresenter(), 0).simulated);
    }
}
