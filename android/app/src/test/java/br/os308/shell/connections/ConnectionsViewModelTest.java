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
import br.os308.shell.connections.ConnectionsViewModel.Button;
import br.os308.shell.connections.ConnectionsViewModel.Extras;
import br.os308.shell.connections.ConnectionsViewModel.Id;
import br.os308.shell.connections.ConnectionsViewModel.Tone;
import br.os308.shell.connections.SafeActionGate.Action;
import java.util.EnumSet;
import org.junit.Test;

/** R09-06: texto/estado dos botões derivado do snapshot (sem Android). */
public class ConnectionsViewModelTest {
    private static final String PHONE = "AA:BB:CC:DD:33:20";
    private static final String OBD = "AA:BB:CC:DD:8D:C5";

    private static ConnectionsViewModel vm(ConnectionDashboardPresenter p, long now, Extras x) {
        // "chamada conhecida" na tela = o hub acabou de informar sem chamada; o gate só libera com esse estado recente
        if (x != null && x.callKnown && !IN_CALL.contains(x)) p.onCallActive(false, now);
        return ConnectionsViewModel.of(p.snapshot(now, false, false), x);
    }

    private static Extras callKnown() {
        Extras x = new Extras();
        x.callKnown = true;
        return x;
    }

    /** Extras de testes que já informaram chamada ativa ao presenter: o helper não a sobrescreve. */
    private static final java.util.Set<Extras> IN_CALL =
            java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Extras, Boolean>());

    private static Extras inCall() {
        Extras x = callKnown();
        IN_CALL.add(x);
        return x;
    }

    private static ConnectionDashboardPresenter stuck() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter();
        p.onBluetoothEnabled(true, 0);
        p.onPhoneLink(PHONE, PhoneLink.CONNECTED, 1_000);
        p.onObdSignal(ObdSignal.CONNECTED, 3_000);
        p.onObdPid(4_000);
        p.onPhoneLink(PHONE, PhoneLink.PAIRED, 99_000);
        p.onPhoneLink(PHONE, PhoneLink.CONNECTED, 100_000);
        p.onObdSignal(ObdSignal.DISCONNECTED, 102_000);
        p.onObdConnectTimeout(120_000);
        p.onObdConnectTimeout(140_000);
        return p;
    }

    @Test public void initialAllUnknownAndNothingFalse() {
        ConnectionsViewModel v = vm(new ConnectionDashboardPresenter(), 0, null);
        assertEquals("Sem leitura", v.phone.stateLabel);
        assertEquals("Sem leitura", v.media.stateLabel);
        assertEquals("Sem leitura", v.obd.stateLabel);
        assertEquals("Sem leitura", v.aa.stateLabel);
        assertEquals("Bluetooth: sem leitura", v.bluetoothLine);
        assertFalse(v.simulated);
        for (ConnectionsViewModel.Row r : v.diagnostics) {
            assertTrue(r.label, r.value.equals("não observado") || r.value.equals("não verificado"));
            assertEquals(Tone.NEUTRAL, r.tone);
        }
    }

    @Test public void sppStuckKeepsPhoneConnectedAndOffersNoReconnectLoop() {
        ConnectionsViewModel v = vm(stuck(), 141_000, callKnown());
        assertEquals("HFP conectado", v.phone.stateLabel);
        assertEquals("SPP preso (provável)", v.obd.stateLabel);
        assertEquals(Tone.BAD, v.obd.tone);
        assertEquals("OBD preso na central (provável) — reinicie a central com o carro parado", v.obd.detail);
        Button c = v.obd.button(Id.OBD_CONNECT);
        assertFalse(c.enabled);
        assertTrue(c.reason, c.reason.startsWith("OBD preso"));
        assertEquals("Conectar", c.label);
        assertTrue(v.obd.button(Id.OBD_DIAG).enabled);
        // Pausar liberaria o SPP e o gate nega Retomar: sem saída; fica desabilitado com o motivo
        Button pause = v.obd.button(Id.OBD_PAUSE);
        assertFalse(pause.enabled);
        assertEquals(ConnectionsViewModel.OBD_STUCK_PAUSE_REASON, pause.reason);
        // uma linha de apoio: o texto de OBD preso vence qualquer motivo de botão
        assertEquals(ConnectionsViewModel.OBD_STUCK_TEXT, v.obd.secondary);
        // camadas do diagnóstico: instância SPP conectada na central, socket local falhou
        assertEquals("conectado", row(v, "OBD: instância SPP"));
        assertEquals("falhou", row(v, "OBD: socket local"));
    }

    private static String row(ConnectionsViewModel v, String label) {
        for (ConnectionsViewModel.Row r : v.diagnostics) if (r.label.equals(label)) return r.value;
        throw new AssertionError("sem linha " + label);
    }

    @Test public void obdActiveDisablesConnectWithReasonButAllowsPause() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter();
        p.onBluetoothEnabled(true, 0);
        p.onObdAddress(OBD);
        p.onObdSignal(ObdSignal.CONNECTED, 100);
        p.onObdPid(200);
        ConnectionsViewModel v = vm(p, 300, callKnown());
        assertEquals("PIDs respondendo", v.obd.stateLabel);
        assertEquals("ID …8DC5", v.obd.detail);
        assertEquals("OBD já conectado", v.obd.button(Id.OBD_CONNECT).reason);
        assertTrue(v.obd.button(Id.OBD_PAUSE).enabled);
        // sem PID há mais de 10 s: dados vencidos, reconectar volta a ser permitido
        v = vm(p, 20_000, callKnown());
        assertEquals("Dados vencidos", v.obd.stateLabel);
        assertTrue(v.obd.button(Id.OBD_CONNECT).enabled);
    }

    @Test public void obdPausedShowsResumeAndDisablesPause() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter();
        p.onObdSignal(ObdSignal.DISCONNECTED, 100);
        Extras x = callKnown();
        x.obdPaused = true;
        ConnectionsViewModel v = vm(p, 200, x);
        assertEquals("Pausado (SPP liberado)", v.obd.stateLabel);
        assertEquals("Retomar", v.obd.button(Id.OBD_CONNECT).label);
        assertTrue(v.obd.button(Id.OBD_CONNECT).enabled);
        assertFalse(v.obd.button(Id.OBD_PAUSE).enabled);
        assertEquals("Já pausado", v.obd.button(Id.OBD_PAUSE).reason);
    }

    @Test public void obdUnavailableInReplayDisablesBoth() {
        Extras x = callKnown();
        x.obdAvailable = false;
        ConnectionsViewModel v = vm(new ConnectionDashboardPresenter(), 0, x);
        assertFalse(v.obd.button(Id.OBD_CONNECT).enabled);
        assertFalse(v.obd.button(Id.OBD_PAUSE).enabled);
        assertEquals("OBD indisponível neste modo", v.obd.button(Id.OBD_PAUSE).reason);
    }

    @Test public void callBlocksObdAndDisconnectNeedsConfirmation() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter();
        p.onBluetoothEnabled(true, 0);
        p.onPhoneLink(PHONE, PhoneLink.CONNECTED, 100);
        p.onObdSignal(ObdSignal.CALL_ACTIVE, 150);
        p.onCallActive(true, 200);
        ConnectionsViewModel v = vm(p, 300, inCall());
        assertEquals("Em chamada", v.phone.stateLabel);
        assertEquals("Pausado: chamada ativa", v.obd.stateLabel);
        Button d = v.phone.button(Id.PHONE_DISCONNECT);
        assertTrue(d.enabled);
        assertNotNull(d.confirmText);
        assertTrue(d.confirmText.contains("interrompe a chamada"));
        assertFalse(v.obd.button(Id.OBD_CONNECT).enabled);
        assertEquals("Em chamada", v.obd.button(Id.OBD_CONNECT).reason);
    }

    @Test public void disconnectWithoutCallNeedsNoConfirmationWhenCallKnown() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter();
        p.onBluetoothEnabled(true, 0);
        p.onPhoneLink(PHONE, PhoneLink.CONNECTED, 100);
        p.onCallActive(false, 110);
        Button d = vm(p, 200, callKnown()).phone.button(Id.PHONE_DISCONNECT);
        assertTrue(d.enabled);
        assertNull(d.confirmText);
    }

    @Test public void disconnectWithUnknownCallFailsClosedWithConfirmation() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter();
        p.onBluetoothEnabled(true, 0);
        p.onPhoneLink(PHONE, PhoneLink.CONNECTED, 100);
        Button d = vm(p, 200, new Extras()).phone.button(Id.PHONE_DISCONNECT);
        assertTrue(d.enabled);
        assertNotNull(d.confirmText);
        assertTrue(d.confirmText.contains("Não foi possível confirmar"));
    }

    @Test public void disconnectDisabledWhenNoPhoneLinked() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter();
        p.onBluetoothEnabled(true, 0);
        p.onPhoneLink(null, PhoneLink.PAIRED, 100);
        ConnectionsViewModel v = vm(p, 200, callKnown());
        assertEquals("Pareado, sem HFP", v.phone.stateLabel);
        Button d = v.phone.button(Id.PHONE_DISCONNECT);
        assertFalse(d.enabled);
        assertEquals("Nenhum telefone conectado", d.reason);
        assertTrue(v.phone.button(Id.PHONE_DIAL).enabled);
    }

    @Test public void recoverIsAlwaysVisibleAndDisabledInProduction() {
        ConnectionsViewModel v = vm(new ConnectionDashboardPresenter(), 0, null);
        assertEquals("Recuperar Bluetooth", v.recover.label);
        assertFalse(v.recover.enabled);
        assertEquals("Método não comprovado", v.recover.reason);
    }

    @Test public void recoverStaysDisabledEvenIfGateWereProven() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter(
                SafeActionGate.withProven(EnumSet.of(Action.BT_STACK_RESTART, Action.BT_SPP_INSTANCE_RELEASE)), false);
        p.onBluetoothEnabled(true, 0);
        p.onCallActive(false, 10);
        ConnectionsViewModel v = vm(p, 100, null);
        assertTrue(p.snapshot(100, false, false, true).decision(Action.BT_STACK_RESTART).allowed);
        assertFalse(v.recover.enabled);
    }

    @Test public void simulatedBannerFollowsSnapshot() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter(SafeActionGate.production(), true);
        assertTrue(vm(p, 0, null).simulated);
        assertEquals("SIMULADO", ConnectionsViewModel.SIMULATED_BANNER);
        Extras x = new Extras();
        x.aaSimulated = true;
        assertTrue(vm(new ConnectionDashboardPresenter(), 0, x).aa.simulated);
        assertFalse(vm(new ConnectionDashboardPresenter(), 0, null).aa.simulated);
    }

    @Test public void mediaAndAaTexts() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter();
        p.onBluetoothEnabled(true, 0);
        p.onMediaLink(PHONE, MediaLink.CONNECTED, 100);
        p.onMediaPlaying(false, 110);
        p.onAa(AaLink.CONNECTED, AaView.SPLIT, 120);
        ConnectionsViewModel v = vm(p, 200, null);
        assertEquals("A2DP conectado · pausado", v.media.stateLabel);
        assertTrue(v.media.button(Id.MEDIA_OPEN).enabled);
        assertEquals("Conectado · dividido", v.aa.stateLabel);
        assertEquals("Android Auto: Conectado · dividido", v.aaLine);
        p.onMediaPlaying(true, 210);
        p.onAa(AaLink.CONNECTED, AaView.FULL, 220);
        v = vm(p, 300, null);
        assertEquals("A2DP tocando", v.media.stateLabel);
        assertEquals("Conectado · tela cheia", v.aa.stateLabel);
        p.onAa(AaLink.USB_ABSENT, AaView.MINIMIZED, 400);
        assertEquals("Sem sessão", vm(p, 500, null).aa.stateLabel);
        assertTrue(vm(p, 500, null).aa.button(Id.AA_OPEN).enabled);
    }

    @Test public void bluetoothOffAndMediaButton() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter();
        p.onBluetoothEnabled(false, 0);
        ConnectionsViewModel v = vm(p, 100, null);
        assertEquals("Bluetooth desligado", v.bluetoothLine);
        assertEquals("Bluetooth desligado", v.phone.stateLabel);
        assertEquals("Bluetooth desligado", v.obd.stateLabel);
        Button m = v.media.button(Id.MEDIA_OPEN);
        assertFalse(m.enabled);
        assertEquals("A2DP desconectado", m.reason);
    }

    @Test public void gateReasonTextsAreReadable() {
        assertEquals("Método não comprovado", ConnectionsViewModel.reason("metodo_nao_provado"));
        assertEquals("Carro em movimento", ConnectionsViewModel.reason("em_movimento"));
        assertEquals("Em chamada", ConnectionsViewModel.reason("chamada_ativa"));
        assertEquals("Indisponível", ConnectionsViewModel.reason(null));
    }

    @Test public void secondaryLinePicksSafetyReasonOverQuietChipRepeats() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter();
        p.onBluetoothEnabled(true, 0);
        p.onObdSignal(ObdSignal.CONNECTED, 100);
        p.onObdPid(200);
        ConnectionsViewModel v = vm(p, 300, callKnown());
        // "OBD já conectado" só repete o chip: a linha de apoio é o detalhe
        assertEquals("OBD já conectado", v.obd.button(Id.OBD_CONNECT).reason);
        assertTrue(v.obd.button(Id.OBD_CONNECT).quiet);
        assertEquals(v.obd.detail, v.obd.secondary);
        // telefone sem enlace: "Nenhum telefone conectado" também é silencioso
        assertEquals("", v.phone.secondary);
        // motivo de segurança (não silencioso) aparece com o nome do botão
        Extras x = callKnown();
        x.obdAvailable = false;
        x.obdUnavailableReason = "OBD por Wi-Fi/TCP: sem enlace SPP";
        ConnectionsViewModel u = vm(new ConnectionDashboardPresenter(), 0, x);
        assertEquals("Conectar: OBD por Wi-Fi/TCP: sem enlace SPP", u.obd.secondary);
        assertEquals("OBD por Wi-Fi/TCP: sem enlace SPP", u.obd.button(Id.OBD_PAUSE).reason);
    }

    @Test public void callBlockedObdKeepsDetailNotRepeatedReason() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter();
        p.onBluetoothEnabled(true, 0);
        p.onPhoneLink(PHONE, PhoneLink.CONNECTED, 100);
        p.onObdSignal(ObdSignal.CALL_ACTIVE, 150);
        p.onCallActive(true, 200);
        ConnectionsViewModel v = vm(p, 300, inCall());
        assertEquals("Volta sozinho ao fim da chamada", v.obd.secondary);
    }
}
