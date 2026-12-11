package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;

import org.junit.Test;

import br.os308.shell.vehicle.BoardModel.Kind;
import br.os308.shell.vehicle.BoardModel.Metric;
import br.os308.shell.vehicle.BoardModel.Origin;
import br.os308.shell.vehicle.BoardModel.Reading;
import br.os308.shell.vehicle.BoardModel.State;

/** Cockpit V3 (etapa 4): "Minha viagem agora" pt-BR; sem dado = "—", custo só com preço, ECO curto pela mesma referência da Home. */
public class TripNowPresenterTest {
    private static final ArrayList<CalibrationLedger.Entry> NO_LEDGER = new ArrayList<>();
    private static final long T0 = 1_800_000_000_000L;

    /** 18,4 km em 42 min com 1,64 L estimados (11,22 km/L), cobertura completa. */
    private static MyTrip trip(Double price, double pricedL) {
        MyTrip t = new MyTrip();
        t.calcVersion = MyTrip.CALC_VERSION;
        t.distKm = 18.4;
        t.movingMs = 36 * 60_000L;
        t.stoppedMs = 6 * 60_000L;
        t.obdFuelL = 1.64;
        t.obdFuelKm = 18.4;
        t.fuelKnownMs = 42 * 60_000L;
        t.fuelGapMs = 0;
        t.fuelGapKm = 0;
        if (price != null) {
            t.pricePerL = price;
            t.priceSrc = "usuario";
            t.pricedL = pricedL;
            t.pricedBrl = pricedL * price;
        }
        return t;
    }

    private static DailyEconomy.WeekRef ref(double kmPerL) {
        return DailyEconomy.WeekRef.fromTotals(5, 100 * kmPerL, 100, T0 - 7 * 86_400_000L, T0, false);
    }

    private static TripNowUiModel model(MyTrip t, DailyEconomy.WeekRef ref, long age, boolean sim) {
        TripStats.Current c = TripStats.current(t, age, NO_LEDGER);
        return TripNowPresenter.of(c, EcoWeekly.evaluate(c, ref, sim), null, sim);
    }

    @Test public void ecoMelhor() {
        TripNowUiModel m = model(trip(7.10, 1.64), ref(10.0), 1000, false);
        assertTrue(m.available);
        assertEquals("11,2", m.kmPerL);
        assertEquals("km/L", m.consumptionUnit);
        assertEquals("18,4", m.km);
        assertEquals("00:42", m.duration);
        assertEquals("12,2% melhor", m.eco);
        assertEquals("estimativa sem calibração: tom neutro (nunca verde)", "neutral", m.ecoTone);
    }

    @Test public void ecoNaMedia() {
        assertEquals("Na sua média", model(trip(7.10, 1.64), ref(11.2), 1000, false).eco);
    }

    @Test public void ecoPior() {
        TripNowUiModel m = model(trip(7.10, 1.64), ref(14.0), 1000, false);
        assertEquals("19,9% pior", m.eco);
    }

    @Test public void ecoSemHistoricoFormandoMedia() {
        assertEquals("Formando sua média", model(trip(7.10, 1.64), null, 1000, false).eco);
    }

    @Test public void ecoAguardandoMostraMotivoReal() {
        MyTrip t = trip(7.10, 1.64);
        t.distKm = 0.05;
        t.obdFuelKm = 0.05;
        t.movingMs = 60_000L;
        t.stoppedMs = 0;
        assertEquals("Aguardando 2 km", model(t, ref(10.0), 1000, false).eco);
        MyTrip u = trip(7.10, 1.64);
        u.distKm = 0.7;
        u.obdFuelKm = 0.7;
        u.movingMs = 60_000L;
        u.stoppedMs = 0;
        assertEquals("Aguardando 1,3 km", model(u, ref(10.0), 1000, false).eco);
    }

    @Test public void kmCurtoInteiroOuUmaCasa() {
        assertEquals("2 km", TripNowPresenter.km(2.0));
        assertEquals("2 km", TripNowPresenter.km(1.97));
        assertEquals("1,3 km", TripNowPresenter.km(1.3));
        assertEquals("1,9 km", TripNowPresenter.km(1.94));
    }

    @Test public void ecoPorEstadoNaoPeloSinalDoDelta() {
        // histerese pode manter NA_REFERENCIA com delta de 3,8%: o texto segue o estado exibido
        EcoWeekly.Result r = new EcoWeekly.Result(EcoWeekly.State.NA_REFERENCIA, 3.8, 11.0, 10.6, 5, "");
        assertEquals("Na sua média", TripNowPresenter.ecoText(r));
        assertEquals("—", TripNowPresenter.ecoText(null));
    }

    @Test public void comPrecoMostraCustoSemTilde() {
        TripNowUiModel m = model(trip(7.10, 1.64), ref(10.0), 1000, false);
        assertEquals("R$ 11,64", m.cost);   // 1,64 L x 7,10
        assertFalse(m.costPartial);
    }

    @Test public void semPrecoCustoENullELitrosEstimadosMarcados() {
        TripNowUiModel m = model(trip(null, 0), ref(10.0), 1000, false);
        assertNull(m.cost);
        assertEquals("1,6", m.liters);
        assertTrue("estimado pelo OBD: a UI mostra ~", m.litersEstimated);
        assertEquals("11,2", m.kmPerL);   // consumo não depende de preço
    }

    @Test public void custoParcialMarcado() {
        MyTrip t = trip(7.10, 1.64);
        t.fuelGapMs = 10 * 60_000L;   // 10 min sem combustível conhecido: cobertura incompleta, mas todos os litros contabilizados têm preço
        TripNowUiModel m = model(t, ref(10.0), 1000, false);
        assertEquals("R$ 11,64", m.cost);
        assertTrue(m.costPartial);
    }

    @Test public void semViagemTudoHifenENuncaZero() {
        TripNowUiModel m = TripNowPresenter.of(TripStats.current(null, -1, NO_LEDGER), null, null, false);
        assertFalse(m.available);
        assertEquals("—", m.kmPerL);
        assertEquals("—", m.km);
        assertEquals("—", m.liters);
        assertEquals("—", m.duration);
        assertNull(m.cost);
        assertNull(m.range);
        assertEquals("Sem viagem", m.eco);
        assertEquals(m.kmPerL, TripNowPresenter.of(null, null, null, false).kmPerL);
    }

    @Test public void simuladoNuncaViraReal() {
        TripNowUiModel m = model(trip(7.10, 1.64), ref(10.0), 1000, true);
        assertTrue(m.simulated);
        assertEquals("SIMULADO", m.source);
        assertEquals("referência real x viagem simulada: sem comparação", "Simulado: sem comparação", m.eco);
        assertEquals("SIMULADO", TripNowPresenter.of(null, null, null, true).source);
    }

    @Test public void autonomiaAusenteEPresente() {
        TripStats.Current c = TripStats.current(trip(7.10, 1.64), 1000, NO_LEDGER);
        assertNull(TripNowPresenter.of(c, null, RangePresenter.of(null), false).range);   // sem leitura: nunca "0 km"
        assertNull(TripNowPresenter.of(c, null, null, false).range);
        RangePresenter live = RangePresenter.of(new Reading(Metric.RANGE, 115.0, Origin.RAISE, Kind.CAN, false, State.LIVE, 0, null, null));
        assertEquals("115 km", TripNowPresenter.of(c, null, live, false).range);
        RangePresenter held = RangePresenter.of(new Reading(Metric.RANGE, 115.0, Origin.RAISE, Kind.CAN, false, State.STALE, 8 * 60_000L, null, null));
        assertEquals("115 km · há 8 min", TripNowPresenter.of(c, null, held, false).range);
    }

    @Test public void obdDesconectadoMantemNumerosEMarcaVencido() {
        TripNowUiModel m = model(trip(7.10, 1.64), ref(10.0), 45_000, false);
        assertTrue(m.stale);
        assertEquals("11,2", m.kmPerL);   // não vira 0 nem "—": só atenua
        assertEquals("1,6", m.liters);
        TripNowUiModel none = model(trip(7.10, 1.64), ref(10.0), -1, false);
        assertTrue("sem leitura = frescor desconhecido = vencido", none.stale);
    }

    @Test public void marchaLentaMostraLitrosPorHora() {
        MyTrip t = trip(7.10, 1.64);
        t.distKm = 0;
        t.obdFuelKm = 0;
        TripNowUiModel m = model(t, ref(10.0), 1000, false);
        assertTrue(m.idle);
        assertEquals("L/h", m.consumptionUnit);
        assertEquals("2,3", m.kmPerL);   // 1,64 L / 42 min conhecidos
        assertEquals("Parado: 2,3 L/h", m.eco);
    }

    @Test public void reconexaoOuViagemIniciadaAntesDaConexaoDaOMesmoModelo() {
        // o presenter não guarda estado: remontar a coluna (conexão AA tardia, reconexão) com a mesma viagem não duplica nem altera nada
        MyTrip t = trip(7.10, 1.64);
        TripNowUiModel a = model(t, ref(10.0), 1000, false), b = model(t, ref(10.0), 1000, false);
        assertEquals(a.kmPerL, b.kmPerL);
        assertEquals(a.km, b.km);
        assertEquals(a.liters, b.liters);
        assertEquals(a.duration, b.duration);
        assertEquals(a.cost, b.cost);
        assertEquals(a.eco, b.eco);
    }

    @Test public void viagemEncerradaDuranteAaVoltaAoEstadoSemViagem() {
        TripNowUiModel open = model(trip(7.10, 1.64), ref(10.0), 1000, false);
        assertTrue(open.available);
        TripNowUiModel closed = model(null, ref(10.0), 1000, false);
        assertFalse(closed.available);
        assertEquals("—", closed.km);
        assertEquals("Sem viagem", closed.eco);
    }

    @Test public void constanteDoContratoDeOnzeArgumentosSegueValendo() {
        TripNowUiModel m = new TripNowUiModel(true, "8,9", "32,4", "3,6", true, "00:42", "R$ 21,50", "8,4% melhor", "115 km", "Carro · estimado", false);
        assertEquals("km/L", m.consumptionUnit);
        assertFalse(m.idle);
        assertEquals("neutral", m.ecoTone);
    }

    @Test public void fonteUnicaMontaModeloSemBancoELimpaNaTrocaDeMundo() {
        TripNowSource src = new TripNowSource(Runnable::run);
        MemoryTripRepository repo = new MemoryTripRepository();
        TripNowUiModel a = src.model(trip(7.10, 1.64), 1000, null, repo, null, false, T0);
        assertEquals("11,2", a.kmPerL);
        assertEquals("histórico vazio: sem referência", "Formando sua média", a.eco);
        TripNowUiModel s = src.model(trip(7.10, 1.64), 1000, null, repo, null, true, T0);
        assertTrue(s.simulated);
        assertEquals("SIMULADO", s.source);
        assertTrue(src.lastCurrent().available);
        assertEquals("sem repositório: sem referência, sem exceção", "Formando sua média",
                new TripNowSource(Runnable::run).model(trip(null, 0), 1000, null, null, null, false, T0).eco);
    }
}
