package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class EcoPolicyTest {
    private static final EcoPolicy P = EcoPolicy.DEFAULT;
    private static final long T0 = EcoTestData.at(EcoTestData.UTC, 2026, 12, 8, 9, 0);

    private static boolean ok(MyTrip t) { return P.eligibleForBaseline(t, EcoTestData.ledger()); }

    @Test public void defaultsAreTheDocumentedOnes() {
        assertEquals(1, EcoPolicy.VERSION);
        assertEquals(2.0, P.minTripFuelKm, 0);
        assertEquals(0.70, P.minCoverage, 0);
        assertEquals(3, P.minBaselineTrips);
        assertEquals(2, P.minBaselineDays);
        assertEquals(30.0, P.minBaselineKm, 0);
        assertEquals(3.0, P.minCurrentKm, 0);
        assertEquals(300_000L, P.minCurrentEngineMs);
        assertEquals(5.0, P.enterPct, 0);
        assertEquals(3.0, P.exitPct, 0);
        assertEquals(2, P.stableSamples);
        assertEquals(20_000L, P.minDisplayIntervalMs);
    }

    @Test public void regularTripIsEligible() {
        assertTrue(ok(EcoTestData.est(T0, 10, 1.0, 0.95)));
        assertTrue(ok(EcoTestData.meas(T0, 10, 1.0, 0.95)));
    }

    @Test public void rejectsSimulatedOpenNullAndNoFuel() {
        MyTrip sim = EcoTestData.est(T0, 10, 1.0, 1.0);
        sim.simulated = true;
        assertFalse(ok(sim));
        MyTrip open = EcoTestData.est(T0, 10, 1.0, 1.0);
        open.closed = false;
        assertFalse(ok(open));
        assertFalse(ok(null));
        MyTrip none = EcoTestData.est(T0, 10, 1.0, 1.0);
        none.obdFuelL = 0;   // sem litros: origem desconhecida
        assertFalse(ok(none));
    }

    @Test public void rejectsShortLowCoverageAndNonFinite() {
        assertFalse(ok(EcoTestData.est(T0, 1.9, 0.2, 1.0)));      // < 2 km
        assertTrue(ok(EcoTestData.est(T0, 2.0, 0.2, 1.0)));       // = 2 km
        assertFalse(ok(EcoTestData.est(T0, 10, 1.0, 0.69)));      // cobertura < 70 %
        assertTrue(ok(EcoTestData.est(T0, 10, 1.0, 0.71)));
        MyTrip nan = EcoTestData.est(T0, 10, 1.0, 1.0);
        nan.obdFuelL = Double.NaN;
        assertFalse(ok(nan));
        MyTrip inf = EcoTestData.est(T0, 10, 1.0, 1.0);
        inf.obdFuelKm = Double.POSITIVE_INFINITY;
        assertFalse(ok(inf));
    }

    @Test public void rejectsLowTimeCoverageWhenKnown() {
        MyTrip t = EcoTestData.est(T0, 10, 1.0, 1.0);
        t.fuelKnownMs = 600_000L;
        t.fuelGapMs = 1_400_000L;   // só 30 % do tempo com combustível conhecido
        assertFalse(ok(t));
    }
}
