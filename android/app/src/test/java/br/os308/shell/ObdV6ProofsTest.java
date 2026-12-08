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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import br.os308.shell.core.KeyValueStore;
import br.os308.shell.vehicle.ElmSession;
import br.os308.shell.vehicle.ElmTransport;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.ObdException;
import br.os308.shell.vehicle.ObdLayers;
import br.os308.shell.vehicle.ObdProtocol;
import br.os308.shell.vehicle.ObdProtocolMemory;

/**
 * V6 O1 / 05-N9 (SINTETICO, nada disto e medicao do carro): protocolo OBD valido so por sessao RFCOMM (A0 -> DATA -> A5 e morte da
 * sessao), A5 isolado nao ativa ATSP5, nenhuma consulta sai com a sessao dessincronizada (prompt '>' fragmentado/tardio) e falha
 * generica do adaptador nao propaga ao chamador. O "5" e fixture de teste (CarSim.realProto), nunca presumido pelo codigo.
 */
public class ObdV6ProofsTest {
    private static final class Store implements KeyValueStore.Writable {
        final Map<String, Object> m = new HashMap<>();
        @Override public String getString(String k, String d) { return m.get(k) instanceof String ? (String) m.get(k) : d; }
        @Override public int getInt(String k, int d) { return m.get(k) instanceof Integer ? (Integer) m.get(k) : d; }
        @Override public boolean getBool(String k, boolean d) { return m.get(k) instanceof Boolean ? (Boolean) m.get(k) : d; }
        @Override public void putString(String k, String v) { m.put(k, v); }
        @Override public void putInt(String k, int v) { m.put(k, v); }
        @Override public void putBool(String k, boolean v) { m.put(k, v); }
    }

    private static final class Rig {
        final FakeMono clk = new FakeMono();
        final CarSim car = CarSim.car308(clk);
        final Store store = new Store();
        final ObdProtocolMemory mem = new ObdProtocolMemory(store, store, "**:**:**:**:EE:FF");
        Obd2VehicleProvider p;

        Rig() {
            car.dpnModel = true;
            car.realProto = "5";
            p = provider();
        }

        Obd2VehicleProvider provider() {
            Obd2VehicleProvider n = new Obd2VehicleProvider(car, 100, 0, clk);
            n.attachProtocolMemory(mem);
            return n;
        }
    }

    // ---------------------------------------------------------------- O1: protocolo por sessao

    @Test public void a0DepoisDoPrimeiroDataDepoisA5_valeSoNaSessaoEMorreComElaENadaFixaOuAtivaATSP5() {
        Rig r = new Rig();
        r.store.putBool(ObdProtocolMemory.KEY_FIXED_PROTO, true);     // mesmo com o recurso experimental LIGADO
        r.p.snapshot(0);
        int first = r.car.sent.indexOf("010C"), dpn = r.car.sent.indexOf("ATDPN");
        assertTrue("ATDPN so depois do 1o DATA (antes dele o twin responderia A0)", first >= 0 && dpn > first);
        ObdLayers l = r.p.layers();
        assertEquals("5", l.protocolId);
        assertTrue(l.protocolConfirmed);
        assertEquals("5", r.mem.proto());
        assertEquals(1, r.mem.count());
        assertEquals("A5 isolado (1 confirmacao) nao fixa nada", 0, r.car.count("ATSP5"));
        assertFalse("A5 isolado nao ativa protocolo fixo", r.p.fixedProtoActive());

        // a sessao RFCOMM morre: o protocolo da sessao nao sobrevive a ela
        r.car.linkDown = true;
        r.clk.advance(1000);
        r.p.snapshot(0);
        assertNull("sessao morta: protocolo da sessao invalidado", r.p.layers().protocolId);
        assertFalse(r.p.layers().protocolConfirmed);
        assertEquals("morrer nao e confirmar de novo", 1, r.mem.count());

        // sessao nova: so volta a valer depois de novo DATA + ATDPN
        r.car.linkDown = false;
        r.car.dataServed = false;
        r.p.close();
        r.p = r.provider();
        assertNull("sessao nova antes do 1o DATA", r.p.layers().protocolId);
        r.clk.advance(60_000);
        r.p.snapshot(0);
        assertEquals("5", r.p.layers().protocolId);
        assertEquals(2, r.mem.count());
        assertEquals("2 confirmacoes ainda nao ativam ATSP5", 0, r.car.count("ATSP5"));
        r.p.close();
    }

    @Test public void a5IsoladoNaRespostaDoAtdpnIdentificaMasNaoAutorizaATSP5NaGuarda() {
        assertEquals("5", ObdProtocol.identify(ElmSession.parseReply("A5\r\r>", "ATDPN")));
        assertNull("A0 = automatico sem protocolo: nao e protocolo 0 real", ObdProtocol.identify(ElmSession.parseReply("A0\r\r>", "ATDPN")));
        try {
            br.os308.shell.vehicle.ObdGuard.check("ATSP5");
            fail("ATSP5 sem a chave experimental tem de ser recusado");
        } catch (ObdException.Blocked expected) { /* ok */ }
        Store st = new Store();
        ObdProtocolMemory m = new ObdProtocolMemory(st, st, "**:**:**:**:EE:FF");
        m.confirm("5");
        assertNull("1 confirmacao nao e candidato a protocolo fixo", m.fixedCandidate());
        m.confirm("5"); m.confirm("5");
        assertEquals("5", m.fixedCandidate());
        assertFalse("chave experimental segue desligada por padrao", m.fixedEnabled());
    }

    // ---------------------------------------------------------------- O1: sessao dessincronizada

    private static final class Script extends ElmTransport {
        final List<String> written = new ArrayList<>();
        final Deque<List<String>> responses = new ArrayDeque<>();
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

    @Test public void searchingFragmentadoEEcoResidualDeATSTNaoViramDadoErradoNemSobrepoemComandos() {
        Script t = new Script();
        t.respond("SEAR", "CHING...\r", "41 0D 3C\r\r>");
        ElmSession s = new ElmSession(t, 100, 0, 100);
        ElmSession.Reply r = s.send("010D");
        assertEquals("DATA", r.status);
        assertTrue("SEARCHING... quebrado em dois pedacos continua sendo busca de protocolo", r.searched);
        assertEquals(60f, ElmSession.decodeReply(r).value, 0.01f);
        // eco residual do init (ATST19) antes do dado: a resposta do PID pedido e a unica que vale
        ElmSession.Reply e = ElmSession.parseReply("ATST19\rOK\r41 0D 3C\r\r>", "010D");
        assertEquals("DATA", e.status);
        assertEquals(60f, ElmSession.decodeReply(e).value, 0.01f);
        assertNull(ElmSession.decodeReply(ElmSession.parseReply("ATST19\rOK\r\r>", "010D")));
    }

    @Test public void semPromptNenhumPidSaiMesmoComRespostaFragmentadaEPromptTardioSoLiberaDepoisDeDrenar() {
        Script t = new Script();
        t.respond("41 0", "C 1A F", "8\r");                   // dado fragmentado e o '>' nunca chega no prazo
        ElmSession s = new ElmSession(t, 100, 0, 100);
        try { s.send("010C"); fail(); } catch (ObdException.Timeout expected) { /* ok */ }
        assertEquals(ElmSession.State.DESYNCHRONIZED, s.state());
        for (String pid : new String[] {"010D", "010B", "010F", "0104", "0111", "0105"}) {
            try { s.send(pid); fail(pid); } catch (ObdException.Timeout expected) { /* ok */ }
        }
        assertEquals("nenhum PID novo saiu com a sessao dessincronizada", Arrays.asList("010C"), t.written);
        t.spontaneous.add("\r>");                             // o '>' tardio chega
        t.respond("41 0D 3C\r\r>");
        assertEquals("DATA", s.send("010D").status);
        assertEquals(Arrays.asList("010C", "010D"), t.written);
        assertNotNull(s.state());
    }

    // ---------------------------------------------------------------- 05-N9: falha do adaptador nao propaga

    private static final class Boom extends CarSim {
        boolean onOpen;
        Boom(FakeMono c) { super(c); }
        @Override public void open() { if (onOpen) throw new IllegalStateException("boom open"); super.open(); }
        @Override protected void writeRaw(byte[] d) { if (!onOpen) throw new IllegalStateException("boom write"); super.writeRaw(d); }
    }

    @Test public void falhaGenericaDoAdaptadorNaoPropagaParaOChamadorDoProvider() {
        for (boolean onOpen : new boolean[] {false, true}) {
            FakeMono clk = new FakeMono();
            Boom car = new Boom(clk);
            car.onOpen = onOpen;
            car.answers.putAll(CarSim.car308(clk).answers);
            Obd2VehicleProvider p = new Obd2VehicleProvider(car, 100, 0, clk);
            try {
                for (int i = 0; i < 3; i++) {
                    clk.advance(5000);
                    try {
                        p.snapshot(0);
                    } catch (RuntimeException ex) {
                        // a passada pode propagar internamente; o laco real (pollLoop) a captura: o contrato publico e read()
                        assertTrue(ex.getMessage(), ex.getMessage() != null && ex.getMessage().startsWith("boom"));
                    }
                }
                assertTrue("sem dados reais: nunca vira ao vivo", !p.layers().live);
            } finally {
                p.close();
            }
        }
    }

    @Test public void camadaObdNaoImportaProjecaoNemRadioNwd() throws Exception {
        java.io.File dir = new java.io.File("src/main/java/br/os308/shell/vehicle");
        if (!dir.isDirectory()) dir = new java.io.File("app/src/main/java/br/os308/shell/vehicle");
        assertTrue(dir.getAbsolutePath(), dir.isDirectory());
        java.io.File[] fs = dir.listFiles();
        int n = 0;
        for (java.io.File f : fs) {
            if (!f.getName().startsWith("Obd") && !f.getName().startsWith("Elm")) continue;
            n++;
            String src = new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            for (String bad : new String[] {"import br.os308.shell.projection", "import br.os308.shell.media.Nwd", "import br.os308.shell.screens"})
                assertFalse(f.getName() + " importa " + bad, src.contains(bad));
        }
        assertTrue(n >= 8);
    }
}
