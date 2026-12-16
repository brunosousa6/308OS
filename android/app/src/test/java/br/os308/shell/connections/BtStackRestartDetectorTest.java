package br.os308.shell.connections;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import br.os308.shell.FakeMono;
import br.os308.shell.diagnostics.BlackBoxBus;
import br.os308.shell.diagnostics.BlackBoxEvent;
import br.os308.shell.diagnostics.BlackBoxRing;
import br.os308.shell.diagnostics.IncidentRecorder;
import br.os308.shell.vehicle.ElmTransport;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.ObdCause;
import br.os308.shell.vehicle.ObdException;

public class BtStackRestartDetectorTest {
    private static final class FakeEnv implements BtStackRestartDetector.Env {
        long now = 10_000;
        long dataAge = 36_760;
        int pid = -1;
        boolean btOn = true;
        boolean userDisabled;

        @Override public long nowMs() { return now; }
        @Override public boolean btOn() { return btOn; }
        @Override public boolean userDisabledBt() { return userDisabled; }
        @Override public int gocPid() { return pid; }
        @Override public long lastObdDataAgeMs() { return dataAge; }
    }

    private static final class FakeSink implements BtStackRestartDetector.Sink {
        final List<String> types = new ArrayList<>();
        final List<String> payloads = new ArrayList<>();

        @Override public void publish(String type, String payload) {
            types.add(type);
            payloads.add(payload);
        }
    }

    /** Transporte de costura: não emula ELM nem NWD; só registra se o provedor tentou abrir o socket. */
    private static final class DummyTransport extends ElmTransport {
        int opens;
        @Override public boolean isSimulated() { return false; }
        @Override public String kind() { return "bt-test"; }
        @Override public void open() {
            opens++;
            throw new ObdException.Transport("falha de escrita: java.io.IOException: Broken pipe");
        }
        @Override public void close() { }
        @Override protected void writeRaw(byte[] data) { }
        @Override protected byte[] readRaw(long timeoutMs) { return new byte[0]; }
    }

    private static BtStackRestartDetector recoveringDetector(FakeEnv env) {
        env.pid = 4_255;
        BtStackRestartDetector d = new BtStackRestartDetector(env, new FakeSink());
        d.poll();
        env.pid = 23_600;
        d.poll();
        return d;
    }

    @Test public void sppQueVoltaEmAteTresSegundosDetectaPublicaEMede() {
        FakeEnv env = new FakeEnv();
        env.pid = 4255;
        FakeSink sink = new FakeSink();
        BtStackRestartDetector d = new BtStackRestartDetector(env, sink);
        d.poll();                                      // geração conhecida antes da queda
        d.onTransportLost();
        env.now += 1_500;
        d.onConnected();

        assertTrue(d.isRecovering());
        assertEquals(1, d.detectionCount());
        assertEquals(BtStackRestartDetector.EVENT, sink.types.get(0));
        assertTrue(sink.payloads.get(0), sink.payloads.get(0).contains("\"wall_ms\":"));
        assertTrue(sink.payloads.get(0), sink.payloads.get(0).contains("spp_voltou_em_1500ms"));
        assertTrue(sink.payloads.get(0), sink.payloads.get(0).contains("\"sem_obd_ms\":36760"));

        env.now += 1_000;
        d.onObdData();
        assertFalse(d.isRecovering());
        assertEquals(2_500, d.lastRecoveryMs());
        assertEquals(2_500, d.avgRecoveryMs());
        assertEquals(1, d.recoveryCount());
    }

    @Test public void trocaDePidDetectaEAplicaBackoffCurtoComTeto() {
        FakeEnv env = new FakeEnv();
        env.pid = 4255;
        FakeSink sink = new FakeSink();
        BtStackRestartDetector d = new BtStackRestartDetector(env, sink);
        d.poll();
        env.pid = 23_600;
        d.poll();                                      // PID novo também é evidência sem esperar outro IOException

        assertTrue(d.isRecovering());
        assertTrue(sink.payloads.get(0), sink.payloads.get(0).contains("pid_gocsdk_4255->23600"));
        long[] got = {d.nextBackoffMs(), d.nextBackoffMs(), d.nextBackoffMs(),
                d.nextBackoffMs(), d.nextBackoffMs(), d.nextBackoffMs()};
        assertArrayEquals(new long[] {500, 1_000, 2_000, 4_000, 8_000, 8_000}, got);

        d.onTransportLost();
        assertEquals("a mesma reinicialização publica uma só vez", 1, d.detectionCount());
    }

    @Test public void sppDepoisDaJanelaSemPidNovoNaoDetecta() {
        FakeEnv env = new FakeEnv();
        env.pid = 4255;
        FakeSink sink = new FakeSink();
        BtStackRestartDetector d = new BtStackRestartDetector(env, sink);
        d.poll();
        d.onTransportLost();
        env.now += BtStackRestartDetector.QUICK_RETURN_MS + 1;
        d.onConnected();

        assertFalse(d.isRecovering());
        assertEquals(-1, d.nextBackoffMs());
        assertTrue(sink.types.isEmpty());
        d.onObdData();
        assertEquals(0, d.recoveryCount());
    }

    @Test public void bluetoothDesligadoPeloUsuarioNaoDetectaNemAoReligar() {
        FakeEnv env = new FakeEnv();
        env.pid = 4255;
        FakeSink sink = new FakeSink();
        BtStackRestartDetector d = new BtStackRestartDetector(env, sink);
        d.poll();

        env.userDisabled = true;
        env.btOn = false;
        d.onTransportLost();
        env.pid = 23_600;
        d.onConnected();
        d.poll();
        assertFalse(d.isRecovering());
        assertTrue(sink.types.isEmpty());

        env.userDisabled = false;
        env.btOn = true;
        d.poll();                                      // PID atual vira base; nenhum evento retroativo
        assertFalse(d.isRecovering());
        assertTrue(sink.types.isEmpty());
        assertEquals(-1, d.nextBackoffMs());
    }

    @Test public void expoeUltimoTempoEMediaAteOPrimeiroDadoUtil() {
        FakeEnv env = new FakeEnv();
        env.dataAge = -1;
        BtStackRestartDetector d = new BtStackRestartDetector(env, new FakeSink());

        d.onTransportLost();
        env.now += 500;
        d.onConnected();
        env.now += 500;
        d.onObdData();                                 // 1 s

        env.now = 20_000;
        d.onTransportLost();
        env.now += 1_000;
        d.onConnected();
        env.now += 2_000;
        d.onObdData();                                 // 3 s

        assertEquals(3_000, d.lastRecoveryMs());
        assertEquals(2_000, d.avgRecoveryMs());
        assertEquals(2, d.recoveryCount());
    }

    @Test public void eventoChegaAoBlackBoxBus() {
        final FakeEnv env = new FakeEnv();
        BlackBoxRing.Clock clock = new BlackBoxRing.Clock() {
            @Override public long monoMs() { return env.now; }
        };
        BlackBoxRing ring = new BlackBoxRing(65_536, 600_000, clock);
        IncidentRecorder recorder = new IncidentRecorder(ring, 1_000, 0, null);
        BlackBoxBus bus = new BlackBoxBus(ring, recorder, clock, new BlackBoxBus.WallClock() {
            @Override public long wallMs() { return 123_456; }
        }, 8, false);
        BtStackRestartDetector d = new BtStackRestartDetector(env, BtStackRestartDetector.busSink(bus));

        d.onTransportLost();
        env.now += 1_000;
        d.onConnected();
        bus.drain();

        List<BlackBoxEvent> events = ring.snapshot(0, env.now);
        assertEquals(1, events.size());
        assertEquals("obd", events.get(0).source);
        assertEquals(BtStackRestartDetector.EVENT, events.get(0).type);
        assertEquals(123_456, events.get(0).wallMs);
        assertTrue(events.get(0).payload, events.get(0).payload.contains("spp_voltou_em_1000ms"));
    }

    @Test public void provedorUsaBackoffCurtoELiberaSomenteAGracaDaGoc() {
        FakeMono clock = new FakeMono();
        DummyTransport transport = new DummyTransport();
        Obd2VehicleProvider p = new Obd2VehicleProvider(transport, 100, 0, clock);
        p.setRestartDetector(recoveringDetector(new FakeEnv()));
        p.link().holdConnectUntil(clock.nowMs() + Obd2VehicleProvider.GOC_RESTART_GRACE_MS, ObdCause.PEER_CLOSED);

        assertEquals(500, p.nextWaitMs("transport_error"));
        p.snapshot(0);                                 // holdBlocked libera a geração morta e chega ao connect
        assertEquals(1, transport.opens);
    }

    @Test public void provedorNaoEncurtaOperacaoBluetoothPendente() {
        FakeMono clock = new FakeMono();
        DummyTransport transport = new DummyTransport();
        Obd2VehicleProvider p = new Obd2VehicleProvider(transport, 100, 0, clock);
        p.setRestartDetector(recoveringDetector(new FakeEnv()));
        p.link().abandoned();

        p.snapshot(0);
        assertEquals("BLOCKED continua sendo pré-condição dura", 0, transport.opens);
        long wait = p.nextWaitMs("transport_error");
        assertTrue(String.valueOf(wait), wait >= 5_000 && wait <= 10_000);
    }

    @Test public void provedorNaoEncurtaAssentamentoDeChamadaOuReabertura() {
        FakeMono clock = new FakeMono();
        DummyTransport transport = new DummyTransport();
        Obd2VehicleProvider p = new Obd2VehicleProvider(transport, 100, 0, clock);
        p.setRestartDetector(recoveringDetector(new FakeEnv()));
        p.link().holdConnectUntil(clock.nowMs() + Obd2VehicleProvider.CALL_SETTLE_MS, ObdCause.SETTLING);

        assertEquals(Obd2VehicleProvider.CALL_SETTLE_MS, p.nextWaitMs("transport_error"));
        p.snapshot(0);
        assertEquals("SETTLING não é espera de reinício da GOC", 0, transport.opens);
    }
}
