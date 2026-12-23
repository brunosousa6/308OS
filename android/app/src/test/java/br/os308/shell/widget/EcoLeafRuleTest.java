package br.os308.shell.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

import br.os308.shell.vehicle.CalibrationLedger;
import br.os308.shell.vehicle.DailyEconomy;
import br.os308.shell.vehicle.EcoWeekly;
import br.os308.shell.vehicle.MyTrip;
import br.os308.shell.vehicle.TripStats;

/**
 * ECO V3 com AVALIAÇÃO REAL da regra: DailyEconomy.WeekRef.fromTotals + TripStats.current (viagem montada) -> EcoWeekly.evaluate (+ histerese
 * Display) -> EcoPanelPresenter.ofWeekly -> estilo da folha. Cada cenário confere cálculo (delta), estado, texto da tabela 2.3 e forma do desenho.
 * Dados sintéticos.
 */
public class EcoLeafRuleTest {
    private static final List<CalibrationLedger.Entry> NO_LEDGER = new ArrayList<>();
    private static final long T0 = 1_800_000_000_000L, T1 = T0 + 7L * 86_400_000L;
    private static final long TEN_MIN = 10 * 60_000L;

    /** Referência semanal de 10 km/L (30 km / 3 L, 3 dias): cobertura mínima atendida. */
    private static DailyEconomy.WeekRef ref(boolean simulated) {
        return DailyEconomy.WeekRef.fromTotals(3, 30.0, 3.0, T0, T1, simulated);
    }

    /** Viagem com combustível MEDIDO (confiança MEDIUM): km rodados a kmPerL. */
    private static MyTrip trip(double km, double kmPerL, long engineMs) {
        MyTrip t = new MyTrip();
        t.calcVersion = MyTrip.CALC_VERSION;
        t.pricedL = 0;   // registro CALC 4 (v4): sem preço
        t.distKm = km;
        t.movingMs = engineMs;
        t.engineMs = engineMs;
        t.raiseKm = km;
        t.raiseL = km / kmPerL;
        t.fuelKnownMs = engineMs;
        t.fuelGapMs = 0;
        t.fuelGapKm = 0;
        return t;
    }

    /** Viagem com combustível ESTIMADO sem calibração (confiança LOW). */
    private static MyTrip tripEstimated(double km, double kmPerL, long engineMs) {
        MyTrip t = new MyTrip();
        t.calcVersion = MyTrip.CALC_VERSION;
        t.pricedL = 0;   // registro CALC 4 (v4): sem preço
        t.distKm = km;
        t.movingMs = engineMs;
        t.engineMs = engineMs;
        t.obdFuelKm = km;
        t.obdFuelL = km / kmPerL;
        t.fuelKnownMs = engineMs;
        t.fuelGapMs = 0;
        t.fuelGapKm = 0;
        return t;
    }

    private static TripStats.Current cur(MyTrip t) { return TripStats.current(t, 1_000L, NO_LEDGER); }

    private static EcoPanelPresenter.Model show(EcoWeekly.Result r, TripStats.Current c, boolean sim) {
        return EcoPanelPresenter.ofWeekly(r, c, sim);
    }

    private static EcoLeafGeometry.Style style(EcoPanelPresenter.Model m) { return EcoLeafGeometry.style(m.shape); }

    @Test public void melhorCalculaDeltaPintaFolhaCheiaETextoComNumero() {
        TripStats.Current c = cur(trip(5, 10.84, TEN_MIN));
        assertEquals(TripStats.Confidence.MEDIUM, c.confidence);
        EcoWeekly.Result r = EcoWeekly.evaluate(c, ref(false), false);
        assertEquals(EcoWeekly.State.MELHOR, r.state);
        assertEquals(8.4, r.deltaPct, 1e-6);   // (10,84 / 10 - 1) x 100
        EcoPanelPresenter.Model m = show(r, c, false);
        assertEquals("8,4% melhor", m.headline);
        assertEquals("+8,4%", m.number);
        assertEquals(EcoPanelPresenter.Shape.FULL, m.shape);
        assertEquals(EcoPanelPresenter.Tone.GOOD, m.tone);
        assertEquals(1f, style(m).full, 0f);   // folha cheia
        assertFalse(m.origin, m.origin.contains("SIMULADO"));
        assertTrue(m.description, m.description.startsWith("ECO: 8,4% melhor"));
    }

    @Test public void equivalenteEstaNaMediaFolhaMeiaSemNumeroNoTexto() {
        TripStats.Current c = cur(trip(5, 10.10, TEN_MIN));
        EcoWeekly.Result r = EcoWeekly.evaluate(c, ref(false), false);
        assertEquals(EcoWeekly.State.NA_REFERENCIA, r.state);
        assertEquals(1.0, r.deltaPct, 1e-6);
        EcoPanelPresenter.Model m = show(r, c, false);
        assertEquals("Na sua média", m.headline);
        assertEquals(EcoPanelPresenter.Shape.HALF, m.shape);
        assertEquals(EcoPanelPresenter.Tone.NORMAL, m.tone);
        assertEquals(1f, style(m).half, 0f);
        assertEquals(0f, style(m).full, 0f);
    }

    @Test public void piorCalculaDeltaAmbarSemAlarmeETextoComNumero() {
        TripStats.Current c = cur(trip(5, 9.38, TEN_MIN));
        EcoWeekly.Result r = EcoWeekly.evaluate(c, ref(false), false);
        assertEquals(EcoWeekly.State.PIOR, r.state);
        assertEquals(-6.2, r.deltaPct, 1e-6);
        EcoPanelPresenter.Model m = show(r, c, false);
        assertEquals("6,2% pior", m.headline);
        assertEquals("−6,2%", m.number);
        assertEquals(EcoPanelPresenter.Shape.ALERT, m.shape);
        assertEquals(EcoPanelPresenter.Tone.WARN, m.tone);
        EcoLeafGeometry.Style s = style(m);
        assertTrue(s.soft > 0f && s.soft < 0.5f);   // preenchimento suave, sem "!"
        assertEquals(0f, s.full, 0f);
        assertFalse(s.dashed);
    }

    @Test public void confiancaBaixaNaoPintaVerdeNemAmbarMasMantemTextoEForma() {
        TripStats.Current better = cur(tripEstimated(5, 10.84, TEN_MIN));
        TripStats.Current worse = cur(tripEstimated(5, 9.38, TEN_MIN));
        assertEquals(TripStats.Confidence.LOW, better.confidence);
        EcoPanelPresenter.Model mb = show(EcoWeekly.evaluate(better, ref(false), false), better, false);
        EcoPanelPresenter.Model mw = show(EcoWeekly.evaluate(worse, ref(false), false), worse, false);
        assertEquals("8,4% melhor", mb.headline);
        assertEquals(EcoPanelPresenter.Tone.NEUTRAL, mb.tone);
        assertEquals(EcoPanelPresenter.Shape.FULL, mb.shape);
        assertTrue(mb.origin, mb.origin.contains("estimado"));
        assertEquals("6,2% pior", mw.headline);
        assertEquals(EcoPanelPresenter.Tone.NEUTRAL, mw.tone);
        assertEquals(EcoPanelPresenter.Shape.ALERT, mw.shape);
    }

    /** Viagem medida com parte sem combustível conhecido. */
    private static TripStats.Current withGap(double coveredKm, double gapKm, double kmPerL, long gapMs) {
        MyTrip t = trip(coveredKm, kmPerL, TEN_MIN);
        t.distKm = coveredKm + gapKm;
        t.fuelKnownMs = TEN_MIN - gapMs;
        t.fuelGapMs = gapMs;
        t.fuelGapKm = gapKm;
        return cur(t);
    }

    @Test public void lacunaCurtaNaoApagaACorEDizParcial() {
        TripStats.Current c = withGap(5, 0.1, 10.84, 28_000L);
        assertEquals(TripStats.Confidence.LOW, c.confidence);
        EcoPanelPresenter.Model m = show(EcoWeekly.evaluate(c, ref(false), false), c, false);
        assertEquals(EcoPanelPresenter.Tone.GOOD, m.tone);
        assertTrue(m.origin, m.origin.contains("parcial"));
    }

    @Test public void coberturaAbaixoDaExigidaPelaMediaSegueSemCor() {
        TripStats.Current c = withGap(5, 0.1, 10.84, 4 * 60_000L);   // 60% do tempo
        EcoPanelPresenter.Model m = show(EcoWeekly.evaluate(c, ref(false), false), c, false);
        assertEquals(EcoPanelPresenter.Tone.NEUTRAL, m.tone);
    }

    @Test public void primeiraViagemSemReferenciaFormandoSuaMedia() {
        // sem nenhum histórico (ref nula) e com ref vazia (0 dia, 0 km): mesmo resultado
        TripStats.Current c = cur(trip(5, 10.0, TEN_MIN));
        for (DailyEconomy.WeekRef ref : new DailyEconomy.WeekRef[] {null, DailyEconomy.WeekRef.fromTotals(0, 0, 0, T0, T1, false)}) {
            EcoWeekly.Result r = EcoWeekly.evaluate(c, ref, false);
            assertEquals(EcoWeekly.State.SEM_HISTORICO, r.state);
            assertNull(r.deltaPct);
            EcoPanelPresenter.Model m = show(r, c, false);
            assertEquals("Formando sua média", m.headline);
            assertEquals("—", m.number);
            assertEquals(EcoPanelPresenter.Tone.NEUTRAL, m.tone);
            assertEquals(EcoPanelPresenter.Shape.NEUTRAL, m.shape);
            assertTrue(style(m).outlineOnly() && style(m).dashed);   // só contorno
        }
        assertEquals("Faltam 3 dias ou 30 km válidos", show(EcoWeekly.evaluate(c, null, false), c, false).reason);
    }

    @Test public void semanaInsuficienteDizOQueFaltaESoContorno() {
        TripStats.Current c = cur(trip(5, 10.0, TEN_MIN));
        DailyEconomy.WeekRef thin = DailyEconomy.WeekRef.fromTotals(2, 20.0, 2.0, T0, T1, false);   // 2 dias, 20 km: abaixo de 3 dias e de 30 km
        assertFalse(thin.valid());
        EcoWeekly.Result r = EcoWeekly.evaluate(c, thin, false);
        assertEquals(EcoWeekly.State.SEM_HISTORICO, r.state);
        assertEquals(1, r.refMissingDays);
        assertEquals(10.0, r.refMissingKm, 1e-9);
        EcoPanelPresenter.Model m = show(r, c, false);
        assertEquals("Formando sua média", m.headline);
        assertEquals("Faltam 1 dia ou 10 km válidos", m.reason);
        assertEquals(EcoPanelPresenter.Shape.NEUTRAL, m.shape);
        assertTrue(style(m).outlineOnly());
        // 1 dia mas 35 km: a cobertura por km basta
        assertTrue(DailyEconomy.WeekRef.fromTotals(1, 35.0, 3.5, T0, T1, false).valid());
    }

    @Test public void viagemCurtaAguardaKmComMotivoRealESoContorno() {
        TripStats.Current c = cur(trip(0.8, 10.0, 2 * 60_000L));
        EcoWeekly.Result r = EcoWeekly.evaluate(c, ref(false), false);
        assertEquals(EcoWeekly.State.AGUARDANDO_VIAGEM, r.state);
        assertNull(r.deltaPct);
        assertEquals(1.2, r.tripMissingKm, 1e-9);
        EcoPanelPresenter.Model m = show(r, c, false);
        assertEquals("Aguardando 1,2 km", m.headline);
        assertEquals("—", m.number);
        assertEquals(EcoPanelPresenter.Shape.WAITING, m.shape);
        assertEquals(EcoPanelPresenter.Tone.NEUTRAL, m.tone);
        assertTrue(style(m).outlineOnly() && !style(m).dashed);
        // viagem recém-saída (0,06 km): "Aguardando 2 km" (exemplo da tabela 2.3; com < 0,05 km vale a marcha lenta)
        TripStats.Current zero = cur(trip(0.06, 10.0, 30_000L));
        assertEquals("Aguardando 2 km", show(EcoWeekly.evaluate(zero, ref(false), false), zero, false).headline);
        // sem viagem aberta: motivo real, sem "mais X km"
        assertEquals("Aguardando dados da viagem", show(EcoWeekly.evaluate(null, ref(false), false), null, false).headline);
        // >= 2 km OU >= 5 min libera a avaliação
        assertEquals(EcoWeekly.State.NA_REFERENCIA, EcoWeekly.evaluate(cur(trip(2.0, 10.0, 60_000L)), ref(false), false).state);
        assertEquals(EcoWeekly.State.NA_REFERENCIA, EcoWeekly.evaluate(cur(trip(1.0, 10.0, 5 * 60_000L)), ref(false), false).state);
    }

    @Test public void marchaLentaMostraConsumoParadoNuncaPior() {
        MyTrip t = new MyTrip();
        t.calcVersion = MyTrip.CALC_VERSION;
        t.pricedL = 0;   // registro CALC 4 (v4): sem preço
        t.distKm = 0;
        t.engineMs = 30 * 60_000L;
        t.movingMs = 0;
        t.stoppedMs = 30 * 60_000L;
        t.obdFuelL = 0.3;
        t.obdFuelKm = 0;
        t.fuelKnownMs = 30 * 60_000L;
        t.fuelGapMs = 0;
        t.fuelGapKm = 0;
        TripStats.Current c = cur(t);
        assertTrue(c.idleOnly);
        EcoWeekly.Result r = EcoWeekly.evaluate(c, ref(false), false);
        assertEquals(EcoWeekly.State.AGUARDANDO_VIAGEM, r.state);
        assertTrue(r.idle);
        assertNull(r.deltaPct);
        EcoPanelPresenter.Model m = show(r, c, false);
        assertEquals("Consumo parado: 0,6 L/h", m.headline);
        assertEquals(EcoPanelPresenter.Shape.WAITING, m.shape);
        assertNotEquals(EcoPanelPresenter.Shape.ALERT, m.shape);
        assertEquals("—", m.number);
        assertTrue(style(m).outlineOnly());
    }

    @Test public void dadoVencidoMantemEstadoENumeroEAvisaNaOrigem() {
        MyTrip t = trip(5, 10.84, TEN_MIN);
        for (long age : new long[] {20_000L, -1L}) {   // vencido (> 10 s) e sem leitura (idade desconhecida)
            TripStats.Current c = TripStats.current(t, age, NO_LEDGER);
            assertTrue("age=" + age, c.stale);
            EcoWeekly.Result r = EcoWeekly.evaluate(c, ref(false), false);
            assertEquals(EcoWeekly.State.MELHOR, r.state);   // a regra não zera nem inventa valor
            EcoPanelPresenter.Model m = show(r, c, false);
            assertEquals("8,4% melhor", m.headline);
            assertEquals(EcoPanelPresenter.Shape.FULL, m.shape);
            assertTrue(m.origin, m.origin.contains("último dado (vencido)"));
        }
        // dado fresco: sem o aviso
        assertFalse(show(EcoWeekly.evaluate(cur(t), ref(false), false), cur(t), false).origin.contains("vencido"));
    }

    @Test public void simuladoContraSimuladoSegueARegraComSelo() {
        TripStats.Current c = cur(trip(5, 10.84, TEN_MIN));
        EcoWeekly.Result r = EcoWeekly.evaluate(c, ref(true), true);
        assertFalse(r.worldMismatch);
        assertEquals(EcoWeekly.State.MELHOR, r.state);
        assertEquals(8.4, r.deltaPct, 1e-6);
        EcoPanelPresenter.Model m = show(r, c, true);
        assertEquals("8,4% melhor", m.headline);
        assertEquals(EcoPanelPresenter.Shape.FULL, m.shape);
        assertTrue(m.origin, m.origin.startsWith("SIMULADO"));
    }

    @Test public void realContraSimuladoENaoComparaEDizSemComparacao() {
        TripStats.Current c = cur(trip(5, 10.84, TEN_MIN));
        EcoWeekly.Result a = EcoWeekly.evaluate(c, ref(false), true);   // viagem simulada x referência real
        EcoWeekly.Result b = EcoWeekly.evaluate(c, ref(true), false);   // viagem real x referência simulada
        for (EcoWeekly.Result r : new EcoWeekly.Result[] {a, b}) {
            assertEquals(EcoWeekly.State.SEM_HISTORICO, r.state);
            assertTrue(r.worldMismatch);
            assertNull(r.deltaPct);
            EcoPanelPresenter.Model m = show(r, c, r == a);
            assertEquals("Sem comparação", m.headline);   // nunca "Formando sua média": não é falta de histórico
            assertEquals("—", m.number);
            assertEquals(EcoPanelPresenter.Shape.NEUTRAL, m.shape);
            assertTrue(style(m).outlineOnly());
        }
        assertTrue(show(a, c, true).origin.startsWith("SIMULADO"));
    }

    @Test public void textoSegueOEstadoExibidoComHisterese() {
        DailyEconomy.WeekRef ref = ref(false);
        EcoWeekly.Display d = new EcoWeekly.Display();
        // +3,5%: cru = MELHOR, mas a 1ª avaliação numérica sem estado anterior usa a faixa +-3: vira MELHOR e "3,5% melhor"
        TripStats.Current first = cur(trip(5, 10.35, TEN_MIN));
        assertEquals("3,5% melhor", show(d.update(EcoWeekly.evaluate(first, ref, false)), first, false).headline);
        // cai para +2,5%: cru = NA, mas a exibição segura MELHOR (histerese): o texto mostra o delta real, sem oscilar para "Na sua média"
        TripStats.Current hold = cur(trip(5, 10.25, TEN_MIN));
        EcoPanelPresenter.Model m = show(d.update(EcoWeekly.evaluate(hold, ref, false)), hold, false);
        assertEquals("2,5% melhor", m.headline);
        assertEquals(EcoPanelPresenter.Shape.FULL, m.shape);
        // +1,9%: volta para a média
        TripStats.Current back = cur(trip(5, 10.19, TEN_MIN));
        assertEquals("Na sua média", show(d.update(EcoWeekly.evaluate(back, ref, false)), back, false).headline);
    }

    @Test public void chaveDeValorQuantizaEviteAnimarPorDecimos() {
        TripStats.Current a = cur(trip(5, 10.84, TEN_MIN)), b = cur(trip(5, 10.89, TEN_MIN)), far = cur(trip(5, 11.20, TEN_MIN));
        int ka = show(EcoWeekly.evaluate(a, ref(false), false), a, false).valueKey;
        int kb = show(EcoWeekly.evaluate(b, ref(false), false), b, false).valueKey;
        int kf = show(EcoWeekly.evaluate(far, ref(false), false), far, false).valueKey;
        assertEquals("8,4% e 8,9% = mesmo degrau (sem pulso)", ka, kb);
        assertNotEquals("12% = outro degrau", ka, kf);
        assertEquals(0, show(EcoWeekly.evaluate(null, ref(false), false), null, false).valueKey);
        // sem número, a chave é 0
        assertEquals(0, show(EcoWeekly.evaluate(cur(trip(5, 10.0, TEN_MIN)), null, false), null, false).valueKey);
    }

    @Test public void formatoDoQueFaltaDeKm() {
        assertEquals("2", EcoPanelPresenter.kmUp(2.0));
        assertEquals("1,2", EcoPanelPresenter.kmUp(1.2));
        assertEquals("0,1", EcoPanelPresenter.kmUp(0.04));   // nunca "0 km" com falta
        assertEquals("1,5", EcoPanelPresenter.kmUp(1.45));
    }
}
