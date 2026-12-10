package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.vehicle.ObdEngineView;
import br.os308.shell.vehicle.ObdLayers;
import br.os308.shell.vehicle.ObdPidMetrics;
import br.os308.shell.vehicle.ObdPidMetrics.Outcome;

/** R2: taxa de DATA nas janelas recentes (60 s / 5 min), independente do acumulado. */
public class ObdPidMetricsRecentTest {
    private static final long W60 = 60_000L;

    @Test public void janelaDe60sExcluiEventoMaisAntigoELimiteEInclusivo() {
        ObdPidMetrics m = new ObdPidMetrics();
        m.record("010C", Outcome.DATA, 100, 0);
        m.record("010C", Outcome.DATA, 100, 10_000);
        m.record("010C", Outcome.NO_DATA, 100, 30_000);
        m.record("010C", Outcome.DATA, 100, 70_000);
        ObdPidMetrics.Recent r = m.recent("010C", 70_000, W60);   // t=0 fora (age 70 s); t=10 s dentro (age 60 s, inclusivo)
        assertEquals(3, r.attempts);
        assertEquals(2, r.data);
        assertEquals(1, r.noData);
        assertEquals(2.0 / 3.0, r.rate(), 1e-9);
        ObdPidMetrics.Recent r2 = m.recent("010C", 70_001, W60);  // 1 ms depois: t=10 s sai (age 60,001 s)
        assertEquals(2, r2.attempts);
        assertEquals(4, m.row("010C", 70_000).attempts);          // acumulado intacto
    }

    @Test public void decoderErrorEFalhaNaoDataECadaOutcomeTemContador() {
        ObdPidMetrics m = new ObdPidMetrics();
        m.record("010D", Outcome.DECODER_ERROR, 50, 1_000);
        m.record("010D", Outcome.TIMEOUT, 800, 2_000);
        m.record("010D", Outcome.ERROR, 5, 3_000);
        m.record("010D", Outcome.UNABLE_TO_CONNECT, 5, 4_000);
        ObdPidMetrics.Recent r = m.recent("010D", 5_000, W60);
        assertEquals(4, r.attempts);
        assertEquals(0, r.data);
        assertEquals(1, r.decoderErrors);
        assertEquals(1, r.timeouts);
        assertEquals(2, r.errors);
        assertEquals(0.0, r.rate(), 0.0);
    }

    @Test public void semEventosNaJanelaDevolveNullNaoZero() {
        ObdPidMetrics m = new ObdPidMetrics();
        assertNull("PID nunca consultado", m.recent("010C", 1_000, W60).rate());
        m.record("010C", Outcome.DATA, 10, 0);
        ObdPidMetrics.Recent r = m.recent("010C", 500_000, W60);
        assertEquals(0, r.attempts);
        assertNull("evento fora da janela", r.rate());
        assertEquals("60 s: sem amostra | 5 min: sem amostra", ObdEngineView.recentLine(r, r));
    }

    @Test public void clearZeraJanelaEAcumulado() {
        ObdPidMetrics m = new ObdPidMetrics();
        m.record("010C", Outcome.DATA, 10, 1_000);
        m.clear();
        assertEquals(0, m.recent("010C", 2_000, W60).attempts);
        assertTrue(m.rows(2_000).isEmpty());
        m.record("010C", Outcome.DATA, 10, 3_000);   // anel reutilizável depois do clear
        assertEquals(1, m.recent("010C", 3_000, W60).attempts);
    }

    @Test public void milEventosComAnelDe256SoOsUltimosEntramETruncaSinalizado() {
        ObdPidMetrics m = new ObdPidMetrics();
        for (int i = 0; i < 1_000; i++) m.record("010C", i % 2 == 0 ? Outcome.DATA : Outcome.NO_DATA, 10, 1_000L + i);
        ObdPidMetrics.Recent r = m.recent("010C", 2_000, W60);
        assertEquals(ObdPidMetrics.RING, r.attempts);
        assertEquals(1_000, m.row("010C", 2_000).attempts);
        assertTrue("anel cheio dentro da janela: amostra truncada", r.truncated);
        assertTrue(ObdEngineView.recentAlert(null, r).contains("amostra truncada"));
        // janela curta que cabe no anel não é truncada
        assertFalse(m.recent("010C", 2_000, 100).truncated);
    }

    @Test public void doisPidsSaoIsoladosESomaDeJanelasFunciona() {
        ObdPidMetrics m = new ObdPidMetrics();
        for (int i = 0; i < 5; i++) m.record("010C", Outcome.DATA, 10, 1_000L + i);
        for (int i = 0; i < 5; i++) m.record("0105", Outcome.TIMEOUT, 800, 1_000L + i);
        ObdPidMetrics.Recent a = m.recent("010C", 2_000, W60), b = m.recent("0105", 2_000, W60);
        assertEquals(1.0, a.rate(), 0.0);
        assertEquals(0.0, b.rate(), 0.0);
        ObdPidMetrics.Recent s = a.plus(b);
        assertEquals(10, s.attempts);
        assertEquals(0.5, s.rate(), 1e-9);
    }

    @Test public void alertaDeLinkSemDataSoQuandoElmRespondeESemDataRecente() {
        ObdLayers stale = new ObdLayers(true, true, "A5", 0, 12_000);
        assertEquals("link sem DATA há 12 s", ObdEngineView.recentAlert(stale, null));
        assertEquals("", ObdEngineView.recentAlert(new ObdLayers(true, true, "A5", 3, 500), null));
        assertEquals("link sem DATA nesta sessão", ObdEngineView.recentAlert(new ObdLayers(true, true, null, 0, -1), null));
        assertEquals("", ObdEngineView.recentAlert(new ObdLayers(false, false, null, 0, -1), null));
    }

    @Test public void linhaPorPidMostraP90SoComAmostra() {
        ObdPidMetrics m = new ObdPidMetrics();
        for (int i = 0; i < 21; i++) m.record("010C", i < 18 ? Outcome.DATA : Outcome.NO_DATA, 400, 1_000L + i);
        ObdPidMetrics.Recent r = m.recent("010C", 2_000, W60);
        assertEquals("RPM 010C 60 s: 18/21 · 86% · p90 400 ms", ObdEngineView.recentPidLine("RPM", "010C", r, 400));
        assertEquals("RPM 010C 60 s: sem amostra",
                ObdEngineView.recentPidLine("RPM", "010C", m.recent("010C", 900_000, W60), 400));
    }
}
