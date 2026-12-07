package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Resumos diário, semanal (segunda a domingo) e mensal de "Minha viagem". Lógica pura. O consumo do período é
 * soma(km cobertos) ÷ soma(litros), nunca a média dos km/L das viagens; períodos com viagens de cobertura incompleta
 * ficam marcados ({@link Bucket#incomplete}).
 */
public final class TripSummaries {
    public enum Period { DAY, WEEK, MONTH }

    public static final class Bucket {
        public final long startMs;
        public final String label;
        public int trips;
        public double km, fuelL, fuelKm, costBase;
        public long durationMs;
        public boolean incomplete, anyCostMissing;
        /** Alguma viagem com combustível parcial (inclui legado, cuja cobertura é desconhecida) ou sem combustível. */
        public boolean partial, anyLegacy;
        public int retentionUnknownTrips;
        /** Σ distância estimada por velocidade retida (só viagens com retenção contabilizada); fora de {@link #km}. */
        public double retainedKm;
        private double pricedL;

        Bucket(long startMs, String label) { this.startMs = startMs; this.label = label; }

        /** km/L = km cobertos ÷ litros; null sem cobertura mínima. */
        public Double avgKmPerL() { return fuelKm < MyTrip.MIN_FUEL_KM || fuelL <= 0 ? null : Double.valueOf(fuelKm / fuelL); }

        /** Custo das viagens com preço e cobertura completa; null se nenhuma tem custo. */
        public Double cost() { return pricedL <= 0 ? null : Double.valueOf(costBase); }

        /** Distância registrada + retida (estimada): número separado, nunca a distância principal. */
        public double totalKm() { return km + retainedKm; }

        public double coverage() { return km <= 0 ? 0 : Math.min(1.0, fuelKm / km); }
    }

    private TripSummaries() { }

    /** Agrupa (mais recente primeiro). Lista de entrada em qualquer ordem. */
    public static List<Bucket> group(List<MyTrip> trips, Period p, TimeZone tz) {
        List<MyTrip> sorted = new ArrayList<>(trips);
        java.util.Collections.sort(sorted, (a, b) -> Long.compare(b.startMs, a.startMs));
        List<Bucket> out = new ArrayList<>();
        Bucket cur = null;
        for (MyTrip t : sorted) {
            if (t.simulated) continue;
            long k = periodStart(t.startMs, p, tz);
            if (cur == null || cur.startMs != k) {
                cur = new Bucket(k, label(k, p, tz));
                out.add(cur);
            }
            cur.trips++;
            cur.km += t.distKm;
            cur.durationMs += t.durationMs();
            cur.fuelL += t.fuelL();
            cur.fuelKm += t.fuelKm();
            if (!t.avgSufficient() || !t.hasFuel()) cur.incomplete = true;
            if (!t.fuelComplete()) cur.partial = true;
            if (t.legacyFuel()) cur.anyLegacy = true;
            if (t.retentionKnown()) cur.retainedKm += t.retainedKm; else cur.retentionUnknownTrips++;
            Double c = t.cost();
            if (c != null) {
                cur.costBase += c;
                cur.pricedL += t.fuelL();
            } else {
                cur.anyCostMissing = true;
            }
        }
        return out;
    }

    public static long periodStart(long ms, Period p, TimeZone tz) {
        Calendar c = Calendar.getInstance(tz, Locale.ROOT);
        c.setTimeInMillis(ms);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (p == Period.WEEK) {
            int back = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7;   // segunda = 0
            c.add(Calendar.DAY_OF_MONTH, -back);
        } else if (p == Period.MONTH) {
            c.set(Calendar.DAY_OF_MONTH, 1);
        }
        return c.getTimeInMillis();
    }

    public static String label(long startMs, Period p, TimeZone tz) {
        Calendar c = Calendar.getInstance(tz, Locale.ROOT);
        c.setTimeInMillis(startMs);
        int d = c.get(Calendar.DAY_OF_MONTH), m = c.get(Calendar.MONTH) + 1, y = c.get(Calendar.YEAR);
        if (p == Period.MONTH) return String.format(Locale.ROOT, "%02d/%d", m, y);
        if (p == Period.WEEK) return String.format(Locale.ROOT, "Semana de %02d/%02d", d, m);
        return String.format(Locale.ROOT, "%02d/%02d/%d", d, m, y);
    }
}
