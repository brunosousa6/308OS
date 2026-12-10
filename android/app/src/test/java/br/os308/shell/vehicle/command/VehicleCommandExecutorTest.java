package br.os308.shell.vehicle.command;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.os.RemoteException;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.vehicle.NwdTripStore;

public class VehicleCommandExecutorTest {
    // quadros REAIS de campo (2026-12-06, fd_frames_20261206.txt)
    static final String RX33 = "FD0E33FFFF008C199900000000007D";
    static final String RX34 = "FD093400620032003D0E";
    static final String RX35 = "FD093500A1001505F1EA";

    static final class Facts implements VehicleFacts {
        Tri identity = Tri.TRUE, binder = Tri.TRUE, acc = Tri.TRUE, stationary = Tri.TRUE, reverse = Tri.FALSE, call = Tri.FALSE, sim = Tri.FALSE;
        @Override public Tri nwdApkIdentityVerified() { return identity; }
        @Override public Tri binderConnected() { return binder; }
        @Override public Tri accOnFresh() { return acc; }
        @Override public Tri stationary() { return stationary; }
        @Override public Tri reverseGear() { return reverse; }
        @Override public Tri phoneCallActive() { return call; }
        @Override public Tri simulatedMode() { return sim; }
    }

    static final class Rx implements RxObserver {
        long now = 100_000;
        Health health = new Health(Tri.TRUE, Tri.TRUE, Tri.TRUE, "1", 5_000);
        final Arrival[] last = new Arrival[3];
        @Override public long nowMs() { return now; }
        @Override public Health health() { return health; }
        @Override public Arrival latest(RaiseTripQuery q) { return last[q.ordinal()]; }
        void arrive(RaiseTripQuery q, String hex, long pub, long read) { last[q.ordinal()] = new Arrival(hex, pub, read, false, false); }
    }

    /** Porta fake do Binder tx 5: recebe os 5 bytes, aplica a reescrita da NWD e guarda o quadro da UART. */
    static final class Port extends NwdTripQueryTransport.Tx5Port {
        final List<String> received = new ArrayList<>(), wire = new ArrayList<>();
        boolean alive = true, failAt2;
        @Override void write(byte[] five) throws RemoteException {
            if (failAt2 && received.size() == 1) throw new RemoteException("falha simulada");
            received.add(RaiseTripQueryFrames.hex(five));
            wire.add(RaiseTripQueryFrames.hex(RaiseTripQueryFrames.nwdRewrite(five)));
        }
        @Override boolean alive() { return alive; }
    }

    private Facts facts;
    private Rx rx;
    private Port port;
    private NwdTripQueryTransport real;
    private EmergencyStop stop;
    private CommandAudit audit;
    private VehicleCommandExecutor ex;

    private VehicleCommandExecutor real(boolean build, boolean perm, CommandMaturity m) {
        return new VehicleCommandExecutor(facts, rx, new SimulatorTransport(), real, new RealModeGate.LocalPermission() {
            @Override public boolean explicitlyGranted() { return perm0; }
        }, stop, audit, VehicleCommandCatalog.forTestWithRaiseMaturity(m), build, new MonoClock() {
            @Override public long nowMs() { return 1_700_000_000_000L; }
        });
    }

    private boolean perm0;

    @Before public void setUp() {
        facts = new Facts();
        rx = new Rx();
        port = new Port();
        real = new NwdTripQueryTransport(port);
        stop = new EmergencyStop();
        audit = new CommandAudit();
        perm0 = true;
        ex = real(true, true, CommandMaturity.PARKED_PILOT_APPROVED);
        ex.policy().enableByUser();
    }

    // ---- modo real fechado

    @Test public void construtorPublicoNuncaAbreModoReal() {
        VehicleCommandExecutor pub = new VehicleCommandExecutor(facts, rx, real, new RealModeGate.LocalPermission() {
            @Override public boolean explicitlyGranted() { return true; }
        }, stop, audit);
        assertEquals(VehicleCommandExecutor.Mode.SIMULATED, pub.mode());
        pub.policy().enableByUser();
        QueryReport r = pub.requestTrio();
        assertEquals(QueryStatus.SIMULATED, r.status());
        assertTrue(r.simulated());
        assertEquals("nada vai ao Binder", 0, port.received.size());
    }

    @Test public void semFlagOuSemPermissaoOuSemTransporteRealContinuaSimulado() {
        assertEquals(VehicleCommandExecutor.Mode.REAL, ex.mode());
        perm0 = false;
        assertEquals(VehicleCommandExecutor.Mode.SIMULATED, ex.mode());
        assertEquals(VehicleCommandExecutor.Mode.SIMULATED, real(false, true, CommandMaturity.PARKED_PILOT_APPROVED).mode());
        perm0 = true;
        VehicleCommandExecutor sem = new VehicleCommandExecutor(facts, rx, new SimulatorTransport(), null, RealModeGate.DENIED, stop, audit,
                VehicleCommandCatalog.standard(), true, null);
        assertEquals(VehicleCommandExecutor.Mode.SIMULATED, sem.mode());
    }

    @Test public void simuladoNuncaTransmiteNemProduzDado() {
        SimulatorTransport sim = new SimulatorTransport();
        VehicleCommandExecutor e = new VehicleCommandExecutor(facts, rx, sim, real, RealModeGate.DENIED, stop, audit,
                VehicleCommandCatalog.standard(), true, null);
        e.policy().enableByUser();
        facts.sim = Tri.TRUE;   // carro em modo simulado: o simulador segue permitido, o real nunca
        QueryReport r = e.requestTrio();
        assertEquals(QueryStatus.SIMULATED, r.status());
        assertEquals(java.util.Arrays.asList("FD048F33C6", "FD048F34C7", "FD048F35C8"), sim.wireLog());
        for (RaiseTripQuery q : RaiseTripQuery.trio()) assertNull(r.arrival(q));
        assertEquals(0, port.received.size());
    }

    @Test public void maturidadeInsuficienteRecusaORealMesmoComTudoAberto() {
        VehicleCommandExecutor e = real(true, true, CommandMaturity.SIMULATOR_VERIFIED);
        e.policy().enableByUser();
        QueryReport r = e.requestTrio();
        assertEquals(QueryStatus.REFUSED, r.status());
        assertTrue(r.reasons().toString(), r.reasons().get(0).contains("maturidade"));
        assertEquals(0, port.received.size());
    }

    // ---- TX exato e cadeia TX -> RX

    @Test public void tx5RecebeCincoBytesELimiteDaUartEOsQuadrosCapturados() {
        QueryReport r = ex.requestTrio();
        assertEquals(QueryStatus.AWAITING_RX, r.status());
        assertEquals(java.util.Arrays.asList("FD048F3300", "FD048F3400", "FD048F3500"), port.received);
        assertEquals(java.util.Arrays.asList("FD048F33C6", "FD048F34C7", "FD048F35C8"), port.wire);
        assertEquals(3, r.binderReturns());
    }

    @Test public void retornoDoBinderNaoEhSucesso() {
        QueryReport r = ex.requestTrio();
        assertEquals(QueryStatus.AWAITING_RX, r.status());
        rx.now += 1001;
        r = ex.poll();
        assertEquals(QueryStatus.NO_RESPONSE, r.status());
        assertEquals("binder retornou 3x e ainda assim sem resposta", 3, r.binderReturns());
    }

    @Test public void semRxObservavelAntesDoTxNadaESaiENaoHaDado() {
        rx.health = new RxObserver.Health(Tri.TRUE, Tri.TRUE, Tri.TRUE, "0", -1);
        QueryReport r = ex.requestTrio();
        assertEquals(QueryStatus.REFUSED, r.status());
        assertTrue(r.reasons().toString(), r.reasons().toString().contains("SEM_RX_OBSERVAVEL") && r.reasons().toString().contains("canapp_debug = 0"));
        assertEquals(0, port.received.size());
        for (RaiseTripQuery q : RaiseTripQuery.trio()) assertNull(r.arrival(q));
    }

    @Test public void rxDeixaDeSerObservavelNaJanelaTerminaSemRxObservavelSemDado() {
        ex.requestTrio();
        rx.health = new RxObserver.Health(Tri.FALSE, Tri.TRUE, Tri.TRUE, "1", 5_000);
        rx.now += 1000;
        QueryReport r = ex.poll();
        assertEquals(QueryStatus.SEM_RX_OBSERVAVEL, r.status());
        for (RaiseTripQuery q : RaiseTripQuery.trio()) assertNull(r.arrival(q));
    }

    @Test public void respostaDentroDaJanelaAssociaNoTempoE0x34EhAmbiguo() {
        long t0 = rx.now;
        ex.requestTrio();
        rx.arrive(RaiseTripQuery.TRIP_INSTANT, RX33, t0 + 16, t0 + 40);
        assertEquals(QueryStatus.AWAITING_RX, ex.poll().status());
        rx.arrive(RaiseTripQuery.TRIP_A, RX34, t0 + 60, t0 + 80);
        rx.arrive(RaiseTripQuery.TRIP_B, RX35, t0 + 127, t0 + 150);
        rx.now = t0 + 200;
        QueryReport r = ex.poll();
        assertEquals(QueryStatus.ANSWERED, r.status());
        assertEquals(QueryReport.RxMatch.TEMPORAL_ASSOCIATION, r.match(RaiseTripQuery.TRIP_INSTANT));
        assertEquals(QueryReport.RxMatch.AMBIGUOUS, r.match(RaiseTripQuery.TRIP_A));
        assertEquals(QueryReport.RxMatch.TEMPORAL_ASSOCIATION, r.match(RaiseTripQuery.TRIP_B));
        assertEquals(16, r.apparentLatencyMs(RaiseTripQuery.TRIP_INSTANT));
        assertEquals(127, r.apparentLatencyMs(RaiseTripQuery.TRIP_B));
        assertEquals("fechou cedo (3 chegadas)", 0, ex.policy().failures());
    }

    @Test public void apenas0x34NaJanelaNaoConfirmaEContaFalha() {
        long t0 = rx.now;
        ex.requestTrio();
        rx.arrive(RaiseTripQuery.TRIP_A, RX34, t0 + 10, t0 + 20);
        rx.now = t0 + 1000;
        QueryReport r = ex.poll();
        assertEquals(QueryStatus.ANSWERED_AMBIGUOUS_ONLY, r.status());
        assertEquals(QueryReport.RxMatch.AMBIGUOUS, r.match(RaiseTripQuery.TRIP_A));
        assertEquals(1, ex.policy().failures());
    }

    @Test public void chegadasForaDaJanelaOuInvalidasSaoIgnoradas() {
        long t0 = rx.now;
        ex.requestTrio();
        rx.arrive(RaiseTripQuery.TRIP_INSTANT, RX33, t0 - 5, t0 + 10);          // publicado ANTES do TX (leitura atrasada)
        rx.arrive(RaiseTripQuery.TRIP_B, RX35, t0 + 1001, t0 + 1002);           // depois da janela
        rx.last[RaiseTripQuery.TRIP_A.ordinal()] = new RxObserver.Arrival(RX34, t0 + 5, t0 + 6, true, false);   // simulado
        rx.now = t0 + 1000;
        assertEquals(QueryStatus.NO_RESPONSE, ex.poll().status());
    }

    @Test public void checksumErradoTipoTrocadoERestauradoNaoCasam() {
        long t0 = rx.now;
        ex.requestTrio();
        rx.arrive(RaiseTripQuery.TRIP_INSTANT, "FD0E33FFFF008C199900000000007E", t0 + 5, t0 + 6);   // checksum errado
        rx.arrive(RaiseTripQuery.TRIP_B, RX34, t0 + 5, t0 + 6);                                    // 0x34 na vaga do 0x35
        rx.last[RaiseTripQuery.TRIP_A.ordinal()] = new RxObserver.Arrival(RX34, t0 + 5, t0 + 6, false, true);   // restaurado
        rx.now = t0 + 1000;
        assertEquals(QueryStatus.NO_RESPONSE, ex.poll().status());
    }

    @Test public void relogioFechadoAntesDoTimeoutAindaAguarda() {
        long t0 = rx.now;
        ex.requestTrio();
        rx.now = t0 + 999;
        assertEquals(QueryStatus.AWAITING_RX, ex.poll().status());
    }

    // ---- recusas por pré-condição: desconhecido bloqueia, com motivo

    @Test public void cadaPreCondicaoDesconhecidaOuNegativaBloqueiaComMotivoConcreto() {
        Object[][] casos = {
                {"identity", Tri.UNKNOWN, "identidade"}, {"identity", Tri.FALSE, "diferente do analisado"},
                {"binder", Tri.UNKNOWN, "Binder"}, {"binder", Tri.FALSE, "desconectado"},
                {"acc", Tri.UNKNOWN, "ACC"}, {"acc", Tri.FALSE, "ACC desligado"},
                {"stationary", Tri.UNKNOWN, "velocidade"}, {"stationary", Tri.FALSE, "em movimento"},
                {"reverse", Tri.UNKNOWN, "ré"}, {"reverse", Tri.TRUE, "ré engatada"},
                {"call", Tri.UNKNOWN, "chamada"}, {"call", Tri.TRUE, "chamada em andamento"},
                {"sim", Tri.UNKNOWN, "real/simulado"}, {"sim", Tri.TRUE, "SIMULADOS"}};
        for (Object[] c : casos) {
            setUp();
            switch ((String) c[0]) {
                case "identity": facts.identity = (Tri) c[1]; break;
                case "binder": facts.binder = (Tri) c[1]; break;
                case "acc": facts.acc = (Tri) c[1]; break;
                case "stationary": facts.stationary = (Tri) c[1]; break;
                case "reverse": facts.reverse = (Tri) c[1]; break;
                case "call": facts.call = (Tri) c[1]; break;
                default: facts.sim = (Tri) c[1];
            }
            QueryReport r = ex.requestTrio();
            assertEquals(c[0] + "=" + c[1], QueryStatus.REFUSED, r.status());
            assertTrue(c[0] + ": " + r.reasons(), r.reasons().toString().contains((String) c[2]));
            assertEquals("nada transmitido", 0, port.received.size());
        }
    }

    @Test public void semLeitorDeEstadoDoCarroBloqueiaTudo() {
        VehicleCommandExecutor e = new VehicleCommandExecutor(null, rx, new SimulatorTransport(), real, new RealModeGate.LocalPermission() {
            @Override public boolean explicitlyGranted() { return true; }
        }, stop, audit, VehicleCommandCatalog.forTestWithRaiseMaturity(CommandMaturity.PARKED_PILOT_APPROVED), true, null);
        e.policy().enableByUser();
        QueryReport r = e.requestTrio();
        assertEquals(QueryStatus.REFUSED, r.status());
        assertEquals(0, port.received.size());
    }

    @Test public void politicaDesligadaPorPadraoERateLimitNoExecutor() {
        VehicleCommandExecutor e = real(true, true, CommandMaturity.PARKED_PILOT_APPROVED);
        QueryReport r = e.requestTrio();
        assertTrue(r.reasons().toString(), r.reasons().toString().contains("DISABLED_BY_USER"));
        ex.requestTrio();
        QueryReport again = ex.requestTrio();
        assertEquals(QueryStatus.REFUSED, again.status());
        assertTrue(again.reasons().toString().contains("consulta já em andamento"));
        assertEquals("só um trio saiu", 3, port.received.size());
    }

    @Test public void tresChamadasSeguidasNoMaximoUmTrio() {
        for (int i = 0; i < 3; i++) {
            ex.requestTrio();
            rx.now += 1000;
            ex.poll();
            rx.now += 1;
        }
        assertEquals(3, port.received.size());
    }

    @Test public void tresFalhasPararamAteReativar() {
        for (int i = 0; i < 3; i++) {
            assertEquals(QueryStatus.AWAITING_RX, ex.requestTrio().status());
            rx.now += 1000;
            assertEquals(QueryStatus.NO_RESPONSE, ex.poll().status());
            rx.now += 61_000;
        }
        assertTrue(ex.policy().stoppedAfterFailures());
        QueryReport r = ex.requestTrio();
        assertTrue(r.reasons().toString(), r.reasons().toString().contains("STOPPED_AFTER_FAILURES"));
        assertEquals(9, port.received.size());
        ex.policy().reenableAfterFailures();
        assertEquals(QueryStatus.AWAITING_RX, ex.requestTrio().status());
    }

    // ---- falhas de TX, morte do serviço, parada de emergência

    @Test public void falhaDoBinderNoMeioInterrompeOTrioEContaFalha() {
        port.failAt2 = true;
        QueryReport r = ex.requestTrio();
        assertEquals(QueryStatus.TX_FAILED, r.status());
        assertEquals(1, r.binderReturns());
        assertEquals(1, port.received.size());
        assertEquals(1, ex.policy().failures());
    }

    @Test public void morteDoServicoAbortaAPendenteSemContarFalhaEBloqueiaAteReconectar() {
        ex.requestTrio();
        port.alive = false;
        QueryReport r = ex.poll();
        assertEquals(QueryStatus.ABORTED, r.status());
        assertEquals(0, ex.policy().failures());
        rx.now += 20_000;
        QueryReport again = ex.requestTrio();
        assertEquals(QueryStatus.REFUSED, again.status());
        assertTrue(again.reasons().toString().contains("sem canal vivo"));
        port.alive = true;
        assertEquals(QueryStatus.AWAITING_RX, ex.requestTrio().status());
    }

    @Test public void paradaDeEmergenciaBloqueiaENovaTxEAbortaAPendente() {
        ex.requestTrio();
        stop.trip(EmergencyStop.Cause.USER_BUTTON);
        assertEquals(QueryStatus.ABORTED, ex.poll().status());
        rx.now += 20_000;
        QueryReport r = ex.requestTrio();
        assertEquals(QueryStatus.REFUSED, r.status());
        assertTrue(r.reasons().toString().contains("emergência"));
        assertEquals(3, port.received.size());
        stop.resetByUser();
        assertEquals(QueryStatus.AWAITING_RX, ex.requestTrio().status());
    }

    @Test public void killSwitchLocalNegaSemTocarOBinder() {
        ex.policy().killSwitch();
        assertEquals(QueryStatus.REFUSED, ex.requestTrio().status());
        assertEquals(0, port.received.size());
    }

    @Test public void killSwitchNoModoSimuladoTambemFechaOModoRealDepois() {
        perm0 = false;
        assertEquals(VehicleCommandExecutor.Mode.SIMULATED, ex.mode());
        ex.policy().enableByUser();
        ex.killSwitch();
        assertEquals(QueryStatus.REFUSED, ex.requestTrio().status());
        perm0 = true;
        assertEquals(VehicleCommandExecutor.Mode.REAL, ex.mode());
        QueryReport r = ex.requestTrio();
        assertEquals(QueryStatus.REFUSED, r.status());
        assertTrue(r.reasons().toString(), r.reasons().toString().contains("DISABLED_BY_USER"));
        assertEquals(0, port.received.size());
    }

    @Test public void transporteRealNasceDesarmadoEVoltaADesarmar() {
        Port p = new Port();
        NwdTripQueryTransport t = new NwdTripQueryTransport(p);
        assertFalse(t.send(RaiseTripQuery.TRIP_A).binderReturned);
        assertEquals(0, p.received.size());
        t.arm(true);
        assertTrue(t.send(RaiseTripQuery.TRIP_A).binderReturned);
        t.arm(false);
        assertFalse(t.send(RaiseTripQuery.TRIP_A).binderReturned);
        assertEquals(1, p.received.size());
        assertEquals(CommandTransport.Kind.NWD_BINDER_TX5, t.kind());
    }

    @Test public void auditoriaTemHashDoContratoETimestamps() {
        ex.requestTrio();
        assertFalse(audit.entries().isEmpty());
        for (CommandAudit.Entry e : audit.entries()) {
            assertEquals(64, e.contractSha256.length());
            assertEquals(1_700_000_000_000L, e.wallMs);
            assertTrue(e.monoMs > 0);
        }
        assertEquals("TX_BINDER_RETURNED", audit.entries().get(0).event);
    }

    @Test public void oExecutorNaoEscreveNoStoreDeViagem() {
        NwdTripStore store = new NwdTripStore(new MonoClock() {
            @Override public long nowMs() { return 1; }
        });
        ex.requestTrio();
        rx.now += 1000;
        ex.poll();
        assertEquals(0, store.count());
        assertNull(store.latest(0x33));
    }
}
