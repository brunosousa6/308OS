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
    private static class Sock implements Closeable {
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
        assertEquals("fechado uma vez so (sem close duplicado ao chegar tarde)", 1, s.closes.get());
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
            tc.call(new TimedConnect.Action() { @Override public void run() { } }, new Sock(), 3000, "escrever",
                    ObdCause.WRITE_TIMEOUT);
            fail();
        } catch (TimedConnect.Failure f) {
            assertEquals(ObdCause.WRITE_TIMEOUT, f.cause);
            assertTrue(f.getMessage(), f.getMessage().contains("tempo esgotado ao escrever"));
        }
        // a causa vem do parâmetro, não do texto: o mesmo texto "escrever" sem causa explícita é de conexão
        FakeEnv env2 = new FakeEnv(new FakeMono());
        env2.defer = true;
        try {
            new TimedConnect(env2).call(new TimedConnect.Action() { @Override public void run() { } }, new Sock(), 3000, "escrever");
            fail();
        } catch (TimedConnect.Failure f) {
            assertEquals(ObdCause.CONNECT_TIMEOUT, f.cause);
        }
    }

    // ------------------------------------------------------------------ threads de verdade, sem esperar tempo real

    /** Worker real; o PRAZO é simulado (expira na hora quando {@code expire}); a espera da conclusão é real mas só até terminar. */
    private static final class InstantExpiryEnv implements TimedConnect.Env {
        final TimedConnect.Env worker = TimedConnect.newWorkerEnv();
        volatile boolean expire;
        @Override public void start(Runnable r, String name) { worker.start(r, name); }
        @Override public boolean await(TimedConnect.Flight f, long ms) { return expire ? f.isDone() : worker.await(f, 5000); }
    }

    /** Socket cujo 2º close() (o tardio, da thread abandonada) fica preso até o teste soltar. */
    private static final class SlowCloseSock implements Closeable {
        final AtomicInteger closes = new AtomicInteger();
        final CountDownLatch lateCloseEntered = new CountDownLatch(1), gate = new CountDownLatch(1);
        @Override public void close() {
            if (closes.incrementAndGet() == 1) {
                lateCloseEntered.countDown();
                try { gate.await(5, TimeUnit.SECONDS); } catch (InterruptedException ignored) { /* nada */ }
            }
        }
    }

    /** I5: o close() tardio roda FORA do monitor da operação: com ele preso, isBlocked()/isDone() ainda respondem. */
    @Test public void closeTardioNaoSegurAMonitorDaOperacao() throws Exception {
        InstantExpiryEnv env = new InstantExpiryEnv();
        final TimedConnect tc = new TimedConnect(env, 0, TimedConnect.THREAD_SPAWNER);   // close fora da thread chamadora
        final CountDownLatch release = new CountDownLatch(1);
        SlowCloseSock s = new SlowCloseSock();
        env.expire = true;
        try {
            tc.call(new TimedConnect.Action() {
                @Override public void run() throws IOException {
                    try { release.await(5, TimeUnit.SECONDS); } catch (InterruptedException ignored) { /* nada */ }
                }
            }, s, 1000, "conectar");
            fail();
        } catch (TimedConnect.Failure f) {
            assertTrue(f.blocked);
        }
        assertTrue("o close preso roda no fechador, o chamador já voltou", s.lateCloseEntered.await(5, TimeUnit.SECONDS));
        release.countDown();                                   // a thread abandonada volta: não repete o close
        final boolean[] blocked = {true};
        Thread probe = new Thread(new Runnable() {
            @Override public void run() { blocked[0] = tc.isBlocked(); }
        });
        probe.setDaemon(true);
        probe.start();
        probe.join(3000);
        assertFalse("isBlocked() não pode esperar o close() tardio", probe.isAlive());
        assertTrue("close devido ainda não retornou: continua BLOCKED (nada novo abre)", blocked[0]);
        s.gate.countDown();
        long end = System.currentTimeMillis() + 5000;
        while (tc.isBlocked() && System.currentTimeMillis() < end) Thread.sleep(5);
        assertFalse("close retornou: livre", tc.isBlocked());
        assertEquals("um close só", 1, s.closes.get());
    }

    /** I6: um worker persistente por TimedConnect; abandonada = nenhuma thread nova, e o MESMO worker volta a servir. */
    @Test public void umWorkerPersistenteAtendeTodasAsOperacoes() throws Exception {
        InstantExpiryEnv env = new InstantExpiryEnv();
        TimedConnect tc = new TimedConnect(env, 0);
        final java.util.Set<Thread> threads = java.util.Collections.synchronizedSet(new java.util.HashSet<Thread>());
        TimedConnect.Action rec = new TimedConnect.Action() {
            @Override public void run() { threads.add(Thread.currentThread()); }
        };
        for (int i = 0; i < 50; i++) tc.call(rec, new Sock(), 1000, "escrever", ObdCause.WRITE_TIMEOUT);
        assertEquals("50 escritas, 1 thread", 1, threads.size());
        assertEquals("obd-bt-worker", threads.iterator().next().getName());
        final CountDownLatch release = new CountDownLatch(1), entered = new CountDownLatch(1);
        final CountDownLatch lateClose = new CountDownLatch(1);
        Sock s = new Sock() { @Override public void close() { super.close(); lateClose.countDown(); } };
        env.expire = true;
        try {
            tc.call(new TimedConnect.Action() {
                @Override public void run() throws IOException {
                    threads.add(Thread.currentThread());
                    entered.countDown();
                    try { release.await(5, TimeUnit.SECONDS); } catch (InterruptedException ignored) { /* nada */ }
                }
            }, s, 1000, "conectar");
            fail();
        } catch (TimedConnect.Failure f) {
            assertTrue(f.blocked);
        }
        assertTrue(entered.await(5, TimeUnit.SECONDS));
        for (int i = 0; i < 20; i++) callExpectingFailure(tc, rec, new Sock(), ObdCause.PENDING_BLOCKED, true);
        assertEquals("nenhuma thread nova com a pendente viva", 1, threads.size());
        release.countDown();
        assertTrue(lateClose.await(5, TimeUnit.SECONDS));       // socket fechado (uma vez, no prazo)
        long end = System.currentTimeMillis() + 5000;           // a pendente voltou
        while (tc.isBlocked() && System.currentTimeMillis() < end) Thread.sleep(5);
        env.expire = false;
        tc.call(rec, new Sock(), 1000, "conectar");
        assertEquals("o mesmo worker voltou a servir", 1, threads.size());
    }

    /** I4: se a thread não puder ser iniciada, a pendente é limpa, o socket fechado e a falha é Transport (nada de BLOCKED eterno). */
    @Test public void falhaAoIniciarAThreadLimpaAPendenteELancaTransport() throws Exception {
        final boolean[] fail = {true};
        TimedConnect.Env env = new TimedConnect.Env() {
            @Override public void start(Runnable r, String name) {
                if (fail[0]) throw new OutOfMemoryError("unable to create native thread");
                r.run();
            }
            @Override public boolean await(TimedConnect.Flight f, long ms) { return f.isDone(); }
        };
        TimedConnect tc = new TimedConnect(env, 0);
        Sock s = new Sock();
        try {
            tc.call(new TimedConnect.Action() { @Override public void run() { } }, s, 1000, "conectar");
            fail();
        } catch (br.os308.shell.vehicle.ObdException.Transport ex) {
            assertTrue(ex.getMessage(), ex.getMessage().contains("nao foi possivel iniciar"));
        }
        assertFalse("nada pendente", tc.isBlocked());
        assertEquals("socket fechado", 1, s.closes.get());
        fail[0] = false;
        final AtomicInteger ran = new AtomicInteger();
        tc.call(new TimedConnect.Action() { @Override public void run() { ran.incrementAndGet(); } }, new Sock(), 1000, "conectar");
        assertEquals("a próxima operação roda normalmente", 1, ran.get());
    }

    /** M4: interrupção (reloadObd/close) é CANCELLED, não "tempo esgotado"; o flag de interrupção é preservado. */
    @Test public void interrupcaoViraCancelledENaoPrazoEsgotado() {
        FakeMono clk = new FakeMono();
        FakeEnv env = new FakeEnv(clk);
        env.defer = true;
        TimedConnect tc = new TimedConnect(env);
        Sock s = new Sock();
        Thread.currentThread().interrupt();
        try {
            tc.call(new TimedConnect.Action() { @Override public void run() { } }, s, 1000, "conectar");
            fail();
        } catch (TimedConnect.Failure f) {
            assertEquals(ObdCause.CANCELLED, f.cause);
            assertFalse("mensagem não diz prazo esgotado", String.valueOf(f.getMessage()).contains("tempo esgotado"));
            assertTrue("a thread operação segue viva (pendente)", f.blocked);
            assertTrue("o flag de interrupção é preservado para o laço sair", Thread.currentThread().isInterrupted());
        } catch (IOException e) {
            fail(String.valueOf(e));
        } finally {
            Thread.interrupted();                      // limpa o flag para os outros testes
        }
        assertTrue("socket fechado para abortar", s.closes.get() >= 1);
        assertEquals("só o prazo do await, sem a espera de graça do abandono", 1_001_000L, clk.nowMs());
    }
}
