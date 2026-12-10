package br.os308.shell.vehicle.command;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

public class CommandPolicyTest {
    private static CommandPolicy on() {
        CommandPolicy p = CommandPolicy.forRaiseTrio();
        p.enableByUser();
        return p;
    }

    @Test public void padraoDesligada() {
        CommandPolicy p = CommandPolicy.forRaiseTrio();
        assertEquals(CommandPolicy.Refusal.DISABLED_BY_USER, p.tryAdmit(0, 3).refusal);
        assertFalse(p.userEnabled());
    }

    @Test public void umTrioPorJanelaDe10sEOSegundoEhRecusadoInteiro() {
        CommandPolicy p = on();
        assertTrue(p.tryAdmit(1000, 3).ok());
        p.complete(1100, true);
        CommandPolicy.Admission a = p.tryAdmit(1200, 3);
        assertEquals(CommandPolicy.Refusal.RATE_BUDGET, a.refusal);
        assertEquals(9800, a.retryAfterMs);
        assertEquals(CommandPolicy.Refusal.RATE_BUDGET, p.tryAdmit(10999, 3).refusal);
        assertTrue("a janela é deslizante: após 10 s libera", p.tryAdmit(11001, 3).ok());
    }

    @Test public void maisDeTresQuadrosNuncaEAdmitido() {
        assertEquals(CommandPolicy.Refusal.RATE_BUDGET, on().tryAdmit(0, 4).refusal);
    }

    @Test public void tresChamadasSeguidasLiberamNoMaximoUmTrio() {
        CommandPolicy p = on();
        int ok = 0;
        for (int i = 0; i < 3; i++) {
            if (p.tryAdmit(100 + i, 3).ok()) { ok++; p.complete(100 + i, true); }
        }
        assertEquals(1, ok);
    }

    @Test public void umaOperacaoEmVooBloqueiaAProxima() {
        CommandPolicy p = on();
        assertTrue(p.tryAdmit(0, 3).ok());
        assertEquals(CommandPolicy.Refusal.IN_FLIGHT, p.tryAdmit(50_000, 3).refusal);
        p.abort();
        assertTrue(p.tryAdmit(50_000, 3).ok());
    }

    @Test public void backoffDe10_30_60ETresFalhasDesligam() {
        CommandPolicy p = on();
        assertTrue(p.tryAdmit(0, 3).ok());
        p.complete(1000, false);
        assertEquals(CommandPolicy.Refusal.BACKOFF, p.tryAdmit(10_999, 3).refusal);
        assertTrue(p.tryAdmit(11_000, 3).ok());
        p.complete(12_000, false);
        assertEquals(CommandPolicy.Refusal.BACKOFF, p.tryAdmit(41_999, 3).refusal);
        assertTrue(p.tryAdmit(42_000, 3).ok());
        p.complete(43_000, false);
        assertEquals(3, p.failures());
        assertTrue(p.stoppedAfterFailures());
        assertEquals(CommandPolicy.Refusal.STOPPED_AFTER_FAILURES, p.tryAdmit(10_000_000, 3).refusal);
        p.reenableAfterFailures();
        assertTrue(p.tryAdmit(10_000_001, 3).ok());
    }

    @Test public void sucessoZeraFalhasERecuo() {
        CommandPolicy p = on();
        p.tryAdmit(0, 3);
        p.complete(1000, false);
        assertTrue(p.tryAdmit(20_000, 3).ok());
        p.complete(21_000, true);
        assertEquals(0, p.failures());
        assertTrue(p.tryAdmit(40_000, 3).ok());
    }

    @Test public void killSwitchNegaNaHora() {
        CommandPolicy p = on();
        p.killSwitch();
        assertEquals(CommandPolicy.Refusal.DISABLED_BY_USER, p.tryAdmit(0, 3).refusal);
        p.enableByUser();
        assertTrue(p.tryAdmit(0, 3).ok());
    }

    @Test public void limitePorSessao() {
        CommandPolicy p = new CommandPolicy(1);
        p.enableByUser();
        assertTrue(p.tryAdmit(0, 3).ok());
        p.complete(100, true);
        assertEquals(CommandPolicy.Refusal.SESSION_LIMIT, p.tryAdmit(100_000, 3).refusal);
    }

    @Test public void corridaMultiThreadAdmiteExatamenteUm() throws Exception {
        for (int round = 0; round < 20; round++) {
            final CommandPolicy p = on();
            final AtomicInteger ok = new AtomicInteger();
            final CountDownLatch go = new CountDownLatch(1), done = new CountDownLatch(16);
            for (int i = 0; i < 16; i++) {
                new Thread(new Runnable() {
                    @Override public void run() {
                        try {
                            go.await();
                            if (p.tryAdmit(5000, 3).ok()) ok.incrementAndGet();
                        } catch (InterruptedException ignored) {
                            Thread.currentThread().interrupt();
                        } finally {
                            done.countDown();
                        }
                    }
                }).start();
            }
            go.countDown();
            done.await();
            assertEquals(1, ok.get());
        }
    }
}
