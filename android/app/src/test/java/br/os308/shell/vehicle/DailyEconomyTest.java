package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import org.junit.Test;

public class DailyEconomyTest {
    private static final TimeZone UTC = EcoTestData.UTC;
    private static final EcoPolicy P = EcoPolicy.DEFAULT;

    private static DailyEconomy build(List<MyTrip> trips, TimeZone tz, long now) {
        return DailyEconomy.build(trips, now, tz, EcoTestData.ledger(), P);
    }

    @Test public void fixtureWeek_baselineIsWeightedSumOverSum() {
        long now = EcoTestData.at(UTC, 2026, 12, 10, 12, 0);
        DailyEconomy e = build(EcoTestData.fixtureWeek(UTC, 2026, 12, 10), UTC, now);
        DailyEconomy.Baseline b = e.baseline;
        assertTrue(b.reason, b.valid);
        assertEquals(10.058333333333334, b.l100, 1e-9);        // 120 km / 12,07 L
        assertEquals(9.942004971002484, b.kmPerL, 1e-9);
        assertEquals(120.0, b.km, 1e-9);
        assertEquals(12.07, b.liters, 1e-9);
        assertEquals(6, b.trips);
        assertEquals(6, b.days);
        assertEquals(0, b.excluded);
        assertEquals(1, b.policyVersion);
        assertEquals("Estimado", b.sourceLabel);
        assertTrue(b.calibrated);
        assertEquals(EcoTestData.at(UTC, 2026, 12, 3, 0, 0), b.fromMs);
        assertEquals(EcoTestData.at(UTC, 2026, 12, 10, 0, 0), b.toMs);
        assertEquals(100.0 / b.l100, b.kmPerL, 1e-9);            // troca de unidade: km/L = 100 / L100
    }

    @Test public void sevenDays_d6ToToday_emptyDayIsNullNotZero_todayIsPartial() {
        long now = EcoTestData.at(UTC, 2026, 12, 10, 12, 0);
        DailyEconomy e = build(EcoTestData.fixtureWeek(UTC, 2026, 12, 10), UTC, now);
        assertEquals(7, e.days.size());
        assertEquals(EcoTestData.at(UTC, 2026, 12, 4, 0, 0), e.days.get(0).dayStartMs);   // D-6
        assertEquals(EcoTestData.at(UTC, 2026, 12, 10, 0, 0), e.days.get(6).dayStartMs);  // D
        for (int i = 0; i < 7; i++) assertEquals(i == 6, e.days.get(i).today);
        DailyEconomy.Day dm4 = e.days.get(2);   // 12/06 = D-4: dia sem viagem
        assertEquals(0, dm4.trips);
        assertNull(dm4.l100);
        assertNull(dm4.kmPerL);
        assertFalse(dm4.hasBar());
        assertNull(dm4.costKnownBrl);
        assertEquals(TripStats.Confidence.NONE, dm4.confidence);
        DailyEconomy.Day d1 = e.days.get(5);    // D-1: 18 km / 1,62 L = 9,0 L/100
        assertEquals(1, d1.trips);
        assertEquals(9.0, d1.l100, 1e-9);
        assertEquals(100.0 / 9.0, d1.kmPerL, 1e-9);
        assertEquals(0.92, d1.coverage, 1e-9);
        assertEquals("Estimado", d1.sourceLabel);
        assertEquals(1.62 * 6.0, d1.costKnownBrl, 1e-9);
        assertFalse(d1.costPartial);
        // a viagem D-7 não aparece nas 7 barras (D-6..D), mas conta na referência
        double km = 0;
        for (DailyEconomy.Day d : e.days) km += d.km;
        assertEquals(108.0, km, 1e-9);
    }

    @Test public void dayWeightedNotAverageOfAverages() {
        long now = EcoTestData.at(UTC, 2026, 12, 10, 12, 0);
        List<MyTrip> t = new ArrayList<>();
        t.add(EcoTestData.est(EcoTestData.at(UTC, 2026, 12, 9, 8, 0), 10, 1.0, 1.0));    // 10 L/100
        t.add(EcoTestData.est(EcoTestData.at(UTC, 2026, 12, 9, 18, 0), 30, 6.0, 1.0));   // 20 L/100
        DailyEconomy.Day d = build(t, UTC, now).days.get(5);
        assertEquals(2, d.trips);
        assertEquals(17.5, d.l100, 1e-9);   // 100*7/40, não (10+20)/2
        assertEquals(40.0 / 7.0, d.kmPerL, 1e-9);
    }

    @Test public void todayNeverEntersBaseline_simulatedNeverEntersAnything() {
        long now = EcoTestData.at(UTC, 2026, 12, 10, 12, 0);
        List<MyTrip> t = EcoTestData.fixtureWeek(UTC, 2026, 12, 10);
        t.add(EcoTestData.est(EcoTestData.at(UTC, 2026, 12, 10, 8, 0), 20, 8.0, 1.0));   // hoje: 40 L/100
        MyTrip sim = EcoTestData.est(EcoTestData.at(UTC, 2026, 12, 8, 8, 0), 50, 1.0, 1.0);
        sim.simulated = true;
        t.add(sim);
        DailyEconomy e = build(t, UTC, now);
        assertEquals(10.058333333333334, e.baseline.l100, 1e-9);
        assertEquals(6, e.baseline.trips);
        assertEquals(0, e.baseline.excluded);   // simulada nem conta como excluída
        DailyEconomy.Day today = e.days.get(6);
        assertTrue(today.today);
        assertEquals(1, today.trips);
        assertEquals(40.0, today.l100, 1e-9);
        assertEquals(30.0, e.days.get(4).km, 1e-9);   // D-2 inalterado: a simulada de 12/08 não entrou
    }

    @Test public void openAndNullTripsIgnored() {
        long now = EcoTestData.at(UTC, 2026, 12, 10, 12, 0);
        List<MyTrip> t = new ArrayList<>();
        MyTrip open = EcoTestData.est(EcoTestData.at(UTC, 2026, 12, 10, 8, 0), 20, 2.0, 1.0);
        open.closed = false;
        t.add(open);
        t.add(null);
        DailyEconomy e = build(t, UTC, now);
        assertEquals(0, e.days.get(6).trips);
        assertFalse(e.baseline.valid);
    }

    @Test public void idleOnly_litersCount_noBarWithoutKm() {
        long now = EcoTestData.at(UTC, 2026, 12, 10, 12, 0);
        List<MyTrip> t = new ArrayList<>();
        t.add(EcoTestData.idle(EcoTestData.at(UTC, 2026, 12, 9, 8, 0), 0.5));
        DailyEconomy.Day d = build(t, UTC, now).days.get(5);
        assertEquals(1, d.trips);
        assertEquals(1, d.tripsWithFuel);
        assertEquals(0.5, d.liters, 1e-9);
        assertEquals(0.0, d.km, 1e-9);
        assertNull(d.l100);
        assertNull(d.kmPerL);
        assertFalse(d.hasBar());
        assertNull(d.costKnownBrl);              // sem preço
        assertEquals(1, d.tripsWithoutPrice);
        assertFalse(d.costPartial);              // nada precificado: ausente, não "parcial"
    }

    @Test public void idleLitersJoinDayConsumption() {
        long now = EcoTestData.at(UTC, 2026, 12, 10, 12, 0);
        List<MyTrip> t = new ArrayList<>();
        t.add(EcoTestData.est(EcoTestData.at(UTC, 2026, 12, 9, 8, 0), 10, 1.0, 1.0));
        t.add(EcoTestData.idle(EcoTestData.at(UTC, 2026, 12, 9, 18, 0), 0.5));
        DailyEconomy.Day d = build(t, UTC, now).days.get(5);
        assertEquals(1.5, d.liters, 1e-9);
        assertEquals(10.0, d.km, 1e-9);          // marcha lenta nunca soma km
        assertEquals(15.0, d.l100, 1e-9);        // 100*1,5/10
        // custo: só a viagem precificada; a marcha lenta sem preço torna o valor PARCIAL
        assertEquals(6.0, d.costKnownBrl, 1e-9);
        assertTrue(d.costPartial);
        assertEquals(1, d.tripsWithoutPrice);
    }

    @Test public void tripCrossingMidnightBelongsToStartDay() {
        long now = EcoTestData.at(UTC, 2026, 12, 10, 12, 0);
        MyTrip x = EcoTestData.est(EcoTestData.at(UTC, 2026, 12, 8, 23, 30), 20, 2.0, 1.0);
        x.endMs = EcoTestData.at(UTC, 2026, 12, 9, 0, 40);
        List<MyTrip> t = new ArrayList<>();
        t.add(x);
        DailyEconomy e = build(t, UTC, now);
        assertEquals(1, e.days.get(4).trips);   // 12/08 = D-2
        assertEquals(0, e.days.get(5).trips);   // 12/09 = D-1
    }

    @Test public void dstBerlin_springForwardDayIs23h_tripsStayInTheirLocalDay() {
        TimeZone tz = TimeZone.getTimeZone("Europe/Berlin");
        long now = EcoTestData.at(tz, 2026, 4, 2, 12, 0);   // D = 02/04; D-6 = 27/03; 29/03 = 23 h
        List<MyTrip> t = new ArrayList<>();
        t.add(EcoTestData.est(EcoTestData.at(tz, 2026, 3, 29, 0, 30), 10, 1.0, 1.0));
        t.add(EcoTestData.est(EcoTestData.at(tz, 2026, 3, 29, 23, 30), 10, 1.0, 1.0));
        t.add(EcoTestData.est(EcoTestData.at(tz, 2026, 3, 30, 0, 10), 10, 1.0, 1.0));
        DailyEconomy e = build(t, tz, now);
        DailyEconomy.Day mar29 = e.days.get(2), mar30 = e.days.get(3);
        assertEquals(EcoTestData.at(tz, 2026, 3, 29, 0, 0), mar29.dayStartMs);
        assertEquals(23 * 3_600_000L, mar30.dayStartMs - mar29.dayStartMs);
        assertEquals(2, mar29.trips);
        assertEquals(1, mar30.trips);
        for (int i = 1; i < 7; i++) {   // cada dia começa à 00:00 local
            Calendar c = Calendar.getInstance(tz, Locale.ROOT);
            c.setTimeInMillis(e.days.get(i).dayStartMs);
            assertEquals(0, c.get(Calendar.HOUR_OF_DAY));
            assertTrue(e.days.get(i).dayStartMs > e.days.get(i - 1).dayStartMs);
        }
    }

    @Test public void dstBerlin_fallBackDayIs25h() {
        TimeZone tz = TimeZone.getTimeZone("Europe/Berlin");
        long now = EcoTestData.at(tz, 2026, 10, 28, 12, 0);   // 25/10 = 25 h
        DailyEconomy e = build(new ArrayList<MyTrip>(), tz, now);
        assertEquals(EcoTestData.at(tz, 2026, 10, 25, 0, 0), e.days.get(3).dayStartMs);
        assertEquals(25 * 3_600_000L, e.days.get(4).dayStartMs - e.days.get(3).dayStartMs);
        assertEquals(7, e.days.size());
    }

    @Test public void dstSaoPaulo2018_midnightDoesNotExist_dayStartsAt0100() {
        TimeZone tz = TimeZone.getTimeZone("America/Sao_Paulo");   // 04/11/2018 00:00 -> 01:00
        long now = EcoTestData.at(tz, 2018, 11, 7, 12, 0);
        List<MyTrip> t = new ArrayList<>();
        t.add(EcoTestData.est(EcoTestData.at(tz, 2018, 11, 3, 23, 30), 10, 1.0, 1.0));
        t.add(EcoTestData.est(EcoTestData.at(tz, 2018, 11, 4, 1, 30), 10, 1.0, 1.0));
        DailyEconomy e = build(t, tz, now);   // D-6 = 01/11 ... 03/11 = índice 2, 04/11 = índice 3
        DailyEconomy.Day nov3 = e.days.get(2), nov4 = e.days.get(3);
        Calendar c = Calendar.getInstance(tz, Locale.ROOT);
        c.setTimeInMillis(nov4.dayStartMs);
        assertEquals(4, c.get(Calendar.DAY_OF_MONTH));
        assertEquals(1, c.get(Calendar.HOUR_OF_DAY));
        assertEquals(1, nov3.trips);
        assertEquals(1, nov4.trips);
        assertTrue(nov4.dayStartMs > nov3.dayStartMs);
    }

    @Test public void invalidData_nanAndInfiniteAreExcludedNeverPropagated() {
        long now = EcoTestData.at(UTC, 2026, 12, 10, 12, 0);
        List<MyTrip> t = EcoTestData.fixtureWeek(UTC, 2026, 12, 10);
        MyTrip nan = EcoTestData.est(EcoTestData.at(UTC, 2026, 12, 9, 8, 0), 10, 1.0, 1.0);
        nan.obdFuelL = Double.NaN;
        MyTrip inf = EcoTestData.est(EcoTestData.at(UTC, 2026, 12, 9, 9, 0), 10, 1.0, 1.0);
        inf.obdFuelKm = Double.POSITIVE_INFINITY;
        t.add(nan);
        t.add(inf);
        DailyEconomy e = build(t, UTC, now);
        assertEquals(2, e.excludedTrips);
        DailyEconomy.Day d = e.days.get(5);   // 12/09: só a viagem D-1... (12/09 = D-1: 18 km)
        assertEquals(3, d.trips);
        assertEquals(1, d.tripsWithFuel);
        assertEquals(9.0, d.l100, 1e-9);
        assertEquals(2, e.baseline.excluded);   // as duas inválidas estão na janela da referência
        assertEquals(10.058333333333334, e.baseline.l100, 1e-9);
    }

    @Test public void baselineInsufficient_noInventedNumber() {
        long now = EcoTestData.at(UTC, 2026, 12, 10, 12, 0);
        // vazio
        DailyEconomy.Baseline b0 = build(new ArrayList<MyTrip>(), UTC, now).baseline;
        assertFalse(b0.valid);
        assertNull(b0.l100);
        assertTrue(b0.reason.contains("sem histórico"));
        // 2 viagens
        List<MyTrip> two = new ArrayList<>(EcoTestData.fixtureWeek(UTC, 2026, 12, 10).subList(0, 2));
        DailyEconomy.Baseline b2 = build(two, UTC, now).baseline;
        assertFalse(b2.valid);
        assertNull(b2.l100);
        assertEquals(2, b2.trips);
        assertTrue(b2.reason, b2.reason.contains("2 de 3"));
        // 3 viagens no MESMO dia
        List<MyTrip> sameDay = new ArrayList<>();
        for (int h = 8; h < 11; h++) sameDay.add(EcoTestData.est(EcoTestData.at(UTC, 2026, 12, 8, h, 0), 20, 2.0, 1.0));
        DailyEconomy.Baseline bd = build(sameDay, UTC, now).baseline;
        assertFalse(bd.valid);
        assertEquals(1, bd.days);
        assertTrue(bd.reason, bd.reason.contains("dias distintos"));
        // 3 viagens em 2 dias, mas só 24 km
        List<MyTrip> shortKm = new ArrayList<>();
        shortKm.add(EcoTestData.est(EcoTestData.at(UTC, 2026, 12, 8, 8, 0), 8, 0.8, 1.0));
        shortKm.add(EcoTestData.est(EcoTestData.at(UTC, 2026, 12, 8, 18, 0), 8, 0.8, 1.0));
        shortKm.add(EcoTestData.est(EcoTestData.at(UTC, 2026, 12, 9, 8, 0), 8, 0.8, 1.0));
        DailyEconomy.Baseline bk = build(shortKm, UTC, now).baseline;
        assertFalse(bk.valid);
        assertEquals(24.0, bk.km, 1e-9);
        assertTrue(bk.reason, bk.reason.contains("Distância insuficiente"));
    }

    @Test public void baselineExcludesShortAndLowCoverageTrips_andExplainsExclusions() {
        long now = EcoTestData.at(UTC, 2026, 12, 10, 12, 0);
        List<MyTrip> t = EcoTestData.fixtureWeek(UTC, 2026, 12, 10);
        t.add(EcoTestData.est(EcoTestData.at(UTC, 2026, 12, 9, 10, 0), 1.5, 0.3, 1.0));    // < 2 km
        t.add(EcoTestData.est(EcoTestData.at(UTC, 2026, 12, 9, 11, 0), 20, 5.0, 0.60));    // cobertura < 70 %
        DailyEconomy.Baseline b = build(t, UTC, now).baseline;
        assertTrue(b.valid);
        assertEquals(2, b.excluded);
        assertEquals(6, b.trips);
        assertEquals(10.058333333333334, b.l100, 1e-9);
        assertTrue(b.note, b.note.contains("2 viagem(ns) excluída(s)"));
    }

    @Test public void mixedSources_onlyMostFrequentComparableGroupCountsAndIsExplained() {
        long now = EcoTestData.at(UTC, 2026, 12, 10, 12, 0);
        List<MyTrip> t = EcoTestData.fixtureWeek(UTC, 2026, 12, 10);     // 120 km estimados calibrados
        t.add(EcoTestData.meas(EcoTestData.at(UTC, 2026, 12, 9, 10, 0), 40, 2.0, 1.0));   // OEM: 5 L/100, outro grupo
        MyTrip uncal = EcoTestData.est(EcoTestData.at(UTC, 2026, 12, 9, 12, 0), 10, 3.0, 1.0);
        uncal.fuelParams = "ve=0.85";   // estimada SEM calibração: outro grupo
        t.add(uncal);
        DailyEconomy.Baseline b = build(t, UTC, now).baseline;
        assertTrue(b.reason, b.valid);
        assertEquals(10.058333333333334, b.l100, 1e-9);
        assertEquals(MyTrip.FuelBasis.ESTIMATED, b.basis);
        assertTrue(b.calibrated);
        assertEquals(2, b.excluded);
        assertTrue(b.note, b.note.contains("mistas"));
    }

    @Test public void newCalibrationDoesNotRequalifyOldTrips() {
        long now = EcoTestData.at(UTC, 2026, 12, 10, 12, 0);
        List<MyTrip> t = EcoTestData.fixtureWeek(UTC, 2026, 12, 10);
        for (MyTrip x : t) x.fuelParams = "ve=0.85";   // viagens antigas, sem calib=
        // livro agora tem v1 e v2 válidas: as viagens antigas continuam "não calibradas"
        List<CalibrationLedger.Entry> led = EcoTestData.ledger();
        led.add(new CalibrationLedger.Entry(2, 1L, 1.1, 3));
        DailyEconomy e = DailyEconomy.build(t, now, UTC, led, P);
        assertTrue(e.baseline.valid);
        assertFalse(e.baseline.calibrated);
        assertEquals(TripStats.Confidence.LOW, e.days.get(5).confidence);
    }

    @Test public void dayConfidenceIsTheWorstOfItsTrips_andSourceLabelMixes() {
        long now = EcoTestData.at(UTC, 2026, 12, 10, 12, 0);
        List<MyTrip> t = new ArrayList<>();
        t.add(EcoTestData.est(EcoTestData.at(UTC, 2026, 12, 9, 8, 0), 10, 1.0, 1.0));    // calibrada + completa = MEDIUM
        MyTrip uncal = EcoTestData.est(EcoTestData.at(UTC, 2026, 12, 9, 9, 0), 10, 1.0, 1.0);
        uncal.fuelParams = "";                                                          // LOW
        t.add(uncal);
        t.add(EcoTestData.meas(EcoTestData.at(UTC, 2026, 12, 9, 10, 0), 10, 1.0, 1.0));  // OEM
        DailyEconomy.Day d = build(t, UTC, now).days.get(5);
        assertEquals(TripStats.Confidence.LOW, d.confidence);
        assertEquals("Estimado + medido", d.sourceLabel);
        DailyEconomy.Day only = build(t.subList(0, 1), UTC, now).days.get(5);
        assertEquals(TripStats.Confidence.MEDIUM, only.confidence);
    }
}
