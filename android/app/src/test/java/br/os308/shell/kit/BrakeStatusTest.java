package br.os308.shell.kit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.kit.BrakeStatus.History;
import br.os308.shell.kit.BrakeStatus.Item;
import br.os308.shell.kit.BrakeStatus.State;

public class BrakeStatusTest {
    private static final Boolean Y = true, N = false, U = null;

    private static final class Memory implements History.Persistence {
        String text;
        int saves;
        @Override public String load() { return text; }
        @Override public void save(String t) { text = t; saves++; }
    }

    private static BrakeStatus real(Boolean abs, Boolean te, Boolean td) {
        return BrakeStatus.of(abs, te, td, N, N, false);
    }

    /** Mesmos campos do cenário "abs" de tools/kit_sim.py. */
    private static KitStore absScenario() {
        KitStore store = new KitStore(true);
        store.allow("can", "a1b2c3");
        assertEquals(KitStore.Result.ACCEPTED, store.accept("{\"v\":4,\"sim\":true,\"no\":\"can\",\"id\":\"a1b2c3\",\"boot\":1,\"seq\":1,"
                + "\"s\":{\"abs_falha\":1,\"sensor_roda_te\":1,\"sensor_roda_td\":0,\"fluido_freio\":0,\"pastilha\":0}}", "", 1000));
        return store;
    }

    @Test public void absScenarioMarksRearLeftAsSimulated() {
        BrakeStatus b = BrakeStatus.read(absScenario(), 1100);
        assertEquals(State.DEFEITO, b.state(Item.ABS));
        assertEquals(State.DEFEITO, b.state(Item.SENSOR_TE));
        assertEquals(State.OK, b.state(Item.SENSOR_TD));
        assertTrue(b.simulated);
        assertTrue(b.message().contains("traseira esquerda"));
    }

    @Test public void noDataNeverBecomesOk() {
        for (BrakeStatus b : new BrakeStatus[]{BrakeStatus.read(null, 0), BrakeStatus.read(new KitStore(true), 0),
                BrakeStatus.read(absScenario(), 60_000)}) {
            for (Item i : Item.values()) assertEquals(State.SEM_DADO, b.state(i));
            assertFalse(b.simulated);
            assertTrue(b.message().startsWith("Sem dado"));
        }
    }

    @Test public void notRearOnlyWithBothRearExplicitlyOk() {
        assertEquals(BrakeStatus.NOT_REAR, real(Y, N, N).message());
        assertNotEquals(BrakeStatus.NOT_REAR, real(Y, U, N).message());
        assertNotEquals(BrakeStatus.NOT_REAR, real(Y, N, U).message());
        assertNotEquals(BrakeStatus.NOT_REAR, real(U, N, N).message());
        assertTrue(real(U, N, N).message().contains("sem dado"));
    }

    @Test public void neverNamesAFrontWheel() {
        Boolean[] v = {Y, N, U};
        for (Boolean a : v) for (Boolean l : v) for (Boolean r : v) {
            String m = real(a, l, r).message().toLowerCase();
            assertFalse(m, m.contains("dianteir"));
        }
    }

    @Test public void countsTripsEpisodesAndTime() {
        Memory mem = new Memory();
        History h = new History(mem);
        h.observe(real(Y, Y, N), 1_000_000, 0);
        h.observe(real(Y, Y, N), 1_001_000, 1000);
        h.observe(real(U, U, N), 1_002_000, 2000);      // lacuna: não soma nem abre ocorrência
        h.observe(real(Y, Y, N), 1_003_000, 3000);
        h.observe(real(Y, Y, N), 1_100_000, 100_000);   // salto maior que o passo: não soma
        History.Record r = h.record(Item.SENSOR_TE);
        assertEquals(1000, r.activeMs);
        assertEquals(1, r.episodes);
        assertEquals(1, r.faultTrips);
        assertEquals(1, r.seenTrips);
        h.observe(real(N, N, N), 1_101_000, 101_000);
        h.observe(real(Y, Y, N), 1_102_000, 102_000);
        assertEquals(2, r.episodes);
        assertEquals(1, r.faultTrips);

        History again = new History(mem);               // reinício do app na mesma viagem
        again.observe(real(Y, Y, N), 1_110_000, 5);
        assertEquals(1, again.record(Item.SENSOR_TE).faultTrips);
        assertEquals(2, again.record(Item.SENSOR_TE).episodes);
        again.observe(real(N, N, N), 2_000_000, 900_000);   // outra viagem, sem defeito
        assertEquals(1, again.record(Item.SENSOR_TE).faultTrips);
        assertEquals(2, again.record(Item.SENSOR_TE).seenTrips);
        assertTrue(again.describe().contains("1 de 2 viagens"));
        assertTrue(again.describe().contains("cabo ou conector"));
        assertFalse(again.describe().contains("Sensor traseiro direito"));
    }

    @Test public void clockJumpIsNotANewTrip() {
        History h = new History(new Memory());
        h.observe(real(Y, Y, N), 1_000_000, 0);
        h.observe(real(Y, Y, N), 1_766_500_000_000L, 1000);
        History.Record r = h.record(Item.SENSOR_TE);
        assertEquals(1, r.seenTrips);
        assertEquals(1, r.faultTrips);
        assertEquals(1000, r.activeMs);
    }

    @Test public void doesNotWriteEverySecond() {
        Memory mem = new Memory();
        History h = new History(mem);
        for (int i = 0; i < 30; i++) h.observe(real(N, N, N), 1_000_000 + i * 1000, i * 1000);
        assertEquals(1, mem.saves);
    }

    @Test public void simulatedAndEmptyNeverRecorded() {
        Memory mem = new Memory();
        History h = new History(mem);
        h.observe(BrakeStatus.read(absScenario(), 1100), 1000, 1100);
        h.observe(BrakeStatus.read(null, 0), 2000, 2000);
        assertEquals(0, mem.saves);
        assertEquals("Nenhum defeito registrado.", h.describe());
    }

    @Test public void corruptTextStartsEmpty() {
        Memory mem = new Memory();
        mem.text = "v1;3;abc;ABS,1";
        assertEquals("Nenhum defeito registrado.", new History(mem).describe());
    }
}
