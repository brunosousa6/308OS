package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import br.os308.shell.BtFakes.FakeConnector;
import br.os308.shell.BtFakes.FakeEnv;
import br.os308.shell.BtFakes.FakeRaw;
import br.os308.shell.vehicle.BluetoothTransport;
import br.os308.shell.vehicle.ObdCause;
import br.os308.shell.vehicle.ObdException;
import br.os308.shell.vehicle.TimedConnect;

/**
 * Cenários do enlace Bluetooth com a pilha GOC da central (SINTÉTICOS, relógio falso, sem threads, sem tempo real):
 * connect preso por 76 s, escrita presa por 23 s, EOF, vaga SPP presa, callback tardio de geração antiga. O que se prova:
 * single-flight (nenhum connect/fallback/write por cima de uma operação pendente) e causas tipadas.
 */
public class BtLinkScenariosTest {
    private static final String MAC = "AA:BB:CC:DD:EE:FF";

    private final FakeMono clk = new FakeMono();
    private final FakeEnv env = new FakeEnv(clk);
    private final TimedConnect flight = new TimedConnect(env);
    private final FakeConnector conn = new FakeConnector(flight);
    private final BluetoothTransport t = new BluetoothTransport(MAC, conn, 10_000, flight);

    /** O registro por endereço faz o provedor/transporte recriado (reloadObd) enxergar a operação abandonada do antigo. */
    @Test public void registroPorEnderecoDaOMesmoFlightAoTransporteRecriado() {
        TimedConnect.resetShared();
        try {
            BluetoothTransport a = new BluetoothTransport(MAC);
            BluetoothTransport b = new BluetoothTransport(MAC.toLowerCase());
            BluetoothTransport c = new BluetoothTransport("11:22:33:44:55:66");
            assertTrue(a.flight() == b.flight());
            assertFalse(a.flight() == c.flight());
        } finally {
            TimedConnect.resetShared();
        }
    }

    @Test public void connectRetornaSemEntradaSaidaAbreOEnlace() {
        t.open();
        assertTrue(t.isConnected());
        assertEquals(1, conn.opens);
        assertEquals(0, conn.raws.get(0).closes);
    }

    /** Campo 2026-12-01: connect parado 76 s com watchdog de 10 s. Nada de segundo connect nem de fallback por cima. */
    @Test public void connectPresoPor76sNaoDisparaFallbackNemOutroConnectPorCima() {
        env.defer = true;                                   // o connect do socket seguro fica preso
        long t0 = clk.nowMs();
        try {
            t.open();
            fail();
        } catch (ObdException.Transport ex) {
            assertEquals(ObdCause.PENDING_BLOCKED, ex.obdCause());
            assertFalse("mensagem sem o MAC completo", String.valueOf(ex.getMessage()).contains(MAC));
        }
        assertEquals("só o prazo do connect + a espera limitada da thread", 10_000 + TimedConnect.ABORT_GRACE_MS, clk.nowMs() - t0);
        assertEquals("nenhum fallback inseguro por cima do pendente", 1, conn.opens);
        assertEquals(1, env.starts);
        assertTrue(t.isBlocked());
        assertEquals("o close() do prazo foi chamado", 1, conn.raws.get(0).closes);
        // tentativas seguintes (ex.: laço de reconexão) não iniciam NADA enquanto a operação abandonada não voltar
        for (int i = 0; i < 20; i++) {
            clk.advance(3_000);
            try {
                t.open();
                fail();
            } catch (ObdException.Transport ex) {
                assertEquals(ObdCause.PENDING_BLOCKED, ex.obdCause());
            }
        }
        assertEquals(1, env.starts);
        assertEquals(1, conn.opens);
        // 76 s depois o connect abandonado volta: o socket é fechado na hora (libera a vaga SPP), sem virar link
        clk.advance(76_000);
        env.defer = false;
        env.runQueued();
        assertFalse(t.isBlocked());
        assertEquals("fechado uma vez so (sem close duplicado)", 1, conn.raws.get(0).closes);
        assertFalse(t.isConnected());
        t.open();                                           // agora sim, uma nova operação
        assertTrue(t.isConnected());
        assertEquals(2, env.starts);
    }

    /** Campo 2026-12-01: write travado ~23 s numa conexão que o adaptador não confirma. */
    @Test public void escritaPresaPor23sFechaOSocketENaoAbreOutraEscrita() {
        t.open();
        FakeRaw raw = conn.raws.get(0);
        env.defer = true;
        try {
            t.sendLine("ATZ");
            fail();
        } catch (ObdException.Transport ex) {
            assertEquals(ObdCause.WRITE_TIMEOUT, ex.obdCause());
        }
        assertFalse("o socket foi fechado", t.isConnected());
        assertTrue(t.isBlocked());
        assertTrue(raw.closes >= 1);
        assertEquals("a escrita presa não escreveu nada", 0, raw.written.size());
        // reconectar com a escrita abandonada ainda viva é recusado, sem criar thread
        int starts = env.starts;
        try {
            t.open();
            fail();
        } catch (ObdException.Transport ex) {
            assertEquals(ObdCause.PENDING_BLOCKED, ex.obdCause());
        }
        assertEquals(starts, env.starts);
        assertEquals(1, conn.opens);
        clk.advance(23_000);
        env.defer = false;
        env.runQueued();                                    // a escrita tardia termina: nada é reaproveitado
        assertFalse(t.isBlocked());
        t.open();
        assertTrue(t.isConnected());
    }

    @Test public void eofDoAdaptadorViraCausaTipadaEFechaOEnlace() {
        FakeRaw raw = conn.add(new FakeRaw());
        t.open();
        raw.eof = true;
        try {
            t.read(100);
            fail();
        } catch (ObdException.Transport ex) {
            assertEquals(ObdCause.EOF, ex.obdCause());
        }
        assertFalse(t.isConnected());
        assertEquals(1, raw.closes);
    }

    @Test public void vagaSppPresaAllClientsAreConnectedEClassificadaSemDependerDoTexto() {
        FakeRaw a = conn.add(new FakeRaw());
        FakeRaw b = conn.add(new FakeRaw());
        a.connectErr = new IOException("read failed, socket might closed or timeout, read ret: -1 (all clients are connected)");
        b.connectErr = new IOException("all clients are connected");
        try {
            t.open();
            fail();
        } catch (ObdException.Transport ex) {
            assertEquals(ObdCause.SLOT_STUCK, ex.obdCause());
            assertFalse(String.valueOf(ex.getMessage()).contains(MAC));
        }
        assertEquals("erro real (não pendente) ainda permite o fallback inseguro", 2, conn.opens);
        assertFalse(conn.secureFlags.get(1));
        assertFalse(t.isBlocked());
    }

    /** Callback tardio de geração antiga: o ACC/GOC mudou no meio do open(); o socket não é adotado. */
    @Test public void resultadoDeGeracaoAntigaEDescartadoEFechado() {
        conn.afterConnect = new Runnable() {
            @Override public void run() { t.newGeneration(); }
        };
        try {
            t.open();
            fail();
        } catch (ObdException.Transport ex) {
            assertEquals(ObdCause.STALE_GENERATION, ex.obdCause());
        }
        assertFalse(t.isConnected());
        assertEquals("o socket da geração antiga foi fechado", 1, conn.raws.get(0).closes);
        conn.afterConnect = null;
        t.open();
        assertTrue(t.isConnected());
    }

    @Test public void escritaNormalPassaPeloSingleFlightEChegaAoSocket() {
        t.open();
        t.sendLine("ATZ");
        assertEquals("ATZ\r", new String(conn.raws.get(0).written.toByteArray(), StandardCharsets.US_ASCII));
        assertEquals(0, flight.refusedCount());
        assertNotNull(t.flight());
    }

    @Test public void escritaComSocketQueRecusaViraTransportComCausaPeerClosed() {
        FakeRaw raw = conn.add(new FakeRaw());
        t.open();
        raw.writeErr = new IOException("Broken pipe");
        try {
            t.sendLine("ATZ");
            fail();
        } catch (ObdException.Transport ex) {
            assertEquals(ObdCause.PEER_CLOSED, ex.obdCause());
        }
        assertFalse(t.isConnected());
    }

    // ------------------------------------------------------------------ I2: fallback inseguro só após recusa imediata

    @Test public void brokenPipeNoConnectSeguroNaoTentaOInseguro() {
        FakeRaw a = conn.add(new FakeRaw());
        a.connectErr = new IOException("read failed: Broken pipe");
        try {
            t.open();
            fail();
        } catch (ObdException.Transport ex) {
            assertEquals(ObdCause.PEER_CLOSED, ex.obdCause());
            assertFalse(ex.isAbandoned());
        }
        assertEquals("a central fechou o socket: nada de 2º connect", 1, conn.opens);
    }

    @Test public void eofNoConnectSeguroNaoTentaOInseguro() {
        FakeRaw a = conn.add(new FakeRaw());
        a.connectErr = new IOException("conexao encerrada pelo adaptador");
        try {
            t.open();
            fail();
        } catch (ObdException.Transport ex) {
            assertEquals(ObdCause.EOF, ex.obdCause());
        }
        assertEquals(1, conn.opens);
    }

    @Test public void recusaImediataDoSeguroAindaTentaOInseguro() {
        FakeRaw a = conn.add(new FakeRaw());
        a.connectErr = new IOException("Connection refused");
        t.open();
        assertTrue(t.isConnected());
        assertEquals(2, conn.opens);
        assertFalse(conn.secureFlags.get(1));
    }

    /** Prazo estourado cuja thread voltou na espera limitada (sem BLOCKED): continua sem fallback inseguro. */
    @Test public void prazoQueVoltouNaGracaNaoTentaOInseguroNemEAbandono() {
        final FakeEnv graceEnv = new FakeEnv(clk) {
            @Override public boolean await(TimedConnect.Flight f, long ms) {
                boolean r = super.await(f, ms);
                if (!r && ms == TimedConnect.ABORT_GRACE_MS) runQueued();
                return f.isDone();
            }
        };
        TimedConnect fl = new TimedConnect(graceEnv);
        FakeConnector c = new FakeConnector(fl);
        BluetoothTransport tr = new BluetoothTransport(MAC, c, 10_000, fl);
        graceEnv.defer = true;
        try {
            tr.open();
            fail();
        } catch (ObdException.Transport ex) {
            assertEquals(ObdCause.CONNECT_TIMEOUT, ex.obdCause());
            assertFalse("a thread voltou: não é abandono", ex.isAbandoned());
        }
        assertEquals("nenhum fallback inseguro", 1, c.opens);
        assertFalse(tr.isBlocked());
    }

    /** M4: interrupção do chamador não é prazo: causa CANCELLED, sem abandono e sem fallback. */
    @Test public void interrupcaoNoConnectEhCancelledSemAbandonoNemFallback() {
        env.defer = true;
        Thread.currentThread().interrupt();
        try {
            t.open();
            fail();
        } catch (ObdException.Transport ex) {
            assertEquals(ObdCause.CANCELLED, ex.obdCause());
            assertFalse(ex.isAbandoned());
        } finally {
            Thread.interrupted();
        }
        assertEquals(1, conn.opens);
    }

    /** M4: a causa da escrita vem da causa tipada da falha, não de uma busca de texto. */
    @Test public void escritaPresaTemCausaTipadaDeEscrita() {
        t.open();
        env.defer = true;
        try {
            t.sendLine("ATZ");
            fail();
        } catch (ObdException.Transport ex) {
            assertEquals(ObdCause.WRITE_TIMEOUT, ex.obdCause());
            assertTrue(ex.isAbandoned());
        }
    }
}
