package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.Map;

import org.junit.Test;

public class DrivingFeedTest {
    private static final class Mem implements DrivingFeed.Store {
        final Map<String, String> m = new HashMap<>();
        @Override public String load(String k) { return m.get(k); }
        @Override public void save(String k, String v) { m.put(k, v); }
    }

    private final Mem mem = new Mem();
    private final DrivingFeed.Core core = new DrivingFeed.Core(mem);

    private static void put(VehicleSnapshot s, String id, double v, long at) {
        s.signals.put(id, new VehicleSnapshot.Signal(id, (float) v, at, at, 0, 2000, "OBD", "OK", SignalBank.State.LIVE));
    }

    private static VehicleSnapshot snap(long at, double kmh, double rpm, double throttle) {
        VehicleSnapshot s = new VehicleSnapshot();
        s.source = Obd2VehicleProvider.SOURCE_REAL;
        put(s, "speed_kmh", kmh, at);
        put(s, "rpm", rpm, at);
        put(s, "throttle_pct", throttle, at);
        return s;
    }

    private void drive(long t0, double throttle, double... kmh) {
        for (int i = 0; i < kmh.length; i++) core.onObd(snap(t0 + i * 1000, kmh[i], 3000, throttle), t0 + i * 1000, 5);
    }

    @Test public void arrancadaGuardaSoComBorboletaAlta() {
        drive(1000, 50, 0, 30, 70);
        assertTrue(core.runs(DrivingFeed.RUN_0_60).isEmpty());
        assertNull(core.best(DrivingFeed.RUN_0_60));
        drive(100_000, 85, 0, 30, 70);
        assertEquals(1, core.runs(DrivingFeed.RUN_0_60).size());
    }

    @Test public void amostraRepetidaESimuladaNaoContam() {
        VehicleSnapshot a = snap(1000, 0, 800, 85);
        core.onObd(a, 1000, 5);
        VehicleSnapshot b = snap(2000, 70, 3000, 85);
        core.onObd(b, 2000, 5);
        core.onObd(b, 2100, 5);
        assertEquals(1, core.runs(DrivingFeed.RUN_0_60).size());
        for (int i = 0; i < 3; i++) {
            VehicleSnapshot s = snap(50_000 + i * 1000, i * 40, 3000, 85);
            s.simulated = true;
            core.onObd(s, 50_000 + i * 1000, 5);
        }
        assertEquals(1, core.runs(DrivingFeed.RUN_0_60).size());
    }

    @Test public void frenagemSempreEGravaERestaura() {
        drive(1000, 0, 110, 90, 60, 30, 0);
        assertEquals(1, core.runs(DrivingFeed.RUN_BRAKE).size());
        DrivingFeed.Core again = new DrivingFeed.Core(mem);
        assertEquals(core.runs(DrivingFeed.RUN_BRAKE).get(0).seconds, again.runs(DrivingFeed.RUN_BRAKE).get(0).seconds, 0.001);
        assertEquals(core.best(DrivingFeed.RUN_BRAKE).atWallMs, again.best(DrivingFeed.RUN_BRAKE).atWallMs);
    }

    @Test public void marchaTrocaEmbreagemEDadoVelho() {
        double[] ratios = {8, 14, 21, 28, 35};
        long t = 0;
        for (double k : ratios) for (int i = 0; i < 30; i++) { t += 1000; core.onObd(snap(t, k * 2, 2000, 20), t, 5); }
        t += 1000;
        core.onObd(snap(t, 42, 2000, 20), t, 5);
        assertEquals("3ª (estimada)", core.gearText(t));
        t += 1000;
        core.onObd(snap(t, 56, 2000, 20), t, 5);
        assertEquals("4ª (estimada)", core.gearText(t));
        t += 1000;
        core.onObd(snap(t, 56, 800, 0), t, 5);
        assertEquals("–", core.gearText(t));
        t += 1000;
        core.onObd(snap(t, 42, 2000, 20), t, 5);
        assertEquals("–", core.gearText(t + 10_000));
        core.onObd(null, t + 100, 5);
        assertEquals("–", core.gearText(t + 100));
    }

    private void warmTrip(DrivingFeed.Core c, long t0, double trim, int ethanol) {
        for (int i = 0; i < 50; i++) {
            long at = t0 + i * 1000;
            VehicleSnapshot s = snap(at, 50, 2500, 20);
            put(s, "coolant_temp_c", 90, at);
            put(s, "fuel_trim_long_pct", trim, at);
            c.onObd(s, at, 5);
            c.onObd(s, at + 10, 5);
        }
        assertFalse(c.tripClosed(true, null));
        Object closed = new Object();
        assertTrue(c.tripClosed(false, closed));
        c.finishTrip(t0, ethanol, true);
        assertFalse(c.tripClosed(false, closed));
    }

    @Test public void viagemFechadaUmaVezPoucasSemAchadoERestaura() {
        for (int i = 0; i < 3; i++) warmTrip(core, 1_000_000L * (i + 1), 2, 27);
        assertEquals(3, core.healthTrips().size());
        assertTrue(core.healthFindings().isEmpty());
        assertEquals(3, new DrivingFeed.Core(mem).healthTrips().size());
    }

    @Test public void trocaDeCombustivelNaoGeraAchado() {
        for (int i = 0; i < 9; i++) warmTrip(core, 1_000_000L * (i + 1), 2, 27);
        for (int i = 9; i < 12; i++) warmTrip(core, 1_000_000L * (i + 1), 15, 100);
        assertTrue(core.healthFindings().isEmpty());
    }
}
