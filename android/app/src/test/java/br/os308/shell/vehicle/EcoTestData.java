package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** Dados SINTÉTICOS só para testes (fixture semana_eco_sintetica.csv do pacote R2); nunca vão ao banco real. */
final class EcoTestData {
    private EcoTestData() { }

    static final TimeZone UTC = TimeZone.getTimeZone("UTC");

    /** Livro com a calibração v1 válida (1 trecho cheio-a-cheio). */
    static List<CalibrationLedger.Entry> ledger() {
        List<CalibrationLedger.Entry> l = new ArrayList<>();
        l.add(new CalibrationLedger.Entry(1, 0L, 1.0, 2));
        return l;
    }

    static long at(TimeZone tz, int y, int month1, int d, int h, int min) {
        Calendar c = Calendar.getInstance(tz, Locale.ROOT);
        c.clear();
        c.set(y, month1 - 1, d, h, min, 0);
        return c.getTimeInMillis();
    }

    /** Viagem estimada (OBD) fechada: km/litros COBERTOS, cobertura de distância {@code cov}, calibrada v1, preço fixo 6,00. */
    static MyTrip est(long startMs, double km, double liters, double cov) {
        MyTrip t = new MyTrip();
        t.id = "t" + startMs;
        t.startMs = startMs;
        t.endMs = startMs + 40 * 60_000L;
        t.closed = true;
        t.calcVersion = MyTrip.CALC_RETENTION;
        t.fuelGapMs = 0;
        t.fuelKnownMs = 3_600_000L;
        t.fuelGapKm = 0;
        t.distKm = km / cov;
        t.obdFuelKm = km;
        t.obdFuelL = liters;
        t.fuelParams = "ve=0.85;calib=1";
        t.pricePerL = 6.0;
        t.engineMs = 40 * 60_000L;
        return t;
    }

    /** Viagem com litros MEDIDOS pelo Raise (OEM). */
    static MyTrip meas(long startMs, double km, double liters, double cov) {
        MyTrip t = est(startMs, km, liters, cov);
        t.obdFuelKm = 0;
        t.obdFuelL = 0;
        t.raiseKm = km;
        t.raiseL = liters;
        t.fuelParams = "";
        return t;
    }

    /** Só marcha lenta (CALC 4): litros sem km, sem preço. */
    static MyTrip idle(long startMs, double liters) {
        MyTrip t = est(startMs, 1, liters, 1);
        t.calcVersion = MyTrip.CALC_VERSION;
        t.pricedL = 0;
        t.distKm = 0;
        t.obdFuelKm = 0;
        t.fuelParams = "";
        t.pricePerL = null;
        return t;
    }

    /** As 6 viagens da fixture: day_offset -7,-6,-5,-3,-2,-1 (menos -4), 09:00 local; soma 120 km / 12,07 L = 10,0583 L/100 km. */
    static List<MyTrip> fixtureWeek(TimeZone tz, int y, int month1, int d) {
        int[] off = {-7, -6, -5, -3, -2, -1};
        double[] km = {12, 20, 15, 25, 30, 18}, l = {1.20, 1.80, 1.65, 2.50, 3.30, 1.62}, cov = {0.95, 0.97, 0.93, 0.98, 0.96, 0.92};
        List<MyTrip> out = new ArrayList<>();
        for (int i = 0; i < off.length; i++) {
            Calendar c = Calendar.getInstance(tz, Locale.ROOT);
            c.clear();
            c.set(y, month1 - 1, d + off[i], 9, 0, 0);
            out.add(est(c.getTimeInMillis(), km[i], l[i], cov[i]));
        }
        return out;
    }

    /** Viagem atual sintética (Current é montada pelo construtor do pacote). */
    static TripStats.Current cur(double l100, double km, boolean stale, boolean idleOnly, MyTrip.FuelBasis basis, boolean calibrated,
                                 TripStats.Confidence conf, double covTime) {
        return new TripStats.Current(true, km, 0, 1.0, 100.0 / l100, l100, null, null, null, false, 6.0, "usuario", 0, 1_800_000L, 600_000L,
                basis, "Estimado", covTime, covTime, conf, stale ? 60_000L : 1_000L, stale, calibrated, idleOnly);
    }

    static TripStats.Current okCur(double l100) {
        return cur(l100, 10, false, false, MyTrip.FuelBasis.ESTIMATED, true, TripStats.Confidence.MEDIUM, 0.95);
    }
}
