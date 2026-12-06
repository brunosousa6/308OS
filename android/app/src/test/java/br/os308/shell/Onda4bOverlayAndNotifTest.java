package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import br.os308.shell.core.NotificationPolicy;
import br.os308.shell.core.OverlayPolicy;
import br.os308.shell.vehicle.LightsChip;
import br.os308.shell.vehicle.VehicleAlertController;
import br.os308.shell.vehicle.VehicleAlertController.Reverse;
import br.os308.shell.vehicle.VehicleBodyState;
import br.os308.shell.vehicle.VehicleBodyState.Light;
import br.os308.shell.vehicle.VehicleBodyState.OnOff;

import java.util.Arrays;
import java.util.Map;

import org.junit.Test;

/** Onda 4b: prioridade da ré sobre painéis, notificações no modo condução e indicador de faróis. */
public class Onda4bOverlayAndNotifTest {
    @Test public void reConfirmadaOuCameraBloqueiamEFecham() {
        assertFalse(OverlayPolicy.panelAllowed(Reverse.ACTIVE, false));
        assertFalse(OverlayPolicy.panelAllowed(Reverse.INACTIVE, true));
        assertTrue(OverlayPolicy.mustClosePanels(Reverse.ACTIVE, false));
        assertTrue(OverlayPolicy.mustClosePanels(Reverse.INACTIVE, true));
    }

    @Test public void reDesconhecidaNaoMataPainelDoUsuarioMasRecuaOverlayAutomatico() {
        assertTrue(OverlayPolicy.panelAllowed(Reverse.UNKNOWN, false));   // fonte só-OBD nunca informa ré
        assertTrue(OverlayPolicy.panelAllowed(Reverse.INACTIVE, false));
        assertFalse(OverlayPolicy.autoOverlayAllowed(Reverse.UNKNOWN, false));
        assertFalse(OverlayPolicy.autoOverlayAllowed(Reverse.ACTIVE, false));
        assertFalse(OverlayPolicy.autoOverlayAllowed(Reverse.INACTIVE, true));
        assertTrue(OverlayPolicy.autoOverlayAllowed(Reverse.INACTIVE, false));
    }

    @Test public void alertaDePortasContinuaAdiadoComReAtiva() {   // modo condução não mexe nisso; garante a mesma semântica
        VehicleAlertController c = new VehicleAlertController();
        VehicleBodyState open = VehicleBodyState.builder().timestamp(1000).source("nwd_can")
                .opening(VehicleBodyState.Opening.FRONT_LEFT, VehicleBodyState.Status.OPEN).build();
        VehicleAlertController.Result r = c.update(open, new VehicleAlertController.UiContext(true, VehicleAlertController.Motion.STOPPED,
                Reverse.ACTIVE, false, false, "nwd_can"), 1000);
        r = c.update(open, new VehicleAlertController.UiContext(true, VehicleAlertController.Motion.STOPPED,
                Reverse.ACTIVE, false, false, "nwd_can"), 2000);
        assertFalse(r.visible());
    }

    @Test public void notificacoesRecolhemSoComModoAtivoEOpcaoLigada() {
        assertTrue(NotificationPolicy.collapsed(true, true));
        assertFalse(NotificationPolicy.collapsed(true, false));
        assertFalse(NotificationPolicy.collapsed(false, true));
        assertEquals("", NotificationPolicy.body("segredo", true));
        assertEquals("texto", NotificationPolicy.body("texto", false));
        assertEquals("Nenhuma notificação", NotificationPolicy.summary(0));
        assertEquals("1 notificação guardada até o veículo parar", NotificationPolicy.summary(1));
        assertEquals("3 notificações guardadas até o veículo parar", NotificationPolicy.summary(3));
        assertEquals(60, NotificationPolicy.shortTitle(new String(new char[200]).replace('\0', 'x')).length());
    }

    @Test public void contagemPorPacoteMantemOrdem() {
        Map<String, Integer> m = NotificationPolicy.countByPackage(Arrays.asList("b", "a", "b", null));
        assertEquals(Arrays.asList("b", "a", ""), Arrays.asList(m.keySet().toArray(new String[0])));
        assertEquals(Integer.valueOf(2), m.get("b"));
    }

    @Test public void faroisDesconhecidoNuncaViraApagadoEProvavelEhRotulado() {
        VehicleBodyState unk = VehicleBodyState.builder().build();
        assertEquals(LightsChip.Tone.UNKNOWN, LightsChip.of(unk, true).tone);
        assertEquals(LightsChip.Tone.UNKNOWN, LightsChip.of(null, false).tone);
        VehicleBodyState on = VehicleBodyState.builder().light(Light.HEADLIGHTS, OnOff.ON).light(Light.TURN_LEFT, OnOff.ON).build();
        LightsChip c = LightsChip.of(on, true);
        assertEquals(LightsChip.Tone.ON, c.tone);
        assertTrue(c.text.contains("provável"));
        assertTrue(c.text.contains("◄"));
        VehicleBodyState off = VehicleBodyState.builder().light(Light.HEADLIGHTS, OnOff.OFF).build();
        assertEquals(LightsChip.Tone.OFF, LightsChip.of(off, false).tone);
        assertFalse(LightsChip.of(off, false).text.contains("provável"));
    }
}
