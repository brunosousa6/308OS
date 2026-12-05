package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import br.os308.shell.BtFakes.FakeEnv;
import br.os308.shell.vehicle.BluetoothTransport;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.ObdCause;
import br.os308.shell.vehicle.ObdLinkState;
import br.os308.shell.vehicle.SppConnector;
import br.os308.shell.vehicle.TimedConnect;

/**
 * Provedor OBD sobre o BluetoothTransport REAL (conector, TimedConnect e socket ELM falsos; relógio falso, sem threads e sem
 * esperar tempo real): as esperas da vaga SPP da GOC (reabertura escalonada, EOF, herança na recriação, quarentena de uma
 * operação abandonada que nunca volta) só aparecem com o transporte Bluetooth, não com o CarSim.
 */
public class ObdBtProviderTest {
    private static final String MAC = "AA:BB:CC:DD:EE:FF";

    /** Socket RFCOMM de um ELM327 falso: responde na hora a cada comando terminado em CR. */
    static final class ElmRaw implements SppConnector.RawSocket {
        volatile boolean unverified, noData, eof;
        IOException connectErr;
        int closes;
        final List<String> sent = new ArrayList<>();
        private final StringBuilder cmd = new StringBuilder();
        private final ByteArrayOutputStream rx = new ByteArrayOutputStream();
        private int pos;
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

        @Override public void connect() throws IOException { if (connectErr != null) throw connectErr; }

        @Override public InputStream in() {
            return new InputStream() {
                @Override public int available() { return eof ? 1 : rx.size() - pos; }

                @Override public int read() {
                    if (eof) return -1;
                    return pos < rx.size() ? rx.toByteArray()[pos++] & 0xFF : -1;
                }

                @Override public int read(byte[] b) {
                    if (eof) return -1;
                    byte[] all = rx.toByteArray();
                    int n = Math.min(b.length, all.length - pos);
                    System.arraycopy(all, pos, b, 0, n);
                    pos += n;
                    return n;
                }
            };
        }

        @Override public OutputStream out() {
            return new OutputStream() {
                @Override public void write(int b) {
                    if (b == '\r') {
                        respond(cmd.toString());
                        cmd.setLength(0);
                    } else {
                        cmd.append((char) b);
                    }
                }
            };
        }

        private void respond(String c) {
            sent.add(c);
            String a;
            if (unverified) a = "?";
            else if (c.startsWith("AT")) a = c.equals("ATZ") ? "ELM327 v1.5" : c.equals("ATDPN") ? "A0" : "OK";
            else if (noData) a = "NO DATA";
            else {
                a = PIDS.get(c);
                if (a == null) a = "NO DATA";
            }
            byte[] b = (a + "\r\r>").getBytes(StandardCharsets.US_ASCII);
            rx.write(b, 0, b.length);
        }

        @Override public void close() { closes++; }
    }

    private final FakeMono clk = new FakeMono();
    private final FakeEnv env = new FakeEnv(clk);
    private final TimedConnect flight = new TimedConnect(env);
    private final List<ElmRaw> raws = new ArrayList<>();
    private int opens;
    private final List<Boolean> secureFlags = new ArrayList<>();
    private ElmRaw nextRaw = new ElmRaw();

    private final BluetoothTransport.Connector conn = new BluetoothTransport.Connector() {
        @Override public BluetoothTransport.Link open(String address, boolean secure, int timeoutMs) throws IOException {
            opens++;
            secureFlags.add(secure);
            ElmRaw r = nextRaw;
            nextRaw = new ElmRaw();
            raws.add(r);
            return SppConnector.connect(r, flight, timeoutMs, "");
        }
    };

    private Obd2VehicleProvider provider() {
        return new Obd2VehicleProvider(new BluetoothTransport(MAC, conn, 10_000, flight), 100, 0, clk);
    }

    private static boolean ok(Obd2VehicleProvider p) {
        String s = p.lastInfo().status;
        return s.equals("ok") || s.equals("partial");
    }

    // ------------------------------------------------------------------ I1: reabertura escalonada 15/30/60 s

    @Test public void reaberturaEscalonaEmQuinzeTrintaSessentaSegundosEZeraComDado() {
        Obd2VehicleProvider p = provider();
        long[] waits = {15_000, 30_000, 60_000, 60_000};
        nextRaw.unverified = true;
        for (int i = 0; i < waits.length; i++) {
            p.snapshot(0);                                  // conecta, o adaptador não confirma: fecha para reabrir
            assertEquals("tentativa " + (i + 1), i + 1, opens);
            assertEquals("no_response", p.lastInfo().status);
            assertEquals(ObdLinkState.RECOVERING, p.linkState());
            assertEquals(waits[i], p.link().holdRemaining(clk.nowMs()));
            assertEquals(ObdCause.SETTLING, p.link().holdCause());
            clk.advance(waits[i] - 1);
            p.snapshot(0);
            assertEquals("1 ms antes da espera: nenhum connect", i + 1, opens);
            clk.advance(1);
            nextRaw.unverified = i < waits.length - 1;      // a última tentativa é de um adaptador bom
        }
        p.snapshot(0);                                      // espera vencida: conecta e tem DADO
        assertTrue(p.lastInfo().status, ok(p));
        assertEquals(waits.length + 1, opens);
        // com dado a série zera: a próxima reabertura volta a esperar 15 s
        ElmRaw live = raws.get(raws.size() - 1);
        live.noData = true;
        for (int i = 0; i < Obd2VehicleProvider.NO_DATA_PASSES_BEFORE_REINIT - 1; i++) p.snapshot(0);
        live.unverified = true;                             // o reinit (ATZ) não é confirmado: fecha para reabrir
        p.snapshot(0);
        assertEquals(1, p.reinitCount());
        assertEquals(15_000L, p.link().holdRemaining(clk.nowMs()));
    }

    // ------------------------------------------------------------------ I3: EOF e herança

    @Test public void eofDoAdaptadorEmEstadoDeProvedorEsperaAGracaDaGocComoBrokenPipe() {
        Obd2VehicleProvider p = provider();
        p.snapshot(0);
        assertTrue(ok(p));
        assertEquals(1, opens);
        raws.get(0).eof = true;                             // a central fechou o SPP
        p.snapshot(0);
        assertEquals("transport_error", p.lastInfo().status);
        assertEquals(ObdCause.EOF, p.lastInfo().cause);
        assertTrue(p.nextWaitMs("transport_error") >= Obd2VehicleProvider.GOC_RESTART_GRACE_MS);
        clk.advance(Obd2VehicleProvider.GOC_RESTART_GRACE_MS - 1);
        p.snapshot(0);
        assertEquals("graça de 15 s: nenhum connect", 1, opens);
        assertEquals(ObdLinkState.WAITING_GOC, p.linkState());
        clk.advance(1);
        p.snapshot(0);
        assertEquals(2, opens);
        assertTrue(ok(p));
    }

    @Test public void provedorRecriadoComSocketAbertoDoAntigoEsperaQuinzeSegundos() {
        Obd2VehicleProvider old = provider();
        old.snapshot(0);
        assertTrue(ok(old));
        Obd2VehicleProvider fresh = provider();
        fresh.inheritReleased(old);                         // VehicleApi.reloadObd: antes de old.close()
        fresh.snapshot(0);
        assertEquals("o antigo tinha socket: o novo não conecta já", 1, opens);
        clk.advance(Obd2VehicleProvider.GOC_RESTART_GRACE_MS - 1);
        fresh.snapshot(0);
        assertEquals(1, opens);
        old.close();
        clk.advance(1);
        fresh.snapshot(0);
        assertEquals(2, opens);
        assertTrue(ok(fresh));
    }

    @Test public void provedorRecriadoSemSocketNemPendenteDoAntigoConectaNaHora() {
        Obd2VehicleProvider old = provider();               // nunca conectou
        Obd2VehicleProvider fresh = provider();
        fresh.inheritReleased(old);
        fresh.snapshot(0);
        assertEquals(1, opens);
        assertTrue(ok(fresh));
    }

    @Test public void provedorRecriadoComOperacaoPendenteDoAntigoNaoConectaPorCima() {
        env.defer = true;                                   // o connect do antigo fica preso
        Obd2VehicleProvider old = provider();
        old.snapshot(0);
        assertEquals(ObdLinkState.BLOCKED, old.linkState());
        Obd2VehicleProvider fresh = provider();
        fresh.inheritReleased(old);
        fresh.snapshot(0);
        assertEquals("nada novo por cima da pendente", 1, opens);
        assertEquals(1, env.starts);
        assertEquals(ObdLinkState.BLOCKED, fresh.linkState());
    }

    // ------------------------------------------------------------------ I2: nunca o fallback inseguro depois de prazo

    @Test public void connectQueEstourouEFoiFechadoEsperaQuinzeSegundosSemFallbackInseguro() {
        final FakeEnv graceEnv = new FakeEnv(clk) {
            @Override public boolean await(TimedConnect.Flight f, long ms) {
                boolean r = super.await(f, ms);
                if (!r && ms == TimedConnect.ABORT_GRACE_MS) runQueued();   // o close() abortou: a thread volta na espera limitada
                return f.isDone();
            }
        };
        TimedConnect fl = new TimedConnect(graceEnv);
        final List<ElmRaw> mine = new ArrayList<>();
        BluetoothTransport.Connector c = new BluetoothTransport.Connector() {
            @Override public BluetoothTransport.Link open(String address, boolean secure, int timeoutMs) throws IOException {
                opens++;
                secureFlags.add(secure);
                ElmRaw r = new ElmRaw();
                mine.add(r);
                graceEnv.defer = mine.size() == 1;           // só o 1º connect fica preso até a espera limitada
                return SppConnector.connect(r, fl, timeoutMs, "");
            }
        };
        Obd2VehicleProvider p = new Obd2VehicleProvider(new BluetoothTransport(MAC, c, 10_000, fl), 100, 0, clk);
        p.snapshot(0);
        assertEquals("nenhum fallback inseguro depois do prazo", 1, opens);
        assertEquals(Boolean.TRUE, secureFlags.get(0));
        assertEquals(ObdCause.CONNECT_TIMEOUT, p.lastInfo().cause);
        assertFalse("a thread voltou na espera limitada: não há BLOCKED", p.link().isBlocked());
        assertEquals(15_000L, p.link().holdRemaining(clk.nowMs()));
        assertEquals(ObdCause.CONNECT_TIMEOUT, p.link().holdCause());
        clk.advance(14_999);
        p.snapshot(0);
        assertEquals(1, opens);
        clk.advance(1);
        p.snapshot(0);
        assertEquals(2, opens);
        assertTrue(ok(p));
    }

    // ------------------------------------------------------------------ C1: pendente que nunca volta fica BLOCKED

    @Test public void pendenteQueNuncaVoltaFicaBlockedSemReiniciarNemCriarOperacaoENaoRepublica() {
        env.defer = true;
        Obd2VehicleProvider p = provider();
        final int[] published = {0};
        p.setUpdateListener(new Runnable() { @Override public void run() { published[0]++; } });
        p.snapshot(0);
        assertEquals(ObdLinkState.BLOCKED, p.linkState());
        assertEquals(ObdCause.PENDING_BLOCKED, p.lastInfo().cause);
        clk.advance(10_000);
        p.snapshot(0);                                      // 1ª passada já em BLOCKED (a que publica o detalhe do BLOCKED)
        int pubAfterFirst = published[0];
        int transitions = p.link().transitionCount();
        for (int i = 0; i < 200; i++) {
            clk.advance(10_000);
            p.snapshot(0);
            assertEquals(ObdLinkState.BLOCKED, p.linkState());
            long w = p.nextWaitMs(p.lastInfo().status);
            assertTrue("espera de 5-10 s em BLOCKED: " + w, w >= 5_000 && w <= 10_000);
        }
        assertEquals("nenhuma operação nova", 1, env.starts);
        assertEquals(1, opens);
        assertEquals("estado só publicado na mudança", pubAfterFirst, published[0]);
        assertEquals("sem transições novas", transitions, p.link().transitionCount());
        // a pendente volta: quarentena de 30 s a partir do retorno; depois conecta
        env.defer = false;
        env.runQueued();
        p.snapshot(0);                                      // retorno visto
        assertEquals(ObdLinkState.BLOCKED, p.linkState());
        assertEquals(1, opens);
        clk.advance(29_999);
        p.snapshot(0);
        assertEquals(1, opens);
        clk.advance(1);
        p.snapshot(0);
        assertEquals(2, opens);
        assertTrue(ok(p));
    }

    // ------------------------------------------------------------------ M4: interrupção não é prazo esgotado

    @Test public void interrupcaoDuranteOConnectEhCancelledSemAbandonoNemEsperaNemFallback() {
        env.defer = true;
        Obd2VehicleProvider p = provider();
        Thread.currentThread().interrupt();
        try {
            p.snapshot(0);
        } finally {
            assertTrue("o flag segue ligado para o laço sair", Thread.interrupted());
        }
        assertEquals(ObdCause.CANCELLED, p.lastInfo().cause);
        assertFalse("cancelado não é abandono por prazo", p.link().isBlocked());
        assertEquals(0L, p.link().holdRemaining(clk.nowMs()));
        assertEquals("nenhum connect inseguro", 1, opens);
        assertFalse(p.lastInfo().detail, p.lastInfo().detail.contains("tempo esgotado"));
    }

    /**
     * reloadObd com um connect preso: o antigo é interrompido (CANCELLED, sem abandono), o novo herda a espera e, quando a
     * pendente volta e fecha o socket, a passada seguinte NÃO reconecta na hora: espera 15 s a partir do retorno.
     */
    @Test public void pendenteCanceladaQueVoltaTardeArmaEsperaDeQuinzeSegundosAntesDeReconectar() {
        env.defer = true;
        Obd2VehicleProvider old = provider();
        Thread.currentThread().interrupt();
        try {
            old.snapshot(0);
        } finally {
            assertTrue(Thread.interrupted());
        }
        assertEquals(ObdCause.CANCELLED, old.lastInfo().cause);
        assertFalse(old.link().isBlocked());
        Obd2VehicleProvider fresh = provider();
        fresh.inheritReleased(old);                         // a pendente está viva: o novo herda a espera de 15 s
        clk.advance(16_000);
        fresh.snapshot(0);                                  // vencida, mas a pendente segue viva: só recusa de entrada
        assertEquals(1, opens);
        assertEquals(1, env.starts);
        env.defer = false;
        env.runQueued();                                    // a pendente volta e fecha o socket AGORA
        fresh.snapshot(0);
        assertEquals("a passada seguinte não reconecta na hora", 1, opens);
        clk.advance(14_999);
        fresh.snapshot(0);
        assertEquals(1, opens);
        clk.advance(1);
        fresh.snapshot(0);
        assertEquals("15 s depois do retorno: reconecta", 2, opens);
        assertTrue(ok(fresh));
    }
}
