package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * Reinit do ELM só por FALHA REAL (campo 2026-12-04: 13 reinits em 10 min com NO DATA intermitente). Relógio monotônico
 * falso e ELM sintético (não é captura): cada comando consome 420 ms, como medido.
 */
public class ObdReinitTest {
    private static Obd2VehicleProvider provider(CarSim car, FakeMono clk) {
        return new Obd2VehicleProvider(car, 100, 0, clk);
    }

    @Test
    public void reinitAfterKPassesWithoutAnyDataKeepsSocket() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        Obd2VehicleProvider p = provider(car, clk);
        p.snapshot(0);                                   // conecta, descobre, varredura
        assertEquals(1, car.count("ATZ"));
        car.allNoData = true;                            // ELM mudo; só o ATZ o recupera
        for (int i = 1; i < Obd2VehicleProvider.NO_DATA_PASSES_BEFORE_REINIT; i++) {
            p.snapshot(0);
            assertEquals("ainda não: " + i + " passada(s) sem dado", 0, p.reinitCount());
        }
        p.snapshot(0);                                   // K-ésima passada sem NENHUM dado
        assertEquals(1, p.reinitCount());
        assertEquals(2, car.count("ATZ"));
        assertEquals("ATDPN logo após o reinit devolve A0 (campo 12-06, 21/21): só depois do 1º DATA", 0, car.count("ATDPN"));
        assertEquals(0, car.closes);                     // socket mantido
        p.snapshot(0);                                   // dado de volta após o ATZ
        assertTrue(p.lastInfo().status, p.lastInfo().status.equals("ok") || p.lastInfo().status.equals("partial"));
        assertEquals(1, p.reinitCount());
    }

    /**
     * Campo 2026-12-05 14:33–14:35 (dirigindo): depois de o adaptador cair e voltar, toda passada deu "UNABLE TO CONNECT"
     * por 2,5 min sem nenhum reinit (status no_ecu não contava); o primeiro ATZ que aconteceu trouxe os dados na hora.
     */
    @Test
    public void unableToConnectPassesAlsoTriggerReinit() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        Obd2VehicleProvider p = provider(car, clk);
        p.snapshot(0);
        car.muteReply = "SEARCHING...\rUNABLE TO CONNECT";
        car.allNoData = true;
        for (int i = 1; i < Obd2VehicleProvider.NO_DATA_PASSES_BEFORE_REINIT; i++) {
            p.snapshot(0);
            assertEquals("no_ecu", p.lastInfo().status);
            assertEquals("ainda não: " + i + " passada(s)", 0, p.reinitCount());
        }
        p.snapshot(0);
        assertEquals(1, p.reinitCount());
        assertEquals(0, car.closes);                     // socket mantido
        p.snapshot(0);                                   // ATZ recuperou
        assertTrue(p.lastInfo().status, p.lastInfo().status.equals("ok") || p.lastInfo().status.equals("partial"));
    }

    /**
     * Campo 2026-12-05 14:41: o gocsdk_xr829 caiu (SIGSEGV) e reiniciou; o app reconectou 1 s depois do "Broken pipe",
     * antes de o SPP da GOC terminar o init (sppAppInst == NULL, pronto 8 s depois), e a vaga ficou presa
     * ("all clients are connected"). Depois de "Broken pipe" a reconexão espera a graça de reinício da GOC.
     */
    @Test
    public void brokenPipeWaitsGocRestartGraceBeforeReconnect() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        Obd2VehicleProvider p = provider(car, clk);
        p.snapshot(0);
        car.linkDownMsg = "falha de escrita: java.io.IOException: Broken pipe";
        car.linkDown = true;
        p.snapshot(0);
        assertEquals("transport_error", p.lastInfo().status);
        assertTrue(p.nextWaitMs("transport_error") >= Obd2VehicleProvider.GOC_RESTART_GRACE_MS);
        car.linkDown = false;
        clk.advance(Obd2VehicleProvider.GOC_RESTART_GRACE_MS);   // a graça é um PRAZO: a passada só conecta depois dele
        p.snapshot(0);                                   // reconectou depois da graça
        assertTrue(p.lastInfo().status, p.lastInfo().status.equals("ok") || p.lastInfo().status.equals("partial"));
        assertTrue("graça só vale uma vez", p.nextWaitMs("transport_error") < Obd2VehicleProvider.GOC_RESTART_GRACE_MS);
    }

    @Test
    public void otherTransportErrorsKeepShortBackoff() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        Obd2VehicleProvider p = provider(car, clk);
        p.snapshot(0);
        car.linkDown = true;                             // "socket caiu (teste)": não é a GOC fechando
        p.snapshot(0);
        assertTrue(p.nextWaitMs("transport_error") < Obd2VehicleProvider.GOC_RESTART_GRACE_MS);
    }

    @Test
    public void cooldownOf60sBetweenReinits() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        Obd2VehicleProvider p = provider(car, clk);
        p.snapshot(0);
        car.allNoData = true;
        car.atzRestores = false;                         // o ELM continua mudo depois do reinit
        for (int i = 0; i < Obd2VehicleProvider.NO_DATA_PASSES_BEFORE_REINIT; i++) p.snapshot(0);
        assertEquals(1, p.reinitCount());
        long t0 = clk.nowMs();
        int passes = 0;
        while (clk.nowMs() - t0 < Obd2VehicleProvider.REINIT_COOLDOWN_MS - 15_000 && passes++ < 200) p.snapshot(0);
        assertTrue("passadas suficientes sem dado", passes > Obd2VehicleProvider.NO_DATA_PASSES_BEFORE_REINIT);
        assertEquals("sem segundo reinit dentro do cooldown", 1, p.reinitCount());
        clk.advance(20_000);                             // passou de 60 s
        p.snapshot(0);
        assertEquals(2, p.reinitCount());
    }

    @Test
    public void intermittentNoDataNeverTriggersReinit() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        car.noDataRate = 0.25;                           // medido: ~25% mesmo nos PIDs que respondem
        Obd2VehicleProvider p = provider(car, clk);
        long t0 = clk.nowMs();
        while (clk.nowMs() - t0 < 600_000) p.snapshot(0);   // 10 min simulados
        assertEquals(0, p.reinitCount());
        assertEquals(1, car.count("ATZ"));
        assertEquals(0, car.closes);
    }

    @Test
    public void timeoutsReopenOnlyAfterKPassesAndRespectCooldown() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        Obd2VehicleProvider p = provider(car, clk);
        p.snapshot(0);
        car.timeoutCmds.add("010C");
        car.timeoutCmds.add("010D");                     // dois PIDs seguidos sem resposta = link/ELM travado
        for (int i = 0; i < Obd2VehicleProvider.TIMEOUT_PASSES_BEFORE_REINIT; i++) {
            p.snapshot(0);
            assertEquals("no_response", p.lastInfo().status);
        }
        assertEquals("a reabertura só acontece na passada seguinte", 1, car.count("ATZ"));
        p.snapshot(0);
        assertEquals(2, car.count("ATZ"));
        for (int i = 0; i < 4; i++) p.snapshot(0);       // ~16 s de timeouts: dentro do cooldown
        assertEquals(2, car.count("ATZ"));
        clk.advance(Obd2VehicleProvider.REINIT_COOLDOWN_MS);
        for (int i = 0; i < Obd2VehicleProvider.TIMEOUT_PASSES_BEFORE_REINIT + 1; i++) p.snapshot(0);
        assertEquals(3, car.count("ATZ"));
    }

    @Test
    public void transportLossReconnectsOnNextPassAndSignalsKeepAging() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        Obd2VehicleProvider p = provider(car, clk);
        p.snapshot(0);
        VehicleSnapshot ok = p.view(0);
        assertNotNull(ok.rpm);
        long validAt = ok.signals.get("rpm").lastValidAtElapsed;
        car.linkDown = true;                             // socket caiu
        p.snapshot(0);
        assertEquals("transport_error", p.lastInfo().status);
        clk.advance(20_000);
        p.snapshot(0);                                   // ainda caído: tenta abrir de novo, sem lançar
        assertEquals("transport_error", p.lastInfo().status);
        VehicleSnapshot during = p.view(0);
        assertEquals("o carimbo do rpm não é renovado por nada", validAt, during.signals.get("rpm").lastValidAtElapsed);
        assertEquals(br.os308.shell.vehicle.SignalBank.State.STALE, during.signals.get("rpm").state);
        car.linkDown = false;                            // voltou
        p.snapshot(0);
        VehicleSnapshot back = p.view(0);
        assertNotNull(back.rpm);
        assertTrue(back.signals.get("rpm").lastValidAtElapsed > validAt);
    }

    /**
     * Laço de fundo (thread própria): queda do socket -> reconexão automática com backoff, sem travar o chamador. A espera do
     * laço é injetada: avança o relógio falso (sem dormir) e as esperas do teste são por condição, com teto só de guarda.
     */
    @Test
    public void backgroundLoopReconnectsAfterSocketLoss() throws Exception {
        final FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        car.latencyMs = 0;
        Obd2VehicleProvider p = provider(car, clk);
        final java.util.concurrent.atomic.AtomicLong slept = new java.util.concurrent.atomic.AtomicLong();   // maior espera pedida
        p.setSleeper(new Obd2VehicleProvider.Sleeper() {
            @Override public void sleep(long ms) throws InterruptedException {
                if (ms > slept.get()) slept.set(ms);
                clk.advance(ms);                         // o tempo do backoff passa no relógio falso, não na parede
                Thread.sleep(1);                         // cede a CPU para o teste enxergar o estado
            }
        });
        try {
            long t0 = System.nanoTime();
            p.read(1);                                   // não bloqueia
            assertTrue("read() não pode bloquear", (System.nanoTime() - t0) / 1_000_000 < 200);
            awaitUntil(() -> car.sent.size() >= 20);
            assertTrue("laço de fundo consultando", car.sent.size() >= 20);
            car.linkDown = true;
            awaitUntil(() -> p.lastInfo() != null && "transport_error".equals(p.lastInfo().status));
            int opensBefore = car.opens;
            car.linkDown = false;
            awaitUntil(() -> car.opens > opensBefore);
            assertTrue("reconectou sozinho", car.opens > opensBefore);
            assertTrue("o backoff (>= 1 s) foi esperado pelo relógio injetado, sem dormir de verdade", slept.get() >= 1000);
        } finally {
            p.close();
        }
    }

    /** Espera por condição (não por tempo): o teto de 10 s é só guarda contra travar a suíte. */
    private static void awaitUntil(java.util.function.BooleanSupplier c) throws InterruptedException {
        long end = System.nanoTime() + 10_000_000_000L;
        while (!c.getAsBoolean() && System.nanoTime() < end) Thread.sleep(1);
    }
}
