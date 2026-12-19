package br.os308.shell.link;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;

import org.junit.Before;
import org.junit.Test;

import br.os308.shell.core.Prefs;
import br.os308.shell.link.LinkController.Action;
import br.os308.shell.link.LinkController.State;
import br.os308.shell.link.LinkTestKit.FakeClock;
import br.os308.shell.link.LinkTestKit.MapStore;

/** C12: decisor puro da ponte, com relógio falso. Nada de rede aqui. */
public class LinkControllerTest {
    private FakeClock clock;
    private LinkController c;

    @Before public void setUp() {
        clock = new FakeClock();
        c = new LinkController(clock);
    }

    private static IOException fail() { return new IOException("celular não respondeu"); }

    /** Liga, pareia (pino existe) e põe Wi-Fi. */
    private void ready() {
        c.setEnabled(true);
        c.setPaired(true);
        c.setNetwork(7);
    }

    @Test public void chaveDesligadaDeFabricaENadaAcontece() {
        assertFalse("Celular (ponte) nasce desligado", Prefs.phoneLinkEnabled(new MapStore()));
        assertEquals("a chave gravada é a documentada", false, new MapStore().getBool("phonelink_enabled", false));
        c.setPaired(true);
        c.setNetwork(7);
        for (int i = 0; i < 50; i++) { clock.advance(10_000); assertEquals(Action.NADA, c.tick()); }
        assertEquals(State.PARADO, c.state());
    }

    @Test public void ligarEDesligarAChavePersiste() {
        MapStore s = new MapStore();
        Prefs.setPhoneLinkEnabled(s, true);
        assertTrue(Prefs.phoneLinkEnabled(s));
        assertTrue(s.getBool("phonelink_enabled", false));
        Prefs.setPhoneLinkEnabled(s, false);
        assertFalse(Prefs.phoneLinkEnabled(s));
    }

    @Test public void estadosSemSessao() {
        c.setEnabled(true);
        assertEquals("ligada mas sem celular pareado", State.PARADO, c.state());
        c.setPaired(true);
        assertEquals("pareado mas sem Wi-Fi", State.AGUARDANDO_WIFI, c.state());
        assertEquals(Action.NADA, c.tick());
        c.setNetwork(7);
        assertEquals(Action.CONECTAR, c.tick());
        assertEquals(State.CONECTANDO, c.state());
        assertEquals("uma sessão por vez", Action.NADA, c.tick());
    }

    @Test public void esperaDe2_4_8_ate60s() {
        ready();
        long[] expected = {2_000, 4_000, 8_000, 16_000, 32_000, 60_000, 60_000};
        for (long e : expected) {
            assertEquals(Action.CONECTAR, c.tick());
            c.onEnded(fail());
            assertEquals(State.ESPERA, c.state());
            assertEquals(e, c.waitLeftMs());
            clock.advance(e - 1);
            assertEquals("ainda esperando", Action.NADA, c.tick());
            assertEquals(State.ESPERA, c.state());
            clock.advance(1);
        }
    }

    @Test public void trocaDeRedeNoMeioDaConexaoDerrubaEZeraAEspera() {
        ready();
        for (int i = 0; i < 3; i++) { assertEquals(Action.CONECTAR, c.tick()); c.onEnded(fail()); clock.advance(c.waitLeftMs()); }
        assertEquals(3, c.failures());
        assertEquals(Action.CONECTAR, c.tick());            // sessão em CONECTANDO
        c.setNetwork(8);                                    // troca de rede no meio
        assertEquals(0, c.failures());
        assertEquals(Action.FECHAR, c.tick());
        assertEquals("FECHAR sai uma vez só", Action.NADA, c.tick());
        c.onEnded(new IOException("Socket closed"));        // o socket caiu por causa do fechamento
        assertEquals("sem espera na rede nova", 0, c.waitLeftMs());
        assertEquals(Action.CONECTAR, c.tick());
        c.onEnded(fail());
        assertEquals("a espera recomeça em 2 s", 2_000, c.waitLeftMs());
    }

    @Test public void perderOWifiDuranteAEsperaEVoltarZeraAEspera() {
        ready();
        c.tick(); c.onEnded(fail()); clock.advance(2_000);
        c.tick(); c.onEnded(fail());
        assertEquals(4_000, c.waitLeftMs());
        c.setNetwork(0);
        assertEquals(State.AGUARDANDO_WIFI, c.state());
        c.setNetwork(7);
        assertEquals(0, c.waitLeftMs());
        assertEquals(Action.CONECTAR, c.tick());
    }

    @Test public void conexaoSaudavelZeraAEspera() {
        ready();
        for (int i = 0; i < 4; i++) { c.tick(); c.onEnded(fail()); clock.advance(c.waitLeftMs()); }
        assertEquals(Action.CONECTAR, c.tick());
        c.onConnected("Celular SIM");
        assertEquals(State.CONECTADO, c.state());
        clock.advance(LinkController.HEALTHY_MS);
        c.onPacket();
        c.onEnded(new IOException("enlace caiu"));
        assertEquals(0, c.failures());
        assertEquals(LinkController.BACKOFF_MIN_MS, c.waitLeftMs());
        assertEquals(LinkFailure.ENLACE_CAIU, c.failure());
    }

    @Test public void silencioDe60sPedeABateriaESemRespostaEm10sFechaParaReconectar() {
        ready();
        assertEquals(Action.CONECTAR, c.tick());
        c.onConnected("Celular SIM");
        clock.advance(59_999);
        assertEquals(Action.NADA, c.tick());
        clock.advance(1);
        assertEquals(Action.PEDIR_BATERIA, c.tick());
        assertEquals("pede uma vez", Action.NADA, c.tick());
        clock.advance(9_999);
        assertEquals(Action.NADA, c.tick());
        clock.advance(1);
        assertEquals(Action.FECHAR, c.tick());
        c.onEnded(new IOException("Socket closed"));
        assertEquals(LinkFailure.ENLACE_CAIU, c.failure());
        assertEquals(State.ESPERA, c.state());
        clock.advance(c.waitLeftMs());
        assertEquals(Action.CONECTAR, c.tick());
    }

    @Test public void qualquerPacoteCountaComoRespostaESegueVivo() {
        ready();
        c.tick();
        c.onConnected("Celular SIM");
        clock.advance(60_000);
        assertEquals(Action.PEDIR_BATERIA, c.tick());
        clock.advance(5_000);
        c.onPacket();
        clock.advance(10_000);
        assertEquals("respondeu: não fecha", Action.NADA, c.tick());
        clock.advance(60_000);
        assertEquals("novo silêncio pede de novo", Action.PEDIR_BATERIA, c.tick());
    }

    @Test public void desligarAChaveNoMeioDerrubaETudoParaDeVez() {
        ready();
        assertEquals(Action.CONECTAR, c.tick());
        c.onConnected("Celular SIM");
        c.setEnabled(false);
        assertEquals(Action.FECHAR, c.tick());
        c.onEnded(new IOException("enlace fechado"));
        assertEquals(State.PARADO, c.state());
        for (int i = 0; i < 30; i++) { clock.advance(30_000); assertEquals("desligada: nunca conecta", Action.NADA, c.tick()); }
        assertEquals(LinkFailure.NENHUMA, c.failure());
    }

    @Test public void pareamentoPedidoUmaTentativaPorPedidoSemRepetirSozinho() {
        c.setNetwork(7);
        assertFalse("função desligada: não pareia", c.requestPairing());
        assertEquals(LinkFailure.CHAVE_DESLIGADA, c.failure());
        c.setEnabled(true);
        c.setNetwork(0);
        assertFalse(c.requestPairing());
        assertEquals(LinkFailure.SEM_WIFI, c.failure());
        c.setNetwork(7);
        assertTrue(c.requestPairing());
        assertEquals(Action.CONECTAR, c.tick());
        assertTrue(c.sessionPairing());
        c.onPairCode("1A2B3C4D");
        assertEquals("1A2B3C4D", c.pairCode());
        c.onEnded(new java.net.SocketTimeoutException("Read timed out"));
        assertEquals(LinkFailure.TEMPO_ESGOTADO, c.failure());
        assertEquals("", c.pairCode());
        for (int i = 0; i < 10; i++) { clock.advance(60_000); assertEquals("sem tentativa sozinha", Action.NADA, c.tick()); }
        assertEquals(State.PARADO, c.state());
    }

    @Test public void pareamentoAceitoViraConexaoNormal() {
        c.setEnabled(true);
        c.setNetwork(7);
        assertTrue(c.requestPairing());
        assertEquals(Action.CONECTAR, c.tick());
        c.onPairCode("AAAA0000");
        c.onConnected("Celular SIM");
        assertTrue(c.paired());
        assertEquals("", c.pairCode());
        assertEquals("Celular SIM", c.phoneName());
        assertFalse(c.pairingWanted());
        assertFalse(c.sessionPairing());
        c.onEnded(new IOException("enlace caiu"));
        clock.advance(2_000);
        assertEquals("pareado: reconecta sozinho, sem pedir par", Action.CONECTAR, c.tick());
        assertFalse(c.sessionPairing());
    }

    @Test public void falhaQueExigeOUsuarioPaStentativasAteAgirOuTrocarDeRede() {
        ready();
        assertEquals(Action.CONECTAR, c.tick());
        c.onEnded(new IOException("certificado do celular mudou: parear de novo"));
        assertEquals(LinkFailure.CERTIFICADO_MUDOU, c.failure());
        assertEquals(State.PARADO, c.state());
        clock.advance(10 * 60_000);
        assertEquals(Action.NADA, c.tick());
        c.setNetwork(9);
        assertEquals("rede nova = nova chance", Action.CONECTAR, c.tick());
    }

    @Test public void esquecerApagaOEstadoNaHora() {
        ready();
        c.tick();
        c.onConnected("Celular SIM");
        c.forget();
        assertFalse(c.paired());
        assertEquals("", c.phoneName());
        assertEquals(Action.FECHAR, c.tick());
        c.onEnded(new IOException("enlace fechado"));
        assertEquals(State.PARADO, c.state());
        assertEquals(Action.NADA, c.tick());
    }

    @Test public void abortarSessaoIgnoraFimTardio() {
        ready();
        c.tick();
        c.onConnected("x");
        c.abortSession();
        c.setEnabled(false);
        c.onEnded(new IOException("enlace caiu"));   // fim tardio da thread antiga
        assertEquals(State.PARADO, c.state());
        assertEquals(LinkFailure.NENHUMA, c.failure());
    }
}
