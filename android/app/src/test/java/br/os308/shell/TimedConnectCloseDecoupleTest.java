package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import br.os308.shell.vehicle.BluetoothTransport;
import br.os308.shell.vehicle.ObdCause;
import br.os308.shell.vehicle.ObdException;
import br.os308.shell.vehicle.TimedConnect;

/**
 * P2-04: cancelar a operação lógica != liberar o recurso. close() bloqueante (GOC) não pode prender coletor/observer; o close
 * pendente fica visível (BLOCKED), impede novo connect, não multiplica threads e só conta como liberado quando RETORNOU.
 * Latches representam eventos reais (entrou no connect/write/close), nunca "registrado".
 */
public class TimedConnectCloseDecoupleTest {
    private static final class BlockingSock implements Closeable {
        final AtomicInteger closes = new AtomicInteger();
        final CountDownLatch closeEntered = new CountDownLatch(1), closeRelease = new CountDownLatch(1);
        final AtomicReference<String> closeThread = new AtomicReference<>();
        final AtomicInteger closeReturned = new AtomicInteger();
        @Override public void close() {
            closes.incrementAndGet();
            closeThread.compareAndSet(null, Thread.currentThread().getName());
            closeEntered.countDown();
            try { closeRelease.await(10, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            closeReturned.incrementAndGet();
        }
    }

    private static void waitUntil(Callable<Boolean> c) throws Exception {
        long end = System.currentTimeMillis() + 5000;
        while (!c.call() && System.currentTimeMillis() < end) Thread.sleep(5);
        assertTrue(c.call());
    }

    private static int closerThreads() {
        int n = 0;
        for (Thread t : Thread.getAllStackTraces().keySet()) if ("obd-bt-closer".equals(t.getName()) && t.isAlive()) n++;
        return n;
    }

    private static final class Collector {
        final ExecutorService ex = Executors.newSingleThreadExecutor(new java.util.concurrent.ThreadFactory() {
            @Override public Thread newThread(Runnable r) { Thread t = new Thread(r, "collector"); t.setDaemon(true); return t; }
        });
    }

    /** O harness do pacote: armAbort retorna, o COLETOR também (antes ficava preso em quietClose). */
    @Test public void connectEmCursoCloseBloqueanteColetorVoltaEPendenciaVisivel() throws Exception {
        final TimedConnect flight = new TimedConnect();
        final CountDownLatch inConnect = new CountDownLatch(1), actionRelease = new CountDownLatch(1);
        final BlockingSock sock = new BlockingSock();
        Collector col = new Collector();
        try {
            Future<Object> r = col.ex.submit(new Callable<Object>() {
                @Override public Object call() throws Exception {
                    flight.call(new TimedConnect.Action() {
                        @Override public void run() throws IOException {
                            inConnect.countDown();
                            try { actionRelease.await(10, TimeUnit.SECONDS); } catch (InterruptedException e) { throw new IOException(e); }
                        }
                    }, sock, 60_000, "conectar");
                    return null;
                }
            });
            assertTrue(inConnect.await(3, TimeUnit.SECONDS));
            Closeable handle = flight.armAbort();
            assertNotNull(handle);
            try {
                r.get(2, TimeUnit.SECONDS);                          // o coletor volta com prazo, apesar do close preso
                fail("deveria ser CANCELLED");
            } catch (ExecutionException e) {
                assertEquals(ObdCause.CANCELLED, ((TimedConnect.Failure) e.getCause()).cause);
            }
            assertTrue("close entrou (fora do coletor)", sock.closeEntered.await(3, TimeUnit.SECONDS));
            assertEquals("obd-bt-closer", sock.closeThread.get());
            assertTrue("pendência visível", flight.isBlocked());
            assertTrue(flight.isClosePending());
            assertEquals(0, sock.closeReturned.get());
            // o provedor também pede o close pelo handle: não duplica
            handle.close();
            assertEquals(1, sock.closes.get());
            // novo connect recusado (single-flight), nada iniciado
            try {
                flight.rearm();
                flight.call(new TimedConnect.Action() { @Override public void run() { fail("não pode iniciar"); } }, new BlockingSock(), 1000, "conectar");
                fail("deveria recusar");
            } catch (TimedConnect.Failure f) {
                assertEquals(ObdCause.PENDING_BLOCKED, f.cause);
            }
            assertEquals(1, flight.startedCount());
            actionRelease.countDown();                               // a operação volta tarde: não fecha de novo
            Thread.sleep(50);
            assertTrue("close ainda não retornou: continua BLOCKED", flight.isBlocked());
            sock.closeRelease.countDown();
            waitUntil(new Callable<Boolean>() { @Override public Boolean call() { return !flight.isBlocked(); } });
            assertEquals("um close só", 1, sock.closes.get());
        } finally {
            sock.closeRelease.countDown();
            actionRelease.countDown();
            col.ex.shutdownNow();
        }
    }

    /** Antes do preflight/sem Flight: nada nasce, connect esperado = 0, sem close devido. */
    @Test public void abortAntesDoInicioNaoChamaConnect() throws Exception {
        TimedConnect flight = new TimedConnect();
        assertNull(flight.armAbort());
        final AtomicInteger connects = new AtomicInteger();
        BlockingSock sock = new BlockingSock();
        try {
            flight.call(new TimedConnect.Action() { @Override public void run() { connects.incrementAndGet(); } }, sock, 1000, "conectar");
            fail();
        } catch (TimedConnect.Failure f) {
            assertEquals(ObdCause.CANCELLED, f.cause);
        }
        assertEquals(0, connects.get());
        assertEquals(0, flight.startedCount());
        assertFalse(flight.isBlocked());
    }

    /** Registrado e ainda não iniciado no worker: armAbort antes de a operação rodar -> connect zero, close devido visível. */
    @Test public void registradoNaoIniciadoNuncaChamaConnect() throws Exception {
        final List<Runnable> queued = new ArrayList<>();
        TimedConnect.Env env = new TimedConnect.Env() {
            @Override public void start(Runnable r, String name) { synchronized (queued) { queued.add(r); } }
            @Override public boolean await(TimedConnect.Flight f, long ms) {
                long end = System.currentTimeMillis() + 5000;
                while (!f.isDone() && !f.isCancelled() && System.currentTimeMillis() < end) {
                    try { Thread.sleep(2); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
                }
                return f.isDone();
            }
        };
        final TimedConnect flight = new TimedConnect(env, 0, TimedConnect.THREAD_SPAWNER);
        final AtomicInteger connects = new AtomicInteger();
        final BlockingSock sock = new BlockingSock();
        Collector col = new Collector();
        try {
            Future<Object> r = col.ex.submit(new Callable<Object>() {
                @Override public Object call() throws Exception {
                    flight.call(new TimedConnect.Action() { @Override public void run() { connects.incrementAndGet(); } }, sock, 60_000, "conectar");
                    return null;
                }
            });
            waitUntil(new Callable<Boolean>() { @Override public Boolean call() { synchronized (queued) { return !queued.isEmpty(); } } });
            assertTrue("registrado", flight.isBlocked());
            assertEquals(0, connects.get());
            flight.armAbort();
            try {
                r.get(2, TimeUnit.SECONDS);
                fail();
            } catch (ExecutionException e) {
                assertEquals(ObdCause.CANCELLED, ((TimedConnect.Failure) e.getCause()).cause);
            }
            Thread worker = new Thread(queued.get(0), "fake-worker");   // o worker finalmente roda: não entra no connect
            worker.setDaemon(true);
            worker.start();
            worker.join(2000);
            assertEquals("connect esperado = 0", 0, connects.get());
            assertTrue(sock.closeEntered.await(3, TimeUnit.SECONDS));
            assertTrue("close pendente mantém BLOCKED mesmo com a operação encerrada", flight.isBlocked());
            sock.closeRelease.countDown();
            waitUntil(new Callable<Boolean>() { @Override public Boolean call() { return !flight.isBlocked(); } });
            assertEquals(1, sock.closes.get());
        } finally {
            sock.closeRelease.countDown();
            col.ex.shutdownNow();
        }
    }

    /** Write preso com prazo curto real e close bloqueante: volta no prazo, pendência visível, 1 fechador, sem cascata. */
    @Test public void writePresoComCloseBloqueanteVoltaNoPrazoSemCascataDeThreads() throws Exception {
        final AtomicInteger spawns = new AtomicInteger();
        final TimedConnect flight = new TimedConnect(TimedConnect.newWorkerEnv(), 0, new TimedConnect.Spawner() {
            @Override public void spawn(Runnable r, String name) { spawns.incrementAndGet(); TimedConnect.THREAD_SPAWNER.spawn(r, name); }
        });
        final CountDownLatch inWrite = new CountDownLatch(1), hard = new CountDownLatch(1);
        final BlockingSock sock = new BlockingSock();
        long t0 = System.nanoTime();
        try {
            flight.call(new TimedConnect.Action() {
                @Override public void run() throws IOException {
                    inWrite.countDown();
                    try { hard.await(10, TimeUnit.SECONDS); } catch (InterruptedException e) { throw new IOException(e); }
                }
            }, sock, 150, "escrever", ObdCause.WRITE_TIMEOUT);
            fail();
        } catch (TimedConnect.Failure f) {
            assertEquals(ObdCause.WRITE_TIMEOUT, f.cause);
            assertTrue(f.blocked);
        }
        assertTrue("voltou em prazo limitado apesar do close preso", (System.nanoTime() - t0) / 1_000_000L < 3000);
        assertTrue(inWrite.await(1, TimeUnit.SECONDS));
        assertTrue(sock.closeEntered.await(3, TimeUnit.SECONDS));
        for (int i = 0; i < 30; i++) {
            try {
                flight.call(new TimedConnect.Action() { @Override public void run() { fail("nada novo"); } }, new BlockingSock(), 100, "escrever");
                fail();
            } catch (TimedConnect.Failure f) {
                assertEquals(ObdCause.PENDING_BLOCKED, f.cause);
            }
        }
        assertEquals(1, flight.startedCount());
        assertEquals("teto: exatamente 1 fechador criado por esta instância", 1, spawns.get());
        hard.countDown();                                            // retorno tardio da escrita
        Thread.sleep(50);
        assertTrue(flight.isBlocked());                              // close ainda devido
        sock.closeRelease.countDown();
        waitUntil(new Callable<Boolean>() { @Override public Boolean call() { return !flight.isBlocked(); } });
        assertEquals(1, sock.closes.get());
    }

    /** Recriação do provedor/transporte (reloadObd) com a mesma TimedConnect: o transporte novo não conecta por cima do close pendente. */
    @Test public void transporteRecriadoNaoConectaPorCimaDoClosePendente() throws Exception {
        final TimedConnect flight = new TimedConnect();
        final CountDownLatch inConnect = new CountDownLatch(1), hard = new CountDownLatch(1);
        final BlockingSock sock = new BlockingSock();
        Collector col = new Collector();
        try {
            Future<Object> r = col.ex.submit(new Callable<Object>() {
                @Override public Object call() throws Exception {
                    flight.call(new TimedConnect.Action() {
                        @Override public void run() throws IOException {
                            inConnect.countDown();
                            try { hard.await(10, TimeUnit.SECONDS); } catch (InterruptedException e) { throw new IOException(e); }
                        }
                    }, sock, 60_000, "conectar");
                    return null;
                }
            });
            assertTrue(inConnect.await(3, TimeUnit.SECONDS));
            flight.armAbort();
            try { r.get(2, TimeUnit.SECONDS); fail(); } catch (ExecutionException expected) { /* CANCELLED */ }
            hard.countDown();                                        // a operação termina; o close segue preso
            flight.rearm();                                          // o provedor novo rearma: o single-flight sobrevive
            final AtomicInteger opens = new AtomicInteger();
            BluetoothTransport novo = new BluetoothTransport("AA:BB:CC:DD:EE:FF", new BluetoothTransport.Connector() {
                @Override public BluetoothTransport.Link open(String a, boolean secure, int to) throws IOException {
                    opens.incrementAndGet();
                    throw new IOException("não deveria abrir");
                }
            }, 1000, flight);
            try {
                novo.open();
                fail();
            } catch (ObdException.Transport e) {
                assertEquals(ObdCause.PENDING_BLOCKED, e.obdCause());
            }
            assertEquals("nenhum socket novo para fugir do close", 0, opens.get());
            sock.closeRelease.countDown();
            waitUntil(new Callable<Boolean>() { @Override public Boolean call() { return !flight.isBlocked(); } });
        } finally {
            sock.closeRelease.countDown();
            hard.countDown();
            col.ex.shutdownNow();
        }
    }

    /** close avulso (Transport.close/stale generation): a thread de coleta espera no máximo CLOSE_WAIT_MS e a pendência fica visível. */
    @Test public void closeAvulsoBloqueanteDevolveNoTetoEFicaVisivel() throws Exception {
        TimedConnect flight = new TimedConnect();
        BlockingSock sock = new BlockingSock();
        long t0 = System.nanoTime();
        boolean done = flight.closeDetached(sock, TimedConnect.CLOSE_WAIT_MS);
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        assertFalse(done);
        assertTrue("espera limitada: " + ms, ms < TimedConnect.CLOSE_WAIT_MS + 1500);
        assertTrue(flight.isBlocked());
        sock.closeRelease.countDown();
        waitUntil(new Callable<Boolean>() { @Override public Boolean call() { return !flight.isBlocked(); } });
    }
}
