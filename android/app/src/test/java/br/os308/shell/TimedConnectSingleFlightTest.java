package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.Closeable;
import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import br.os308.shell.BtFakes.FakeEnv;
import br.os308.shell.vehicle.ObdCause;
import br.os308.shell.vehicle.TimedConnect;

/** Single-flight real do TimedConnect: no máximo uma operação pendente; nunca thread/operação nova por cima. */
public class TimedConnectSingleFlightTest {
    private static final class Sock implements Closeable {
        final AtomicInteger closes = new AtomicInteger();
        @Override public void close() { closes.incrementAndGet(); }
    }

    private static void callExpectingFailure(TimedConnect tc, TimedConnect.Action a, Sock s, ObdCause cause, boolean blocked) {
        try {
            tc.call(a, s, 1000, "conectar");
            fail("devia falhar");
        } catch (TimedConnect.Failure f) {
            assertEquals(cause, f.cause);
            assertEquals(blocked, f.blocked);
        } catch (IOException e) {
            fail("falha tipada esperada: " + e);
        }
    }

    @Test public void cemTentativasComUmaPresaIniciamExatamenteUmaOperacao() {
        FakeMono clk = new FakeMono();
        FakeEnv env = new FakeEnv(clk);
        TimedConnect tc = new TimedConnect(env);
        env.defer = true;
        Sock s = new Sock();
        callExpectingFailure(tc, new TimedConnect.Action() { @Override public void run() { } }, s, ObdCause.CONNECT_TIMEOUT, true);
        assertTrue(tc.isBlocked());
        for (int i = 0; i < 100; i++) {
            callExpectingFailure(tc, new TimedConnect.Action() { @Override public void run() { } }, new Sock(), ObdCause.PENDING_BLOCKED, true);
        }
        assertEquals(1, tc.startedCount());
        assertEquals(100, tc.refusedCount());
        assertEquals("nenhuma thread/operação nova", 1, env.starts);
        env.runQueued();
        assertFalse(tc.isBlocked());
        assertEquals("fechado ao chegar tarde", 2, s.closes.get());
    }

    @Test public void prazoQueVoltaDentroDaEsperaLimitadaNaoBloqueia() throws Exception {
        FakeMono clk = new FakeMono();
        final FakeEnv env = new FakeEnv(clk) {
            @Override public boolean await(TimedConnect.Flight f, long ms) {
                boolean r = super.await(f, ms);
                if (!r && ms == TimedConnect.ABORT_GRACE_MS) runQueued();   // o close() abortou a operação: ela volta na espera limitada
                return f.isDone();
            }
        };
        TimedConnect tc = new TimedConnect(env);
        env.defer = true;
        try {
            tc.call(new TimedConnect.Action() { @Override public void run() { } }, new Sock(), 500, "conectar");
            fail();
        } catch (TimedConnect.Failure f) {
            assertEquals(ObdCause.CONNECT_TIMEOUT, f.cause);
            assertFalse(f.blocked);
        }
        assertFalse("a thread voltou: sem BLOCKED", tc.isBlocked());
        env.defer = false;
        final AtomicInteger ran = new AtomicInteger();
        try {
            tc.call(new TimedConnect.Action() { @Override public void run() { ran.incrementAndGet(); } }, new Sock(), 1000, "conectar");
        } catch (IOException e) {
            fail(String.valueOf(e));
        }
        assertEquals(1, ran.get());
    }

    @Test public void escritaPresaTemCausaDeEscritaEErroDoOpSobeComoEle() throws Exception {
        FakeMono clk = new FakeMono();
        FakeEnv env = new FakeEnv(clk);
        TimedConnect tc = new TimedConnect(env);
        try {
            tc.call(new TimedConnect.Action() { @Override public void run() throws IOException { throw new IOException("recusado"); } },
                    new Sock(), 1000, "conectar");
            fail();
        } catch (IOException e) {
            assertEquals("recusado", e.getMessage());
        }
        env.defer = true;
        try {
            tc.call(new TimedConnect.Action() { @Override public void run() { } }, new Sock(), 3000, "escrever");
            fail();
        } catch (TimedConnect.Failure f) {
            assertEquals(ObdCause.WRITE_TIMEOUT, f.cause);
            assertTrue(f.getMessage(), f.getMessage().contains("tempo esgotado ao escrever"));
        }
    }

    /** Mesmo contrato com threads de verdade (poucos ms): a operação presa que ignora close() mantém a instância em BLOCKED. */
    @Test public void comThreadsReaisAOperacaoPresaBloqueiaESoLiberaQuandoVolta() throws Exception {
        TimedConnect tc = new TimedConnect(TimedConnect.SYSTEM_ENV, 30);
        final CountDownLatch release = new CountDownLatch(1);
        final AtomicInteger started = new AtomicInteger();
        final Sock s = new Sock();
        try {
            tc.call(new TimedConnect.Action() {
                @Override public void run() throws IOException {
                    started.incrementAndGet();
                    try { release.await(); } catch (InterruptedException ignored) { /* nada */ }
                }
            }, s, 60, "conectar");
            fail();
        } catch (TimedConnect.Failure f) {
            assertTrue(f.blocked);
        }
        assertTrue(tc.isBlocked());
        callExpectingFailure(tc, new TimedConnect.Action() { @Override public void run() { started.incrementAndGet(); } }, new Sock(),
                ObdCause.PENDING_BLOCKED, true);
        assertEquals(1, started.get());
        release.countDown();
        for (int i = 0; i < 200 && tc.isBlocked(); i++) TimeUnit.MILLISECONDS.sleep(5);
        assertFalse(tc.isBlocked());
        assertTrue(s.closes.get() >= 2);
    }
}
