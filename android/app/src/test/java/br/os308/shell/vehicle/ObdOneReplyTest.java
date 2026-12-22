package br.os308.shell.vehicle;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/** Leitura rápida do ELM (010C1): só depois de DATA normal, com volta automática à forma normal. */
public class ObdOneReplyTest {
    private static final class Elm extends ElmTransport {
        final List<String> sent = new ArrayList<>();
        String fast = "410C1000\r\r>";      // resposta à forma de uma resposta
        String normal = "410C1000\r\r>";
        private String next = "";
        @Override public boolean isSimulated() { return true; }
        @Override public String kind() { return "teste"; }
        @Override public void open() { }
        @Override public void close() { }
        @Override protected void writeRaw(byte[] d) {
            String c = new String(d, StandardCharsets.US_ASCII).trim();
            sent.add(c);
            next = c.equals("010C1") ? fast : c.equals("010C") ? normal : "OK\r>";
        }
        @Override protected byte[] readRaw(long t) { byte[] b = next.getBytes(StandardCharsets.US_ASCII); next = ""; return b; }
    }

    private static ElmSession session(Elm e, boolean on) {
        e.setOneReply(on);
        return new ElmSession(e, 100, 0, 100);
    }

    @Test public void desligadaNuncaUsaOSufixo() {
        Elm e = new Elm();
        ElmSession s = session(e, false);
        s.send("010C"); s.send("010C");
        assertEquals(Arrays.asList("010C", "010C"), e.sent);
    }

    @Test public void usaSoDepoisDeDadoNormalEDecodificaIgual() {
        Elm e = new Elm();
        ElmSession s = session(e, true);
        Obd2Decoder.Value a = ElmSession.decodeReply(s.send("010C"));
        ElmSession.Reply r = s.send("010C");
        assertEquals(Arrays.asList("010C", "010C1"), e.sent);
        assertEquals("010C", r.cmd);
        assertEquals(a.value, ElmSession.decodeReply(r).value, 0f);
    }

    @Test public void cloneQueRecusaVoltaAoNormalEDesliga() {
        Elm e = new Elm();
        e.fast = "?\r\r>";
        ElmSession s = session(e, true);
        for (int i = 0; i < 5; i++) assertEquals("DATA", s.send("010C").status);
        assertEquals(Arrays.asList("010C", "010C1", "010C", "010C1", "010C", "010C", "010C"), e.sent);
        assertTrue(s.oneReplyDisabled());
        s.resetLink();                      // conexão nova: aprende de novo
        assertFalse(s.oneReplyDisabled());
    }

    @Test public void maisDeUmaEcuFicaNaFormaNormal() {
        Elm e = new Elm();
        e.normal = "410C1000\r410C1000\r\r>";
        ElmSession s = session(e, true);
        s.send("010C"); s.send("010C");
        assertEquals(Arrays.asList("010C", "010C"), e.sent);
    }

    @Test public void guardaSoAceitaSufixoEmPidDeLeitura() {
        assertTrue(ObdGuard.isOneReply("010C1"));
        for (String c : new String[] {"01001", "0104", "010C2", "041", "ATZ1", "22F1901", "010C11"}) assertFalse(c, ObdGuard.isOneReply(c));
        Elm e = new Elm();
        try { e.sendLine("010C1"); fail("chave desligada"); } catch (ObdException.Blocked expected) { }
        assertTrue(e.sent.isEmpty());
    }
}
