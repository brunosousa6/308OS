package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import br.os308.shell.core.KeyValueStore;
import br.os308.shell.vehicle.ElmSession;
import br.os308.shell.vehicle.ElmTransport;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.ObdException;
import br.os308.shell.vehicle.ObdGuard;

/** R3: ATAT1 experimental, guarda dupla (ObdGuard + ElmTransport/ElmSession), desligado por padrão (ATAT0 é o baseline). */
public class ObdAdaptiveTimingTrialTest {
    private static final class Script extends ElmTransport {
        final List<String> written = new ArrayList<>();
        final Deque<List<String>> responses = new ArrayDeque<>();
        private Deque<String> current = new ArrayDeque<>();
        @Override public boolean isSimulated() { return false; }
        @Override public String kind() { return "script"; }
        @Override public void open() { }
        @Override public void close() { }
        @Override protected void writeRaw(byte[] d) {
            written.add(new String(d, StandardCharsets.US_ASCII));   // com o \r
            List<String> r = responses.poll();
            current = new ArrayDeque<>(r == null ? new ArrayList<String>() : r);
        }
        @Override protected byte[] readRaw(long t) {
            String c = current.poll();
            return c == null ? new byte[0] : c.getBytes(StandardCharsets.US_ASCII);
        }
        void respond(String... chunks) { responses.add(Arrays.asList(chunks)); }
    }

    private static ElmSession session(Script t) { return new ElmSession(t, 100, 0, 100); }

    /** Respostas de um init saudável: ATZ identifica o ELM, o resto responde OK. */
    private static void healthyInit(Script t) {
        t.respond("ELM327 v1.5\r\r>");
        for (int i = 1; i < ObdGuard.INIT_SEQUENCE.length; i++) t.respond("OK\r\r>");
    }

    private static void assertBlocked(String cmd, boolean ext, boolean fixed, boolean trial) {
        try {
            ObdGuard.check(cmd, ext, fixed, trial);
            fail(cmd + " devia ser bloqueado");
        } catch (ObdException.Blocked expected) { /* ok */ }
    }

    // ------------------------------------------------------------------ ObdGuard
    @Test public void guardaATAT1SoComAFlagEAssinaturasAntigasContinuamRestritas() {
        assertBlocked("ATAT1", false, false, false);
        try { ObdGuard.check("ATAT1"); fail(); } catch (ObdException.Blocked expected) { /* ok */ }
        try { ObdGuard.check("ATAT1", true); fail(); } catch (ObdException.Blocked expected) { /* ok */ }
        try { ObdGuard.check("ATAT1", true, true); fail(); } catch (ObdException.Blocked expected) { /* ok */ }
        assertEquals("ATAT1", ObdGuard.check("ATAT1", false, false, true));
        assertEquals("ATAT1", ObdGuard.check("at at1", false, false, true));   // mesma normalização das outras sobrecargas
        assertFalse("ATAT1 fora da lista fixa", ObdGuard.ALLOWED.contains("ATAT1"));
        assertTrue("ATAT0 segue padrão", Arrays.asList(ObdGuard.INIT_SEQUENCE).contains("ATAT0"));
        assertFalse(Arrays.asList(ObdGuard.INIT_SEQUENCE).contains("ATAT1"));
    }

    @Test public void outrosAtContinuamBloqueadosMesmoComAFlag() {
        for (String c : new String[] {"ATAT2", "ATWS", "ATPC", "ATAT", "ATAT10", "ATSP0A", "ATZ1", "04", "ATAT1\rATZ", "ATAT1;ATZ"})
            assertBlocked(c, false, false, true);
        assertBlocked("ATAT1", false, false, false);
        // ATAT0 continua permitido sem flag; a flag não retira nada
        assertEquals("ATAT0", ObdGuard.check("ATAT0", false, false, true));
        assertEquals("ATAT0", ObdGuard.check("ATAT0"));
    }

    // ------------------------------------------------------------------ ElmTransport
    @Test public void sendLineSoGravaATAT1ComFlagNormalizaCRESoUmComando() {
        Script t = new Script();
        assertFalse(t.isAdaptiveTimingTrial());
        try { t.sendLine("ATAT1"); fail(); } catch (ObdException.Blocked expected) { /* ok */ }
        assertTrue("nada gravado com a flag desligada", t.written.isEmpty());
        t.setAdaptiveTimingTrial(true);
        assertEquals("ATAT1", t.sendLine("atat1"));
        assertEquals(Arrays.asList("ATAT1\r"), t.written);
        try { t.sendLine("ATAT1\rATAT0"); fail(); } catch (ObdException.Blocked expected) { /* ok */ }
        try { t.sendLine("ATAT2"); fail(); } catch (ObdException.Blocked expected) { /* ok */ }
        assertEquals("encadeado/ATAT2 não gravam nada", 1, t.written.size());
        t.setAdaptiveTimingTrial(false);
        try { t.sendLine("ATAT1"); fail(); } catch (ObdException.Blocked expected) { /* ok */ }
        assertEquals(1, t.written.size());
    }

    // ------------------------------------------------------------------ ElmSession
    @Test public void sessionSendConcordaComOTransporte() {
        Script t = new Script();
        ElmSession s = session(t);
        try { s.send("ATAT1"); fail(); } catch (ObdException.Blocked expected) { /* ok */ }
        assertTrue(t.written.isEmpty());
        t.setAdaptiveTimingTrial(true);
        t.respond("OK\r\r>");
        assertEquals("OK", s.send("ATAT1").status);
        assertEquals(Arrays.asList("ATAT1\r"), t.written);
        try { s.send("ATAT2"); fail(); } catch (ObdException.Blocked expected) { /* ok */ }
        try { s.send("ATWS"); fail(); } catch (ObdException.Blocked expected) { /* ok */ }
        assertEquals(1, t.written.size());
    }

    @Test public void initDesligadoEnviaATAT0ELigadoEnviaATAT1NuncaAmbos() {
        Script off = new Script();
        healthyInit(off);
        session(off).init();
        Script on = new Script();
        on.setAdaptiveTimingTrial(true);
        healthyInit(on);
        session(on).init();

        List<String> expectOff = new ArrayList<>();
        List<String> expectOn = new ArrayList<>();
        for (String step : ObdGuard.INIT_SEQUENCE) {
            expectOff.add(step + "\r");
            expectOn.add((step.equals("ATAT0") ? "ATAT1" : step) + "\r");
        }
        assertEquals(expectOff, off.written);
        assertEquals("ordem idêntica, só ATAT0 -> ATAT1", expectOn, on.written);
        assertTrue(off.written.contains("ATAT0\r") && !off.written.contains("ATAT1\r"));
        assertTrue(on.written.contains("ATAT1\r") && !on.written.contains("ATAT0\r"));
        assertEquals(off.written.size(), on.written.size());
    }

    @Test public void initComProtocoloFixoELigadoTrocaAsDuasLinhasIndependentes() {
        Script t = new Script();
        t.setAdaptiveTimingTrial(true);
        t.setFixedProto(true);
        healthyInit(t);
        session(t).init(false, "5");
        assertTrue(t.written.contains("ATAT1\r") && t.written.contains("ATSP5\r"));
        assertFalse(t.written.contains("ATAT0\r") || t.written.contains("ATSP0\r"));
    }

    @Test public void atat1RespondidoComInterrogacaoRegistraFalhaSemComandoExtra() {
        Script t = new Script();
        t.setAdaptiveTimingTrial(true);
        t.respond("ELM327 v1.5\r\r>");
        t.respond("OK\r\r>");        // ATE0
        t.respond("OK\r\r>");        // ATL0
        t.respond("OK\r\r>");        // ATS0
        t.respond("OK\r\r>");        // ATH0
        t.respond("?\r\r>");         // ATAT1 recusado (clone sem suporte)
        t.respond("OK\r\r>");        // ATSTC8
        t.respond("OK\r\r>");        // ATSP0
        ElmSession s = session(t);
        s.init();
        assertEquals("exatamente a sequência, sem reenvio nem ATAT0 de fallback", ObdGuard.INIT_SEQUENCE.length, t.written.size());
        assertFalse(t.written.contains("ATAT0\r"));
        boolean warned = false;
        for (String w : s.initWarnings()) if (w.startsWith("ATAT1: ?")) warned = true;
        assertTrue("falha registrada: " + s.initWarnings(), warned);
        assertEquals(ElmSession.State.IDLE, s.state());
    }

    @Test public void atat1SemRespostaOuSemPromptNaoEscreveNadaAntesDoPrompt() {
        // sem nenhuma resposta ao ATAT1: o init aborta; nenhum comando é escrito depois dele
        Script t = new Script();
        t.setAdaptiveTimingTrial(true);
        t.respond("ELM327 v1.5\r\r>");
        for (int i = 1; i <= 4; i++) t.respond("OK\r\r>");
        t.respond();                  // ATAT1: nada chega (timeout)
        try {
            session(t).init();
            fail("timeout devia propagar");
        } catch (ObdException.Timeout expected) { /* ok */ }
        assertEquals("ATAT1\r", t.written.get(t.written.size() - 1));
        assertEquals(6, t.written.size());

        // resposta sem '>' (prompt ausente): idem, e um novo send() sem '>' não escreve
        Script u = new Script();
        u.setAdaptiveTimingTrial(true);
        u.respond("ELM327 v1.5\r\r>");
        for (int i = 1; i <= 4; i++) u.respond("OK\r\r>");
        u.respond("OK\r");            // sem '>'
        ElmSession s = session(u);
        try {
            s.init();
            fail("prompt ausente devia propagar");
        } catch (ObdException.Timeout expected) { /* ok */ }
        int before = u.written.size();
        try { s.send("010C"); fail(); } catch (ObdException.Timeout expected) { /* ok */ }
        assertEquals("nenhum comando extra enquanto o '>' falta", before, u.written.size());
    }

    // ------------------------------------------------------------------ fábrica (sem E/S)
    @Test public void fromPrefsPadraoDesligadoELigaSoComAChave() {
        Map<String, Object> m = new HashMap<>();
        m.put("obd_transport", "tcp");
        m.put("obd_tcp_enabled", true);
        m.put("obd_tcp_host", "203.0.113.9");
        Obd2VehicleProvider off = Obd2VehicleProvider.fromPrefs(prefs(m));
        assertFalse("padrão = ATAT0", off.transport().isAdaptiveTimingTrial());
        m.put(Obd2VehicleProvider.KEY_ADAPTIVE_TIMING_TRIAL, true);
        assertEquals("obd_adaptive_timing_trial", Obd2VehicleProvider.KEY_ADAPTIVE_TIMING_TRIAL);
        assertTrue(Obd2VehicleProvider.fromPrefs(prefs(m)).transport().isAdaptiveTimingTrial());
    }

    private static KeyValueStore prefs(final Map<String, Object> m) {
        return new KeyValueStore() {
            @Override public String getString(String k, String d) { return m.containsKey(k) ? (String) m.get(k) : d; }
            @Override public int getInt(String k, int d) { return m.containsKey(k) ? (Integer) m.get(k) : d; }
            @Override public boolean getBool(String k, boolean d) { return m.containsKey(k) ? (Boolean) m.get(k) : d; }
        };
    }
}
