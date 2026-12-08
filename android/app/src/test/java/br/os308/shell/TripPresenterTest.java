package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.projection.AaMode;
import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.BoardModel.Metric;
import br.os308.shell.vehicle.MyTrip;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.AaHomeCard;
import br.os308.shell.widget.AaModeGate;
import br.os308.shell.widget.AaTripColumn;
import br.os308.shell.widget.LiveDebounce;
import br.os308.shell.widget.TripPresenter;
import br.os308.shell.widget.TripPresenter.Mark;

/** UI-01/AA-01: conjunto de apresentação (mesmo MyTrip/Reading, mesmo texto e marca em todas as telas) e bloqueio do modo do AA. */
public class TripPresenterTest {
    private static final long T0 = 1_000_000L;

    private static MyTrip trip(double km, double raiseKm, double raiseL, double obdKm, double obdL, boolean v2, long gapMs, long knownMs) {
        MyTrip t = new MyTrip();
        t.id = "t1";
        t.distKm = km;
        t.raiseKm = raiseKm; t.raiseL = raiseL;
        t.obdFuelKm = obdKm; t.obdFuelL = obdL;
        t.movingMs = 3_600_000L; t.stoppedMs = 0;
        if (v2) { t.calcVersion = MyTrip.CALC_VERSION; t.quality = MyTrip.QUALITY_V2; t.fuelGapMs = gapMs; t.fuelKnownMs = knownMs; t.fuelGapKm = 0; }
        return t;
    }

    @Test public void completeMeasuredAverage() {
        MyTrip t = trip(10, 10, 1, 0, 0, true, 0, 3_600_000L);
        TripPresenter.MyTripView v = TripPresenter.myTrip(t);
        assertEquals("10,0", v.avg);
        assertEquals(Mark.OK, v.avgMark);
        assertFalse(v.partial);
        assertTrue(v.quality.contains("completa"));
        assertEquals("Medido", v.fuelBasis);
        assertEquals("Completa", v.coverageState);
        assertEquals("10,0", TripPresenter.avgText(t));   // Home = Histórico = AA
    }

    @Test public void partialAverageIsNotTheCompleteAverage() {
        MyTrip t = trip(10, 10, 1, 0, 0, true, 1_800_000L, 1_800_000L);   // 50% do tempo sem combustível conhecido
        assertTrue(t.avgIsPartial());
        TripPresenter.MyTripView v = TripPresenter.myTrip(t);
        assertEquals("10,0*", v.avg);
        assertEquals(Mark.PARTIAL, v.avgMark);
        assertTrue(v.quality.contains("parcial"));
        assertFalse(v.quality.contains("completa"));
        assertEquals("Medido", v.fuelBasis);
        assertEquals("Parcial", v.coverageState);
        assertTrue(v.liters.endsWith("*"));
    }

    @Test public void estimatedStaysEstimatedEvenWhenFullyCovered() {
        MyTrip t = trip(4.6, 0, 0, 4.6, 0.47, true, 0, 3_600_000L);
        TripPresenter.MyTripView v = TripPresenter.myTrip(t);
        assertEquals("9,8~", v.avg);
        assertEquals(Mark.ESTIMATED, v.avgMark);
        assertTrue(v.estimated && !v.partial);
        assertTrue(v.quality.startsWith("estimada"));
        assertEquals("Estimado", v.fuelBasis);
        assertEquals("Completa", v.coverageState);
    }

    @Test public void mixedBasisIsSeparateFromCoverage() {
        MyTrip t = trip(10, 5, 0.5, 5, 0.5, true, 0, 3_600_000L);
        TripPresenter.MyTripView v = TripPresenter.myTrip(t);
        assertEquals("Medido + estimado", v.fuelBasis);
        assertEquals("Completa", v.coverageState);
    }

    @Test public void estimatedAndPartialCombine() {
        MyTrip t = trip(10, 0, 0, 5, 0.5, true, 0, 3_600_000L);   // 50% da distância
        TripPresenter.MyTripView v = TripPresenter.myTrip(t);
        assertEquals("10,0~*", v.avg);
        assertTrue(v.quality.contains("estimada") && v.quality.contains("parcial"));
    }

    @Test public void legacyIsNeverCompleteAndIsLabelled() {
        MyTrip t = trip(10, 10, 1, 0, 0, false, 0, 0);
        assertTrue(t.legacyFuel());
        TripPresenter.MyTripView v = TripPresenter.myTrip(t);
        assertEquals(Mark.LEGACY, v.avgMark);
        assertTrue(v.legacy);
        assertFalse(v.quality.contains("completa"));
        assertTrue(v.quality.contains("legado (cobertura desconhecida)"));
        assertEquals("cobertura 100% da distância", TripPresenter.coverage(t));
        assertEquals("Medido", v.fuelBasis);
        assertEquals("Desconhecida (legado)", v.coverageState);   // sem tempo: desconhecido
    }

    @Test public void unavailableAverage() {
        MyTrip t = trip(0.4, 0, 0, 0, 0, true, 0, 0);
        TripPresenter.MyTripView v = TripPresenter.myTrip(t);
        assertEquals("—", v.avg);
        assertEquals(Mark.UNAVAILABLE, v.avgMark);
        assertEquals("", v.avgUnit);
        assertEquals("Sem dado", v.fuelBasis);
        assertEquals("Desconhecida", v.coverageState);
        assertEquals("—", TripPresenter.avgText(null));
    }

    @Test public void oneTripSameIdAndNumbersEverywhere() {
        MyTrip t = trip(12.34, 12.34, 1.234, 0, 0, true, 0, 3_600_000L);
        TripPresenter.MyTripView v = TripPresenter.myTrip(t);
        assertEquals("t1", v.id);
        assertEquals("12,3 km", v.distance);
        assertEquals("1h00", v.duration);
        assertEquals("12,3 km · média 10,0 km/L · 1h00", v.summary());
        assertEquals(v.avg, TripPresenter.avgText(t));
        assertEquals(AaTripColumn.duration(t.durationMs()), v.duration);
    }

    @Test public void retainedSpeedNoteIsReady() {
        assertEquals("", TripPresenter.retainedNote(0));
        assertEquals(" · inclui 3 min de velocidade estimada", TripPresenter.retainedNote(180_000));
    }

    // ---- computador de bordo: vencido nunca omitido; Raise perdido não vira Minha viagem

    private static BoardModel canModel() {
        VehicleSnapshot c = new VehicleSnapshot();
        c.source = "nwd_can"; c.timestampMs = T0; c.speedKmh = 52f;
        BoardModel m = new BoardModel();
        m.update(T0, c);
        return m;
    }

    @Test public void staleReadingKeepsValueAndSaysVencido() {
        BoardModel m = canModel();
        m.update(T0 + 10_000);   // sem fontes: vencido
        TripPresenter.Cell c = TripPresenter.board(m.reading(Metric.SPEED), m.raise());
        assertEquals(Mark.STALE, c.mark);
        assertEquals("52 km/h", c.text());
        assertEquals("vencido há 10 s · CAN", c.tag);
        assertTrue(c.dim());
    }

    @Test public void obdDropKeepsValidCanOnTheColumn() {
        BoardModel m = canModel();   // só CAN: OBD ausente/caído
        TripPresenter.Cell c = TripPresenter.board(m.reading(Metric.SPEED), m.raise());
        assertEquals(Mark.OK, c.mark);
        assertEquals("52 km/h", c.text());
        assertEquals("CAN", c.tag);   // V6R-04: CAN ao vivo também nomeia a fonte no AA
    }

    @Test public void missingIsUnavailable() {
        BoardModel m = canModel();
        TripPresenter.Cell c = TripPresenter.board(m.reading(Metric.RPM), m.raise());
        assertEquals(Mark.UNAVAILABLE, c.mark);
        assertEquals("—", c.value);
        assertEquals("sem dado", c.tag);
    }

    @Test public void localTripIsLabelledLocalNotTripA() {
        BoardModel m = canModel();
        BoardModel.Reading r = m.reading(Metric.TRIP);
        String name = TripPresenter.boardName(r);
        assertFalse(name.contains("Trip A") && r.origin != BoardModel.Origin.RAISE);
        assertTrue(name.startsWith("Distância"));
    }

    // ---- AA-01

    @Test public void gateBlocksWithVisibleReasonAndNeverBlocksMinimize() {
        AaModeGate.Decision d = AaModeGate.check(AaMode.SPLIT, true, false);
        assertFalse(d.allowed);
        assertTrue(d.reason.contains("ré") && d.reason.contains("mantido"));
        assertFalse(AaModeGate.check(AaMode.FULL, false, true).allowed);
        assertTrue(AaModeGate.check(AaMode.FULL, false, true).reason.contains("chamada"));
        assertTrue(AaModeGate.check(AaMode.MINIMIZED, true, true).allowed);
        assertTrue(AaModeGate.check(AaMode.SPLIT, false, false).allowed);
        assertTrue(AaModeGate.stillBlocked(true, false));
        assertFalse(AaModeGate.stillBlocked(false, false));   // o motivo some; o pedido não é reaplicado
    }

    @Test public void prefAndCurrentModeAreDistinctInText() {
        assertEquals("Modo agora: dividido · próxima conexão: minimizado", AaModeGate.modeLine(AaMode.SPLIT, AaMode.MINIMIZED));
        assertEquals("conectado · dividido", AaHomeCard.stateLine(AaMode.SPLIT, "Bloqueado: x"));
        assertEquals("Bloqueado: x", AaHomeCard.noticeLine("Bloqueado: x"));
        assertEquals("conectado · minimizado", AaHomeCard.stateLine(AaMode.MINIMIZED, null));
    }

    @Test public void splitGeometry() {
        int[] w = br.os308.shell.projection.AaModeController.splitWidths(1024);
        assertEquals(1024, w[0] + w[1]);
        assertEquals(666, w[0]);
    }

    @Test public void debounceDoesNotFlickerInCruise() {
        LiveDebounce d = new LiveDebounce(2000, 1000);
        assertTrue(d.update(true, 0));
        assertTrue(d.update(false, 100));      // passou do limite de 3 s por um quadro
        assertTrue(d.update(false, 1500));
        assertTrue(d.update(true, 1600));      // voltou: sem piscar
        assertTrue(d.update(false, 2000));
        assertFalse(d.update(false, 4100));    // vencido de verdade
        assertFalse(d.update(true, 4200));     // volta só após 1 s contínuo
        assertTrue(d.update(true, 5300));
    }
}
