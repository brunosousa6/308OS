package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.vehicle.Obd2Decoder;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.ObdPidMetrics;
import br.os308.shell.vehicle.ObdScheduler;
import br.os308.shell.vehicle.ObdSpeedSource;
import br.os308.shell.vehicle.SignalBank;
import br.os308.shell.vehicle.SpeedSample;

/**
 * R4: prova (sem segundo loop) de que LOW_LOAD pula só o 010D com CAN real/fresco, que o 010D volta sozinho quando o CAN
 * envelhece/some/é simulado, e que o CAN nunca rejuvenesce o estado OBD. Complementa ObdP206Test (não repete os casos dele).
 */
public class ObdLowLoadProofTest {
    private static final class Src implements ObdSpeedSource {
        volatile SpeedSample cur;
        @Override public SpeedSample speed() { return cur; }
    }

    private static SpeedSample valid(int gen, long age) {
        return new SpeedSample(40f, false, "nwd_can", age, SpeedSample.State.VALID, gen, 0);
    }

    private static final class Rig {
        final FakeMono clk = new FakeMono();
        final CarSim car = CarSim.car308(clk);
        final Obd2VehicleProvider p = new Obd2VehicleProvider(car, 100, 0, clk);
        final Src src = new Src();

        Rig(boolean low) {
            car.dpnModel = true;
            p.setSpeedSource(src);
            if (low) p.setProfile(ObdScheduler.Profile.LOW_LOAD);
        }

        int count(String cmd) {
            int n = 0;
            for (String s : car.sent) if (s.equals(cmd)) n++;
            return n;
        }

        SignalBank.Sig sig(int pid) { return p.signals().get(Obd2Decoder.signalId(pid)); }
    }

    @Test public void padraoContinuaBaselineENadaLigaOPerfilSozinho() {
        Rig r = new Rig(false);
        assertEquals(ObdScheduler.Profile.BASELINE, r.p.scheduler().profile());
        r.src.cur = valid(1, 100);
        for (int i = 0; i < 3; i++) r.p.snapshot(i);
        assertEquals("sem ligar o perfil, o 010D segue em toda passada", 3, r.count("010D"));
        assertEquals(ObdScheduler.Profile.BASELINE, r.p.scheduler().profile());
        assertNull("baseline nunca avalia cobertura", r.p.scheduler().speedCovered());
    }

    @Test public void pidPuladoNaoViraTentativaNemFalhaENaoRejuvenesceNada() {
        Rig r = new Rig(true);
        r.src.cur = valid(1, 100);
        assertTrue("010D continua na passada planejada", r.p.scheduler().nextPass(0).contains(0x0D));
        for (int i = 0; i < 4; i++) r.p.snapshot(i);
        assertEquals(0, r.count("010D"));
        assertNull("sem métrica de tentativa/falha para o 010D pulado", r.p.metrics().row("010D", r.clk.nowMs()));
        assertEquals(0, r.p.pidRecent("010D", 60_000).attempts);
        assertNull("nenhum rejuvenescimento do sinal OBD de velocidade pelo CAN", r.sig(0x0D));
        // RPM/MAP/temperatura seguem com timestamp próprio, vindo de respostas reais do adaptador
        for (int pid : new int[] {0x0C, 0x0B}) {
            SignalBank.Sig s = r.sig(pid);
            assertNotNull(Integer.toHexString(pid), s);
            ObdPidMetrics.Row row = r.p.metrics().row(String.format("01%02X", pid), r.clk.nowMs());
            assertEquals(r.count(String.format("01%02X", pid)), row.attempts);
        }
        assertFalse(r.p.layers().lastValidAgeMs < 0);
    }

    @Test public void rpmEMapNuncaSaoPuladosEOCanSoDeixaDeCobrirQuandoEnvelhece() {
        Rig r = new Rig(true);
        r.src.cur = valid(1, 100);
        for (int i = 0; i < 3; i++) r.p.snapshot(i);
        assertEquals(3, r.count("010C"));
        assertEquals(3, r.count("010B"));
        assertEquals(0, r.count("010D"));
        r.src.cur = valid(1, ObdScheduler.SPEED_MAX_AGE_MS + 1);   // CAN velho (STALE por idade): 010D volta sem segundo loop
        r.p.snapshot(10);
        assertEquals(1, r.count("010D"));
        assertEquals(4, r.count("010C"));
        assertEquals(4, r.count("010B"));
        assertEquals(Boolean.FALSE, r.p.scheduler().speedCovered());
        assertNotNull("010D lido de verdade agora tem sinal e métrica", r.sig(0x0D));
        assertEquals(1, r.p.metrics().row("010D", r.clk.nowMs()).attempts);
    }

    @Test public void trocaDeFonteCanSimuladoObdSemReinitNemSessaoNova() {
        Rig r = new Rig(true);
        int reinit0 = r.p.reinitCount();
        r.src.cur = valid(1, 100);
        r.p.snapshot(0);
        int atz = r.count("ATZ");   // init único da sessão (feito na 1ª passada)
        assertEquals(1, atz);
        assertEquals("CAN: pulado", 0, r.count("010D"));
        r.src.cur = new SpeedSample(40f, true, "sim", 100, SpeedSample.State.VALID, 2, 0);   // simulado: nunca vale
        r.p.snapshot(1);
        assertEquals("simulado: 010D volta", 1, r.count("010D"));
        r.src.cur = valid(2, 100);
        r.p.snapshot(2);
        assertEquals("CAN de novo: pulado", 1, r.count("010D"));
        r.src.cur = null;                       // fonte caiu (Binder/NWD): fallback imediato
        r.p.snapshot(3);
        assertEquals("sem amostra: 010D volta", 2, r.count("010D"));
        r.src.cur = new SpeedSample(null, false, "nwd_can", 0, SpeedSample.State.ABSENT, 2, 0);
        r.p.snapshot(4);
        assertEquals("ausente: 010D lido", 3, r.count("010D"));
        r.src.cur = valid(1, 100);              // geração antiga (regressão): não vale
        r.p.snapshot(5);
        assertEquals("geração antiga: 010D lido", 4, r.count("010D"));
        assertEquals("nenhum reinit nem ATZ novo na troca de fonte", reinit0, r.p.reinitCount());
        assertEquals(atz, r.count("ATZ"));
        assertEquals("o OBD segue sendo a fonte do 010D quando o CAN não cobre", 4, r.count("010D"));
    }
}
