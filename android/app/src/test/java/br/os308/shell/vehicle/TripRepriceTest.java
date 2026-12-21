package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Correção do custo das viagens que seguiram com o preço digitado depois de um abastecimento (dados no formato do campo de 21/12). */
public class TripRepriceTest {
    private static final long FUEL = 1_000_000L;
    private static final double NEW = 4.7899;

    private static MyTrip trip(String id, long start, double price, String src) {
        MyTrip t = new MyTrip();
        t.id = id; t.startMs = start; t.endMs = start + 1000; t.closed = true;
        t.calcVersion = MyTrip.CALC_VERSION;
        t.distKm = 5; t.obdFuelL = 1.0; t.obdFuelKm = 5; t.fuelKnownMs = 1000;
        t.pricePerL = price; t.priceSrc = src; t.pricedL = 1.0; t.pricedBrl = price;
        return t;
    }

    private static MemoryTripRepository repo() {
        MemoryTripRepository r = new MemoryTripRepository();
        r.commit(trip("antes", FUEL - 1, 6.65, "usuario"), null);
        r.commit(trip("a", FUEL + 1, 6.65, "usuario"), null);
        r.commit(trip("b", FUEL + 2, 6.65, "usuario"), null);
        r.commit(trip("ja", FUEL + 3, NEW, "abastecimento"), null);
        MyTrip mix = trip("misto", FUEL + 4, 6.0, "misto");
        mix.priceChanges = 1;
        r.commit(mix, null);
        MyTrip open = trip("aberta", FUEL + 5, 6.65, "usuario");
        open.closed = false;
        r.commit(open, null);
        return r;
    }

    @Test
    public void corrigeSoEncerradasDepoisDoAbastecimento() {
        MemoryTripRepository r = repo();
        TripReprice.Plan p = TripReprice.plan(r.listClosed(), FUEL, NEW);
        assertEquals(2, p.size());
        assertEquals(13.30, p.costBefore, 1e-6);
        assertEquals(2 * NEW, p.costAfter, 1e-6);
        assertEquals(2, TripReprice.commitAll(r, p.after));
        assertEquals(NEW, r.get("a").costCovered(), 1e-6);
        assertEquals(1.0, r.get("a").obdFuelL, 0);
        assertEquals(5.0, r.get("a").distKm, 0);
        assertEquals(6.65, r.get("antes").costCovered(), 1e-6);
        assertEquals(6.65, r.get("aberta").pricePerL, 0);
        assertEquals("repetir não acha mais nada", 0, TripReprice.plan(r.listClosed(), FUEL, NEW).size());
    }

    @Test
    public void desfazerDevolveOPrecoAnterior() {
        MemoryTripRepository r = repo();
        TripReprice.Plan p = TripReprice.plan(r.listClosed(), FUEL, NEW);
        String undo = TripReprice.encodeUndo(p, NEW);
        TripReprice.commitAll(r, p.after);
        r.delete("b");   // apagada depois: não ressuscita
        assertEquals(1, TripReprice.commitAll(r, TripReprice.planUndo(undo, r)));
        assertEquals(6.65, r.get("a").costCovered(), 1e-6);
        assertEquals("usuario", r.get("a").priceSrc);
        assertEquals(null, r.get("b"));
    }

    @Test
    public void entradaInvalidaNaoMudaNada() {
        MemoryTripRepository r = repo();
        assertEquals(0, TripReprice.plan(r.listClosed(), 0, NEW).size());
        assertEquals(0, TripReprice.plan(r.listClosed(), FUEL, 99).size());
        assertTrue(TripReprice.planUndo("", r).isEmpty());
        assertTrue(TripReprice.planUndo("x|a=1", r).isEmpty());
    }
}
