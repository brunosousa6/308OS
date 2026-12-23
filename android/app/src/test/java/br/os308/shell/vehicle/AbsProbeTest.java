package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Respostas SINTÉTICAS: o ABS deste carro ainda não foi lido. */
public class AbsProbeTest {
    private static final class Fake extends ElmTransport {
        final Map<String, String> replies = new HashMap<>();
        final List<String> sent = new ArrayList<>();
        String heard = "0011223344\r", node = "", out = "";
        boolean endless, needsCr;

        @Override public String kind() { return "fake"; }
        @Override public void open() { }
        @Override public void close() { }
        @Override public boolean isSimulated() { return true; }

        @Override protected void writeRaw(byte[] b) {
            String c = new String(b, StandardCharsets.US_ASCII);
            if (needsCr && c.equals(" ")) return;
            if (c.equals(" ") || (needsCr && c.equals("\r"))) { needsCr = false; out = "STOPPED\r\r>"; endless = false; return; }
            c = c.trim();
            sent.add(c);
            if (c.startsWith("ATSH")) node = c.substring(4);
            if (c.equals("ATMA")) { out = endless ? heard : heard + "\r>"; return; }
            out = c.startsWith("AT") ? "OK\r\r>SEARCHING...\rUNABLE TO CONNECT\r\r>" : replies.getOrDefault(node + " " + c, "NO DATA") + "\r\r>";
        }

        @Override protected byte[] readRaw(long ms) {
            byte[] r = out.getBytes(StandardCharsets.US_ASCII);
            out = "";
            if (r.length == 0) now += ms;
            return r;
        }

        long now;
    }

    private static String run(Fake f) {
        List<String> r = AbsProbe.run(new ElmSession(f, 2000, 0, 5000, () -> f.now), f, () -> true);
        return r.get(r.size() - 1);
    }

    private static boolean asked(Fake f) {
        for (String c : f.sent) if (!c.startsWith("AT") && !c.equals("0100")) return true;
        return false;
    }

    @Test public void variosQuadrosDizemARodaEOEstado() {
        Fake f = new Fake();
        f.endless = true;
        f.replies.put("6AD 2180", "61809665345080");
        f.replies.put("6AD 17FF00", "008\r0:570253356053\r1:20200000000000");
        assertEquals("RESULTADO 2 código(s) no ABS [C1335 estado=60 roda traseira direita, C1320 estado=20 roda dianteira esquerda]", run(f));
    }

    @Test public void escutaEncerraComCrQuandoOCloneIgnoraOEspaco() {
        Fake f = new Fake();
        f.endless = f.needsCr = true;
        f.replies.put("6AD 2180", "618096");
        f.replies.put("6AD 17FF00", "5700");
        assertEquals("RESULTADO 0 código(s) no ABS []", run(f));
    }

    @Test public void semQuadrosNadaETransmitido() {
        for (String h : new String[]{"", "CAN ERROR"}) {
            Fake f = new Fake();
            f.heard = h;
            assertTrue(run(f).contains("sem quadros"));
            assertFalse(asked(f));
        }
    }

    @Test public void absMudoConsultaABsiComoControle() {
        Fake f = new Fake();
        assertTrue(run(f).contains("BSI muda"));
        f = new Fake();
        f.replies.put("752 2180", "618001");
        assertTrue(run(f).contains("BSI respondeu"));
    }

    @Test public void recusaOuCorteNuncaViraSemFalhas() {
        for (String bad : new String[]{"7F1711", "5702533560", "NO DATA", "008\r0:570253356053"}) {
            Fake f = new Fake();
            f.replies.put("6AD 2180", "618096");
            f.replies.put("6AD 17FF00", bad);
            assertTrue(bad, run(f).contains("inválida"));
        }
        assertNull(AbsProbe.faults(null));
        assertEquals(0, AbsProbe.faults(new int[]{0x57, 0}).size());
    }

    @Test public void andandoInterrompeEMantemOPedido() {
        for (int n = 0; n < 10; n++) {
            Fake f = new Fake();
            int[] left = {n};
            AbsProbe.request(5);
            AbsProbe.run(new ElmSession(f, 2000, 0, 5000, () -> f.now), f, () -> left[0]-- > 0);
            assertFalse(asked(f));
            assertTrue(AbsProbe.pending(6));
        }
        AbsProbe.request(5);
        run(new Fake());
        assertFalse(AbsProbe.pending(6));
    }

    @Test public void soComecaComObdEmZeroECanCaladoDepoisDeTerAcusadoMovimento() {
        SpeedArbiter a = new SpeedArbiter();
        assertFalse("nunca recebeu CAN", AbsProbe.mayStart(10_000, a.movingAt(), 20_000));
        a.offerCan(0f, 8_000);
        assertFalse("CAN só com zero", AbsProbe.mayStart(10_000, a.movingAt(), 20_000));
        a.offerCan(4f, 9_000);
        assertFalse(AbsProbe.mayStart(10_000, a.movingAt(), 12_999));
        assertTrue("silêncio da caixa depois do 4", AbsProbe.mayStart(10_000, a.movingAt(), 13_000));
        a.offerCan(1f, 12_000);
        assertFalse("arrancou", AbsProbe.mayStart(10_000, a.movingAt(), 13_000));
        assertFalse("CAN mudo há tempo demais", AbsProbe.mayStart(700_000, a.movingAt(), 720_000));
    }

    @Test public void foraDaLeituraEComandosDeEscritaSeguemRecusados() {
        Fake f = new Fake();
        run(f);
        for (String c : AbsProbe.COMMANDS) refused(f, c);
        f.setAbsProbe(true);
        for (String c : Arrays.asList("14FF00", "10C0", "81", "2783", "3E", "3101", "ATSH7E0", "04")) refused(f, c);
    }

    private static void refused(Fake f, String c) {
        try { f.checked(c); } catch (ObdException.Blocked ok) { return; }
        fail("deveria recusar " + c);
    }
}
