package br.os308.shell.screens;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

import br.os308.shell.vehicle.DailyEconomy;

public class TripCostWeekSummaryTest {
    private static DailyEconomy.Day day(int trips, double km, double l, Double cost) {
        DailyEconomy.Day d = new DailyEconomy.Day();
        d.trips = trips;
        d.tripsWithFuel = trips;
        d.km = km;
        d.liters = l;
        d.costKnownBrl = cost;
        return d;
    }

    private static DailyEconomy.Baseline base(double l100) {
        DailyEconomy.Baseline b = new DailyEconomy.Baseline();
        b.valid = true;
        b.l100 = l100;
        b.kmPerL = 100.0 / l100;
        return b;
    }

    @Test public void semViagensNaoInventaNumero() {
        List<DailyEconomy.Day> l = new ArrayList<>();
        for (int i = 0; i < 7; i++) l.add(new DailyEconomy.Day());
        TripCostModel.WeekSummary w = TripCostModel.weekSummary(l, null, DailyConsumptionModel.Unit.KMPL);
        assertEquals(TripCostModel.DASH, w.consumption);
        assertEquals(TripCostModel.DASH, w.cost);
        assertEquals("0", w.trips);
    }

    @Test public void consumoPonderadoNaoEMediaDeMedias() {
        List<DailyEconomy.Day> l = new ArrayList<>();
        l.add(day(1, 10, 2, 10.0));     // 5 km/L
        l.add(day(1, 90, 6, 30.0));     // 15 km/L
        TripCostModel.WeekSummary w = TripCostModel.weekSummary(l, base(10), DailyConsumptionModel.Unit.KMPL);
        assertEquals("12,5 km/L", w.consumption);   // 100 km / 8 L, nao (5+15)/2
        assertEquals("8,0 L/100 km".replace("8,0", "8,0"), TripCostModel.weekSummary(l, base(10), DailyConsumptionModel.Unit.L100).consumption);
        assertEquals("R$ 40,00", w.cost);
        assertFalse(w.costPartial);
    }

    @Test public void custoParcialTemAviso() {
        List<DailyEconomy.Day> l = new ArrayList<>();
        l.add(day(2, 40, 4, 20.0));
        DailyEconomy.Day d = day(1, 10, 1, null);
        d.tripsWithoutPrice = 1;
        l.add(d);
        TripCostModel.WeekSummary w = TripCostModel.weekSummary(l, base(10), DailyConsumptionModel.Unit.KMPL);
        assertTrue(w.costPartial);
        assertTrue(w.cost.startsWith("≥ R$ 20"));
        assertTrue(w.costSub.startsWith("PARCIAL"));
    }

    @Test public void marchaLentaContaLitrosMasNaoConsumo() {
        List<DailyEconomy.Day> l = new ArrayList<>();
        l.add(day(1, 50, 5, null));
        l.add(day(1, 0, 0.5, null));   // so marcha lenta
        TripCostModel.WeekSummary w = TripCostModel.weekSummary(l, null, DailyConsumptionModel.Unit.KMPL);
        assertEquals("10,0 km/L", w.consumption);
        assertEquals("5,50 L", w.liters);
    }

    @Test public void tendenciaSemReferenciaNaoComparaNada() {
        List<DailyEconomy.Day> l = new ArrayList<>();
        l.add(day(1, 50, 5, null));
        DailyEconomy.Baseline b = new DailyEconomy.Baseline();
        b.reason = "poucas viagens";
        assertTrue(TripCostModel.weekSummary(l, b, DailyConsumptionModel.Unit.KMPL).trend.startsWith("Sem referência semanal: poucas viagens"));
        assertTrue(TripCostModel.weekSummary(l, base(10), DailyConsumptionModel.Unit.KMPL).trend.contains("em linha"));
        assertTrue(TripCostModel.weekSummary(l, base(12), DailyConsumptionModel.Unit.KMPL).trend.contains("menor"));
        assertTrue(TripCostModel.weekSummary(l, base(8), DailyConsumptionModel.Unit.KMPL).trend.contains("maior"));
    }
}
