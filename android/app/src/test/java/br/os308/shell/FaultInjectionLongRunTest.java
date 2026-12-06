package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Set;

import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * Longa duração e injeção de falhas em TEMPO VIRTUAL (um FakeMono, nenhum sleep real). SINTÉTICO: prova comportamento do código
 * do Shell sob a sequência de falhas já vistas em campo (ciclo de ignição/GOC, lixo, EOF/Broken pipe, resposta atrasada, morte
 * do :aa, callback tardio, CAN sem quadro/quadro velho), não estabilidade do adaptador, do telefone ou da central físicos.
 */
public class FaultInjectionLongRunTest {
    private static final long MIN = 60_000L, H = 3_600_000L;
    private static final long OBD_PERIOD = 10 * MIN;

    /** Um ciclo de 10 min de falhas OBD a partir de t0 (relativo ao início do ciclo). */
    private static void scheduleObdCycle(final FaultInjectionHarness h, final FaultInjectionHarness.ObdRig r, final long t0) {
        h.at(t0 + 120_000, new Runnable() { @Override public void run() { r.car.garbage(true); } });
        h.at(t0 + 140_000, new Runnable() { @Override public void run() { r.car.garbage(false); } });
        h.at(t0 + 200_000, new Runnable() { @Override public void run() { r.car.delayed(true); } });
        h.at(t0 + 215_000, new Runnable() { @Override public void run() { r.car.delayed(false); } });
        h.at(t0 + 300_000, new Runnable() { @Override public void run() { r.car.brokenPipe(true); } });
        h.at(t0 + 312_000, new Runnable() { @Override public void run() { r.car.brokenPipe(false); } });
        h.at(t0 + 400_000, new Runnable() { @Override public void run() { r.ignitionOff(); } });
        h.at(t0 + 460_000, new Runnable() { @Override public void run() { r.ignitionOn(); } });
        h.at(t0 + 540_000, new Runnable() { @Override public void run() { r.recreate(); } });
    }

    private static void runObd(long durationMs) {
        Set<Thread> before = FaultInjectionHarness.liveThreads();
        FaultInjectionHarness h = new FaultInjectionHarness();
        FaultInjectionHarness.ObdRig r = h.new ObdRig();
        long t0 = h.clk.nowMs();
        h.poll(r);
        for (long t = t0; t < t0 + durationMs; t += OBD_PERIOD) scheduleObdCycle(h, r, t);
        h.runUntil(t0 + durationMs);

        long cycles = durationMs / OBD_PERIOD;
        assertTrue("o gate da GOC foi exercitado na graça: " + r.graceChecks, r.graceChecks >= cycles * 3);
        assertTrue("e em espera de ACC: " + r.standbyChecks, r.standbyChecks >= cycles * 20);
        assertTrue("passadas " + r.passes, r.passes > durationMs / OBD_PERIOD * 20);
        assertEquals("uma recriação por ciclo", durationMs / OBD_PERIOD, r.recreated);
        // sem laço apertado: cada comando consome >= 360 ms virtuais ou 2 s de timeout
        assertTrue("comandos do carro atual " + r.car.sent.size(), r.car.sent.size() <= OBD_PERIOD / 360 + 50);
        // recuperação limitada por provedor (orçamento de 6 reinits por janela de 10 min)
        assertTrue("reinits " + r.p.reinitCount(), r.p.reinitCount() <= 2 * Obd2VehicleProvider.RECOVERY_BUDGET);
        for (Obd2VehicleProvider old : r.retired)
            assertTrue("reinits do provedor antigo " + old.reinitCount(), old.reinitCount() <= 2 * Obd2VehicleProvider.RECOVERY_BUDGET);
        // depois de um período sem falha o adaptador volta a responder e há dado LIVE
        assertTrue("LIVE " + r.liveSamples + "/" + r.samples, r.liveSamples > 0);
        r.p.close();
        for (Obd2VehicleProvider old : r.retired) old.close();
        assertTrue("vazamento de threads: " + FaultInjectionHarness.threadLeaks(before), FaultInjectionHarness.threadLeaks(before).isEmpty());
    }

    @Test public void obdCicloDeIgnicaoLixoAtrasoBrokenPipeERecriacaoPor30MinVirtuais() { runObd(30 * MIN); }

    @Test public void obdIdemPor8HorasVirtuais() { runObd(8 * H); }

    @Test public void obdRecuperaDepoisDeCadaCicloEFicaLiveNoFim() {
        FaultInjectionHarness h = new FaultInjectionHarness();
        FaultInjectionHarness.ObdRig r = h.new ObdRig();
        long t0 = h.clk.nowMs();
        h.poll(r);
        scheduleObdCycle(h, r, t0);
        h.runUntil(t0 + OBD_PERIOD + 4 * MIN);   // 4 min sem falhas depois do ciclo (recriação inclusa)
        assertTrue("adaptador volta a responder: " + r.p.lastInfo().status + " / " + r.p.lastInfo().detail, r.ok());
        assertTrue(r.p.lastInfo().adapterSynced);
        r.p.close();
        for (Obd2VehicleProvider old : r.retired) old.close();
    }

    @Test public void obdPollThreadRealNaoVazaDepoisDeCloseERelease() throws Exception {
        Set<Thread> before = FaultInjectionHarness.liveThreads();
        for (int i = 0; i < 5; i++) {
            FakeMono clk = new FakeMono();
            CarSim car = CarSim.car308(clk);
            Obd2VehicleProvider p = new Obd2VehicleProvider(car, 100, 0, clk);
            p.setSleeper(new Obd2VehicleProvider.Sleeper() {
                @Override public void sleep(long ms) throws InterruptedException { Thread.sleep(1); }
            });
            p.read(0);                    // sobe a thread obd2-poll real
            Thread.sleep(30);
            if (i % 2 == 0) p.release(); else p.close();
            p.close();
        }
        assertTrue("vazamento de threads: " + FaultInjectionHarness.threadLeaks(before), FaultInjectionHarness.threadLeaks(before).isEmpty());
    }

    // ------------------------------------------------------------------ Android Auto

    private static void runAa(long durationMs) {
        Set<Thread> before = FaultInjectionHarness.liveThreads();
        FaultInjectionHarness h = new FaultInjectionHarness();
        FaultInjectionHarness.AaRig a = h.new AaRig();
        long t0 = h.clk.nowMs();
        long period = 2 * MIN;
        int cycles = 0;
        for (long t = t0 + 1_000; t < t0 + durationMs - period; t += period) { a.scheduleCycle(t); cycles++; }
        h.runUntil(t0 + durationMs);
        assertEquals(cycles, a.deaths);
        assertEquals(cycles, a.lateCallbacks);
        assertTrue("verificações " + a.invariantChecks, a.invariantChecks >= cycles * 8);
        assertEquals("cada ciclo liga o Binder duas vezes (connect + religa) e o hub solta no fim", cycles * 2, a.eng.binds);
        assertTrue("não sobra Binder ligado", !a.eng.bound);
        assertTrue(FaultInjectionHarness.threadLeaks(before).isEmpty());
    }

    @Test public void aaMorteDoMotorECallbackTardioPor30MinVirtuais() { runAa(30 * MIN); }

    @Test public void aaIdemPor8HorasVirtuais() { runAa(8 * H); }

    // ------------------------------------------------------------------ CAN

    private static void runCan(long durationMs) {
        FaultInjectionHarness h = new FaultInjectionHarness();
        final FaultInjectionHarness.CanRig c = h.new CanRig();
        final FakeMono clk = h.clk;
        long t0 = clk.nowMs();
        VehicleSnapshot first = c.p.read(0, clk.nowMs());
        assertTrue("sem quadro ainda: nada inventado", first == null || first.speedKmh == null);
        h.poll(c);
        long period = 2 * MIN;
        for (long t = t0 + 1_000; t < t0 + durationMs - period; t += period) {
            for (long s = 0; s < 60_000; s += 1_000) h.at(t + s, new Runnable() { @Override public void run() { c.frame(); } });
            // silêncio de 60 s a 120 s: a partir de 30 s sem quadro nada fica "ao vivo"
            h.at(t + 100_000, new Runnable() { @Override public void run() {
                VehicleSnapshot s = c.p.read(0, clk.nowMs());
                assertTrue("sem quadros há 40 s: velocidade não é publicada", s == null || s.speedKmh == null);
                assertTrue(s == null || s.stale.contains("speed_kmh"));
            } });
            h.at(t + 105_000, new Runnable() { @Override public void run() { c.linkLost(); } });
            h.at(t + 108_000, new Runnable() { @Override public void run() { c.linkBack(); } });
            // quadro velho chega tarde depois do retorno do vínculo: nunca vale como atual
            h.at(t + 110_000, new Runnable() { @Override public void run() { c.lateOldFrame(90_000); } });
        }
        h.runUntil(t0 + durationMs);
        assertTrue("leituras " + c.reads, c.reads > durationMs / 1_000 - 5);
        assertTrue("houve leituras frescas e velhas: " + c.freshReads + "/" + c.staleReads, c.freshReads > 0 && c.staleReads > 0);
        assertFalse(c.p.isSimulated());
    }

    @Test public void canSemQuadroEQuadroVelhoPor30MinVirtuais() { runCan(30 * MIN); }

    @Test public void canIdemPor8HorasVirtuais() { runCan(8 * H); }

    // ------------------------------------------------------------------ tudo junto num único relógio

    @Test public void obdAaECanJuntosNumUnicoRelogioPor30Min() {
        Set<Thread> before = FaultInjectionHarness.liveThreads();
        FaultInjectionHarness h = new FaultInjectionHarness();
        FaultInjectionHarness.ObdRig o = h.new ObdRig();
        FaultInjectionHarness.AaRig a = h.new AaRig();
        final FaultInjectionHarness.CanRig c = h.new CanRig();
        long t0 = h.clk.nowMs();
        h.poll(o);
        h.poll(c);
        for (long t = t0; t < t0 + 30 * MIN; t += OBD_PERIOD) scheduleObdCycle(h, o, t);
        for (long t = t0 + 1_000; t < t0 + 28 * MIN; t += 2 * MIN) {
            a.scheduleCycle(t);
            h.at(t + 1_000, new Runnable() { @Override public void run() { c.frame(); } });
        }
        h.runUntil(t0 + 30 * MIN);
        assertTrue(o.passes > 100 && c.reads > 1000 && a.deaths > 10);
        o.p.close();
        for (Obd2VehicleProvider old : o.retired) old.close();
        assertTrue(FaultInjectionHarness.threadLeaks(before).isEmpty());
    }
}
