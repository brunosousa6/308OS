package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.vehicle.ManualSimSource;
import br.os308.shell.vehicle.NoSourceProvider;
import br.os308.shell.vehicle.SimCommands;
import br.os308.shell.vehicle.VehicleBodyState;
import br.os308.shell.vehicle.VehicleBodyState.Opening;
import br.os308.shell.vehicle.VehicleBodyState.Status;
import br.os308.shell.vehicle.VehicleSnapshot;

/** Roteiro de laboratório da fonte manual e fonte "nenhuma": nada simulado escondido, desconhecido continua desconhecido. */
public class SimCommandsTest {
    @Test
    public void roteiroAcionaFonteManualSempreSimulada() {
        ManualSimSource m = new ManualSimSource();
        assertEquals(5, SimCommands.apply(m, "base, fl=1 ,rr=1,speed=0,p3=2,naoexiste=1"));   // 6 itens, 1 desconhecido
        VehicleSnapshot s = m.read(1000);
        assertTrue(s.simulated);
        assertEquals(Boolean.TRUE, s.doors.frontLeft);
        assertEquals(Boolean.TRUE, s.doors.rearRight);
        assertEquals(Boolean.FALSE, s.doors.frontRight);
        assertEquals(Integer.valueOf(2), s.parking.front[3]);
        VehicleBodyState b = VehicleBodyState.fromSnapshot(s);
        assertEquals(Opening.FRONT_LEFT.bit() | Opening.REAR_RIGHT.bit(), b.openMask());
    }

    @Test
    public void desconhecidoEPerdaDeSinalNaoViramFechado() {
        ManualSimSource m = new ManualSimSource();
        SimCommands.apply(m, "base,fl=x");
        VehicleBodyState b = VehicleBodyState.fromSnapshot(m.read(1000));
        assertEquals(Status.UNKNOWN, b.effective(Opening.FRONT_LEFT));
        assertFalse(b.allClosedConfirmed());
        SimCommands.apply(m, "loss=1");
        VehicleSnapshot lost = m.read(2000);
        assertTrue(lost.noData.contains(VehicleSnapshot.ALL_SIGNALS));
        assertEquals(0, VehicleBodyState.fromSnapshot(lost).openMask());
        SimCommands.apply(m, "reset");
        assertEquals(VehicleBodyState.ALL_OPENINGS_MASK, VehicleBodyState.fromSnapshot(m.read(3000)).unknownMask());
    }

    @Test
    public void fonteNenhumaNaoPublicaDadosNemSimulado() {
        NoSourceProvider n = new NoSourceProvider();
        assertNull(n.read(1000));
        assertFalse(n.isSimulated());
        VehicleSnapshot s = VehicleSnapshot.noData(n.id(), n.isSimulated(), 1000);   // o que a Vehicle API publica
        VehicleBodyState b = VehicleBodyState.fromSnapshot(s);
        assertEquals(0, b.openMask());
        assertFalse(b.allClosedConfirmed());
        assertFalse(s.simulated);
    }
}
