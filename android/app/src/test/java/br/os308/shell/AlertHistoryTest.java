package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import br.os308.shell.vehicle.AlertHistory;
import br.os308.shell.vehicle.VehicleAlertController;
import br.os308.shell.vehicle.VehicleAlertController.Motion;
import br.os308.shell.vehicle.VehicleAlertController.Result;
import br.os308.shell.vehicle.VehicleAlertController.Reverse;
import br.os308.shell.vehicle.VehicleAlertController.UiContext;
import br.os308.shell.vehicle.VehicleBodyState;
import br.os308.shell.vehicle.VehicleBodyState.Level;
import br.os308.shell.vehicle.VehicleBodyState.Light;
import br.os308.shell.vehicle.VehicleBodyState.OnOff;
import br.os308.shell.vehicle.VehicleBodyState.Opening;
import br.os308.shell.vehicle.VehicleBodyState.Sector;
import br.os308.shell.vehicle.VehicleBodyState.Status;
import br.os308.shell.vehicle.VehicleSnapshot;

/** Histórico de alertas sem duplicação e mapeamento snapshot -> carroceria (setas e estacionamento). */
public class AlertHistoryTest {
    private AlertHistory h;
    private VehicleAlertController c;
    private final UiContext ui = new UiContext(true, Motion.STOPPED, Reverse.INACTIVE, false, false, "p");

    @Before
    public void setUp() {
        h = AlertHistory.get();
        h.clear();
        c = new VehicleAlertController();
    }

    private static VehicleBodyState body(long t, Opening... open) {
        VehicleBodyState.Builder b = VehicleBodyState.builder().timestamp(t);
        for (Opening o : Opening.values()) b.opening(o, Status.CLOSED);
        for (Opening o : open) b.opening(o, Status.OPEN);
        return b.build();
    }

    private Result step(long t, Opening... open) {
        Result r = c.update(body(t, open), ui, t);
        h.onResult(r, t, "manual_sim");
        return r;
    }

    @Test
    public void umaEntradaPorBordaSemDuplicarPorSnapshot() {
        for (long t = 1000; t <= 1200; t += 40) step(t, Opening.FRONT_LEFT);
        for (long t = 1240; t <= 4000; t += 100) step(t, Opening.FRONT_LEFT);       // dezenas de snapshots iguais
        assertEquals(1, h.entries().size());
        assertEquals("Porta do motorista aberta", h.entries().get(0).text);
        assertEquals("manual_sim", h.entries().get(0).source);
        step(4100, Opening.FRONT_LEFT, Opening.HOOD);
        step(4300, Opening.FRONT_LEFT, Opening.HOOD);
        assertEquals(2, h.entries().size());
        assertEquals("Capô aberto", h.entries().get(0).text);                       // mais recente primeiro
    }

    @Test
    public void indisponibilidadeRegistraUmaVezEHistoricoTemTeto() {
        step(1000, Opening.FRONT_LEFT);
        step(1200, Opening.FRONT_LEFT);
        Result r = c.tick(1200 + 6000);                                              // snapshot velho: indisponível
        h.onResult(r, 7200, "manual_sim");
        h.onResult(c.tick(9000), 9000, "manual_sim");
        int n = 0;
        for (AlertHistory.Entry e : h.entries()) if (e.text.equals(AlertHistory.UNAVAILABLE_TEXT)) n++;
        assertEquals(1, n);
        for (int i = 0; i < 80; i++) {
            h.clear();
            Opening o = Opening.values()[i % 6];
            c = new VehicleAlertController();
            step(10_000L * i, o);
            step(10_000L * i + 300, o);
        }
        assertTrue(h.entries().size() <= AlertHistory.MAX);
    }

    @Test
    public void snapshotMapeiaSetasEEstacionamentoSemTransformarAusenteEmLivre() {
        VehicleSnapshot s = new VehicleSnapshot();
        s.lights.turnLeft = true;
        s.lights.turnRight = false;
        s.parking.front[0] = 0;
        s.parking.front[1] = 2;
        s.parking.rear[3] = 4;
        s.parking.rear[2] = 1;
        s.stale.add("parking.rear_3");
        s.parking.rear[2] = null;                 // stale: o snapshot entrega null
        VehicleBodyState b = VehicleBodyState.fromSnapshot(s);
        assertEquals(OnOff.ON, b.light(Light.TURN_LEFT));
        assertEquals(OnOff.OFF, b.light(Light.TURN_RIGHT));
        assertEquals(OnOff.UNKNOWN, b.light(Light.HEADLIGHTS));
        assertEquals(Level.NONE, b.sensor(Sector.FRONT_1));
        assertEquals(Level.MID, b.sensor(Sector.FRONT_2));
        assertEquals(Level.UNKNOWN, b.sensor(Sector.FRONT_3));                       // ausente
        assertEquals(Level.UNKNOWN, b.sensor(Sector.REAR_3));                        // stale
        assertEquals(Level.CRITICAL, b.sensor(Sector.REAR_4));
        assertTrue(b.anySensorKnown());
    }
}
