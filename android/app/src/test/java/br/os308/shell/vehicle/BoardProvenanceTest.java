package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import org.junit.Test;

import br.os308.shell.widget.TripPresenter;

/** U1: a coluna do AA e o Dividido nomeiam fonte + grau + frescor do Raise (mesma lógica de HeroProvenance, sem segunda fórmula). */
public class BoardProvenanceTest {
    private static BoardModel.Reading rd(BoardModel.Metric m, BoardModel.Origin o, BoardModel.State st, long ageMs) {
        return new BoardModel.Reading(m, 40.0, o, o == BoardModel.Origin.SIMULATED ? BoardModel.Kind.SIM : BoardModel.Kind.OTHER, false, st, ageMs, null, null);
    }

    /** Quadro Raise real: média A CONFIRMADA; autonomia e distância A PROVÁVEIS; instantâneo NÃO VERIFICADO (mesma rubrica do Painel). */
    private static RaiseTrip rt() {
        NwdTripStore st = new NwdTripStore();
        long t0 = 1_000_000;
        st.put(NwdTripFrame.fromLog(RaiseFdTest.L33), t0);
        st.put(NwdTripFrame.fromLog(RaiseFdTest.L34), t0);
        st.put(NwdTripFrame.fromLog(RaiseFdTest.L35), t0);
        return RaiseTrip.compute(st, new RaiseTrip.Cfg(false, RaiseTrip.Unit.UNKNOWN), t0 + 1000);
    }

    @Test public void liveRaiseNamesSourceAndOwnGradeNotTheNeighbours() {
        RaiseTrip rt = rt();
        String avg = TripPresenter.board(rd(BoardModel.Metric.AVG, BoardModel.Origin.RAISE, BoardModel.State.LIVE, 0), rt).tag;
        String range = TripPresenter.board(rd(BoardModel.Metric.RANGE, BoardModel.Origin.RAISE, BoardModel.State.LIVE, 0), rt).tag;
        String trip = TripPresenter.board(rd(BoardModel.Metric.TRIP, BoardModel.Origin.RAISE, BoardModel.State.LIVE, 0), rt).tag;
        String inst = TripPresenter.board(rd(BoardModel.Metric.INST, BoardModel.Origin.RAISE, BoardModel.State.LIVE, 0), rt).tag;
        assertTrue(avg, avg.contains("Carro (original)"));
        assertFalse("confirmado nao herda ressalva do vizinho: " + avg, avg.contains("PROVÁVEL") || avg.contains("NÃO VERIF."));
        assertTrue(range, range.contains("Carro (original)") && range.contains("PROVÁVEL"));   // provável ao lado de confirmado
        assertTrue(trip, trip.contains("PROVÁVEL"));
        assertTrue(inst, inst.contains("NÃO VERIF."));
    }

    @Test public void raiseWithoutItemIsConservativeProbable() {
        String t = TripPresenter.board(rd(BoardModel.Metric.SPEED, BoardModel.Origin.RAISE, BoardModel.State.LIVE, 0), null).tag;
        assertTrue(t, t.contains("Carro (original)") && t.contains("PROVÁVEL"));
    }

    @Test public void staleRaiseKeepsStateFirstThenSourceAndGrade() {
        String t = TripPresenter.board(rd(BoardModel.Metric.RANGE, BoardModel.Origin.RAISE, BoardModel.State.STALE, 120_000), rt()).tag;
        assertTrue(t, t.startsWith("vencido há 2 min"));
        assertTrue(t, t.contains("Carro (original)") && t.contains("PROVÁVEL"));
    }

    @Test public void simulatedNeverBecomesRaise() {
        TripPresenter.Cell c = TripPresenter.board(rd(BoardModel.Metric.RANGE, BoardModel.Origin.SIMULATED, BoardModel.State.LIVE, 0), rt());
        assertEquals(TripPresenter.Mark.SIMULATED, c.mark);
        assertTrue(c.tag, c.tag.startsWith("SIMULADO"));
        assertFalse(c.tag, c.tag.contains("Carro"));
    }

    @Test public void missingIsNoDataAndSplitSaysSo() {
        BoardModel.Reading none = new BoardModel.Reading(BoardModel.Metric.AVG, null, BoardModel.Origin.NONE, BoardModel.Kind.OTHER, false, BoardModel.State.MISSING, 0, null, null);
        assertEquals("sem dados", TripPresenter.sourceTag(none, rt()));
        assertEquals("sem dados", TripPresenter.sourceTag(null, null));
        assertEquals("sem dado", TripPresenter.board(none, rt()).tag);
    }

    @Test public void splitAndAaShowTheSameLiteralText() {   // V6F-03: literais esperados, não função contra ela mesma
        RaiseTrip rt = rt();
        BoardModel.Reading stale = rd(BoardModel.Metric.RANGE, BoardModel.Origin.RAISE, BoardModel.State.STALE, 30_000);
        assertEquals("vencido há 30 s · Carro (original) — PROVÁVEL", TripPresenter.sourceTag(stale, rt));
        assertEquals("vencido há 30 s · Carro (original) — PROVÁVEL", TripPresenter.board(stale, rt).tag);
        BoardModel.Reading live = rd(BoardModel.Metric.AVG, BoardModel.Origin.RAISE, BoardModel.State.LIVE, 0);
        assertEquals("Carro (original)", TripPresenter.sourceTag(live, rt));
        assertEquals("Carro (original)", TripPresenter.board(live, rt).tag);
        String[] split = TripPresenter.splitAvg(stale, rt);
        assertEquals("40 (vencido)", split[0].replace(',', '.').replace(".0", ""));
        assertEquals("vencido há 30 s · Carro (original) — PROVÁVEL", split[2]);
    }

    private static VehicleSnapshot can(long at, float kmh) {
        VehicleSnapshot c = new VehicleSnapshot();
        c.source = "nwd_can"; c.timestampMs = at; c.speedKmh = kmh;
        return c;
    }

    /** V6F-01: o tique só reapresenta; 30 tiques sem snapshot novo não integram distância nem renovam a evidência e o rótulo vira "vencido". */
    @Test public void idleTicksOnlyAgeThePresentationAndNeverTouchTheTrip() {
        BoardModel m = new BoardModel();
        for (int i = 0; i <= 4; i++) m.update(1_000_000L + i * 1000L, 5_000L + i * 1000L, can(1_000_000L + i * 1000L, 60f));
        double km = m.localTrip().distKm();
        assertTrue("o ensaio precisa ter integrado distância antes dos tiques", km > 0);
        assertEquals(0L, m.sinceUpdate(9_000L));
        BoardModel.Reading before = m.reading(BoardModel.Metric.SPEED);
        assertEquals("CAN", TripPresenter.board(before, m.raise()).tag);
        String last = null;
        for (int k = 1; k <= 30; k++) {
            long mono = 9_000L + k * 300L;   // 9 s de relógio, nenhum snapshot novo
            last = TripPresenter.splitAvg(m.readingAt(BoardModel.Metric.SPEED, mono), m.raise())[2];
            TripPresenter.board(m.readingAt(BoardModel.Metric.SPEED, mono), m.raise());
        }
        assertEquals("vencido há 9 s · CAN", last);
        assertEquals("distância da viagem local inalterada pelos tiques", km, m.localTrip().distKm(), 0.0);
        assertSame("o modelo guardado não foi reclassificado nem recalculado", before, m.reading(BoardModel.Metric.SPEED));
        assertEquals("evidência não renovada: idade segue crescendo desde o último update", 9_000L, m.sinceUpdate(18_000L));
        // um snapshot novo volta a "ao vivo"
        m.update(1_020_000L, 24_000L, can(1_020_000L, 60f));
        assertEquals("CAN", TripPresenter.board(m.readingAt(BoardModel.Metric.SPEED, 24_000L), m.raise()).tag);
    }

    @Test public void agedFallsToMissingWhenMetricHasNoHold() {
        BoardModel.Reading inst = rd(BoardModel.Metric.INST, BoardModel.Origin.CAN, BoardModel.State.LIVE, 0);
        assertEquals(BoardModel.State.MISSING, BoardModel.aged(inst, 5_000).state);   // consumo instantâneo não retém
        assertSame(inst, BoardModel.aged(inst, 1_000));
        assertEquals("sem dado", TripPresenter.board(BoardModel.aged(inst, 5_000), null).tag);
    }

    @Test public void splitMarksStaleSourceAndOtherOrigins() {
        String s = TripPresenter.sourceTag(rd(BoardModel.Metric.AVG, BoardModel.Origin.RAISE, BoardModel.State.STALE, 12_000), null);
        assertTrue(s, s.startsWith("vencido há 12 s") && s.contains("PROVÁVEL"));
        assertEquals("CAN", TripPresenter.sourceTag(rd(BoardModel.Metric.SPEED, BoardModel.Origin.CAN, BoardModel.State.LIVE, 0), null));
        assertTrue(TripPresenter.sourceTag(rd(BoardModel.Metric.AVG, BoardModel.Origin.SIMULATED, BoardModel.State.LIVE, 0), null).startsWith("SIMULADO"));
    }

    @Test public void simulatedStaleHasSameOrderInAaAndSplit() {   // V6R-05
        BoardModel.Reading r = rd(BoardModel.Metric.AVG, BoardModel.Origin.SIMULATED, BoardModel.State.STALE, 12_000);
        String aa = TripPresenter.board(r, null).tag;
        assertEquals(aa, TripPresenter.sourceTag(r, null));
        assertTrue(aa, aa.startsWith("vencido há 12 s") && aa.contains("SIMULADO"));
    }

    @Test public void heldValueIsNeverWithoutRetidoAndSource() {   // V6R-03
        assertEquals("retido · CAN", TripPresenter.heldTag("CAN"));
        assertEquals("retido · fonte n/d", TripPresenter.heldTag(""));
        assertEquals("retido · fonte n/d", TripPresenter.heldTag(null));
        assertEquals("retido · Carro (original) — PROVÁVEL", TripPresenter.heldTag(TripPresenter.board(rd(BoardModel.Metric.RANGE, BoardModel.Origin.RAISE, BoardModel.State.LIVE, 0), null).tag));
    }

    @Test public void liveCanAndObdNameTheirSourceInAa() {   // V6R-04
        assertEquals("CAN", TripPresenter.board(rd(BoardModel.Metric.SPEED, BoardModel.Origin.CAN, BoardModel.State.LIVE, 0), null).tag);
        assertEquals("OBD", TripPresenter.board(rd(BoardModel.Metric.RPM, BoardModel.Origin.OBD, BoardModel.State.LIVE, 0), null).tag);
    }

    @Test public void staleEstimatedRaiseKeepsEstimado() {   // V6R-07
        BoardModel.Reading r = new BoardModel.Reading(BoardModel.Metric.AVG, 9.0, BoardModel.Origin.RAISE, BoardModel.Kind.OTHER, true, BoardModel.State.STALE, 5_000, null, null);
        assertTrue(TripPresenter.board(r, null).tag.endsWith("estimado"));
    }

    @Test public void worstCaseStaleFromRealItemsAndHeldFit() {   // item vencido REAL (RaiseTrip a 59 min); "restaurado há" tem 3 caracteres a mais que "vencido há"
        NwdTripStore st = new NwdTripStore();
        long t0 = 1_000_000;
        st.put(NwdTripFrame.fromLog(RaiseFdTest.L33), t0);
        st.put(NwdTripFrame.fromLog(RaiseFdTest.L34), t0);
        st.put(NwdTripFrame.fromLog(RaiseFdTest.L35), t0);
        RaiseTrip old = RaiseTrip.compute(st, new RaiseTrip.Cfg(false, RaiseTrip.Unit.UNKNOWN), t0 + 59 * 60_000L);
        assertEquals("restaurado há ".length() - "vencido há ".length(), 3);
        for (BoardModel.Metric m : new BoardModel.Metric[] {BoardModel.Metric.INST, BoardModel.Metric.AVG, BoardModel.Metric.RANGE, BoardModel.Metric.TRIP}) {
            BoardModel.Reading r = rd(m, BoardModel.Origin.RAISE, BoardModel.State.STALE, 59 * 60_000L);
            String t = TripPresenter.board(r, old).tag;
            assertTrue(t, t.startsWith("vencido há 59 min · Carro (original)") || t.startsWith("restaurado há 59 min · Carro (original)"));
            assertTrue(t + " (" + t.length() + ")", t.length() + 3 <= TripPresenter.TAG_MAX_CHARS);
            String live = TripPresenter.board(rd(m, BoardModel.Origin.RAISE, BoardModel.State.LIVE, 0), old).tag;
            assertTrue(TripPresenter.heldTag(live), TripPresenter.heldTag(live).length() <= TripPresenter.TAG_MAX_CHARS);
        }
    }

    @Test public void tagsFitThreeLinesInEveryCombination() {
        RaiseTrip rt = rt();
        for (BoardModel.Metric m : BoardModel.Metric.values()) for (BoardModel.State st : BoardModel.State.values())
            for (BoardModel.Origin o : BoardModel.Origin.values()) {
                String t = TripPresenter.board(rd(m, o, st, 3_540_000), rt).tag;
                assertTrue(t + " (" + t.length() + ")", t.length() <= TripPresenter.TAG_MAX_CHARS);
                if (st == BoardModel.State.LIVE) assertTrue(TripPresenter.heldTag(t).length() <= TripPresenter.TAG_MAX_CHARS);
            }
    }
}
