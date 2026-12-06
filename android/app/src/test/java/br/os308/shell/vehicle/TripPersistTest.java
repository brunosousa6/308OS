package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import org.junit.Test;

public class TripPersistTest {
    private static TripEstimator run(boolean sim) {
        TripEstimator t = new TripEstimator();
        for (int i = 0; i <= 300; i++) t.feed(i * 1000L, 60.0, 10.0, sim);
        return t;
    }

    @Test public void roundTrip() {
        TripEstimator a = run(false), b = new TripEstimator();
        assertTrue(b.restore(a.save()));
        assertEquals(a.tripKm(), b.tripKm());
        assertEquals(a.avgKmPerL(), b.avgKmPerL());
        assertEquals(-1, b.lastSpeedMs());   // restaurado não é "ao vivo"
        assertFalse("não sobrescreve viagem em curso", b.restore(a.save()));
    }

    @Test public void simulatedAndEmptyAreNotSaved() {
        assertNull(run(true).save());
        assertNull(new TripEstimator().save());
    }

    @Test public void corruptIsIgnored() {
        for (String s : new String[] {null, "", "x", "1;2;3;4", "2;1;1000;1;1", "1;NaN;1000;1;1", "1;1;0;0;0", "1;-1;1000;0;0", "1;1;1000;1;9", "1;a;b;c;d"}) {
            TripEstimator t = new TripEstimator();
            assertFalse(String.valueOf(s), t.restore(s));
            assertNull(t.tripKm());
        }
    }

    private static Double inst(Float read, Double tank) {
        BoardModel m = new BoardModel();
        m.setFuelEthanolPct(tank);
        VehicleSnapshot s = new VehicleSnapshot();
        s.source = "obd2";
        s.timestampMs = 1000;
        s.speedKmh = 60f;
        s.mafGs = 10f;
        s.ethanolPct = read;
        m.update(1000, s);
        return m.reading(BoardModel.Metric.INST).value;
    }

    @Test public void tankFuelOnlyWhenNotRead() {
        Double pure = inst(null, null), e30 = inst(null, 30.0), read = inst(0f, 30.0);
        assertNotNull(pure);
        assertTrue("E30 gasta mais litros que gasolina pura", e30 < pure * 0.95);
        assertEquals("a leitura do carro tem prioridade", pure, read, 1e-9);
    }

    @Test public void nwdStoreExpires() {
        br.os308.shell.FakeMono clk = new br.os308.shell.FakeMono(1000);
        NwdTripStore s = new NwdTripStore(clk);
        assertNull(s.summary());
        s.put(null, 0);
        assertEquals(0, s.count());
        s.put(NwdTripFrame.parse(frame(0x33, 0, 81, 1, 24, 0, 12)), clk.nowMs());
        clk.advance(1000);
        assertEquals("NWD (bruto): inst 8,1 · auton 280", s.summary());
        clk.advance(NwdTripStore.TTL_MS);
        assertNull(s.summary());
    }

    private static String frame(int type, int... d) {
        int sum = type + 6;
        StringBuilder b = new StringBuilder(String.format("2E%02X06", type));
        for (int v : d) { sum += v; b.append(String.format("%02X", v)); }
        return b.append(String.format("%02X", (sum & 255) ^ 255)).toString();
    }
}
