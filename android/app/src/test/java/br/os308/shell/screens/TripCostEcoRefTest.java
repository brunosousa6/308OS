package br.os308.shell.screens;

import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

import org.junit.Test;

import br.os308.shell.vehicle.CalibrationLedger;
import br.os308.shell.vehicle.DailyEconomy;
import br.os308.shell.vehicle.EcoPolicy;
import br.os308.shell.vehicle.MyTrip;

/** A tela de 7 dias mostra a MESMA referência ECO (DailyEconomy.weekRef) que o card da Home usa. Dados sintéticos. */
public class TripCostEcoRefTest {
    private static MyTrip trip(long start) {
        MyTrip t = new MyTrip();
        t.id = "t" + start;
        t.startMs = start;
        t.endMs = start + 40 * 60_000L;
        t.closed = true;
        t.calcVersion = MyTrip.CALC_RETENTION;
        t.fuelKnownMs = 3_600_000L;
        t.distKm = 20;
        t.obdFuelKm = 10;
        t.obdFuelL = 1.0;
        t.fuelParams = "ve=0.85;calib=1";
        t.engineMs = 40 * 60_000L;
        return t;
    }

    @Test public void trendShowsEcoReference() {
        TimeZone tz = TimeZone.getTimeZone("UTC");
        java.util.Calendar c = java.util.Calendar.getInstance(tz);
        c.clear();
        c.set(2026, 11, 10, 12, 0, 0);
        long now = c.getTimeInMillis();
        List<MyTrip> l = new ArrayList<>();
        for (int o = 1; o <= 3; o++) l.add(trip(now - o * 86_400_000L));
        DailyEconomy e = DailyEconomy.build(l, now, tz, new ArrayList<CalibrationLedger.Entry>(), EcoPolicy.DEFAULT);
        TripCostModel.WeekSummary w = TripCostModel.weekSummary(e, DailyConsumptionModel.Unit.KMPL);
        assertTrue(w.trend, w.trend.contains("referência ECO: 10,0 km/L"));
        assertTrue(w.trend, w.trend.contains("3 dias completos"));
    }
}
