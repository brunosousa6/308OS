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
import br.os308.shell.vehicle.TimedConnect;

/** Cancelamento de connect pendente por chamada: acorda quem espera, fecha o socket e mantém o single-flight (sem connect concorrente). */
public class CallAbortConnectTest {
    private static void waitUntil(Callable<Boolean> c) throws Exception {
        long end = System.currentTimeMillis() + 3000;
        while (!c.call() && System.currentTimeMillis() < end) Thread.sleep(5);
        assertTrue(c.call());
    }

    @Test public void abortPendingAcordaQuemEsperaESocketFecha() throws Exception {
        final TimedConnect flight = new TimedConnect();
        final CountDownLatch released = new CountDownLatch(1);
        final AtomicInteger socketCloses = new AtomicInteger();
        ExecutorService ex = Executors.newSingleThreadExecutor();
        try {
            Future<Object> f = ex.submit(new Callable<Object>() {
                @Override public Object call() throws Exception {
                    flight.call(new TimedConnect.Action() {
                        @Override public void run() throws IOException {
                            try { released.await(); } catch (InterruptedException e) { throw new IOException(e); }
                        }
                    }, new Closeable() {
                        @Override public void close() { socketCloses.incrementAndGet(); released.countDown(); }   // close aborta (caso bom)
                    }, 60_000, "conectar");
                    return null;
                }
            });
            waitUntil(new Callable<Boolean>() { @Override public Boolean call() { return flight.isBlocked(); } });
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
            assertTrue(socketCloses.get() >= 1);
            waitUntil(new Callable<Boolean>() { @Override public Boolean call() { return !flight.isBlocked(); } });
            assertFalse("sem operação viva: abort não faz nada", flight.abortPending());
        } finally {
            ex.shutdownNow();
        }
    }

    /** Connect preso que o close NÃO aborta (a GOC): quem espera volta na hora, mas nada novo inicia enquanto a thread não voltar. */
    @Test public void connectPresoCancelaMantemSingleFlight() throws Exception {
        final TimedConnect flight = new TimedConnect();
        final CountDownLatch hard = new CountDownLatch(1);
        final AtomicInteger connectorCalls = new AtomicInteger();
        BluetoothTransport.Connector conn = new BluetoothTransport.Connector() {
            @Override public BluetoothTransport.Link open(String a, boolean secure, int to) throws IOException {
                connectorCalls.incrementAndGet();
                flight.call(new TimedConnect.Action() {
                    @Override public void run() throws IOException {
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
            waitUntil(new Callable<Boolean>() { @Override public Boolean call() { return flight.isBlocked(); } });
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
            try {                                                   // nova tentativa durante a chamada: recusada, nada iniciado
                t.open();
                fail("não pode abrir com operação pendente");
            } catch (ObdException.Transport e) {
                assertEquals(ObdCause.PENDING_BLOCKED, e.obdCause());
            }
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
}
