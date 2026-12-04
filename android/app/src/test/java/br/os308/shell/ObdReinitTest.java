package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import org.junit.Test;

import br.os308.shell.vehicle.ElmTransport;
import br.os308.shell.vehicle.Obd2VehicleProvider;

/** Recuperação do ELM que passa a responder só NO DATA (campo 2026-12-04). Transporte FALSO: sintético, não é captura. */
public class ObdReinitTest {
    static final class Elm extends ElmTransport {
        volatile boolean data = true;
        int closes;
        final List<String> sent = new ArrayList<>();
        private final Deque<byte[]> out = new ArrayDeque<>();
        @Override public boolean isSimulated() { return false; }
        @Override public String kind() { return "fake"; }
        @Override public void open() { }
        @Override public void close() { closes++; }
        @Override protected void writeRaw(byte[] d) {
            String c = new String(d, StandardCharsets.US_ASCII).trim();
            sent.add(c);
            String a;
            if (c.equals("ATZ")) { a = "ELM327 v2.1"; data = true; }   // init devolve dados (comportamento medido)
            else if (c.equals("ATDPN")) a = "A0";
            else if (c.startsWith("AT")) a = "OK";
            else if (c.equals("010C") && data) a = "41 0C 0C 80";
            else a = "NO DATA";
            out.add((a + "\r\r>").getBytes(StandardCharsets.US_ASCII));
        }
        @Override protected byte[] readRaw(long t) { return out.isEmpty() ? new byte[0] : out.poll(); }
        int count(String c) { int n = 0; for (String s : sent) if (s.equals(c)) n++; return n; }
    }

    @Test
    public void reinitAfterTwoNoDataCyclesKeepsSocket() {
        Elm e = new Elm();
        Obd2VehicleProvider p = new Obd2VehicleProvider(e, 100, 0);
        long t = 1000;
        p.snapshot(t);                       // D: dado, init #1
        assertEquals(1, e.count("ATZ"));
        e.data = false;                      // a partir daqui: NO DATA para sempre
        p.snapshot(t += 1000);               // n1
        assertEquals(0, p.reinitCount());
        p.snapshot(t += 1000);               // n2 -> reinit
        assertEquals(1, p.reinitCount());
        assertEquals(2, e.count("ATZ"));
        assertEquals(1, e.count("ATDPN"));
        assertEquals(0, e.closes);           // socket mantido
        p.snapshot(t += 1000);               // dados voltam após ATZ (data=true)
        assertEquals("ok".equals(p.lastInfo().status) || "partial".equals(p.lastInfo().status), true);
        assertEquals(1, p.reinitCount());
    }

    @Test
    public void backoffBetweenReinitsWithoutData() {
        Elm e = new Elm();
        Obd2VehicleProvider p = new Obd2VehicleProvider(e, 100, 0);
        long t = 0;
        p.snapshot(t);
        e.data = false;
        p.snapshot(t += 100); p.snapshot(t += 100);          // reinit #1 (backoff 0)
        assertEquals(1, p.reinitCount());
        // o fake volta a dar dados no ATZ; força silêncio de novo logo após o reinit
        e.data = false;
        p.snapshot(t += 100); p.snapshot(t += 100);          // 2 ciclos sem dado, mas < 2 s: sem reinit
        assertEquals(1, p.reinitCount());
        p.snapshot(t += 2500);                               // passou o backoff
        assertTrue(p.reinitCount() >= 1);
        p.snapshot(t += 2500);
        assertEquals(2, p.reinitCount());
    }
}
