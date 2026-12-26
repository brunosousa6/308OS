package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import br.os308.shell.vehicle.BluetoothTransport;
import br.os308.shell.vehicle.ObdCause;
import br.os308.shell.vehicle.ObdException;
import br.os308.shell.vehicle.SppConnector;
import br.os308.shell.vehicle.TimedConnect;

/** Cancelamento de connect pendente por chamada: acorda quem espera, fecha o socket e mantém o single-flight (sem connect concorrente). */
public class CallAbortConnectTest {
    private static void waitUntil(Callable<Boolean> c) throws Exception {
        long end = System.currentTimeMillis() + 10_000;   // folga para carga; a condição satisfeita sai na hora
        while (!c.call() && System.currentTimeMillis() < end) Thread.sleep(5);
        assertTrue(c.call());
    }

    @Test public void abortPendingAcordaQuemEsperaESocketFecha() throws Exception {
        final TimedConnect flight = new TimedConnect();
        final CountDownLatch released = new CountDownLatch(1), inAction = new CountDownLatch(1);
        final AtomicInteger socketCloses = new AtomicInteger();
        ExecutorService ex = Executors.newSingleThreadExecutor();
        try {
            Future<Object> f = ex.submit(new Callable<Object>() {
                @Override public Object call() throws Exception {
                    flight.call(new TimedConnect.Action() {
                        @Override public void run() throws IOException {
                            inAction.countDown();
                        try { released.await(); } catch (InterruptedException e) { throw new IOException(e); }
                        }
                    }, new Closeable() {
                        @Override public void close() { socketCloses.incrementAndGet(); released.countDown(); }   // close aborta (caso bom)
                    }, 60_000, "conectar");
                    return null;
                }
            });
            assertTrue("connect falso entrado", inAction.await(3, TimeUnit.SECONDS));
            long t0 = System.nanoTime();
            assertTrue(flight.abortPending());
            try {
                f.get(3, TimeUnit.SECONDS);
                fail("deveria falhar com CANCELLED");
            } catch (ExecutionException e) {
                assertTrue(e.getCause() instanceof TimedConnect.Failure);
                assertEquals(ObdCause.CANCELLED, ((TimedConnect.Failure) e.getCause()).cause);
            }
            assertTrue("não esperou o prazo de 60 s", (System.nanoTime() - t0) / 1_000_000L < 3000);
            // o fechador da instância pode reclamar o close antes desta thread (Release fecha uma vez só; quem chega depois volta na hora)
            waitUntil(new Callable<Boolean>() { @Override public Boolean call() { return socketCloses.get() >= 1; } });
            waitUntil(new Callable<Boolean>() { @Override public Boolean call() { return !flight.isBlocked(); } });
            assertFalse("sem operação viva: abort não faz nada", flight.abortPending());
        } finally {
            ex.shutdownNow();
        }
    }

    /** Connect preso que o close NÃO aborta (a GOC): quem espera volta na hora, mas nada novo inicia enquanto a thread não voltar. */
    @Test public void connectPresoCancelaMantemSingleFlight() throws Exception {
        final TimedConnect flight = new TimedConnect();
        final CountDownLatch hard = new CountDownLatch(1), inAction = new CountDownLatch(1);
        final AtomicInteger connectorCalls = new AtomicInteger();
        BluetoothTransport.Connector conn = new BluetoothTransport.Connector() {
            @Override public BluetoothTransport.Link open(String a, boolean secure, int to) throws IOException {
                connectorCalls.incrementAndGet();
                flight.call(new TimedConnect.Action() {
                    @Override public void run() throws IOException {
                        inAction.countDown();   // evento real: o connect falso foi entrado
                        try { hard.await(); } catch (InterruptedException e) { throw new IOException(e); }
                    }
                }, new Closeable() { @Override public void close() { /* a GOC ignora o close */ } }, 60_000, "conectar");
                return new BluetoothTransport.Link() {
                    @Override public InputStream in() { return null; }
                    @Override public OutputStream out() { return null; }
                    @Override public void close() { }
                };
            }
        };
        final BluetoothTransport t = new BluetoothTransport("AA:BB:CC:DD:EE:FF", conn, 60_000, flight);
        ExecutorService ex = Executors.newSingleThreadExecutor();
        try {
            Future<Object> f = ex.submit(new Callable<Object>() {
                @Override public Object call() { t.open(); return null; }
            });
            assertTrue("connect falso entrado", inAction.await(3, TimeUnit.SECONDS));
            t.abortForCall();
            try {
                f.get(3, TimeUnit.SECONDS);
                fail("deveria falhar");
            } catch (ExecutionException e) {
                assertTrue(e.getCause() instanceof ObdException.Transport);
                assertEquals(ObdCause.CANCELLED, ((ObdException.Transport) e.getCause()).obdCause());
                assertFalse("cancelamento por chamada não vira abandono por prazo", ((ObdException.Transport) e.getCause()).isAbandoned());
            }
            assertEquals("sem fallback inseguro depois do cancelamento", 1, connectorCalls.get());
            assertTrue("a thread presa continua viva: BLOCKED", flight.isBlocked());
            try {                                                   // aborto ARMADO: nova tentativa é CANCELLED (correto), nada iniciado
                t.open();
                fail("não pode abrir com aborto armado");
            } catch (ObdException.Transport e) {
                assertEquals(ObdCause.CANCELLED, e.obdCause());
            }
            assertEquals(1, connectorCalls.get());
            // invariante: o provedor rearma a cada connect (fim do assentamento) e o single-flight TEM de sobreviver ao rearme
            t.rearmAfterCall();
            try {
                t.open();
                fail("não pode abrir com operação pendente");
            } catch (ObdException.Transport e) {
                assertEquals(ObdCause.PENDING_BLOCKED, e.obdCause());
            }
            assertTrue("a operação presa ainda vive depois do rearme", flight.isBlocked());
            assertEquals("nenhum connect concorrente", 1, connectorCalls.get());
            assertEquals(1, flight.startedCount());
            hard.countDown();
            waitUntil(new Callable<Boolean>() { @Override public Boolean call() { return !flight.isBlocked(); } });
            assertNotNull(t);
        } finally {
            hard.countDown();
            ex.shutdownNow();
        }
    }

    /** Socket cru falso: connect() conta chamadas (o que NUNCA pode acontecer depois do aborto por chamada). */
    private static final class FakeRaw implements SppConnector.RawSocket {
        final AtomicInteger connects, closes = new AtomicInteger();
        final boolean refuse;
        FakeRaw(AtomicInteger connects, boolean refuse) { this.connects = connects; this.refuse = refuse; }
        @Override public void connect() throws IOException {
            connects.incrementAndGet();
            if (refuse) throw new IOException("connection refused");
        }
        @Override public InputStream in() { return null; }
        @Override public OutputStream out() { return null; }
        @Override public void close() { closes.incrementAndGet(); }
    }

    /** Conector real: preflight (aqui um latch) ANTES de existir Flight; depois SppConnector.connect com a mesma TimedConnect. */
    private static final class PreflightConnector implements BluetoothTransport.Connector {
        final TimedConnect flight;
        final CountDownLatch inPreflight = new CountDownLatch(1);
        final CountDownLatch[] gate;          // um latch por tentativa (0 = seguro, 1 = inseguro); null = não bloqueia
        final AtomicInteger connects = new AtomicInteger(), opens = new AtomicInteger();
        final boolean[] refuse;
        final FakeRaw[] socks = new FakeRaw[2];
        PreflightConnector(TimedConnect flight, CountDownLatch[] gate, boolean[] refuse) {
            this.flight = flight; this.gate = gate; this.refuse = refuse;
        }
        @Override public BluetoothTransport.Link open(String a, boolean secure, int to) throws IOException {
            int idx = secure ? 0 : 1;
            opens.incrementAndGet();
            if (gate[idx] != null) {
                inPreflight.countDown();
                try { gate[idx].await(); } catch (InterruptedException e) { throw new IOException(e); }
            }
            socks[idx] = new FakeRaw(connects, refuse[idx]);
            return SppConnector.connect(socks[idx], flight, 5_000, "");
        }
    }

    /** P0 (item 1 da revisão): a chamada chega com o connect ainda no preflight (sem Flight): o connect nunca é chamado. */
    @Test public void chamadaDuranteOPreflightDoConnectSeguroNuncaChamaConnect() throws Exception {
        final TimedConnect flight = new TimedConnect();
        final CountDownLatch gate = new CountDownLatch(1);
        final PreflightConnector conn = new PreflightConnector(flight, new CountDownLatch[] {gate, null}, new boolean[] {false, false});
        final BluetoothTransport t = new BluetoothTransport("AA:BB:CC:DD:EE:FF", conn, 5_000, flight);
        ExecutorService ex = Executors.newSingleThreadExecutor();
        try {
            Future<Object> f = ex.submit(new Callable<Object>() {
                @Override public Object call() { t.open(); return null; }
            });
            assertTrue(conn.inPreflight.await(3, TimeUnit.SECONDS));
            assertFalse("preflight não tem Flight", flight.isBlocked());
            t.armAbortForCall();                                   // chamada chega agora
            gate.countDown();                                      // o preflight volta
            try {
                f.get(3, TimeUnit.SECONDS);
                fail("deveria falhar com CANCELLED");
            } catch (ExecutionException e) {
                assertEquals(ObdCause.CANCELLED, ((ObdException.Transport) e.getCause()).obdCause());
            }
            assertEquals("connect() NUNCA é chamado depois da chamada", 0, conn.connects.get());
            assertEquals("sem fallback inseguro", 1, conn.opens.get());
            assertEquals("nenhuma operação iniciada", 0, flight.startedCount());
            assertFalse(t.isConnected());
        } finally {
            gate.countDown();
            ex.shutdownNow();
        }
    }

    /** Mesmo P0 no 2º connect (registro inseguro, depois de uma recusa imediata do seguro): também passa por flight.call(). */
    @Test public void chamadaDuranteOPreflightDoConnectInseguroNuncaChamaConnect() throws Exception {
        // close INLINE: o closeDetached(...,300) do seguro recusado conclui antes de seguir. Com o fechador em thread (producao) um close
        // lento (>300 ms) deixa a instancia BLOCKED e o fallback inseguro NAO e tentado DE PROPOSITO (nao ha connect sobre close pendente)
        final TimedConnect flight = new TimedConnect(TimedConnect.newWorkerEnv(), TimedConnect.ABORT_GRACE_MS, TimedConnect.INLINE_SPAWNER);
        final CountDownLatch gate = new CountDownLatch(1);
        final PreflightConnector conn = new PreflightConnector(flight, new CountDownLatch[] {null, gate}, new boolean[] {true, false});
        final BluetoothTransport t = new BluetoothTransport("AA:BB:CC:DD:EE:FF", conn, 5_000, flight);
        ExecutorService ex = Executors.newSingleThreadExecutor();
        try {
            Future<Object> f = ex.submit(new Callable<Object>() {
                @Override public Object call() { t.open(); return null; }
            });
            assertTrue("o seguro foi recusado e o inseguro parou no preflight", conn.inPreflight.await(3, TimeUnit.SECONDS));
            assertEquals("só o connect do seguro (recusado) aconteceu", 1, conn.connects.get());
            t.armAbortForCall();
            gate.countDown();
            try {
                f.get(3, TimeUnit.SECONDS);
                fail("deveria falhar com CANCELLED");
            } catch (ExecutionException e) {
                assertEquals(ObdCause.CANCELLED, ((ObdException.Transport) e.getCause()).obdCause());
            }
            assertEquals("o connect do inseguro NUNCA foi chamado", 1, conn.connects.get());
            assertEquals(1, flight.startedCount());
            assertFalse(t.isConnected());
        } finally {
            gate.countDown();
            ex.shutdownNow();
        }
    }

    /**
     * Item 4 da revisão: provedor REAL com BluetoothTransport REAL (conector falso preso dentro de flight.call). A chamada chega
     * (observer, thread do teste): aborto pegajoso armado, socket pendente entregue ao fechador (executor com fila), nenhum
     * connect novo, e a passada presa volta como call_active.
     */
    @Test public void provedorComBluetoothTransportRealCancelaConnectPresoEFechaPeloExecutor() throws Exception {
        final TimedConnect flight = new TimedConnect();
        final CountDownLatch hard = new CountDownLatch(1), inConnect = new CountDownLatch(1);
        final AtomicInteger socketCloses = new AtomicInteger(), connects = new AtomicInteger();
        BluetoothTransport.Connector conn = new BluetoothTransport.Connector() {
            @Override public BluetoothTransport.Link open(String a, boolean secure, int to) throws IOException {
                SppConnector.connect(new SppConnector.RawSocket() {
                    @Override public void connect() throws IOException {
                        connects.incrementAndGet();
                        inConnect.countDown();   // evento REAL: o connect falso foi entrado (isBlocked só prova "registrado")
                        try { hard.await(); } catch (InterruptedException e) { throw new IOException(e); }   // a GOC ignora o close
                    }
                    @Override public InputStream in() { return null; }
                    @Override public OutputStream out() { return null; }
                    @Override public void close() { socketCloses.incrementAndGet(); }
                }, flight, 60_000, "");
                throw new IOException("inalcancavel");
            }
        };
        final BluetoothTransport t = new BluetoothTransport("AA:BB:CC:DD:EE:FF", conn, 60_000, flight);
        final FakeMono clk = new FakeMono();
        final br.os308.shell.vehicle.CallGuard guard = new br.os308.shell.vehicle.CallGuard(clk);
        final br.os308.shell.vehicle.Obd2VehicleProvider p = new br.os308.shell.vehicle.Obd2VehicleProvider(t, 2000, 0, clk);
        p.setCallGuard(guard);
        p.setCallStateSource(new br.os308.shell.vehicle.Obd2VehicleProvider.CallStateSource() {
            @Override public boolean inCall() { return false; }
        });
        final java.util.List<Runnable> fila = new java.util.ArrayList<>();
        p.setCancelExecutor(new br.os308.shell.vehicle.Obd2VehicleProvider.CancelExecutor() {
            @Override public void execute(Runnable r) { fila.add(r); }
        });
        ExecutorService ex = Executors.newSingleThreadExecutor();
        try {
            Future<Object> pass = ex.submit(new Callable<Object>() {
                @Override public Object call() { p.snapshot(0); return null; }   // thread de coleta: preso no connect
            });
            assertTrue("connect falso entrado", inConnect.await(3, TimeUnit.SECONDS));
            assertEquals(1, connects.get());
            guard.onState(br.os308.shell.vehicle.CallState.ACTIVE, clk.nowMs());   // observer/polling: chamada começou
            assertTrue("aborto pegajoso armado no transporte", flight.isAborted());
            assertEquals("a parte rápida é inline; o close do socket vai para o executor", 1, fila.size());
            pass.get(3, TimeUnit.SECONDS);                       // quem esperava o connect voltou na hora
            fila.get(0).run();                                   // a thread curta dedicada
            waitUntil(new Callable<Boolean>() { @Override public Boolean call() { return socketCloses.get() >= 1; } });
            assertEquals("nenhum connect novo", 1, connects.get());
            assertEquals(1, flight.startedCount());
            assertTrue("a thread presa continua viva (single-flight)", flight.isBlocked());
            assertEquals("call_active", p.lastInfo().status);
            p.snapshot(0);                                       // nova passada durante a chamada: nada abre
            assertEquals(1, connects.get());
        } finally {
            hard.countDown();
            ex.shutdownNow();
        }
    }
}
