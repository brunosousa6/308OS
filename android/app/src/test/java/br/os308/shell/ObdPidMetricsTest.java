package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

import br.os308.shell.vehicle.ObdPidMetrics;
import br.os308.shell.vehicle.ObdScheduler;

public class ObdPidMetricsTest {
    @Test public void percentisContadoresEIdadePorPid() {
        ObdPidMetrics m = new ObdPidMetrics();
        for (int i = 1; i <= 100; i++) m.record("010C", ObdPidMetrics.Outcome.DATA, i, 1_000L + i);
        m.record("010C", ObdPidMetrics.Outcome.NO_DATA, 400, 2_000);
        m.record("010C", ObdPidMetrics.Outcome.TIMEOUT, 2_000, 3_000);
        ObdPidMetrics.Row r = m.row("010C", 5_000);
        assertEquals(102, r.attempts);
        assertEquals(100, r.data);
        assertEquals(1, r.noData);
        assertEquals(1, r.timeouts);
        assertEquals(100.0 / 102.0, r.successRate(), 1e-9);
        assertEquals("idade desde o último DATA", 5_000 - 1_100, r.ageMs);
        assertEquals(ObdPidMetrics.Outcome.TIMEOUT, r.last);
        assertTrue("p50 " + r.p50, r.p50 >= 50 && r.p50 <= 52);
        assertTrue("p90 " + r.p90, r.p90 >= 90 && r.p90 <= 92);
        assertTrue("p99 " + r.p99, r.p99 >= 99 && r.p99 <= 400);
        assertNull(m.row("0105", 5_000));
    }

    @Test public void semDataIdadeEMenosUmEAnelSoGuardaAsUltimas() {
        ObdPidMetrics m = new ObdPidMetrics();
        m.record("0105", ObdPidMetrics.Outcome.NO_DATA, 420, 10);
        assertEquals(-1, m.row("0105", 100).ageMs);
        for (int i = 0; i < 1000; i++) m.record("0111", ObdPidMetrics.Outcome.DATA, i < 744 ? 5_000 : 100, i);
        ObdPidMetrics.Row r = m.row("0111", 2_000);
        assertEquals(1000, r.attempts);
        assertEquals("só as últimas " + ObdPidMetrics.RING + " amostras (todas 100 ms)", 100, r.p99);
    }

    @Test public void decoderErrorSomaEmErrosENaoContaComoDataNemRejuvenesce() {
        ObdPidMetrics m = new ObdPidMetrics();
        m.record("010C", ObdPidMetrics.Outcome.DECODER_ERROR, 30, 1_000);
        ObdPidMetrics.Row r = m.row("010C", 5_000);
        assertEquals(1, r.attempts);
        assertEquals(0, r.data);
        assertEquals(1, r.errors);
        assertEquals(0, r.noData);
        assertEquals(0, r.timeouts);
        assertEquals("sem DATA válido: idade -1", -1, r.ageMs);
        assertEquals(ObdPidMetrics.Outcome.DECODER_ERROR, r.last);
        assertEquals(0.0, r.successRate(), 1e-9);
        assertTrue(m.export(5_000).contains("last=DECODER_ERROR"));
        // DATA válido anterior: DECODER_ERROR posterior não rejuvenesce lastDataAt
        m.record("010C", ObdPidMetrics.Outcome.DATA, 20, 2_000);
        m.record("010C", ObdPidMetrics.Outcome.DECODER_ERROR, 20, 4_000);
        assertEquals(5_000 - 2_000, m.row("010C", 5_000).ageMs);
        assertEquals(1, m.row("010C", 5_000).data);
        assertEquals(2, m.row("010C", 5_000).errors);
    }

    @Test public void exportacaoSanitizadaSemMacNemTextoLivre() {
        ObdPidMetrics m = new ObdPidMetrics();
        m.record("010C", ObdPidMetrics.Outcome.DATA, 420, 1);
        m.record("010D", ObdPidMetrics.Outcome.UNABLE_TO_CONNECT, 700, 2);
        for (String out : new String[] {m.export(10), m.exportJson(10)}) {
            assertNotNull(out);
            assertFalse(out, out.matches("(?s).*([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}.*"));
            assertTrue(out.contains("010C") && out.contains("010D"));
        }
        assertTrue(m.exportJson(10).startsWith("[{"));
        assertEquals(ObdPidMetrics.Outcome.DATA, ObdPidMetrics.outcomeOf("DATA"));
        assertEquals(ObdPidMetrics.Outcome.NO_DATA, ObdPidMetrics.outcomeOf("NO DATA"));
        assertEquals(ObdPidMetrics.Outcome.ERROR, ObdPidMetrics.outcomeOf("STOPPED"));
    }

    /** Reavaliação controlada dos PIDs que o carro nunca respondeu: 300 s, 300 s, 600 s, 1200 s, 1800 s (teto). */
    @Test public void reavaliacaoDePidNuncaRespondidoEspacaSemParar() {
        ObdScheduler s = new ObdScheduler();
        long now = 1_000_000;
        int pid = 0x42;
        Set<Long> spans = new HashSet<>();
        long last = -1;
        for (int i = 0; i < ObdScheduler.NEVER_MISSES; i++) s.onNoData(pid, now, true);
        for (int round = 0; round < 6; round++) {
            assertTrue(s.unsupported(now).contains(pid));
            long lo = 0, hi = 3_600_000;
            while (hi - lo > 1) {                          // acha o instante em que o silencio acaba
                long mid = (lo + hi) / 2;
                if (s.unsupported(now + mid).contains(pid)) lo = mid; else hi = mid;
            }
            spans.add(hi);
            assertTrue("espaco nao decresce", hi >= last);
            last = hi;
            now += hi;
            s.onNoData(pid, now, true);                    // o reteste tambem falha: uma unica falha silencia de novo
        }
        assertEquals(ObdScheduler.REPROBE_MS, (long) java.util.Collections.min(spans));
        assertEquals(ObdScheduler.MAX_REPROBE_MS, (long) java.util.Collections.max(spans));
        s.onData(pid, now);
        assertFalse("DATA volta ao plano", s.unsupported(now).contains(pid));
    }
}
