package br.os308.shell.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;

import org.junit.Test;

import br.os308.shell.vehicle.CalibrationLedger;
import br.os308.shell.vehicle.EcoScore;
import br.os308.shell.vehicle.MyTrip;
import br.os308.shell.vehicle.TripStats;

/** Painel ECO da Home V2: estado + texto + número + origem; confiança baixa nunca verde; sem referência/aguardando sem número. */
public class EcoPanelPresenterTest {
    private static final java.util.List<CalibrationLedger.Entry> NO_LEDGER = new ArrayList<>();

    private static TripStats.Current est() {
        MyTrip t = new MyTrip();
        t.calcVersion = MyTrip.CALC_VERSION;
        t.distKm = 18.4;
        t.movingMs = 28 * 60_000L;
        t.obdFuelL = 1.64;
        t.obdFuelKm = 18.4;
        t.fuelKnownMs = 32 * 60_000L;
        t.fuelGapMs = 0;
        t.fuelGapKm = 0;
        return TripStats.current(t, 0, NO_LEDGER);   // estimado (OBD) sem calibração
    }

    private static EcoScore.Result r(EcoScore.State s, Double d, String why, Double ref, TripStats.Confidence c) {
        return new EcoScore.Result(s, d, why, ref, c, 0);
    }

    @Test public void ecoMaisComConfiancaMediaEVerdeComFolhaCheia() {
        EcoPanelPresenter.Model m = EcoPanelPresenter.of(r(EcoScore.State.ECO_PLUS, -11.8, "11,8% abaixo da sua média", 8.4, TripStats.Confidence.MEDIUM), est(), false);
        assertEquals(EcoPanelPresenter.Tone.GOOD, m.tone);
        assertEquals(EcoPanelPresenter.Shape.FULL, m.shape);
        assertEquals("ECO+", m.state);
        assertEquals("−11,8%", m.number);
        assertTrue(m.origin, m.origin.contains("vs. sua média de 7 dias (8,4 L/100 km)"));
        assertTrue(m.origin, m.origin.contains("Estimado (OBD)"));
        assertFalse(m.origin, m.origin.contains("SIMULADO"));
    }

    @Test public void confiancaBaixaNuncaPintaVerdeNemAlertaMasMantemEstadoENumero() {
        for (EcoScore.State s : new EcoScore.State[] {EcoScore.State.ECO_PLUS, EcoScore.State.NORMAL, EcoScore.State.ALTO_CONSUMO}) {
            EcoPanelPresenter.Model m = EcoPanelPresenter.of(r(s, s == EcoScore.State.ECO_PLUS ? -10.0 : 12.0, "x", 8.0, TripStats.Confidence.LOW), est(), false);
            assertEquals(s.name(), EcoPanelPresenter.Tone.NEUTRAL, m.tone);
            assertNotEquals("%", m.number, "—");
            assertTrue(m.origin, m.origin.contains("estimado, sem calibração"));
        }
        // a forma segue o estado (a cor neutra não apaga a informação)
        assertEquals(EcoPanelPresenter.Shape.FULL, EcoPanelPresenter.of(r(EcoScore.State.ECO_PLUS, -10.0, "x", 8.0, TripStats.Confidence.LOW), est(), false).shape);
        assertEquals(EcoPanelPresenter.Shape.ALERT, EcoPanelPresenter.of(r(EcoScore.State.ALTO_CONSUMO, 12.0, "x", 8.0, TripStats.Confidence.LOW), est(), false).shape);
    }

    @Test public void formasDistintasPorEstado() {
        EcoPanelPresenter.Shape a = EcoPanelPresenter.of(r(EcoScore.State.ECO_PLUS, -9.0, "x", 8.0, TripStats.Confidence.MEDIUM), est(), false).shape;
        EcoPanelPresenter.Shape b = EcoPanelPresenter.of(r(EcoScore.State.NORMAL, 1.0, "x", 8.0, TripStats.Confidence.MEDIUM), est(), false).shape;
        EcoPanelPresenter.Shape c = EcoPanelPresenter.of(r(EcoScore.State.ALTO_CONSUMO, 9.0, "x", 8.0, TripStats.Confidence.MEDIUM), est(), false).shape;
        EcoPanelPresenter.Shape d = EcoPanelPresenter.of(r(EcoScore.State.SEM_REFERENCIA, null, "x", null, TripStats.Confidence.MEDIUM), est(), false).shape;
        assertEquals(4, new java.util.HashSet<>(java.util.Arrays.asList(a, b, c, d)).size());
        assertEquals(EcoPanelPresenter.Tone.WARN, EcoPanelPresenter.of(r(EcoScore.State.ALTO_CONSUMO, 9.0, "x", 8.0, TripStats.Confidence.MEDIUM), est(), false).tone);
        assertEquals(EcoPanelPresenter.Tone.NORMAL, EcoPanelPresenter.of(r(EcoScore.State.NORMAL, 1.0, "x", 8.0, TripStats.Confidence.MEDIUM), est(), false).tone);
    }

    @Test public void semReferenciaEAguardandoNaoTemNumeroNemCorDeEstado() {
        for (EcoScore.State s : new EcoScore.State[] {EcoScore.State.SEM_REFERENCIA, EcoScore.State.AGUARDANDO_DADOS, EcoScore.State.AGUARDANDO_DISTANCIA}) {
            EcoPanelPresenter.Model m = EcoPanelPresenter.of(r(s, null, "motivo", null, TripStats.Confidence.MEDIUM), est(), false);
            assertEquals(s.name(), "—", m.number);
            assertEquals(s.name(), EcoPanelPresenter.Tone.NEUTRAL, m.tone);
            assertEquals(s.name(), EcoPanelPresenter.Shape.NEUTRAL, m.shape);
            assertEquals("motivo", m.reason);
        }
        assertEquals("SEM REFERÊNCIA", EcoPanelPresenter.of(r(EcoScore.State.SEM_REFERENCIA, null, "m", null, TripStats.Confidence.NONE), null, false).state);
        assertEquals("AGUARDANDO DISTÂNCIA", EcoPanelPresenter.of(r(EcoScore.State.AGUARDANDO_DISTANCIA, null, "m", null, TripStats.Confidence.NONE), null, false).state);
    }

    @Test public void resultadoNuloEAguardandoDados() {
        EcoPanelPresenter.Model m = EcoPanelPresenter.of(null, null, false);
        assertEquals("AGUARDANDO DADOS", m.state);
        assertEquals("—", m.number);
    }

    @Test public void dadoSimuladoLevaOSeloNaOrigem() {
        assertTrue(EcoPanelPresenter.of(r(EcoScore.State.NORMAL, 0.5, "x", 8.0, TripStats.Confidence.MEDIUM), est(), true).origin.startsWith("SIMULADO"));
        assertTrue(EcoPanelPresenter.of(r(EcoScore.State.SEM_REFERENCIA, null, "x", null, TripStats.Confidence.NONE), null, true).origin.startsWith("SIMULADO"));
    }

    @Test public void formatoDoDelta() {
        assertEquals("−7,2%", EcoPanelPresenter.delta(-7.24));
        assertEquals("+12,4%", EcoPanelPresenter.delta(12.36));
        assertEquals("+0,0%", EcoPanelPresenter.delta(-0.01));   // sem "−0,0%"
        assertEquals("—", EcoPanelPresenter.delta(null));
        assertEquals("—", EcoPanelPresenter.delta(Double.NaN));
    }

    @Test public void descricaoParaAcessibilidadeTemEstadoNumeroEMotivo() {
        EcoPanelPresenter.Model m = EcoPanelPresenter.of(r(EcoScore.State.ALTO_CONSUMO, 14.2, "14,2% acima da sua média", 8.0, TripStats.Confidence.MEDIUM), est(), false);
        assertEquals("ECO: ALTO CONSUMO, +14,2%. 14,2% acima da sua média", m.description);
    }
}
