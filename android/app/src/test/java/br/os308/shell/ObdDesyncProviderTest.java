package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import br.os308.shell.vehicle.ElmTransport;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.ObdGuard;
import br.os308.shell.vehicle.ObdPidMetrics;

/**
 * Adaptador que PERDE o '>' (sintético): a drenagem não consegue ressincronizar. Provedor com relógio falso, sem esperar
 * tempo real. Prova o ATZ isolado depois de >= 5 s sem '>' (M1) e que "nada foi enviado" não penaliza o PID (M5).
 */
public class ObdDesyncProviderTest {
    /** ELM falso: responde na hora; {@link #silent} = não devolve nada (nem '>') até um ATZ, se {@link #atzWakes}. */
    private static final class Mute extends ElmTransport {
        volatile boolean silent;
        boolean atzWakes = true;
        int closes, opens;
        final List<String> sent = new ArrayList<>();
        private final Deque<byte[]> out = new ArrayDeque<>();
        private static final Map<String, String> PIDS = new HashMap<>();
        static {
            PIDS.put("0100", "41 00 9E 3E 80 01");
            PIDS.put("0120", "41 20 80 00 00 01");
            PIDS.put("0140", "41 40 00 00 00 00");
            PIDS.put("010C", "41 0C 0C 80");
            PIDS.put("010D", "41 0D 28");
            PIDS.put("010B", "41 0B 23");
            PIDS.put("010F", "41 0F 3C");
            PIDS.put("0104", "41 04 33");
            PIDS.put("0111", "41 11 26");
            PIDS.put("0105", "41 05 82");
            PIDS.put("0106", "41 06 80");
            PIDS.put("0107", "41 07 80");
            PIDS.put("010E", "41 0E 90");
            PIDS.put("0101", "41 01 00 07 65 04");
            PIDS.put("0121", "41 21 00 0A");
        }

        @Override public boolean isSimulated() { return false; }
        @Override public String kind() { return "mute"; }
        @Override public void open() { opens++; }
        @Override public void close() { closes++; }

        @Override protected void writeRaw(byte[] data) {
            String cmd = new String(data, StandardCharsets.US_ASCII).trim();
            sent.add(cmd);
            if (silent) {
                if (!(cmd.equals("ATZ") && atzWakes)) return;
                silent = false;
            }
            String a = cmd.startsWith("AT") ? (cmd.equals("ATZ") ? "ELM327 v1.5" : cmd.equals("ATDPN") ? "A0" : "OK") : PIDS.get(cmd);
            if (a == null) a = "NO DATA";
            out.add((a + "\r\r>").getBytes(StandardCharsets.US_ASCII));
        }

        @Override protected byte[] readRaw(long timeoutMs) { return out.isEmpty() ? new byte[0] : out.poll(); }
    }

    private static long timeouts(Obd2VehicleProvider p, long now) {
        long n = 0;
        for (ObdPidMetrics.Row r : p.metrics().rows(now)) n += r.timeouts;
        return n;
    }

    /** Drenagem falhando por >= 5 s: ATZ isolado + init completo, dentro do orçamento, ANTES de fechar o socket. */
    @Test public void semPromptHaCincoSegundosEnviaAtzIsoladoComInitCompletoSemFecharOSocket() {
        FakeMono clk = new FakeMono();
        Mute m = new Mute();
        Obd2VehicleProvider p = new Obd2VehicleProvider(m, 100, 0, clk);
        p.snapshot(0);
        assertEquals("ok", p.lastInfo().status.equals("partial") ? "ok" : p.lastInfo().status);
        m.silent = true;                                  // o adaptador deixa de responder (nem '>')
        int before = m.sent.size();
        for (int i = 0; i < Obd2VehicleProvider.TIMEOUT_PASSES_BEFORE_REINIT; i++) {
            p.snapshot(0);
            assertEquals("no_response", p.lastInfo().status);
            if (i < Obd2VehicleProvider.TIMEOUT_PASSES_BEFORE_REINIT - 1) clk.advance(3_000);
        }
        assertEquals("ATZ isolado dentro do orçamento de recuperação", 1, p.reinitCount());
        assertEquals("o socket NÃO foi fechado antes do ATZ", 0, m.closes);
        List<String> after = m.sent.subList(before, m.sent.size());
        int z = after.indexOf("ATZ");
        assertTrue("ATZ enviado: " + after, z >= 0);
        assertEquals("ATZ seguido da sequência de init completa (ATAT0/ATSTC8 inclusos)",
                Arrays.asList(ObdGuard.INIT_SEQUENCE), after.subList(z, z + ObdGuard.INIT_SEQUENCE.length));
        for (String c : after) ObdGuard.check(c, false);   // nada fora da lista fechada
        p.snapshot(0);                                    // o adaptador voltou: dados de novo
        assertTrue(p.lastInfo().status, p.lastInfo().status.equals("ok") || p.lastInfo().status.equals("partial"));
        assertEquals(1, m.opens);
    }

    /** Antes de 5 s sem '>' o comportamento é o de antes: fecha o socket para reabrir (sem ATZ isolado). */
    @Test public void semPromptHaMenosDeCincoSegundosFechaOSocketComoAntes() {
        FakeMono clk = new FakeMono();
        Mute m = new Mute();
        Obd2VehicleProvider p = new Obd2VehicleProvider(m, 100, 0, clk);
        p.snapshot(0);
        m.silent = true;
        int atzBefore = count(m.sent, "ATZ");
        for (int i = 0; i < Obd2VehicleProvider.TIMEOUT_PASSES_BEFORE_REINIT; i++) {
            p.snapshot(0);
            clk.advance(1_000);                           // 3 passadas em ~2 s: abaixo dos 5 s
        }
        assertEquals("sem ATZ isolado", atzBefore, count(m.sent, "ATZ"));
        assertEquals(0, p.reinitCount());
        assertEquals("fechou para reabrir", 1, m.closes);
    }

    /** Se nem o ATZ isolado responde, fecha o socket (uma única vez) e segue o caminho normal de reabertura. */
    @Test public void atzIsoladoSemRespostaFechaOSocket() {
        FakeMono clk = new FakeMono();
        Mute m = new Mute();
        m.atzWakes = false;
        Obd2VehicleProvider p = new Obd2VehicleProvider(m, 100, 0, clk);
        p.snapshot(0);
        m.silent = true;
        for (int i = 0; i < Obd2VehicleProvider.TIMEOUT_PASSES_BEFORE_REINIT; i++) {
            p.snapshot(0);
            clk.advance(3_000);
        }
        assertEquals(1, p.reinitCount());
        assertEquals(1, m.closes);
    }

    /** M5: "nada foi enviado" (sem '>' da anterior) não conta como timeout do PID: só o comando realmente enviado conta. */
    @Test public void timeoutDeNadaEnviadoNaoPenalizaOPid() {
        FakeMono clk = new FakeMono();
        Mute m = new Mute();
        Obd2VehicleProvider p = new Obd2VehicleProvider(m, 100, 0, clk);
        p.snapshot(0);
        m.silent = true;
        p.snapshot(0);                                    // 1º PID: enviado e sem resposta (timeout real); o 2º: nada enviado
        long first = timeouts(p, clk.nowMs());
        assertEquals("um único timeout real", 1, first);
        clk.advance(500);
        p.snapshot(0);
        p.snapshot(0);                                    // só "nada foi enviado": sem nenhum timeout novo nos PIDs
        assertEquals("nada enviado não vira TIMEOUT do PID", first, timeouts(p, clk.nowMs()));
        assertEquals("no_response", p.lastInfo().status);
    }

    private static int count(List<String> l, String c) {
        int n = 0;
        for (String s : l) if (s.equals(c)) n++;
        return n;
    }
}
