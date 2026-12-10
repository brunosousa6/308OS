package br.os308.shell.screens;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

import org.junit.Test;

import br.os308.shell.vehicle.CalibrationLedger;
import br.os308.shell.vehicle.MyTrip;
import br.os308.shell.vehicle.TripCsv;
import br.os308.shell.vehicle.TripStats;

/** Lógica de apresentação da tela "Viagens e Custos": pt-BR, lacunas, ordenação, cartões, detalhe e CSV (spec 14). */
public class TripCostModelTest {
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");
    private static final List<CalibrationLedger.Entry> LEDGER = new ArrayList<>();

    private static long at(int day, int hour) {
        Calendar c = Calendar.getInstance(UTC);
        c.clear();
        c.set(2026, Calendar.DECEMBER, day, hour, 0, 0);
        return c.getTimeInMillis();
    }

    private static final long NOW = at(10, 12);

    private static MyTrip trip(String id, long start, double km, double liters, Double price) {
        MyTrip t = new MyTrip();
        t.id = id;
        t.startMs = start;
        t.endMs = start + 1_800_000L;
        t.closed = true;
        t.calcVersion = MyTrip.CALC_VERSION;
        t.quality = MyTrip.QUALITY_V2;
        t.distKm = km;
        t.movingMs = km > 0 ? 1_200_000L : 0;
        t.stoppedMs = 600_000L;
        t.obdFuelL = liters;
        t.obdFuelKm = km;
        t.fuelKnownMs = 1_800_000L;
        t.fuelGapMs = 0;
        t.fuelGapKm = 0;
        t.pricedL = price == null ? 0 : liters;
        t.pricedBrl = price == null ? 0 : liters * price;
        t.pricePerL = price;
        t.priceSrc = price == null ? "" : "usuario";
        return t;
    }

    private static List<MyTrip> sample() {
        List<MyTrip> l = new ArrayList<>();
        l.add(trip("a", at(10, 8), 10, 1.0, 6.0));     // 10 km/L, R$ 6,00
        l.add(trip("b", at(9, 8), 20, 2.5, null));     // 8 km/L, sem preço
        l.add(trip("c", at(8, 8), 0, 0.3, 6.0));       // marcha lenta, 0 km
        l.add(trip("d", at(5, 8), 5, 0.5, 6.0));       // 10 km/L, R$ 3,00 (4 dias antes de hoje... dia 5)
        return l;
    }

    private static TripStats.Aggregate agg(TripStats.Window w) {
        return TripStats.aggregate(sample(), w, NOW, UTC, LEDGER);
    }

    @Test public void formatacaoPtBr() {
        assertEquals("12,3", TripCostModel.km(12.34));
        assertEquals("0,02", TripCostModel.km(0.02));
        assertEquals("—", TripCostModel.km(null));
        assertEquals("1.234,5", TripCostModel.km(1234.5));
        assertEquals("~R$ 7,20", TripCostModel.brl(7.2, true));
        assertEquals("R$ 7,20", TripCostModel.brl(7.2, false));
        assertEquals("—", TripCostModel.brl(null, true));
        assertEquals("~R$ 0,60/km", TripCostModel.brlPerKm(0.6, true));
        assertEquals("—", TripCostModel.kmPerL(null));
        assertEquals("10,0", TripCostModel.kmPerL(10.0));
        assertEquals("45 min", TripCostModel.duration(45 * 60_000L));
        assertEquals("2 h 05 min", TripCostModel.duration(125 * 60_000L));
    }

    @Test public void coberturaNuncaCemPorCento() {
        assertEquals("completa", TripCostModel.coverage(1.0));
        assertEquals("completa", TripCostModel.coverage(0.996));
        assertEquals("87%", TripCostModel.coverage(0.87));
        assertEquals("—", TripCostModel.coverage(-1));
        for (TripStats.Confidence c : TripStats.Confidence.values()) assertFalse(TripCostModel.confidenceLabel(c).contains("100"));
    }

    @Test public void marchaLentaMostraTracoSemDividirPorZero() {
        TripStats.Aggregate a = agg(TripStats.Window.ALL);
        TripCostModel.Row idle = null;
        for (TripCostModel.Row r : TripCostModel.rows(sample(), a)) if (r.trip.id.equals("c")) idle = r;
        assertTrue(idle.pt.idleOnly);
        assertEquals("—", idle.kmPerLText());
        assertEquals("0,00", idle.kmText());
        assertEquals("—", idle.costPerKmText());
        String d = TripCostModel.detail(idle, LEDGER, UTC).get(1);
        assertTrue(d, d.contains("— km/L (só marcha lenta"));
    }

    @Test public void custoSemPrecoEhTraco() {
        List<TripCostModel.Row> rows = TripCostModel.rows(sample(), agg(TripStats.Window.ALL));
        for (TripCostModel.Row r : rows) {
            if (r.trip.id.equals("b")) { assertEquals("—", r.costText()); assertNull(r.pt.costBrl); }
            if (r.trip.id.equals("a")) assertEquals("~R$ 6,00", r.costText());   // estimado (OBD), não medido
        }
    }

    @Test public void ordenacaoNulosSempreNoFim() {
        List<TripCostModel.Row> rows = TripCostModel.rows(sample(), agg(TripStats.Window.ALL));
        for (boolean desc : new boolean[] {true, false}) {
            List<TripCostModel.Row> s = TripCostModel.sorted(rows, TripCostModel.SortKey.KM_PER_L, desc);
            assertEquals(4, s.size());
            assertNull(s.get(3).pt.kmPerL);   // marcha lenta (km/L nulo) por último
            assertTrue(s.get(0).pt.kmPerL != null && s.get(1).pt.kmPerL != null && s.get(2).pt.kmPerL != null);
            List<TripCostModel.Row> c = TripCostModel.sorted(rows, TripCostModel.SortKey.COST, desc);
            assertNull(c.get(3).pt.costBrl);   // só "b" sem preço, sempre por último
            assertTrue(c.get(0).pt.costBrl != null && c.get(2).pt.costBrl != null);
            assertEquals(desc ? "a" : "c", c.get(0).trip.id);
        }
        List<TripCostModel.Row> byDate = TripCostModel.sorted(rows, TripCostModel.SortKey.DATE, true);
        assertEquals("a", byDate.get(0).trip.id);
        assertEquals("d", byDate.get(3).trip.id);
        assertEquals("d", TripCostModel.sorted(rows, TripCostModel.SortKey.DATE, false).get(0).trip.id);
        assertEquals("b", TripCostModel.sorted(rows, TripCostModel.SortKey.KM, true).get(0).trip.id);
        // empate em km/L (a e d: 10,0): a mais recente primeiro
        List<TripCostModel.Row> kml = TripCostModel.sorted(rows, TripCostModel.SortKey.KM_PER_L, true);
        assertEquals("a", kml.get(0).trip.id);
        assertEquals("d", kml.get(1).trip.id);
    }

    @Test public void cartoesComOrigemEConfianca() {
        TripStats.Aggregate a = agg(TripStats.Window.ALL);
        List<TripCostModel.Card> c = TripCostModel.cards(a, TripCostModel.rows(sample(), a));
        assertEquals(5, c.size());
        assertEquals("35,0 km", c.get(0).value);
        assertEquals("4,30 L", c.get(1).value);
        assertTrue(c.get(1).sub, c.get(1).sub.contains("Estimado"));
        assertTrue(c.get(2).value, c.get(2).value.startsWith("~R$ "));   // custo estimado, só das viagens com preço
        assertTrue(c.get(2).sub, c.get(2).sub.contains("não inclui 1 viagem sem custo"));
        assertTrue(c.get(4).sub, c.get(4).sub.contains("confiança baixa"));
        for (TripCostModel.Card k : c) assertFalse(k.label + "/" + k.sub, (k.value + k.sub).contains("100%"));
    }

    @Test public void semViagensTudoTraco() {
        TripStats.Aggregate a = TripStats.aggregate(new ArrayList<MyTrip>(), TripStats.Window.TODAY, NOW, UTC, LEDGER);
        List<TripCostModel.Card> c = TripCostModel.cards(a, new ArrayList<TripCostModel.Row>());
        for (TripCostModel.Card k : c) assertEquals(k.label, "—", k.value);
        assertFalse(TripCostModel.kmPerLChart(a, UTC).hasData());
        assertFalse(TripCostModel.kmPerDayChart(a, NOW, UTC).hasData());
    }

    @Test public void semPrecoCustoTracoNoCartao() {
        List<MyTrip> l = new ArrayList<>();
        l.add(trip("x", at(10, 8), 10, 1.0, null));
        TripStats.Aggregate a = TripStats.aggregate(l, TripStats.Window.ALL, NOW, UTC, LEDGER);
        List<TripCostModel.Card> c = TripCostModel.cards(a, TripCostModel.rows(l, a));
        assertEquals("—", c.get(2).value);
        assertEquals("—", c.get(3).value);
    }

    @Test public void serieKmPorLitroLacunaNaoZero() {
        TripCostModel.ChartSpec s = TripCostModel.kmPerLChart(agg(TripStats.Window.ALL), UTC);
        assertEquals(4, s.length());
        assertEquals(3, s.series.length);
        // ordem cronológica: d, c(marcha lenta), b, a
        assertEquals(10f, s.series[0][0], 1e-3);
        assertTrue(Float.isNaN(s.series[0][1]));
        assertEquals(8f, s.series[0][2], 1e-3);
        assertTrue(s.hasData());
        assertEquals("05/12", s.firstLabel);
        assertEquals("10/12", s.lastLabel);
    }

    @Test public void serieCustoPorViagemLacunaSemPreco() {
        TripCostModel.ChartSpec s = TripCostModel.costChart(agg(TripStats.Window.ALL), UTC);
        assertEquals(3f, s.series[0][0], 1e-3);        // d
        assertTrue(Float.isNaN(s.series[0][2]));        // b sem preço
        assertEquals(6f, s.series[0][3], 1e-3);        // a
        TripCostModel.ChartSpec pk = TripCostModel.costPerKmChart(agg(TripStats.Window.ALL), UTC);
        assertTrue(Float.isNaN(pk.series[0][1]));       // marcha lenta
        assertEquals(0.6f, pk.series[0][0], 1e-3);
    }

    @Test public void kmPorDiaDensoComLacunas() {
        TripCostModel.ChartSpec s = TripCostModel.kmPerDayChart(agg(TripStats.Window.ALL), NOW, UTC);
        assertEquals(6, s.length());                   // dias 5..10
        assertEquals(5f, s.series[0][0], 1e-3);        // dia 5
        assertTrue(Float.isNaN(s.series[0][1]));        // dia 6 sem viagem: lacuna, não 0 km
        assertTrue(Float.isNaN(s.series[0][2]));
        assertEquals(0f, s.series[0][3], 1e-3);        // dia 8: houve viagem (marcha lenta) com 0 km
        assertEquals(20f, s.series[0][4], 1e-3);
        assertEquals(10f, s.series[0][5], 1e-3);
        TripCostModel.ChartSpec w7 = TripCostModel.kmPerDayChart(agg(TripStats.Window.DAYS_7), NOW, UTC);
        assertEquals(7, w7.length());                  // janela cheia: dias 4..10
        assertTrue(Float.isNaN(w7.series[0][0]));
    }

    @Test public void agregadosPorPeriodoCronologicosEPeriodoPorJanela() {
        assertEquals("dia", TripCostModel.bucketName(TripStats.Window.TODAY));
        assertEquals("dia", TripCostModel.bucketName(TripStats.Window.DAYS_7));
        assertEquals("semana", TripCostModel.bucketName(TripStats.Window.DAYS_30));
        assertEquals("mês", TripCostModel.bucketName(TripStats.Window.ALL));
        TripCostModel.ChartSpec d = TripCostModel.litersByPeriodChart(agg(TripStats.Window.DAYS_7));
        assertEquals(4, d.length());                    // dias 5, 8, 9, 10 (só os que têm viagens)
        assertEquals(0.5f, d.series[0][0], 1e-3);       // o mais antigo primeiro
        assertEquals(1.0f, d.series[0][3], 1e-3);
        TripCostModel.ChartSpec cost = TripCostModel.costByPeriodChart(agg(TripStats.Window.DAYS_7));
        assertEquals(3f, cost.series[0][0], 1e-3);
        assertTrue(Float.isNaN(cost.series[0][2]));     // dia 9: só a viagem sem preço
        TripCostModel.ChartSpec m = TripCostModel.litersByPeriodChart(agg(TripStats.Window.ALL));
        assertEquals(1, m.length());
        assertEquals(4.3f, m.series[0][0], 1e-3);
    }

    @Test public void detalheTemOrigemPrecoCoberturaEParametros() {
        MyTrip t = trip("a", at(10, 8), 10, 1.0, 6.0);
        t.fuelParams = "ve=0.82;calib=3";
        List<MyTrip> l = new ArrayList<>();
        l.add(t);
        TripStats.Aggregate a = TripStats.aggregate(l, TripStats.Window.ALL, NOW, UTC, LEDGER);
        List<String> d = TripCostModel.detail(TripCostModel.rows(l, a).get(0), LEDGER, UTC);
        String all = String.join("\n", d);
        assertTrue(all, all.contains("Início 10/12/2026 08:00"));
        assertTrue(all, all.contains("Duração 30 min"));
        assertTrue(all, all.contains("10,0 km/L"));
        assertTrue(all, all.contains("~R$ 6,00"));
        assertTrue(all, all.contains("R$ 6,00/L (definido por você)"));
        assertTrue(all, all.contains("Estimado (OBD)"));
        assertTrue(all, all.contains("precisão não validada"));
        assertTrue(all, all.contains("calib=3"));
        assertTrue(all, all.contains("calibração validada: não"));
        assertFalse(all, all.contains("100%"));
    }

    @Test public void csvReaproveitaTripCsvSemAlterarFormato() {
        TripStats.Aggregate a = agg(TripStats.Window.ALL);
        List<MyTrip> ex = TripCostModel.exportTrips(TripCostModel.rows(sample(), a));
        assertEquals("a", ex.get(0).id);                // mais recente primeiro
        String csv = TripCsv.build(ex, UTC);
        assertTrue(csv.startsWith(TripCsv.HEADER + "\r\n"));
        assertEquals(5, csv.split("\r\n").length);
        assertEquals("viagens_custos_30d_20261210_120000.csv", TripCostModel.csvName(TripStats.Window.DAYS_30, NOW, UTC));
        assertEquals("viagens_custos_tudo_20261210_120000.csv", TripCostModel.csvName(TripStats.Window.ALL, NOW, UTC));
    }

    @Test public void simuladoNuncaSomaAoReal() {
        List<MyTrip> l = sample();
        MyTrip s = trip("sim", at(10, 9), 50, 5, 6.0);
        s.simulated = true;
        l.add(s);
        TripStats.Aggregate a = TripStats.aggregate(l, TripStats.Window.ALL, NOW, UTC, LEDGER);
        assertEquals(4, a.trips);
        assertEquals(35.0, a.km, 1e-6);
        assertEquals(4, TripCostModel.rows(l, a).size());
        assertTrue(TripCostModel.SIM_EMPTY.contains("não é gravado nem somado"));
    }
}
