package br.os308.shell;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.Closeable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import br.os308.shell.vehicle.TimedConnect;

/** Um Error dentro de close() não pode deixar o fechador "rodando" para sempre (instância BLOCKED eterna). */
public class TimedConnectCloserErrorTest {
    @Test public void errorNoCloseNaoTravaOFechadorNemAInstancia() throws Exception {
        final AtomicInteger threads = new AtomicInteger();
        TimedConnect.Spawner sp = new TimedConnect.Spawner() {
            @Override public void spawn(Runnable r, String name) {
                threads.incrementAndGet();
                Thread t = new Thread(r, name);
                t.setDaemon(true);
                t.setUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
                    @Override public void uncaughtException(Thread th, Throwable e) { /* esperado no teste */ }
                });
                t.start();
            }
        };
        TimedConnect f = new TimedConnect(TimedConnect.newWorkerEnv(), 100, sp);
        f.closeDetached(new Closeable() {
            @Override public void close() { throw new AssertionError("erro no close"); }
        }, 0);
        long end = System.nanoTime() + 3_000_000_000L;
        while (f.isBlocked() && System.nanoTime() < end) Thread.sleep(5);
        assertFalse("sem close pendente: não fica BLOCKED", f.isBlocked());
        final CountDownLatch ran = new CountDownLatch(1);
        f.closeDetached(new Closeable() {
            @Override public void close() { ran.countDown(); }
        }, 0);
        assertTrue("um novo close ainda é executado (fechador não ficou 'rodando')", ran.await(3, TimeUnit.SECONDS));
    }
}
