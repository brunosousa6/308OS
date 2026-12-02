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

    @Test public void nwdStoreExpires() {
        NwdTripStore s = new NwdTripStore();
        assertNull(s.summary(0));
        s.put(null, 0);
        assertEquals(0, s.count());
        s.put(NwdTripFrame.parse(frame(0x33, 0, 81, 1, 24, 0, 12)), 1000);
        assertEquals("NWD (bruto): inst 8,1 · auton 280", s.summary(2000));
        assertNull(s.summary(1000 + NwdTripStore.TTL_MS + 1));
    }

    private static String frame(int type, int... d) {
        int sum = type + 6;
        StringBuilder b = new StringBuilder(String.format("2E%02X06", type));
        for (int v : d) { sum += v; b.append(String.format("%02X", v)); }
        return b.append(String.format("%02X", (sum & 255) ^ 255)).toString();
    }
}
