package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import java.util.List;

import org.junit.Test;

/** Histórico de viagens: filtros, ausência de combustível = null (nunca 0), persistência e texto inválido. */
public class TripHistoryTest {
    private static final long T0 = 1_700_000_000_000L, MIN = 60_000L;

    private static TripHistory.Entry e(int n, double km, Double fuelL, Double fuelKm, Double price) {
        long st = T0 + n * 3_600_000L;
        return new TripHistory.Entry(st, st + 30 * MIN, 25 * MIN, km, fuelL, fuelKm, price, TripHistory.SRC_CAN);
    }

    @Test public void viagemNormalEhGravadaEPersiste() {
        MapStore s = new MapStore();
        TripHistory h = new TripHistory(s);
        assertEquals(TripHistory.AddResult.OK, h.add(e(0, 20, 2.0, 20.0, 5.5), false));
        assertEquals(1, h.size());
        TripHistory h2 = new TripHistory(s);   // outro processo: lê das Prefs
        assertEquals(1, h2.size());
        TripHistory.Entry x = h2.entries().get(0);
        assertEquals(20.0, x.km, 0.0);
        assertEquals(2.0, x.fuelL, 0.0);
        assertEquals(5.5, x.pricePerL, 0.0);
        assertEquals(TripHistory.SRC_CAN, x.distSrc);
    }

    @Test public void simuladaNuncaEhGravada() {
        MapStore s = new MapStore();
        TripHistory h = new TripHistory(s);
        assertEquals(TripHistory.AddResult.SIMULATED, h.add(e(0, 20, null, null, null), true));
        assertEquals(0, h.size());
        assertFalse(s.m.containsKey(TripHistory.KEY));
    }

    @Test public void curtaInvalidaEDuplicadaSaoRecusadas() {
        TripHistory h = new TripHistory(new MapStore());
        assertEquals(TripHistory.AddResult.TOO_SHORT, h.add(e(0, 0.3, null, null, null), false));
        long st = T0;
        assertEquals(TripHistory.AddResult.TOO_SHORT, h.add(new TripHistory.Entry(st, st + 5 * MIN, 30_000, 5, null, null, null, "can"), false));
        assertEquals(TripHistory.AddResult.INVALID, h.add(new TripHistory.Entry(st, st - 1, 70_000, 5, null, null, null, "can"), false));
        assertEquals(TripHistory.AddResult.INVALID, h.add(e(0, 5, 1.0, null, null), false));   // litros sem cobertura
        assertEquals(TripHistory.AddResult.INVALID, h.add(e(0, 5, 1.0, 9.0, null), false));    // cobertura > distância
        assertEquals(TripHistory.AddResult.INVALID, h.add(e(0, 5, null, null, 99.0), false));  // preço fora da faixa
        assertEquals(TripHistory.AddResult.OK, h.add(e(1, 5, null, null, null), false));
        assertEquals(TripHistory.AddResult.DUPLICATE, h.add(e(1, 5, null, null, null), false));
        assertEquals(1, h.size());
    }

    @Test public void semCombustivelNaoViraZero() {
        TripHistory.Entry x = e(0, 20, null, null, null);
        assertNull(x.avgKmPerL());
        assertNull(x.liters());
        assertNull(x.cost());
        assertNull(x.coverage());
    }

    @Test public void coberturaParcialOcultaLitrosECusto() {
        TripHistory.Entry x = e(0, 20, 1.0, 10.0, 5.0);   // 50% de cobertura
        assertEquals(0.5, x.coverage(), 1e-9);
        assertNull(x.liters());
        assertNull(x.cost());
        assertNotNull(x.avgKmPerL());                      // consumo dos trechos medidos segue válido
        TripHistory.Entry y = e(0, 20, 2.0, 20.0, 5.0);
        assertEquals(2.0, y.liters(), 0.0);
        assertEquals(10.0, y.cost(), 1e-9);
        assertEquals(10.0, y.avgKmPerL(), 0.01);
    }

    @Test public void semPrecoSemCusto() {
        assertNull(e(0, 20, 2.0, 20.0, null).cost());
        assertEquals(12.0, e(0, 20, 2.0, 20.0, null).withPrice(6.0).cost(), 1e-9);
    }

    @Test public void limiteDeEntradasDescartaAMaisAntiga() {
        TripHistory h = new TripHistory(new MapStore());
        for (int i = 0; i < TripHistory.MAX_ENTRIES + 5; i++) h.add(e(i, 5, null, null, null), false);
        assertEquals(TripHistory.MAX_ENTRIES, h.size());
        assertEquals(T0 + 5 * 3_600_000L, h.entries().get(0).startMs);
        assertEquals(T0 + (TripHistory.MAX_ENTRIES + 4) * 3_600_000L, h.recent().get(0).startMs);
    }

    @Test public void textoInvalidoEhIgnoradoSemExcecao() {
        String ok = "1," + T0 + "," + (T0 + 30 * MIN) + "," + (25 * MIN) + ",20.0,-,-,-,can\n";
        String bad = "lixo\n1,a,b,c,d,e,f,g,h\n1," + T0 + ",5,5,5,-,-,-,can\n1,1,2,3\n\n,,,,\n"
                + "1," + T0 + "," + (T0 + MIN) + "," + MIN + ",NaN,-,-,-,can\n";
        List<TripHistory.Entry> l = TripHistory.parse(bad + ok);
        assertEquals(1, l.size());
        assertEquals(20.0, l.get(0).km, 0.0);
        assertTrue(TripHistory.parse(null).isEmpty());
        assertTrue(TripHistory.parse("").isEmpty());
        MapStore s = new MapStore();
        s.putString(TripHistory.KEY, bad);
        assertEquals(0, new TripHistory(s).size());
    }

    @Test public void clearApagaEPersiste() {
        MapStore s = new MapStore();
        TripHistory h = new TripHistory(s);
        h.add(e(0, 5, null, null, null), false);
        h.clear();
        assertEquals(0, h.size());
        assertEquals(0, new TripHistory(s).size());
    }

    @Test public void velocidadeMediaEMaisRecentePrimeiro() {
        TripHistory h = new TripHistory(new MapStore());
        h.add(e(0, 15, null, null, null), false);
        h.add(e(1, 15, null, null, null), false);
        assertEquals(30.0, h.recent().get(0).avgSpeedKmh(), 1e-6);   // 15 km em 30 min
        assertTrue(h.recent().get(0).startMs > h.recent().get(1).startMs);
    }
}
