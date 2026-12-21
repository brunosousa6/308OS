package br.os308.shell.vehicle.command;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Before;
import org.junit.Test;

import java.util.EnumSet;

import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.vehicle.SignalBank;
import br.os308.shell.vehicle.VehicleSnapshot;

/** CMD02: o adaptador só observa; ausente/vencido/contraditório/simulado = UNKNOWN; nunca libera TX real. */
public class VehicleFactsReadOnlyAdapterTest {
    private long now;
    private VehicleFactsReadOnlyAdapter a;

    @Before public void setUp() {
        now = 1_000_000L;
        a = new VehicleFactsReadOnlyAdapter(new MonoClock() {
            @Override public long nowMs() { return now; }
        });
    }

    private static VehicleSnapshot real() {
        VehicleSnapshot s = new VehicleSnapshot();
        s.source = "nwd_can";
        s.simulated = false;
        return s;
    }

    private static VehicleSnapshot.Signal speed(float v, SignalBank.State st, long age, long limit) {
        return new VehicleSnapshot.Signal("speed_kmh", v, 0, 0, age, limit, "CAN", "q", st);
    }

    private void assertAllCarFactsUnknown() {
        assertEquals(Tri.UNKNOWN, a.accOnFresh());
        assertEquals(Tri.UNKNOWN, a.stationary());
        assertEquals(Tri.UNKNOWN, a.reverseGear());
    }

    @Test public void obdEmParaleloDecideParadoQuandoCanVencido() {
        VehicleSnapshot can = real();
        can.stale.add("speed_kmh");
        VehicleSnapshot obd = real();
        obd.signals.put("speed_kmh", speed(0f, SignalBank.State.LIVE, 100, 3000));
        a.observe(can, obd);
        assertEquals(Tri.TRUE, a.stationary());
        obd.simulated = true;
        assertEquals(Tri.UNKNOWN, a.stationary());
        obd.simulated = false;
        can.stale.clear();
        can.carSignals.put("speed_kmh", speed(20f, SignalBank.State.LIVE, 100, 3000));
        assertEquals("fontes que discordam", Tri.UNKNOWN, a.stationary());
    }

    @Test public void semSnapshotTudoDesconhecido() {
        assertAllCarFactsUnknown();
        assertEquals(Tri.UNKNOWN, a.simulatedMode());
        assertEquals(Tri.UNKNOWN, a.phoneCallActive());
        assertEquals(Tri.UNKNOWN, a.binderConnected());
        assertEquals(Tri.UNKNOWN, a.nwdApkIdentityVerified());
    }

    @Test public void identidadeDaNwdNuncaVerificada() {
        a.observe(real());
        assertEquals(Tri.UNKNOWN, a.nwdApkIdentityVerified());
    }

    @Test public void accAusenteOuSemEvidenciaOuVencidoEhUnknown() {
        VehicleSnapshot s = real();
        a.observe(s);
        assertEquals(Tri.UNKNOWN, a.accOnFresh());                 // accOn null
        s.accOn = Boolean.TRUE;
        a.observe(s);
        assertEquals(Tri.UNKNOWN, a.accOnFresh());                 // sem evidência de origem/idade
        s.evidence.put("acc_on", new VehicleSnapshot.Evidence("CAN", 100, false));
        a.observe(s);
        assertEquals(Tri.TRUE, a.accOnFresh());
        s.stale.add("acc_on");
        a.observe(s);
        assertEquals(Tri.UNKNOWN, a.accOnFresh());                 // declarado vencido pela fonte
    }

    @Test public void accVelhoDemaisOuSnapshotAntigoEhUnknown() {
        VehicleSnapshot s = real();
        s.accOn = Boolean.TRUE;
        s.evidence.put("acc_on", new VehicleSnapshot.Evidence("CAN", ACC_TOO_OLD, false));
        a.observe(s);
        assertEquals(Tri.UNKNOWN, a.accOnFresh());
        s.evidence.put("acc_on", new VehicleSnapshot.Evidence("CAN", 100, false));
        a.observe(s);
        assertEquals(Tri.TRUE, a.accOnFresh());
        now += VehicleFactsReadOnlyAdapter.SNAPSHOT_MAX_AGE_MS + 1;   // o app parou de receber snapshots
        assertEquals(Tri.UNKNOWN, a.accOnFresh());
    }

    private static final long ACC_TOO_OLD = VehicleFactsReadOnlyAdapter.ACC_MAX_AGE_MS + 1;

    @Test public void accDesligadoFrescoEhFalseNaoUnknown() {
        VehicleSnapshot s = real();
        s.accOn = Boolean.FALSE;
        s.evidence.put("acc_on", new VehicleSnapshot.Evidence("CAN", 10, true));
        a.observe(s);
        assertEquals(Tri.FALSE, a.accOnFresh());
    }

    @Test public void velocidadeZeroSemCarimboNaoViraParado() {
        VehicleSnapshot s = real();
        s.speedKmh = 0f;
        a.observe(s);
        assertEquals(Tri.UNKNOWN, a.stationary());
    }

    @Test public void velocidadeVencidaOuForaDoLimiteEhUnknown() {
        VehicleSnapshot s = real();
        s.speedKmh = 0f;
        s.carSignals.put("speed_kmh", speed(0f, SignalBank.State.STALE, 9000, 3000));
        a.observe(s);
        assertEquals(Tri.UNKNOWN, a.stationary());
        s.carSignals.put("speed_kmh", speed(0f, SignalBank.State.LIVE, 4000, 3000));   // LIVE mas acima do limite do sinal
        a.observe(s);
        assertEquals(Tri.UNKNOWN, a.stationary());
        s.stale.add("speed_kmh");
        s.carSignals.put("speed_kmh", speed(0f, SignalBank.State.LIVE, 100, 3000));
        a.observe(s);
        assertEquals(Tri.UNKNOWN, a.stationary());                                      // fonte declarou vencido
    }

    @Test public void velocidadeLiveParadoOuEmMovimento() {
        VehicleSnapshot s = real();
        s.carSignals.put("speed_kmh", speed(0f, SignalBank.State.LIVE, 200, 3000));
        a.observe(s);
        assertEquals(Tri.TRUE, a.stationary());
        s.carSignals.put("speed_kmh", speed(35f, SignalBank.State.LIVE, 200, 3000));
        a.observe(s);
        assertEquals(Tri.FALSE, a.stationary());
    }

    @Test public void fontesLiveQueDiscordamDaoUnknown() {
        VehicleSnapshot s = real();
        s.carSignals.put("speed_kmh", speed(0f, SignalBank.State.LIVE, 200, 3000));
        s.signals.put("speed_kmh", speed(40f, SignalBank.State.LIVE, 200, 3000));
        a.observe(s);
        assertEquals(Tri.UNKNOWN, a.stationary());
    }

    @Test public void reCasosValidosEContraditorios() {
        VehicleSnapshot s = real();
        s.reverse = Boolean.TRUE;
        s.gear = "?";
        s.evidence.put("reverse", new VehicleSnapshot.Evidence("CAN", 0, true));
        a.observe(s);
        assertEquals(Tri.TRUE, a.reverseGear());
        s.gear = "D";                                                  // ré sem marcha R
        a.observe(s);
        assertEquals(Tri.UNKNOWN, a.reverseGear());
        s.reverse = Boolean.FALSE;
        s.gear = "R";                                                  // marcha R sem ré
        a.observe(s);
        assertEquals(Tri.UNKNOWN, a.reverseGear());
        s.gear = "D";
        a.observe(s);
        assertEquals(Tri.FALSE, a.reverseGear());                      // FALSE conhecido, não UNKNOWN
    }

    @Test public void reAusenteOuVencidaEhUnknown() {
        VehicleSnapshot s = real();
        a.observe(s);
        assertEquals(Tri.UNKNOWN, a.reverseGear());                    // reverse null
        s.reverse = Boolean.FALSE;
        s.evidence.put("reverse", new VehicleSnapshot.Evidence("CAN", 0, true));
        s.unavailable.add("reverse");
        a.observe(s);
        assertEquals(Tri.UNKNOWN, a.reverseGear());
        s.unavailable.clear();
        s.evidence.put("reverse", new VehicleSnapshot.Evidence("CAN", VehicleFactsReadOnlyAdapter.REVERSE_MAX_AGE_MS + 1, false));
        a.observe(s);
        assertEquals(Tri.UNKNOWN, a.reverseGear());
    }

    @Test public void chamadaEBinderSoComInformeRecente() {
        assertEquals(Tri.UNKNOWN, a.phoneCallActive());
        a.observePhoneCall(Boolean.TRUE);
        assertEquals(Tri.TRUE, a.phoneCallActive());
        a.observePhoneCall(Boolean.FALSE);
        assertEquals(Tri.FALSE, a.phoneCallActive());
        a.observeBinder(Boolean.FALSE);                                // serviço Binder morto
        assertEquals(Tri.FALSE, a.binderConnected());
        a.observeBinder(Boolean.TRUE);
        assertEquals(Tri.TRUE, a.binderConnected());
        a.observeBinder(null);
        assertEquals(Tri.UNKNOWN, a.binderConnected());
        a.observeBinder(Boolean.TRUE);
        now += VehicleFactsReadOnlyAdapter.EXTERNAL_MAX_AGE_MS + 1;
        assertEquals(Tri.UNKNOWN, a.binderConnected());
        assertEquals(Tri.UNKNOWN, a.phoneCallActive());
    }

    @Test public void simuladoVersusReal() {
        VehicleSnapshot sim = real();
        sim.simulated = true;
        sim.accOn = Boolean.TRUE;
        sim.evidence.put("acc_on", new VehicleSnapshot.Evidence("SIM", 0, true));
        sim.speedKmh = 0f;
        sim.carSignals.put("speed_kmh", speed(0f, SignalBank.State.LIVE, 0, 3000));
        a.observe(sim);
        assertEquals(Tri.TRUE, a.simulatedMode());
        assertAllCarFactsUnknown();                                    // dado simulado nunca vira fato do carro
        a.observe(real());
        assertEquals(Tri.FALSE, a.simulatedMode());
        now += VehicleFactsReadOnlyAdapter.SNAPSHOT_MAX_AGE_MS + 1;
        assertEquals(Tri.UNKNOWN, a.simulatedMode());
    }

    @Test public void semDadoNenhumEhUnknown() {
        VehicleSnapshot s = VehicleSnapshot.noData("nwd_can", false, now);
        a.observe(s);
        assertAllCarFactsUnknown();
    }

    @Test public void melhorCasoAindaBloqueiaOModoReal() {
        VehicleSnapshot s = real();
        s.accOn = Boolean.TRUE;
        s.evidence.put("acc_on", new VehicleSnapshot.Evidence("CAN", 10, true));
        s.carSignals.put("speed_kmh", speed(0f, SignalBank.State.LIVE, 10, 3000));
        s.reverse = Boolean.FALSE;
        s.gear = "P";
        s.evidence.put("reverse", new VehicleSnapshot.Evidence("CAN", 10, true));
        a.observe(s);
        a.observePhoneCall(Boolean.FALSE);
        a.observeBinder(Boolean.TRUE);
        assertEquals(Tri.TRUE, a.accOnFresh());
        assertEquals(Tri.TRUE, a.stationary());
        assertEquals(Tri.FALSE, a.reverseGear());
        assertEquals(Tri.FALSE, a.phoneCallActive());
        assertEquals(Tri.TRUE, a.binderConnected());
        assertEquals(Tri.FALSE, a.simulatedMode());
        // identidade da NWD e RX seguem sem leitura: a lista de bloqueios nunca fica vazia
        assertFalse(CommandPreconditions.evaluate(EnumSet.allOf(Precondition.class), a, null).isEmpty());
    }

    @Test public void qualquerEntradaDeixaPreCondicoesBloqueadas() {
        VehicleSnapshot[] ss = {null, real(), VehicleSnapshot.noData("x", true, 0)};
        for (VehicleSnapshot s : ss) {
            if (s != null) a.observe(s);
            assertFalse(CommandPreconditions.evaluate(EnumSet.allOf(Precondition.class), a, null).isEmpty());
        }
    }
}
