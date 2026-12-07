package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.Closeable;
import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import br.os308.shell.vehicle.TimedConnect;

public class TimedConnectTest {
    private static final class Sock implements Closeable {
        final AtomicInteger closes = new AtomicInteger();
        final CountDownLatch closed = new CountDownLatch(1);
        @Override public void close() { closes.incrementAndGet(); closed.countDown(); }
    }

    @Test public void conectaNoPrazo() throws Exception {
        Sock s = new Sock();
        TimedConnect.run(() -> { }, s, 1000);
        assertEquals(0, s.closes.get());
    }

    @Test public void erroDoConnectSobe() {
        Sock s = new Sock();
        try {
            TimedConnect.run(() -> { throw new IOException("recusado"); }, s, 1000);
            fail();
        } catch (IOException e) {
            assertEquals("recusado", e.getMessage());
        }
    }

    /** GOC: close() não aborta o connect(); o chamador tem de seguir mesmo assim. */
    @Test public void connectPresoQueIgnoraCloseDesisteNoPrazo() throws Exception {
        Sock s = new Sock();
        CountDownLatch release = new CountDownLatch(1);
        long t0 = System.nanoTime();
        try {
            TimedConnect.run(() -> {
                try { release.await(); } catch (InterruptedException ignored) { }
            }, s, 200);
            fail();
        } catch (IOException e) {
            assertTrue(e.getMessage().contains("tempo esgotado"));
        }
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        assertTrue("demorou " + ms, ms < 1500);
        assertEquals(1, s.closes.get());
        release.countDown();   // o connect "chega tarde": o socket já foi fechado uma vez; não há close duplicado
        Thread.sleep(150);
        assertEquals(1, s.closes.get());
    }

    private static boolean waitCloses(Sock s, int n) throws InterruptedException {
        for (int i = 0; i < 100 && s.closes.get() < n; i++) TimeUnit.MILLISECONDS.sleep(10);
        return s.closes.get() >= n;
    }
}
