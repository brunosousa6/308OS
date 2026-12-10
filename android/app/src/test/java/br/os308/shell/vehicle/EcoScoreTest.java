package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

import br.os308.shell.vehicle.EcoScore.State;

public class EcoScoreTest {
    private static final EcoPolicy P = EcoPolicy.DEFAULT;
    private static final long NOW = EcoTestData.at(EcoTestData.UTC, 2026, 12, 10, 12, 0);

    private static DailyEconomy.Baseline fixtureBaseline() {
        return DailyEconomy.build(EcoTestData.fixtureWeek(EcoTestData.UTC, 2026, 12, 10), NOW, EcoTestData.UTC, EcoTestData.ledger(), P).baseline;
    }

    private static EcoScore.Result eval(TripStats.Current c, DailyEconomy.Baseline b) {
        return EcoScore.evaluate(c, 600_000L, 0.95, b, P);
    }

    // ---- fixture: 9,50 / 10,40 / 11,10 contra 10,0583

    @Test public void fixtureStates() {
        DailyEconomy.Baseline b = fixtureBaseline();
        EcoScore.Result eco = eval(EcoTestData.okCur(9.5), b);
        assertEquals(State.ECO_PLUS, eco.state);
        assertEquals(-5.550952775476392, eco.deltaPct, 1e-9);
        assertEquals(10.058333333333334, eco.referenceL100, 1e-9);
        assertEquals("5,6% abaixo da sua média", eco.reason);
        EcoScore.Result normal = eval(EcoTestData.okCur(10.4), b);
        assertEquals(State.NORMAL, normal.state);
        assertEquals(3.396851698425851, normal.deltaPct, 1e-9);
        assertEquals("Dentro da sua média (±5%)", normal.reason);
        EcoScore.Result alto = eval(EcoTestData.okCur(11.1), b);
        assertEquals(State.ALTO_CONSUMO, alto.state);
        assertEquals(10.356255178127594, alto.deltaPct, 1e-9);
        assertEquals("10,4% acima da sua média", alto.reason);
        assertEquals(TripStats.Confidence.MEDIUM, alto.confidence);
    }

    @Test public void boundaryAtExactlyFivePercent() {
        DailyEconomy.Baseline b = fixtureBaseline();
        double r = b.l100;
        assertEquals(State.ECO_PLUS, eval(EcoTestData.okCur(r * 0.949), b).state);    // delta < -5 %
        assertEquals(State.NORMAL, eval(EcoTestData.okCur(r * 0.951), b).state);
        assertEquals(State.NORMAL, eval(EcoTestData.okCur(r * 1.049), b).state);      // -5 < delta <= +5
        assertEquals(State.ALTO_CONSUMO, eval(EcoTestData.okCur(r * 1.051), b).state);
    }

    @Test public void sameStatesWhenUserViewsKmPerL() {
        DailyEconomy.Baseline b = fixtureBaseline();
        for (double l100 : new double[]{9.5, 10.4, 11.1}) {
            TripStats.Current c = EcoTestData.okCur(l100);
            double deltaFromKmL = (b.kmPerL / c.kmPerL - 1.0) * 100.0;   // mesma comparação vista em km/L
            assertEquals(eval(c, b).deltaPct, deltaFromKmL, 1e-9);
        }
    }

    // ---- sem referência / comparabilidade

    @Test public void noHistory_semReferencia_neverGreen() {
        DailyEconomy.Baseline none = DailyEconomy.build(new ArrayList<MyTrip>(), NOW, EcoTestData.UTC, EcoTestData.ledger(), P).baseline;
        EcoScore.Result r = eval(EcoTestData.okCur(9.0), none);
        assertEquals(State.SEM_REFERENCIA, r.state);
        assertNull(r.deltaPct);
        assertNull(r.referenceL100);
        assertTrue(r.reason, r.reason.contains("histórico"));
        assertEquals(State.SEM_REFERENCIA, eval(EcoTestData.okCur(9.0), null).state);
    }

    @Test public void insufficientBaseline_semReferenciaWithReason() {
        List<MyTrip> two = new ArrayList<>(EcoTestData.fixtureWeek(EcoTestData.UTC, 2026, 12, 10).subList(0, 2));
        DailyEconomy.Baseline b = DailyEconomy.build(two, NOW, EcoTestData.UTC, EcoTestData.ledger(), P).baseline;
        EcoScore.Result r = eval(EcoTestData.okCur(9.0), b);
        assertEquals(State.SEM_REFERENCIA, r.state);
        assertTrue(r.reason, r.reason.contains("2 de 3"));
    }

    @Test public void differentSourceOrCalibration_semReferencia() {
        DailyEconomy.Baseline b = fixtureBaseline();   // estimado + calibrado
        TripStats.Current uncal = EcoTestData.cur(9.0, 10, false, false, MyTrip.FuelBasis.ESTIMATED, false, TripStats.Confidence.LOW, 0.95);
        assertEquals(State.SEM_REFERENCIA, eval(uncal, b).state);
        TripStats.Current oem = EcoTestData.cur(9.0, 10, false, false, MyTrip.FuelBasis.MEASURED, true, TripStats.Confidence.MEDIUM, 0.95);
        assertEquals(State.SEM_REFERENCIA, eval(oem, b).state);
    }

    // ---- viagem atual insuficiente

    @Test public void currentTooShortOrIncomplete_aguardandoDados_neverGreen() {
        DailyEconomy.Baseline b = fixtureBaseline();
        TripStats.Current shortKm = EcoTestData.cur(9.0, 2.9, false, false, MyTrip.FuelBasis.ESTIMATED, true, TripStats.Confidence.MEDIUM, 1.0);
        assertEquals(State.AGUARDANDO_DADOS, eval(shortKm, b).state);
        assertEquals(State.AGUARDANDO_DADOS, EcoScore.evaluate(EcoTestData.okCur(9.0), 4 * 60_000L, 0.95, b, P).state);   // < 5 min
        assertEquals(State.AGUARDANDO_DADOS, EcoScore.evaluate(EcoTestData.okCur(9.0), 600_000L, 0.65, b, P).state);      // cobertura < 70 %
        TripStats.Current lowTime = EcoTestData.cur(9.0, 10, false, false, MyTrip.FuelBasis.ESTIMATED, true, TripStats.Confidence.MEDIUM, 0.60);
        assertEquals(State.AGUARDANDO_DADOS, EcoScore.evaluate(lowTime, 600_000L, 0.95, b, P).state);
        TripStats.Current stale = EcoTestData.cur(9.0, 10, true, false, MyTrip.FuelBasis.ESTIMATED, true, TripStats.Confidence.MEDIUM, 0.95);
        assertEquals(State.AGUARDANDO_DADOS, eval(stale, b).state);
        TripStats.Current none = EcoTestData.cur(9.0, 10, false, false, MyTrip.FuelBasis.ESTIMATED, true, TripStats.Confidence.NONE, 0.95);
        assertEquals(State.AGUARDANDO_DADOS, eval(none, b).state);
        assertEquals(State.AGUARDANDO_DADOS, EcoScore.evaluate(null, 0, 0, b, P).state);
        assertEquals(State.AGUARDANDO_DADOS, EcoScore.evaluate(EcoTestData.okCur(9.0), 600_000L, Double.NaN, b, P).state);
    }

    @Test public void idleOnly_aguardandoDistancia() {
        DailyEconomy.Baseline b = fixtureBaseline();
        TripStats.Current idle = EcoTestData.cur(9.0, 0.0, false, true, MyTrip.FuelBasis.ESTIMATED, true, TripStats.Confidence.MEDIUM, 1.0);
        EcoScore.Result r = eval(idle, b);
        assertEquals(State.AGUARDANDO_DISTANCIA, r.state);
        assertNull(r.deltaPct);
    }

    // ---- histerese de exibição

    private static EcoScore.Result raw(double deltaPct) {
        State s = deltaPct <= -5 ? State.ECO_PLUS : deltaPct > 5 ? State.ALTO_CONSUMO : State.NORMAL;
        return new EcoScore.Result(s, deltaPct, "x", 10.0, TripStats.Confidence.MEDIUM, 1000);
    }

    private static EcoScore.Result waiting() {
        return new EcoScore.Result(State.AGUARDANDO_DADOS, null, "Aguardando dados da viagem", null, TripStats.Confidence.NONE, 1000);
    }

    @Test public void display_firstSampleShownAtOnce() {
        EcoScore.Display d = new EcoScore.Display();
        assertEquals(State.NORMAL, d.update(raw(0), 0).state);
    }

    @Test public void display_enterNeedsTwoStableSamplesAndTwentySeconds() {
        EcoScore.Display d = new EcoScore.Display();
        d.update(raw(0), 0);
        assertEquals(State.NORMAL, d.update(raw(-5.2), 1_000).state);     // 1ª amostra
        assertEquals(State.NORMAL, d.update(raw(-5.2), 2_000).state);     // 2ª, mas < 20 s
        assertEquals(State.NORMAL, d.update(raw(-5.2), 19_999).state);
        assertEquals(State.ECO_PLUS, d.update(raw(-5.2), 20_000).state);  // estável e >= 20 s
    }

    @Test public void display_singleNoisySampleIsDiscarded() {
        EcoScore.Display d = new EcoScore.Display();
        d.update(raw(0), 0);
        d.update(raw(-6.0), 21_000);
        d.update(raw(0.0), 22_000);          // zera a contagem
        assertEquals(State.NORMAL, d.update(raw(-6.0), 43_000).state);   // de novo 1ª amostra
    }

    @Test public void display_exitOnlyBelowThreePercent_noFlickerAroundFive() {
        EcoScore.Display d = new EcoScore.Display();
        d.update(raw(-6.0), 0);                                           // ECO_PLUS desde o início
        long t = 20_000;
        double[] wobble = {-4.9, -5.1, -4.0, -3.5, -4.8, -3.01, -5.0};
        for (double dv : wobble) {
            assertEquals("delta " + dv, State.ECO_PLUS, d.update(raw(dv), t).state);
            t += 5_000;
        }
        // cruza -3 e mantém: 2 amostras estáveis -> NORMAL
        assertEquals(State.ECO_PLUS, d.update(raw(-2.9), t).state);
        assertEquals(State.NORMAL, d.update(raw(-2.9), t + 1_000).state);
    }

    @Test public void display_altoSymmetric() {
        EcoScore.Display d = new EcoScore.Display();
        d.update(raw(6.0), 0);
        assertEquals(State.ALTO_CONSUMO, d.update(raw(3.5), 30_000).state);   // acima de +3: segura
        assertEquals(State.ALTO_CONSUMO, d.update(raw(3.5), 31_000).state);
        d.update(raw(2.0), 32_000);
        assertEquals(State.NORMAL, d.update(raw(2.0), 33_000).state);
    }

    @Test public void display_atMostOneStateChangePerTwentySeconds() {
        EcoScore.Display d = new EcoScore.Display();
        d.update(raw(0), 0);
        d.update(raw(-6), 20_000);
        EcoScore.Result r = d.update(raw(-6), 21_000);     // troca em t=21 s
        assertEquals(State.ECO_PLUS, r.state);
        // tenta ir a ALTO em seguida: amostras estáveis, mas a menos de 20 s da última troca
        assertEquals(State.ECO_PLUS, d.update(raw(8), 22_000).state);
        assertEquals(State.ECO_PLUS, d.update(raw(8), 40_999).state);
        assertEquals(State.ALTO_CONSUMO, d.update(raw(8), 41_000).state);
    }

    @Test public void display_numberRefreshesOnlyEveryTwentySeconds() {
        EcoScore.Display d = new EcoScore.Display();
        EcoScore.Result a = d.update(raw(-6.0), 0);
        assertSame(a, d.update(raw(-6.5), 5_000));
        EcoScore.Result b = d.update(raw(-6.5), 20_000);
        assertEquals(-6.5, b.deltaPct, 1e-9);
        assertEquals(State.ECO_PLUS, b.state);
    }

    @Test public void display_heldEcoPlusKeepsConsistentText() {
        EcoScore.Display d = new EcoScore.Display();
        d.update(raw(-6.0), 0);
        EcoScore.Result r = d.update(raw(-4.0), 20_000);   // entre -5 e -3: continua ECO+, texto coerente com o número
        assertEquals(State.ECO_PLUS, r.state);
        assertEquals("4,0% abaixo da sua média", r.reason);
    }

    @Test public void display_lostDataClearsGreenImmediately_andRecoveryIsDebounced() {
        EcoScore.Display d = new EcoScore.Display();
        d.update(raw(-6.0), 0);
        EcoScore.Result w = d.update(waiting(), 1_000);    // perda de dado: nunca fica verde antigo
        assertEquals(State.AGUARDANDO_DADOS, w.state);
        assertNull(w.deltaPct);
        assertEquals(State.AGUARDANDO_DADOS, d.update(raw(-6.0), 2_000).state);   // volta: precisa 2 amostras e 20 s
        assertEquals(State.AGUARDANDO_DADOS, d.update(raw(-6.0), 3_000).state);
        assertEquals(State.ECO_PLUS, d.update(raw(-6.0), 21_000).state);
    }

    @Test public void display_restartAndNullRaw() {
        EcoScore.Display d = new EcoScore.Display();
        assertNull(d.update(null, 0));
        d.update(raw(-6.0), 100_000);
        assertEquals(State.ALTO_CONSUMO, d.update(raw(9.0), 50_000).state);   // relógio recuou: reinício, mostra na hora
        d.reset();
        assertEquals(State.NORMAL, d.update(raw(1.0), 60_000).state);
        assertNotNull(d.update(raw(1.0), 61_000));
    }
}
