package br.os308.shell.vehicle;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/** Ensaio de tempo do ELM: só comandos do adaptador, padrão restaurado e guarda fechada fora dele. */
public class ObdTimingBenchTest {
    private static final class Elm extends ElmTransport {
        final List<String> sent = new ArrayList<>();
        private String next = "";
        @Override public boolean isSimulated() { return true; }
        @Override public String kind() { return "teste"; }
        @Override public void open() { }
        @Override public void close() { }
        @Override protected void writeRaw(byte[] d) {
            String c = new String(d, StandardCharsets.US_ASCII).trim();
            sent.add(c);
            next = c.startsWith("AT") ? "OK\r\r>" : "410C1000\r\r>";
        }
        @Override protected byte[] readRaw(long t) { byte[] b = next.getBytes(StandardCharsets.US_ASCII); next = ""; return b; }
    }

    private static void assertRestored(Elm e) {
        int n = e.sent.size();
        assertEquals("ATAT0", e.sent.get(n - 2));
        assertEquals("ATSTC8", e.sent.get(n - 1));
        for (String c : new String[] {"ATAT2", "ATST19", "ATST32"}) {
            try { e.sendLine(c); fail(c); } catch (ObdException.Blocked expected) { }
        }
    }

    @Test public void medeCadaAjusteERestaura() {
        Elm e = new Elm();
        List<String> out = ObdTimingBench.run(new ElmSession(e, 100, 0, 100), e, () -> false);
        assertEquals(ObdTimingBench.CONFIGS.length, out.size());
        for (String l : out) assertTrue(l, l.endsWith("DATA=5/5"));
        for (String c : e.sent) assertTrue(c, c.equals("010C") || ObdTimingBench.COMMANDS.contains(c));
        assertRestored(e);
    }

    @Test public void chamadaInterrompeERestaura() {
        Elm e = new Elm();
        assertTrue(ObdTimingBench.run(new ElmSession(e, 100, 0, 100), e, () -> true).isEmpty());
        assertTrue(!e.sent.contains("010C"));
        assertRestored(e);
    }
}
