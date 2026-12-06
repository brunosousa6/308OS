package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;

import br.os308.shell.vehicle.ElmSession;
import br.os308.shell.vehicle.ElmTransport;
import br.os308.shell.vehicle.Obd2Decoder;
import br.os308.shell.vehicle.ObdException;

/**
 * ELM327 como máquina de estados (SINTÉTICO): um comando por vez, o prompt '>' fecha a transação, ressincronização só
 * drena (nunca escreve). O transporte falso entrega, por comando, a sequência de pedaços roteirizada; "" = leitura vazia
 * (prazo expirado).
 */
public class ElmSessionSyncTest {
    private static final class Script extends ElmTransport {
        final List<String> written = new ArrayList<>();
        final Deque<List<String>> responses = new ArrayDeque<>();
        /** Bytes que chegam sozinhos (resposta tardia/prompt tardio), consumidos quando não há resposta roteirizada. */
        final Deque<String> spontaneous = new ArrayDeque<>();
        private Deque<String> current = new ArrayDeque<>();
        @Override public boolean isSimulated() { return false; }
        @Override public String kind() { return "script"; }
        @Override public void open() { }
        @Override public void close() { }
        @Override protected void writeRaw(byte[] d) {
            written.add(new String(d, StandardCharsets.US_ASCII).replace("\r", ""));
            List<String> r = responses.poll();
            current = new ArrayDeque<>(r == null ? new ArrayList<String>() : r);
        }
        @Override protected byte[] readRaw(long t) {
            String c = !current.isEmpty() ? current.poll() : spontaneous.poll();
            return c == null ? new byte[0] : c.getBytes(StandardCharsets.US_ASCII);
        }
        void respond(String... chunks) { responses.add(Arrays.asList(chunks)); }
    }

    private static ElmSession session(Script t) { return new ElmSession(t, 100, 0, 100); }

    @Test public void respostaFragmentadaEPromptNoFimFechamATransacao() {
        Script t = new Script();
        t.respond("41 0", "C 1A F", "8\r\r", ">");
        ElmSession s = session(t);
        ElmSession.Reply r = s.send("010C");
        assertEquals("DATA", r.status);
        assertEquals(1726f, ElmSession.decodeReply(r).value, 0.01f);
        assertEquals(ElmSession.State.IDLE, s.state());
    }

    @Test public void ecoNaPrimeiraLinhaEMultiplasEcusAceitaAPrimeiraRespostaDoPidPedido() {
        Script t = new Script();
        t.respond("010D\r41 0D 3C\r41 0D 3D\r\r>");
        ElmSession.Reply r = session(t).send("010D");
        assertEquals("DATA", r.status);
        assertEquals(60f, ElmSession.decodeReply(r).value, 0.01f);   // 1ª ECU; a 2ª não mistura valores
    }

    @Test public void searchingMarcaABuscaDeProtocoloEOStatusFinalVale() {
        Script t = new Script();
        t.respond("SEARCHING...\r", "41 0D 3C\r\r>");
        ElmSession.Reply r = session(t).send("010D");
        assertEquals("DATA", r.status);
        assertTrue(r.searched);
    }

    @Test public void stoppedUnableToConnectNoDataELixoNuncaViramDado() {
        String[][] cases = {{"STOPPED\r\r>", "STOPPED"}, {"UNABLE TO CONNECT\r\r>", "UNABLE TO CONNECT"},
            {"NO DATA\r\r>", "NO DATA"}, {"\u0000\u0000?#@!\r\r>", "OTHER"}, {"\r\r>", "EMPTY"}};
        for (String[] c : cases) {
            Script t = new Script();
            t.respond(c[0]);
            ElmSession.Reply r = session(t).send("010D");
            assertEquals(c[0], c[1], r.status);
            assertNull(ElmSession.decodeReply(r));
        }
    }

    @Test public void respostaDeOutroPidOuModoNuncaViraDadoDoPidPedido() {
        for (String raw : new String[] {"41 0C 1A F8\r\r>", "41 0D\r\r>", "43 01 33\r\r>", "7F 01 12\r\r>"}) {
            ElmSession.Reply r = ElmSession.parseReply(raw, "010D");
            assertFalse(raw, "DATA".equals(r.status));
            assertNull(raw, ElmSession.decodeReply(r));
        }
    }

    @Test public void stoppedSoReenviaDepoisDoPrompt() {
        Script t = new Script();
        t.respond("STOPPED\r\r>");
        t.respond("41 0D 3C\r\r>");
        ElmSession s = new ElmSession(t, 100, 1, 100);
        assertEquals("DATA", s.send("010D").status);
        assertEquals(Arrays.asList("010D", "010D"), t.written);
    }

    /** Resposta sem o '>' no prazo: NADA novo é escrito até o prompt aparecer; a resposta tardia é descartada. */
    @Test public void semPromptNadaNovoEEnviadoERespostaTardiaNaoContaParaOProximo() {
        Script t = new Script();
        t.respond("41 0C 1A F8\r", "");                 // chegou o dado, não chegou o '>' dentro do prazo
        ElmSession s = session(t);
        try {
            s.send("010C");
            fail();
        } catch (ObdException.Timeout expected) { /* ok */ }
        assertEquals(ElmSession.State.DESYNCHRONIZED, s.state());
        // ainda sem prompt: a tentativa seguinte só drena e falha SEM escrever o comando novo
        try {
            s.send("010D");
            fail();
        } catch (ObdException.Timeout expected) { /* ok */ }
        assertEquals(Arrays.asList("010C"), t.written);
        assertEquals(1, s.resyncCount() >= 1 ? 1 : 0);
        // o '>' chega tarde: drena (descarta o que veio) e só então envia
        t.spontaneous.add("41 0C 1A F8\r\r>");
        t.respond("41 0D 3C\r\r>");
        ElmSession.Reply r = s.send("010D");
        assertEquals("DATA", r.status);
        assertEquals("o valor do 010D não é o do 010C tardio", 60f, ElmSession.decodeReply(r).value, 0.01f);
        assertEquals(Arrays.asList("010C", "010D"), t.written);
        assertEquals(ElmSession.State.IDLE, s.state());
    }

    @Test public void retryAposTimeoutSoComPromptConfirmado() {
        Script t = new Script();
        t.respond("");                                   // 1ª tentativa: nada
        t.respond("41 0D 3C\r\r>");
        t.spontaneous.add("\r>");                        // o '>' da 1ª chega logo depois do prazo
        ElmSession s = new ElmSession(t, 100, 1, 100);
        assertEquals("DATA", s.send("010D").status);
        assertEquals(Arrays.asList("010D", "010D"), t.written);
    }

    @Test public void semPromptNuncaHaReenvioNemCrVazio() {
        Script t = new Script();
        t.respond("");
        ElmSession s = new ElmSession(t, 100, 3, 100);   // 3 retries permitidos, mas sem '>' nenhum vale
        try {
            s.send("010D");
            fail();
        } catch (ObdException.Timeout expected) { /* ok */ }
        assertEquals("um único envio", Arrays.asList("010D"), t.written);
        for (String w : t.written) assertTrue("nunca CR vazio como sonda", w.trim().length() > 0);
    }

    @Test public void bufferExcedidoDescartaOLixoEDevolveErroSemEstourarMemoria() {
        Script t = new Script();
        StringBuilder lixo = new StringBuilder();
        for (int i = 0; i < 6000; i++) lixo.append('A');
        t.respond(lixo.toString(), "\r>");
        ElmSession.Reply r = session(t).send("010D");
        assertEquals("ERROR", r.status);
        assertEquals(Arrays.asList("buffer excedido"), r.lines);
    }

    @Test public void initVerificaOAdaptadorPorIdentificacaoOuOk() {
        Script t = new Script();
        t.respond("ELM327 v1.5\r\r>");
        for (int i = 0; i < 7; i++) t.respond("OK\r\r>");
        ElmSession s = session(t);
        s.init();
        assertTrue(s.adapterVerified());
        assertNotNull(s.adapterId());
        Script q = new Script();
        for (int i = 0; i < 8; i++) q.respond("?\r\r>");
        ElmSession sq = session(q);
        sq.init();
        assertFalse("só '?': não é adaptador utilizável", sq.adapterVerified());
    }

    @Test public void resetLinkLimpaOEstadoDeUmSocketNovo() {
        Script t = new Script();
        t.respond("");
        ElmSession s = session(t);
        try { s.send("010D"); } catch (ObdException.Timeout ignored) { /* ok */ }
        assertEquals(ElmSession.State.DESYNCHRONIZED, s.state());
        s.resetLink();
        assertEquals(ElmSession.State.IDLE, s.state());
        assertTrue(Obd2Decoder.pidLen(0x0D) > 0);
    }

    /** M5: o Timeout de "nada foi enviado" é distinguível do Timeout de um comando que realmente foi enviado. */
    @Test public void timeoutDeNadaEnviadoEMarcadoENaoSeConfundeComODoComando() {
        Script t = new Script();
        t.respond("");                                   // o 010C foi enviado e não respondeu
        ElmSession s = session(t);
        try {
            s.send("010C");
            fail();
        } catch (ObdException.Timeout e) {
            assertFalse("foi enviado: é falha do PID", e.isNothingSent());
        }
        try {
            s.send("010D");
            fail();
        } catch (ObdException.Timeout e) {
            assertTrue("nada foi escrito: não é falha do PID", e.isNothingSent());
        }
        assertEquals(Arrays.asList("010C"), t.written);
    }

    /** M1: ATZ isolado como 1º passo de um init completo (ATAT0/ATSTC8 inclusos), só com init(true); sem isso nada é enviado. */
    @Test public void atzIsoladoSoNoInitDeRecuperacaoEComASequenciaCompleta() {
        Script t = new Script();
        t.respond("41 0C 1A F8\r", "");                 // o '>' nunca chega
        ElmSession s = session(t);
        try { s.send("010C"); fail(); } catch (ObdException.Timeout expected) { /* ok */ }
        assertEquals(ElmSession.State.DESYNCHRONIZED, s.state());
        try { s.init(); fail(); } catch (ObdException.Timeout e) { assertTrue(e.isNothingSent()); }
        assertEquals("init() comum não fura o gate do prompt", Arrays.asList("010C"), t.written);
        t.respond("ELM327 v1.5\r\r>");
        for (int i = 0; i < 7; i++) t.respond("OK\r\r>");
        s.init(true);
        List<String> expected = new ArrayList<>();
        expected.add("010C");
        expected.addAll(Arrays.asList(br.os308.shell.vehicle.ObdGuard.INIT_SEQUENCE));
        assertEquals("ATZ isolado + ATE0..ATAT0..ATSTC8..ATSP0, nada fora da lista fechada", expected, t.written);
        assertTrue(t.written.contains("ATAT0"));
        assertTrue(t.written.contains("ATSTC8"));
        assertTrue(s.adapterVerified());
        assertEquals(ElmSession.State.IDLE, s.state());
    }

    /** M1: só o PRIMEIRO comando do init de recuperação (ATZ) fura o gate; sem '>' depois dele o resto não é enviado. */
    @Test public void soOAtzFuraOGateDoPrompt() {
        Script t = new Script();
        t.respond("");
        ElmSession s = session(t);
        try { s.send("010C"); fail(); } catch (ObdException.Timeout expected) { /* ok */ }
        t.respond("ELM327 v1.5\r");                     // o ATZ respondeu mas sem o '>'
        try { s.init(true); fail(); } catch (ObdException.Timeout expected) { /* ok */ }
        assertEquals(Arrays.asList("010C", "ATZ"), t.written);
    }
}
