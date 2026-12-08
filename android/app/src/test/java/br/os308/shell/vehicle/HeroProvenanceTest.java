package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import org.junit.Test;

public class HeroProvenanceTest {
    private static BoardModel.Reading r(BoardModel.Metric m, Double v, BoardModel.Origin o, BoardModel.Kind k, BoardModel.State st) {
        return new BoardModel.Reading(m, v, o, k, false, st, st == BoardModel.State.STALE ? 12_000 : 0, null, null);
    }

    @Test public void mixedSourcesKeepEachMetricDistinct() {
        BoardModel.Reading sim = r(BoardModel.Metric.SPEED, 60.0, BoardModel.Origin.SIMULATED, BoardModel.Kind.CAN, BoardModel.State.LIVE);
        BoardModel.Reading raise = r(BoardModel.Metric.RANGE, 40.0, BoardModel.Origin.RAISE, BoardModel.Kind.OTHER, BoardModel.State.LIVE);
        BoardModel.Reading obd = r(BoardModel.Metric.RPM, 900.0, BoardModel.Origin.OBD, BoardModel.Kind.OBD, BoardModel.State.LIVE);
        assertEquals("SIMULADO CAN", HeroProvenance.ofReading(sim));
        assertEquals("Carro (original) — PROVÁVEL", HeroProvenance.ofReading(raise));   // provável nunca vira confirmado
        assertEquals("OBD", HeroProvenance.ofReading(obd));
        assertNotEquals(HeroProvenance.ofReading(sim), HeroProvenance.ofReading(raise));
    }

    @Test public void missingOrNullIsNoData() {
        assertEquals("sem dados", HeroProvenance.ofReading(null));
        assertEquals("sem dados", HeroProvenance.ofReading(r(BoardModel.Metric.SPEED, null, BoardModel.Origin.NONE, BoardModel.Kind.OTHER, BoardModel.State.MISSING)));
        assertEquals("sem dados", HeroProvenance.tag("speed", new BoardModel(), null, null, "—"));
        assertEquals("sem dados", HeroProvenance.tag("fuel", null, null, null, "—"));
    }

    @Test public void agedDataIsMarkedExpiredWithItsSource() {
        assertEquals("vencido · Carro (original) — PROVÁVEL", HeroProvenance.ofReading(r(BoardModel.Metric.RANGE, 40.0, BoardModel.Origin.RAISE, BoardModel.Kind.OTHER, BoardModel.State.STALE)));
        assertEquals("vencido · OBD", HeroProvenance.ofReading(r(BoardModel.Metric.RPM, 900.0, BoardModel.Origin.OBD, BoardModel.Kind.OBD, BoardModel.State.STALE)));
    }

    @Test public void simulatedSnapshotIsAlwaysSimulado() {
        VehicleSnapshot s = new VehicleSnapshot();
        s.simulated = true;
        s.source = "obd2_elm";               // simulado nunca vira OBD/CAN real
        s.fuelLevelPct = 50.0f;
        assertEquals("SIMULADO", HeroProvenance.tag("fuel", null, s, null, "50"));
    }

    @Test public void snapshotSourcesAndUnknownRealSource() {
        VehicleSnapshot can = new VehicleSnapshot();
        can.source = "nwd_can"; can.fuelLevelPct = 40f;
        assertEquals("CAN", HeroProvenance.tag("fuel", null, can, null, "40"));
        VehicleSnapshot unk = new VehicleSnapshot();
        unk.source = "none"; unk.fuelLevelPct = 40f;
        assertEquals("fonte n/d", HeroProvenance.tag("fuel", null, unk, null, "40"));   // não inventa origem
        VehicleSnapshot obd = new VehicleSnapshot();
        obd.source = "obd2_elm"; obd.batteryV = 12.5f;
        assertEquals("OBD", HeroProvenance.tag("battery", null, can, obd, "12,5"));     // CAN sem bateria: vale o OBD
        assertEquals("Estimado", HeroProvenance.tag("mytrip_avg", null, can, null, "11,2"));
    }

    @Test public void simulatedModelReadingTaggedSimulado() {
        BoardModel bm = new BoardModel();
        VehicleSnapshot s = new VehicleSnapshot();
        s.simulated = true; s.source = "sim"; s.speedKmh = 60f; s.timestampMs = 1000;
        bm.update(1000, s);
        assertTrue(HeroProvenance.tag("speed", bm, s, null, "60").startsWith("SIMULADO"));
    }

    @Test public void raiseTagFollowsPerVariableGradeLikePainel() {
        NwdTripStore st = new NwdTripStore();
        long t0 = 1_000_000;
        st.put(NwdTripFrame.fromLog(RaiseFdTest.L33), t0);
        st.put(NwdTripFrame.fromLog(RaiseFdTest.L34), t0);
        st.put(NwdTripFrame.fromLog(RaiseFdTest.L35), t0);
        RaiseTrip rt = RaiseTrip.compute(st, new RaiseTrip.Cfg(false, RaiseTrip.Unit.UNKNOWN), t0 + 1000);
        // mesma regra do RaiseNote (Carro/Painel): média A confirmada (2 amostras) sem ressalva; autonomia e distância A prováveis
        assertEquals(RaiseConfidence.Grade.CONFIRMED, rt.aAvg.grade);
        assertEquals("Carro (original)", HeroProvenance.raiseTag(BoardModel.Metric.AVG, rt));
        assertEquals(RaiseConfidence.Grade.PROBABLE, rt.range.grade);
        assertEquals("Carro (original) — PROVÁVEL", HeroProvenance.raiseTag(BoardModel.Metric.RANGE, rt));
        assertEquals("Carro (original) — PROVÁVEL", HeroProvenance.raiseTag(BoardModel.Metric.TRIP, rt));
        assertEquals("Carro (original) — NÃO VERIF.", HeroProvenance.raiseTag(BoardModel.Metric.INST, rt));
        // sem item conhecido: lado conservador
        assertEquals("Carro (original) — PROVÁVEL", HeroProvenance.raiseTag(BoardModel.Metric.AVG, null));
    }

    @Test public void everyTagFitsAndKeepsStateFirst() {
        BoardModel.Origin[] origins = BoardModel.Origin.values();
        BoardModel.Kind[] kinds = BoardModel.Kind.values();
        BoardModel.State[] states = BoardModel.State.values();
        for (BoardModel.Origin o : origins) for (BoardModel.Kind k : kinds) for (BoardModel.State st : states) {
            for (boolean est : new boolean[] {false, true}) {
                BoardModel.Reading rd = new BoardModel.Reading(BoardModel.Metric.RANGE, 40.0, o, k, est, st, 12_000, null, null);
                String t = HeroProvenance.ofReading(rd);
                String all = HeroProvenance.held(t);   // pior caso: retido + vencido + fonte + grau
                assertTrue(all + " (" + all.length() + ")", all.length() <= HeroProvenance.MAX_CHARS);
                if (st == BoardModel.State.STALE && !HeroProvenance.NONE.equals(t)) assertTrue(t, t.startsWith(HeroProvenance.STATE_STALE));
            }
        }
        for (BoardModel.Metric m : BoardModel.Metric.values()) for (RaiseConfidence.Grade g : RaiseConfidence.Grade.values()) {
            String t = HeroProvenance.held(HeroProvenance.STATE_STALE + HeroProvenance.raiseTag(m, null));
            assertTrue(t, t.length() <= HeroProvenance.MAX_CHARS);
        }
        assertTrue(HeroProvenance.held("x").startsWith("retido"));
    }
}
