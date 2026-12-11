package br.os308.shell.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;

import org.junit.After;
import org.junit.Test;

import br.os308.shell.vehicle.CalibrationLedger;
import br.os308.shell.vehicle.DemoTripState;
import br.os308.shell.vehicle.EcoWeekly;
import br.os308.shell.vehicle.TripNowPresenter;
import br.os308.shell.vehicle.TripNowUiModel;
import br.os308.shell.vehicle.TripStats;
import br.os308.shell.widget.AaMediaUi;

/** Cockpit V3 (menu de demonstração): os cenários produzem o estado ECO/viagem pretendido pela regra REAL (mundo simulado) e tudo é SIMULADO. */
public class DemoScenariosTest {
    private static final long NOW = 1_800_000_000_000L;
    private static final ArrayList<CalibrationLedger.Entry> NO_LEDGER = new ArrayList<>();

    @After public void tearDown() {
        DemoTripState.clear();
        DemoState.clear();
    }

    private static TripNowUiModel model(DemoScenarios.Plan p) {
        TripStats.Current c = TripStats.current(p.trip, 1_000L, NO_LEDGER);
        return TripNowPresenter.of(c, EcoWeekly.evaluate(c, p.week, true), null, true);
    }

    private static EcoWeekly.State eco(String id) {
        DemoScenarios.Plan p = DemoScenarios.plan(id, null, NOW);
        TripStats.Current c = TripStats.current(p.trip, 1_000L, NO_LEDGER);
        return EcoWeekly.evaluate(c, p.week, true).state;
    }

    @Test public void ecoMelhorNormalPiorNaRegraReal() {
        assertEquals(EcoWeekly.State.MELHOR, eco(DemoScenarios.ECO_BEST));
        assertEquals(EcoWeekly.State.NA_REFERENCIA, eco(DemoScenarios.ECO_NORMAL));
        assertEquals(EcoWeekly.State.PIOR, eco(DemoScenarios.ECO_WORST));
        assertEquals("8,4% melhor", model(DemoScenarios.plan(DemoScenarios.ECO_BEST, null, NOW)).eco);
    }

    @Test public void referenciaESempreSimulada() {
        for (String id : new String[] {DemoScenarios.ECO_BEST, DemoScenarios.TRIP_RUNNING, DemoScenarios.TRIP_NOPRICE, DemoScenarios.SPLIT}) {
            DemoScenarios.Plan p = DemoScenarios.plan(id, null, NOW);
            assertTrue(id, p.week.simulated);
            assertTrue(id, p.week.valid());
            assertTrue(id, p.trip.simulated);
        }
    }

    @Test public void viagemComPrecoTemCustoESemPrecoNao() {
        TripNowUiModel with = model(DemoScenarios.plan(DemoScenarios.TRIP_RUNNING, null, NOW));
        TripNowUiModel without = model(DemoScenarios.plan(DemoScenarios.TRIP_NOPRICE, null, NOW));
        assertEquals("00:42", with.duration);
        assertEquals("18,4", with.km);
        assertNotNull(with.cost);
        assertTrue(with.cost, with.cost.startsWith("R$"));
        assertNull(without.cost);
    }

    @Test public void midiaSimuladaEVelocidadesViaComandos() {
        DemoScenarios.Plan art = DemoScenarios.plan(DemoScenarios.AA_ART, "/x/aa_art/a.png", NOW);
        assertTrue(art.media.simulated);
        assertEquals(AaMediaUi.State.PLAYING, art.media.state);
        assertEquals("/x/aa_art/a.png", art.media.artPath);
        assertNull(DemoScenarios.plan(DemoScenarios.AA_NOART, "/x/aa_art/a.png", NOW).media.artPath);
        assertEquals(AaMediaUi.State.PAUSED, DemoScenarios.plan(DemoScenarios.PAUSED, null, NOW).media.state);
        assertEquals(AaMediaUi.State.DISCONNECTED, DemoScenarios.plan(DemoScenarios.NO_AA, null, NOW).media.state);
        assertTrue(DemoScenarios.plan(DemoScenarios.SPEED187, null, NOW).sim.contains("speed=187"));
        assertTrue(DemoScenarios.plan(DemoScenarios.SPEED0, null, NOW).sim.contains("speed=0"));
        assertTrue(DemoScenarios.plan(DemoScenarios.STALE, null, NOW).sim.contains("stale=1"));
        assertEquals("auto", DemoScenarios.plan(DemoScenarios.SPLIT, null, NOW).openScreen);
    }

    @Test public void todosOsIdsTemPlanoERotulo() {
        for (String id : DemoScenarios.ALL) {
            assertNotNull(id, DemoScenarios.plan(id, null, NOW));
            assertFalse(id, DemoScenarios.label(id).equals(id));
        }
        assertNull(DemoScenarios.plan("nao_existe", null, NOW));
    }

    @Test public void camadasSaoIndependentesELimparZeraTudo() {
        DemoScenarios.applyMemory(DemoScenarios.plan(DemoScenarios.PLAYING, "/x/aa_art/a.png", NOW));
        DemoScenarios.applyMemory(DemoScenarios.plan(DemoScenarios.LIGHT, null, NOW));
        DemoScenarios.applyMemory(DemoScenarios.plan(DemoScenarios.TRIP_RUNNING, null, NOW));
        assertNotNull(DemoState.media());          // a mídia sobrevive aos outros botões
        assertTrue(DemoState.lightMotion());
        assertNotNull(DemoTripState.openTrip());
        assertNotNull(DemoTripState.weekRef());
        assertTrue(DemoState.active());
        DemoScenarios.applyMemory(DemoScenarios.plan(DemoScenarios.CLEAR, null, NOW));
        assertNull(DemoState.media());
        assertFalse(DemoState.lightMotion());
        assertFalse(DemoState.active());
        assertFalse(DemoTripState.active());
    }

    @Test public void referenciaNaoSimuladaERecusada() {
        DemoTripState.set(null, br.os308.shell.vehicle.DailyEconomy.WeekRef.fromTotals(3, 30, 3, NOW - 1000, NOW, false));
        assertNull(DemoTripState.weekRef());
    }
}
