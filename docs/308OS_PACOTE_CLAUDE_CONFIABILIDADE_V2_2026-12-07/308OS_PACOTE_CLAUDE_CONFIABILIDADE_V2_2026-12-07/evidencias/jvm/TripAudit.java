package br.os308.shell.vehicle;

import java.util.Arrays;
import java.util.TimeZone;

/** Read-only audit harness for unchanged production domain classes at 217f1d7. */
public class TripAudit {
    static MyTrip sample() {
        MyTrip t = new MyTrip();
        t.id = "synthetic-trip-audit";
        t.startMs = 1796641200000L;
        t.endMs = t.startMs + 3_600_000L;
        t.closed = true;
        t.calcVersion = MyTrip.CALC_VERSION;
        t.quality = MyTrip.QUALITY_V2;
        t.distKm = 10;
        t.obdFuelKm = 10;
        t.obdFuelL = 1;
        t.pricePerL = 6.0;
        t.movingMs = 3_600_000L;
        t.fuelKnownMs = 3_600_000L;
        t.fuelGapMs = 0;
        t.fuelGapKm = 0;
        return t;
    }
    public static void main(String[] args) {
        MyTrip smallGap = sample();
        smallGap.fuelKnownMs = 3_420_000L;
        smallGap.fuelGapMs = 180_000L;
        System.out.println("SYNTHETIC: 5% fuel time unknown; partialKnown=" + smallGap.fuelPartialKnown()
            + "; incomplete=" + smallGap.incomplete() + "; cost=" + smallGap.cost()
            + "; CSVquality=" + TripCsv.qualityText(smallGap));
        MyTrip legacy = sample();
        legacy.calcVersion = 0;
        legacy.quality = MyTrip.QUALITY_LEGACY;
        legacy.fuelGapMs = -1;
        TripSummaries.Bucket b = TripSummaries.group(Arrays.asList(legacy), TripSummaries.Period.DAY,
            TimeZone.getTimeZone("America/Sao_Paulo")).get(0);
        System.out.println("SYNTHETIC: legacy=" + legacy.legacyFuel() + "; tripCost=" + legacy.cost()
            + "; summaryIncomplete=" + b.incomplete + "; summaryCost=" + b.cost());
        MyTrip retained = sample();
        retained.retainedKm = 2;
        retained.retainedMs = 600_000L;
        String csv = TripCsv.build(Arrays.asList(retained), TimeZone.getTimeZone("America/Sao_Paulo"));
        System.out.println("SYNTHETIC: distKm=" + retained.distKm + "; retainedKm=" + retained.retainedKm
            + "; totalKm=" + retained.totalKm() + "; durationHours=" + retained.durationMs() / 3_600_000.0
            + "; avgSpeedKmh=" + retained.avgSpeedKmh());
        System.out.println(csv.trim());
    }
}
