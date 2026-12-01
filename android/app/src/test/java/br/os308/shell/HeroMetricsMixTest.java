package br.os308.shell;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import br.os308.shell.vehicle.HeroMetrics;
import br.os308.shell.vehicle.VehicleSnapshot;

/** Mix CAN + OBD na Home (decisão do usuário 2026-12-01): CAN primeiro, OBD onde o CAN não tem. */
public class HeroMetricsMixTest {
    private static final long NOW = 1_000_000L;

    private static VehicleSnapshot snap(boolean sim, long ts) {
        VehicleSnapshot s = new VehicleSnapshot();
        s.simulated = sim;
        s.timestampMs = ts;
        return s;
    }

    @Test public void canPrimeiroObdOndeFalta() {
        VehicleSnapshot can = snap(false, NOW);
        can.rangeKm = 420f;
        can.coolantTempC = null;
        VehicleSnapshot obd = snap(false, NOW - 2000);
        obd.coolantTempC = 88f;
        obd.rangeKm = null;
        assertEquals("420", HeroMetrics.value("range", can, obd, NOW));
        assertEquals("88", HeroMetrics.value("coolant", can, obd, NOW));
    }

    @Test public void canTemPrioridadeQuandoOsDoisTem() {
        VehicleSnapshot can = snap(false, NOW);
        can.speedKmh = 50f;
        VehicleSnapshot obd = snap(false, NOW);
        obd.speedKmh = 48f;
        assertEquals("50", HeroMetrics.value("speed", can, obd, NOW));
    }

    @Test public void obdVelhoOuDeOutroMundoNaoEntra() {
        VehicleSnapshot can = snap(false, NOW);
        VehicleSnapshot velho = snap(false, NOW - HeroMetrics.OBD_MAX_AGE_MS - 1);
        velho.rpm = 800f;
        assertEquals("—", HeroMetrics.value("rpm", can, velho, NOW));
        VehicleSnapshot sim = snap(true, NOW);
        sim.rpm = 800f;
        assertEquals("simulado não completa real", "—", HeroMetrics.value("rpm", can, sim, NOW));
    }

    @Test public void semObdOuMesmoSnapshotFicaComoAntes() {
        VehicleSnapshot s = snap(false, NOW);
        s.rpm = 783f;
        assertEquals("783", HeroMetrics.value("rpm", s, null, NOW));
        assertEquals("783", HeroMetrics.value("rpm", s, s, NOW));
        assertEquals("—", HeroMetrics.value("fuel", s, s, NOW));
    }
}
