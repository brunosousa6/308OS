package br.os308.shell.screens;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

import org.junit.Test;

import br.os308.shell.vehicle.DailyEconomy;

public class DailyConsumptionModelTest {
    private static final TimeZone TZ = TimeZone.getTimeZone("America/Sao_Paulo");

    /** Hoje = 2026-12-10 (quinta). D-6..D = 04..10/12. Dia D-4 (06/12, domingo) sem viagem, como a fixture semana_eco_sintetica. */
    private static List<DailyEconomy.Day> week() {
        List<DailyEconomy.Day> l = new ArrayList<>();
        for (int i = 6; i >= 0; i--) {
            Calendar c = Calendar.getInstance(TZ);
            c.clear();
            c.set(2026, Calendar.DECEMBER, 10 - i, 0, 0, 0);
            DailyEconomy.Day d = new DailyEconomy.Day();
            d.dayStartMs = c.getTimeInMillis();
            d.today = i == 0;
            if (i != 4) {
                d.trips = 2;
                d.tripsWithFuel = 2;
                d.km = 20;
                d.liters = 2;
                d.l100 = 10.0;
                d.kmPerL = 10.0;
                d.coverage = 0.95;
                d.sourceLabel = "Estimado";
                d.costKnownBrl = 12.5;
            }
            l.add(d);
        }
        return l;
    }

    private static DailyEconomy.Baseline base(double l100) {
        DailyEconomy.Baseline b = new DailyEconomy.Baseline();
        b.valid = true;
        b.l100 = l100;
        b.kmPerL = 100.0 / l100;
        return b;
    }

    @Test public void sevenPositionsAndGapIsNaNNeverZero() {
        DailyConsumptionModel m = DailyConsumptionModel.build(week(), base(10.0583), DailyConsumptionModel.Unit.L100, TZ);
        assertEquals(7, m.bars.length);
        assertFalse(m.bars[2].hasBar());                       // D-4
        assertTrue(Float.isNaN(m.bars[2].value));
        assertEquals("sem viagem", m.bars[2].sub);
        assertTrue(m.bars[2].detail.startsWith("dom 06/12: sem viagem"));
        assertEquals("", m.bars[2].valueText);
        assertTrue(m.bars[1].hasBar());
        assertEquals(10f, m.bars[1].value, 1e-4);
        assertEquals("dom 6", m.bars[2].label);
        assertEquals("qui 10", m.bars[6].label);
    }

    @Test public void todayMarkedPartial() {
        DailyConsumptionModel m = DailyConsumptionModel.build(week(), null, DailyConsumptionModel.Unit.L100, TZ);
        assertTrue(m.bars[6].today);
        assertEquals("hoje parcial", m.bars[6].tag);
        assertTrue(m.bars[6].detail.contains("hoje, parcial"));
        assertEquals("", m.bars[5].tag);
    }

    @Test public void unitIsDisplayTransformOnly() {
        List<DailyEconomy.Day> w = week();
        w.get(0).l100 = 8.0;
        w.get(0).kmPerL = null;                                 // só L/100: km/L = 100 / L100
        DailyConsumptionModel l = DailyConsumptionModel.build(w, base(10.0583), DailyConsumptionModel.Unit.L100, TZ);
        DailyConsumptionModel k = DailyConsumptionModel.build(w, base(10.0583), DailyConsumptionModel.Unit.KMPL, TZ);
        assertEquals(8f, l.bars[0].value, 1e-4);
        assertEquals(12.5f, k.bars[0].value, 1e-4);
        assertEquals("12,5", k.bars[0].valueText);
        assertEquals(100f / 10.0583f, k.refValue, 1e-3);       // linha na mesma transformação
        assertTrue(k.refText.startsWith("Média 7 dias: 9,9 km/L"));
        assertTrue(l.refText.startsWith("Média 7 dias: 10,1 L/100 km"));
        // mesmas lacunas nas duas unidades
        for (int i = 0; i < 7; i++) assertEquals(l.bars[i].hasBar(), k.bars[i].hasBar());
        assertEquals("Menor L/100 km é melhor", l.legend);
        assertEquals("Maior km/L é melhor", k.legend);
    }

    @Test public void noReferenceWithoutValidBaseline() {
        DailyEconomy.Baseline b = new DailyEconomy.Baseline();
        b.valid = false;
        b.reason = "menos de 3 viagens";
        DailyConsumptionModel m = DailyConsumptionModel.build(week(), b, DailyConsumptionModel.Unit.KMPL, TZ);
        assertFalse(m.hasRef);
        assertTrue(Float.isNaN(m.refValue));
        assertEquals("Sem referência semanal: menos de 3 viagens", m.refText);
        assertFalse(DailyConsumptionModel.build(week(), null, DailyConsumptionModel.Unit.KMPL, TZ).hasRef);
        // baseline "válida" sem número também não inventa linha
        DailyEconomy.Baseline v = new DailyEconomy.Baseline();
        v.valid = true;
        assertFalse(DailyConsumptionModel.build(week(), v, DailyConsumptionModel.Unit.L100, TZ).hasRef);
    }

    @Test public void missingPricesAndPartialCostText() {
        List<DailyEconomy.Day> w = week();
        w.get(1).costKnownBrl = null;
        w.get(3).costPartial = true;
        w.get(3).tripsWithoutPrice = 1;
        w.get(3).costKnownBrl = 6.0;
        DailyConsumptionModel m = DailyConsumptionModel.build(w, null, DailyConsumptionModel.Unit.L100, TZ);
        assertTrue(m.bars[1].detail.contains("custo sem preço"));
        assertFalse(m.bars[1].detail.contains("R$ 0"));
        assertTrue(m.bars[3].detail.contains("custo conhecido parcial R$ 6,00 (1 viagem sem preço)"));
        assertTrue(m.bars[0].detail.contains("custo conhecido R$ 12,50"));
        assertTrue(m.bars[0].detail.contains("20,0 km, 2,00 L, 2 viagens com combustível, cobertura 95%, origem Estimado"));
    }

    @Test public void tripsWithoutValidBarExplainReason() {
        List<DailyEconomy.Day> w = week();
        DailyEconomy.Day d = w.get(5);
        d.l100 = null;
        d.kmPerL = null;
        d.tripsWithFuel = 0;                                   // viagens sem combustível válido
        DailyConsumptionModel m = DailyConsumptionModel.build(w, null, DailyConsumptionModel.Unit.L100, TZ);
        assertFalse(m.bars[5].hasBar());
        assertEquals("sem combustível", m.bars[5].sub);
        d.tripsWithFuel = 1;                                   // só marcha lenta: sem km coberto
        m = DailyConsumptionModel.build(w, null, DailyConsumptionModel.Unit.L100, TZ);
        assertEquals("sem km coberto", m.bars[5].sub);
    }

    @Test public void nanAndNonPositiveValuesAreGaps() {
        List<DailyEconomy.Day> w = week();
        w.get(0).l100 = Double.NaN;
        w.get(1).l100 = 0.0;
        w.get(1).kmPerL = 0.0;
        DailyConsumptionModel m = DailyConsumptionModel.build(w, null, DailyConsumptionModel.Unit.KMPL, TZ);
        assertFalse(m.bars[0].hasBar());
        assertFalse(m.bars[1].hasBar());
    }

    @Test public void axisCoversBarsAndReference() {
        DailyConsumptionModel m = DailyConsumptionModel.build(week(), base(15.0), DailyConsumptionModel.Unit.L100, TZ);
        assertEquals(15f * 1.2f, m.axisMax, 1e-4);              // referência acima das barras
        DailyConsumptionModel e = DailyConsumptionModel.build((List<DailyEconomy.Day>) null, null, DailyConsumptionModel.Unit.L100, TZ);
        assertEquals(1f, e.axisMax, 0f);
        assertFalse(e.anyBar);
        assertEquals(7, e.bars.length);
        assertEquals("dia sem dado", e.bars[0].detail);
    }

    @Test public void shortListPadsAtFrontAndLongListKeepsLast7() {
        List<DailyEconomy.Day> w = week();
        DailyConsumptionModel s = DailyConsumptionModel.build(w.subList(4, 7), null, DailyConsumptionModel.Unit.L100, TZ);
        assertFalse(s.bars[3].hasBar());
        assertTrue(s.bars[4].hasBar());
        assertEquals("qui 10", s.bars[6].label);
        List<DailyEconomy.Day> longer = new ArrayList<>(w);
        longer.add(0, new DailyEconomy.Day());
        assertEquals("qui 10", DailyConsumptionModel.build(longer, null, DailyConsumptionModel.Unit.L100, TZ).bars[6].label);
    }

    @Test public void summaryAndKeyReflectContentAndAreStable() {
        DailyConsumptionModel a = DailyConsumptionModel.build(week(), base(10.0), DailyConsumptionModel.Unit.L100, TZ);
        DailyConsumptionModel b = DailyConsumptionModel.build(week(), base(10.0), DailyConsumptionModel.Unit.L100, TZ);
        assertEquals(a.key, b.key);                              // dados idênticos: o gráfico não redesenha
        assertNotEquals(a.key, DailyConsumptionModel.build(week(), base(10.0), DailyConsumptionModel.Unit.KMPL, TZ).key);
        assertTrue(a.summary.contains("Menor L/100 km é melhor"));
        assertTrue(a.summary.contains("dom 06/12: sem viagem"));
    }

    @Test public void geometryHitAndHeights() {
        // 1024 dp a 160 dpi: 7 colunas de ~145 px, muito acima de 48 dp
        float left = 6, right = 1018;
        assertTrue((right - left) / 7 >= 48);
        assertEquals(-1, DailyConsumptionModel.slotAt(5.9f, left, right, 7));
        assertEquals(0, DailyConsumptionModel.slotAt(6f, left, right, 7));
        assertEquals(3, DailyConsumptionModel.slotAt(512f, left, right, 7));
        assertEquals(6, DailyConsumptionModel.slotAt(1017.9f, left, right, 7));
        assertEquals(-1, DailyConsumptionModel.slotAt(1018f, left, right, 7));
        assertEquals(-1, DailyConsumptionModel.slotAt(10f, 10f, 10f, 7));
        assertEquals(0f, DailyConsumptionModel.barHeight(Float.NaN, 10f, 100f), 0f);
        assertEquals(50f, DailyConsumptionModel.barHeight(5f, 10f, 100f), 1e-4);
        assertEquals(100f, DailyConsumptionModel.barHeight(50f, 10f, 100f), 0f);   // limitada ao plot
        assertEquals(0f, DailyConsumptionModel.barHeight(-1f, 10f, 100f), 0f);
    }
}
