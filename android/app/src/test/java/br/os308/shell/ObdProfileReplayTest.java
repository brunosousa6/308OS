package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Random;

import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.ObdPidMetrics;
import br.os308.shell.vehicle.SignalBank;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * Replay de PERFIL (SINTÉTICO, não é captura): latência mediana ~420 ms e p90 ~580 ms, ~25% de NO DATA intermitente,
 * períodos sem nenhuma resposta (adaptador mudo: sem dado e sem prompt). Relógio falso: 30 min e 8 h virtuais em
 * milissegundos reais. O que se prova é comportamento do provedor (sem laço apertado, recuperação limitada, nada LIVE sem
 * resposta válida), NÃO que o adaptador físico seja estável.
 */
public class ObdProfileReplayTest {
    private static final long OUTAGE_EVERY_MS = 600_000, OUTAGE_LEN_MS = 25_000;

    private static final class ProfileSim extends CarSim {
        final Random rnd = new Random(308);
        final long t0;
        boolean outages = true;
        int writesInOutage, outageWindows;
        private boolean wasIn;

        ProfileSim(FakeMono clk) {
            super(clk);
            t0 = clk.nowMs();
            noDataRate = 0.25;
            answers.putAll(CarSim.car308(clk).answers);
        }

        boolean inOutage() {
            if (!outages) return false;
            long t = clk.nowMs() - t0;
            return t % OUTAGE_EVERY_MS >= OUTAGE_EVERY_MS - OUTAGE_LEN_MS;
        }

        /** p50 = 420, p90 = 580 por construção (cauda até 800 ms). */
        @Override protected long latency() {
            double u = rnd.nextDouble();
            if (u < 0.5) return 360 + (long) (u / 0.5 * 60);
            if (u < 0.9) return 420 + (long) ((u - 0.5) / 0.4 * 160);
            return 580 + (long) ((u - 0.9) / 0.1 * 220);
        }

        @Override protected boolean muted() {
            boolean in = inOutage();
            if (in) writesInOutage++;
            if (in && !wasIn) outageWindows++;
            wasIn = in;
            return in;
        }
    }

    private static final class Result {
        long liveSamples, samples, outageLiveSamples, outageSamples;
        int passes;
    }

    private static Result run(ProfileSim car, FakeMono clk, Obd2VehicleProvider p, long durationMs) {
        Result r = new Result();
        long end = clk.nowMs() + durationMs;
        while (clk.nowMs() < end) {
            p.snapshot(0);
            r.passes++;
            VehicleSnapshot v = p.view(0);
            VehicleSnapshot.Signal sg = v == null ? null : v.signals.get("rpm");
            boolean live = sg != null && sg.state == SignalBank.State.LIVE;
            // invariante: LIVE = resposta VALIDA dentro do limite do nivel (nunca sem resposta, nunca vencida)
            if (live) assertTrue("LIVE com idade " + sg.ageMs, sg.ageMs >= 0 && sg.ageMs <= sg.limitMs);
            if (car.inOutage()) {
                r.outageSamples++;
                if (live) r.outageLiveSamples++;
            } else {
                r.samples++;
                if (live) r.liveSamples++;
            }
            clk.advance(p.nextWaitMs(p.lastInfo().status));
        }
        return r;
    }

    private static void checkProfile(ProfileSim car, Obd2VehicleProvider p, Result r, long durationMs, FakeMono clk) {
        ObdPidMetrics.Row rpm = p.metrics().row("010C", clk.nowMs());
        assertTrue("p50 " + rpm.p50, rpm.p50 >= 380 && rpm.p50 <= 460);
        assertTrue("p90 " + rpm.p90, rpm.p90 >= 520 && rpm.p90 <= 640);
        // sem laço apertado: cada comando consome >= 360 ms virtuais ou 2 s de timeout; jamais mais que isso por segundo
        long maxCmds = durationMs / 360 + 50;
        assertTrue("comandos " + car.sent.size(), car.sent.size() <= maxCmds);
        // durante o silêncio do adaptador quase nada é escrito (backoff), e nada fica LIVE passado o limite do sinal
        assertTrue("escritas no silêncio " + car.writesInOutage + " em " + car.outageWindows + " janelas",
                car.writesInOutage <= car.outageWindows * 60L);
        assertTrue("LIVE fora do silêncio " + r.liveSamples + "/" + r.samples, r.liveSamples >= r.samples * 0.80);
        // no silêncio só os primeiros segundos (limite do nível rápido, 5 s de 25 s) podem ainda estar LIVE, e as passadas
        // ficam mais raras (timeouts): por amostra a fração é maior que por tempo, mas nunca a maioria
        assertTrue("não vira LIVE sem resposta: " + r.outageLiveSamples + "/" + r.outageSamples,
                r.outageLiveSamples <= r.outageSamples * 0.5);
        // recuperação limitada: orçamento por janela de 10 min e reabertura/reinit só por falha real
        assertTrue("reinits " + p.reinitCount(), p.reinitCount() <= (durationMs / 600_000 + 1) * Obd2VehicleProvider.RECOVERY_BUDGET);
        assertFalse("o adaptador volta depois de cada janela", "transport_error".equals(p.lastInfo().status));
    }

    @Test public void perfilDeCampoPor30MinutosVirtuais() {
        FakeMono clk = new FakeMono();
        ProfileSim car = new ProfileSim(clk);
        Obd2VehicleProvider p = new Obd2VehicleProvider(car, 2000, 2, clk);
        long dur = 30L * 60_000;
        Result r = run(car, clk, p, dur);
        assertTrue(r.passes > 100);
        assertTrue("ATZ " + car.count("ATZ"), car.count("ATZ") <= 1 + 3 * 8);   // 3 janelas de silencio: poucos ATZ cada
        checkProfile(car, p, r, dur, clk);
    }

    @Test public void perfilDeCampoPor8HorasVirtuais() {
        FakeMono clk = new FakeMono();
        ProfileSim car = new ProfileSim(clk);
        Obd2VehicleProvider p = new Obd2VehicleProvider(car, 2000, 2, clk);
        long dur = 8L * 3_600_000;
        Result r = run(car, clk, p, dur);
        checkProfile(car, p, r, dur, clk);
        // 48 janelas de silêncio em 8 h: cada uma custa no máximo alguns ATZ (reabertura + init), não centenas
        assertTrue("ATZ " + car.count("ATZ"), car.count("ATZ") <= 48 * 8 + 1);
    }

    @Test public void semSilencioNenhumReinitEOLivreDominaOTempo() {
        FakeMono clk = new FakeMono();
        ProfileSim car = new ProfileSim(clk);
        car.outages = false;
        Obd2VehicleProvider p = new Obd2VehicleProvider(car, 2000, 2, clk);
        long dur = 30L * 60_000;
        Result r = run(car, clk, p, dur);
        assertEquals(0, p.reinitCount());
        assertEquals("um único ATZ: a conexão inicial", 1, car.count("ATZ"));
        assertEquals(0, car.closes);
        assertTrue("LIVE " + r.liveSamples + "/" + r.samples, r.liveSamples >= r.samples * 0.85);
    }
}
