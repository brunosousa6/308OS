package br.os308.shell.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;

import org.junit.Test;

import br.os308.shell.vehicle.CalibrationLedger;
import br.os308.shell.vehicle.MyTrip;
import br.os308.shell.vehicle.TripStats;

/** UI01: o bloco DESDE A PARTIDA nunca mostra zero falso nem preço padrão; custo é "~" e a etiqueta diz a origem. */
public class SinceStartPresenterTest {
    private static final ArrayList<CalibrationLedger.Entry> NO_LEDGER = new ArrayList<>();

    /** Viagem v4 de 18,4 km em 32 min com 1,64 L (11,2 km/L) estimados pelo OBD, cobertura completa. */
    private static MyTrip trip(Double price) {
        MyTrip t = new MyTrip();
        t.calcVersion = MyTrip.CALC_VERSION;
        t.distKm = 18.4;
        t.movingMs = 28 * 60_000L;
        t.stoppedMs = 4 * 60_000L;
        t.obdFuelL = 1.64;
        t.obdFuelKm = 18.4;
        t.fuelKnownMs = 32 * 60_000L;
        t.fuelGapMs = 0;
        t.fuelGapKm = 0;
        if (price != null) {
            t.pricePerL = price;
            t.priceSrc = "usuario";
            t.pricedL = 1.64;
            t.pricedBrl = 1.64 * price;
        } else {
            t.pricedL = 0;
            t.pricedBrl = 0;
        }
        return t;
    }

    @Test public void semViagemNaoTemNumeroNenhum() {
        SinceStartPresenter.Model m = SinceStartPresenter.of(TripStats.current(null, 0, NO_LEDGER), false);
        assertFalse(m.available);
        assertEquals("—", m.avg);
        assertEquals("—", m.distance);
        assertEquals("—", m.cost);
        assertEquals("—", m.time);
        assertEquals("Sem viagem", m.source);
    }

    @Test public void viagemComPrecoMostraMediaDistanciaGastoTempo() {
        TripStats.Current c = TripStats.current(trip(7.10), 1500, NO_LEDGER);
        SinceStartPresenter.Model m = SinceStartPresenter.of(c, false);
        assertTrue(m.available);
        assertEquals("11,2", m.avg);
        assertEquals("km/L", m.avgUnit);
        assertEquals("18,4 km", m.distance);
        assertEquals("00:32", m.time);
        assertEquals("~R$ 11,64", m.cost.replace(" (parcial)", ""));   // 1,64 L x 7,10
        assertEquals("Estimado (OBD)", m.source);
        assertTrue(m.estimated);
        assertEquals("agora", m.fresh);
        assertTrue(m.footer, m.footer.startsWith("R$ 7,10/L · informado"));
        assertTrue("estimativa sem calibração: precisão não validada", m.footer.endsWith("precisão não validada"));
    }

    @Test public void l100ConfiguravelEquivaleAoKmPorLitro() {
        SinceStartPresenter.Model m = SinceStartPresenter.of(TripStats.current(trip(7.10), 0, NO_LEDGER), true);
        assertEquals("8,9", m.avg);   // 100 / 11,2
        assertEquals("L/100 km", m.avgUnit);
    }

    @Test public void semPrecoCustoEHifenENuncaPrecoPadrao() {
        SinceStartPresenter.Model m = SinceStartPresenter.of(TripStats.current(trip(null), 0, NO_LEDGER), false);
        assertEquals("—", m.cost);
        assertTrue(m.footer, m.footer.startsWith("Sem preço"));
        assertFalse(m.footer.contains("6,00"));
        assertEquals("11,2", m.avg);   // consumo não depende de preço
    }

    @Test public void semCombustivelNaoFabricaMediaNemCusto() {
        MyTrip t = new MyTrip();
        t.calcVersion = MyTrip.CALC_VERSION;
        t.distKm = 3.0;
        t.movingMs = 5 * 60_000L;
        SinceStartPresenter.Model m = SinceStartPresenter.of(TripStats.current(t, 0, NO_LEDGER), false);
        assertTrue(m.available);
        assertEquals("—", m.avg);
        assertEquals("—", m.cost);
        assertEquals("3,0 km", m.distance);
        assertEquals("Sem dado de combustível", m.source);
    }

    @Test public void marchaLentaSemKmMostraLitrosPorHoraNaoKmPorLitro() {
        MyTrip t = trip(7.10);
        t.distKm = 0;
        t.obdFuelKm = 0;
        SinceStartPresenter.Model m = SinceStartPresenter.of(TripStats.current(t, 0, NO_LEDGER), false);
        assertTrue(m.idle);
        assertEquals("Só marcha lenta", m.avgLabel);
        assertEquals("L/h", m.avgUnit);
        assertEquals("1,64 L / 32 min conhecidos = 3,1 L/h", "3,1", m.avg);
        assertEquals("1,64 L", m.liters);
        assertEquals("~R$ 11,64", m.cost.replace(" (parcial)", ""));
    }

    @Test public void marchaLentaSemLitrosPorHoraNaoInventaNumero() {
        MyTrip t = new MyTrip();
        t.calcVersion = MyTrip.CALC_VERSION;
        t.distKm = 0;
        SinceStartPresenter.Model m = SinceStartPresenter.of(TripStats.current(t, 0, NO_LEDGER), true);
        assertTrue(m.idle);
        assertEquals("—", m.avg);
        assertEquals("—", m.liters);
        assertEquals("L/h", m.avgUnit);
    }

    @Test public void viagemEmMovimentoMostraLitros() {
        SinceStartPresenter.Model m = SinceStartPresenter.of(TripStats.current(trip(7.10), 0, NO_LEDGER), false);
        assertFalse(m.idle);
        assertEquals("1,64 L", m.liters);
    }

    @Test public void frescorDesconhecidoEVencidoSaoExplicitos() {
        assertEquals("sem leitura recente", SinceStartPresenter.of(TripStats.current(trip(7.10), -1, NO_LEDGER), false).fresh);
        SinceStartPresenter.Model old = SinceStartPresenter.of(TripStats.current(trip(7.10), 45_000, NO_LEDGER), false);
        assertTrue(old.stale);
        assertEquals("desatualizado há 45 s", old.fresh);
        assertEquals("desatualizado há 3 min", SinceStartPresenter.of(TripStats.current(trip(7.10), 200_000, NO_LEDGER), false).fresh);
    }

    @Test public void relogioFormataHorasEMinutos() {
        assertEquals("00:00", SinceStartPresenter.clock(0));
        assertEquals("01:05", SinceStartPresenter.clock(65 * 60_000L));
        assertEquals("12:00", SinceStartPresenter.clock(12 * 3_600_000L));
    }
}
