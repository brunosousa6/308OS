package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** C04: a taxa nunca aparece sozinha; zero tentativas = "sem amostra" (nunca 100%). C03: texto das 4 situações distintas. */
public class ObdRateLineTest {
    private static final long NOW = 2_000_000L;

    @Test public void zeroAttempts_isNoSampleNeverHundredPercent() {
        String t = ObdEngineView.rateLine(new ArrayList<ObdPidMetrics.Row>());
        assertTrue(t, t.contains("sem amostra"));
        assertFalse(t, t.contains("100%"));
        assertTrue(ObdEngineView.rateLine(null).contains("sem amostra"));
        // só consultas de bitmap (0100/0120/0140) = nenhuma tentativa de sinal
        ObdPidMetrics m = new ObdPidMetrics();
        m.record("0100", ObdPidMetrics.Outcome.DATA, 300, NOW);
        m.record("0120", ObdPidMetrics.Outcome.DATA, 300, NOW);
        assertTrue(ObdEngineView.rateLine(m.rows(NOW)).contains("sem amostra"));
        assertEquals(-1, ObdEngineView.validRatePct(m.rows(NOW)));
    }

    @Test public void withAttempts_showsValidOverAttemptsAndPidCount() {
        ObdPidMetrics m = new ObdPidMetrics();
        for (int i = 0; i < 8; i++) m.record("010C", ObdPidMetrics.Outcome.DATA, 400, NOW + i);
        m.record("010C", ObdPidMetrics.Outcome.NO_DATA, 400, NOW + 9);
        m.record("010D", ObdPidMetrics.Outcome.DATA, 400, NOW + 10);
        m.record("0110", ObdPidMetrics.Outcome.NO_DATA, 400, NOW + 11);
        m.record("0100", ObdPidMetrics.Outcome.DATA, 300, NOW);            // fora da conta
        List<ObdPidMetrics.Row> rows = m.rows(NOW + 20);
        long[] c = ObdEngineView.rateCounts(rows);
        assertEquals(11L, c[0]);
        assertEquals(9L, c[1]);
        assertEquals(3L, c[2]);
        String t = ObdEngineView.rateLine(rows);
        assertTrue(t, t.contains("82%"));
        assertTrue(t, t.contains("9 válidas / 11 tentativas"));
        assertTrue(t, t.contains("3 PIDs consultados"));
        assertEquals(82, ObdEngineView.validRatePct(rows));
    }

    @Test public void allValid_stillShowsCounts() {
        ObdPidMetrics m = new ObdPidMetrics();
        m.record("010C", ObdPidMetrics.Outcome.DATA, 400, NOW);
        String t = ObdEngineView.rateLine(m.rows(NOW));
        assertTrue(t, t.contains("100%"));
        assertTrue(t, t.contains("1 válidas / 1 tentativas"));
        assertTrue(t, t.contains("1 PID consultado"));
    }

    @Test public void capabilityText_separatesTheFourSituations() {
        // sem bitmap
        assertTrue(ObdEngineView.capabilityText(null).contains("bitmap ainda não lido"));
        List<PidCapability> unknown = PidCapability.build(new PidCapability.Bitmaps(), null, null, NOW);
        assertTrue(ObdEngineView.capabilityText(unknown).contains("bitmap ainda não lido"));
        // bitmap real + evidência
        PidCapability.Bitmaps b = new PidCapability.Bitmaps();
        b.put(0x00, "4100BE3EB811");
        b.put(0x20, "412080000001");
        b.put(0x40, "414002000400");
        ObdPidMetrics m = new ObdPidMetrics();
        m.record("010C", ObdPidMetrics.Outcome.DATA, 400, NOW - 500);
        for (int i = 0; i < 11; i++) m.record("0104", ObdPidMetrics.Outcome.NO_DATA, 400, NOW - 3000 + i);
        String t = ObdEngineView.capabilityText(PidCapability.build(b, m.rows(NOW), new ObdScheduler(), NOW));
        assertTrue(t, t.contains("19 anunciados · 1 com resposta"));
        assertTrue(t, t.contains("não anunciados pela ECU: ") && t.contains("10") && t.contains("2F") && t.contains("42"));
        assertEquals(t, 2, t.split("\n").length);                                   // no máximo 2 linhas
        assertTrue(t, t.contains("sem resposta: 04"));
        assertTrue(t, t.contains("sem decoder no app: 03 13 14 15 1C 47 56"));
        assertTrue(t, t.contains("ainda não consultados: "));
    }
}
