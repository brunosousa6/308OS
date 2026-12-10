package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;

/**
 * R1 (DECODER_ERROR ocultado). FIXTURE SINTÉTICA: a transcrição é a simulada {@code simulation/obd/happy_path.txt} (SIMULADO,
 * não capturada de hardware) e a rejeição do decoder é INJETADA pela costura de teste {@code replyDecoder} (nenhuma ECU real
 * produziu um DATA rejeitado). Hoje parseReply e decodeReply concordam; o ramo existe como defesa.
 */
public class ObdDecoderErrorProviderTest {
    private static File obdDir() {
        File d = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for (int i = 0; i < 6 && d != null; i++, d = d.getParentFile()) {
            File c = new File(d, "simulation/obd");
            if (c.isDirectory()) return c;
        }
        throw new AssertionError("simulation/obd nao encontrado a partir de " + System.getProperty("user.dir"));
    }

    private static Obd2VehicleProvider replay(String name) {
        return new Obd2VehicleProvider(ReplayTransport.fromFile(new File(obdDir(), name + ".txt")), 500, 2);
    }

    @Test public void dataRejeitadoPeloDecoderNaoContaComoDadoNemViraNaoSuportado() {
        Obd2VehicleProvider p = replay("happy_path");
        // SINTÉTICO: o decoder "rejeita" só o DATA do 010D; os demais PIDs seguem o decoder real.
        p.replyDecoder = new Obd2VehicleProvider.ReplyDecoder() {
            @Override public Obd2Decoder.Value decode(ElmSession.Reply r) {
                if ("010D".equals(r.cmd)) return null;
                return ElmSession.decodeReply(r);
            }
        };
        VehicleSnapshot s = p.snapshot(1_000_000L);
        assertTrue(s.simulated);

        Obd2VehicleProvider.ObdInfo i = p.lastInfo();
        assertEquals("partial", i.status);
        assertEquals("DECODER_ERROR", i.pidsFailed.get("010D"));
        assertFalse("DATA rejeitado não é pidsOk", i.pidsOk.contains("010D"));
        assertEquals(ObdScheduler.REPLAY_CORE.length - 1, i.pidsOk.size());
        assertNull("sem valor para o sinal rejeitado", s.speedKmh);
        assertNotNull("PID válido preservado", s.rpm);

        ObdPidMetrics.Row bad = p.metrics().row("010D", 1_000_000L);
        assertNotNull(bad);
        assertEquals(1, bad.attempts);
        assertEquals("DATA rejeitado não incrementa sucesso", 0, bad.data);
        assertEquals(1, bad.errors);
        assertEquals(0, bad.noData);
        assertEquals(-1, bad.ageMs);
        assertEquals(ObdPidMetrics.Outcome.DECODER_ERROR, bad.last);

        ObdPidMetrics.Row good = p.metrics().row("010C", 1_000_000L);
        assertEquals(1, good.data);
        assertEquals(ObdPidMetrics.Outcome.DATA, good.last);

        assertTrue("erro de parser não silencia o PID", p.scheduler().unsupported(0).isEmpty());
        assertFalse(p.scheduler().unsupported(0).contains(0x0D));
    }
}
