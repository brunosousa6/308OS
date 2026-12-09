package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.TimeZone;

import br.os308.shell.FakeMono;
import br.os308.shell.vehicle.bridge.BridgeSignal;
import br.os308.shell.vehicle.bridge.VehicleBridge;

/**
 * Vehicle Bridge em MODO OBSERVAÇÃO: alimentada pelo leitor NWD existente (tap), sem segundo leitor e sem promoção ao cockpit;
 * replay sintético sempre SIMULADO. NÃO_TESTADO_AVD / NÃO_TESTADO_CARRO (quadros reais da Raise na central).
 */
public class RaiseObservationTest {
    static final String H34A = "FD093400670029003D0A";
    static final TimeZone UTC = TimeZone.getTimeZone("UTC");

    private static final class Idle implements NwdTripLog.Source {
        @Override public InputStream open() throws IOException { throw new IOException("sem logcat"); }
        @Override public void close() { }
    }

    private final FakeMono mono = new FakeMono(5_000_000L);
    private final long[] wall = {RaiseLifecycleTest.utc(2026, 12, 9, 10, 0, 0, 0)};
    private final NwdTripStore store = new NwdTripStore(mono);
    private final NwdTripLog.Loop loop = new NwdTripLog.Loop(new Idle(), store, false, 5, 20, mono, new NwdTripLog.WallClock() {
        @Override public long nowMs() { return wall[0]; }
    }, UTC);
    private final RaiseObservation obs = new RaiseObservation(new VehicleBridge(mono));

    @After public void limpa() { NwdTripLog.setFrameTap(null); }

    private void advance(long ms) {
        mono.advance(ms);
        wall[0] += ms;
    }

    @Test public void leitorExistenteAlimentaAPonteSemMudarOStore() {
        NwdTripLog.setFrameTap(obs);
        NwdTripLog.Loop.Feed f = loop.begin(mono.nowMs(), wall[0]);
        advance(500);
        assertEquals(NwdTripLog.Loop.Result.PRE_SESSAO, f.onLine(RaiseLifecycleTest.line("12-09 09:50:00.000", H34A), mono.nowMs(), wall[0]));
        assertFalse("pre_sessao não chega à ponte", obs.bridge().everReceived());
        advance(4000);
        assertEquals(NwdTripLog.Loop.Result.ACCEPTED, f.onLine(RaiseLifecycleTest.line("12-09 10:00:04.000", H34A), mono.nowMs(), wall[0]));
        assertNotNull("o store do app recebe como antes", store.latest(0x34));
        BridgeSignal km = obs.bridge().signal(BridgeSignal.Id.TRIP_A_DISTANCE_KM);
        assertTrue(km.motivo, km.valido);
        assertEquals(BridgeSignal.Origin.RAISE_LOGCAT, km.origem);
        assertFalse("leitor real não simulado => não SIMULADO", km.simulado);
        assertTrue(obs.diagText().contains("TRIP_A_DISTANCE_KM"));
    }

    @Test public void semObservadorOLeitorSegueIgual() {
        NwdTripLog.setFrameTap(null);
        NwdTripLog.Loop.Feed f = loop.begin(mono.nowMs(), wall[0]);
        advance(4000);
        assertEquals(NwdTripLog.Loop.Result.ACCEPTED, f.onLine(RaiseLifecycleTest.line("12-09 10:00:04.000", H34A), mono.nowMs(), wall[0]));
        assertFalse(obs.bridge().everReceived());
    }

    @Test public void falhaDoObservadorNaoDerrubaOLeitor() {
        NwdTripLog.setFrameTap(new NwdTripLog.FrameTap() {
            @Override public void onFrame(String hex, long pubMono, long wallMs, boolean simulated) { throw new IllegalStateException("bug do observador"); }
            @Override public void onReaderStopped() { }
        });
        NwdTripLog.Loop.Feed f = loop.begin(mono.nowMs(), wall[0]);
        advance(4000);
        assertEquals(NwdTripLog.Loop.Result.ACCEPTED, f.onLine(RaiseLifecycleTest.line("12-09 10:00:04.000", H34A), mono.nowMs(), wall[0]));
        assertNotNull(store.latest(0x34));
    }

    @Test public void leitorParadoTornaTudoIndisponivelComMotivo() {
        obs.onFrame(H34A, mono.nowMs(), wall[0], false);
        assertTrue(obs.bridge().signal(BridgeSignal.Id.TRIP_A_DISTANCE_KM).valido);
        obs.onReaderStopped();
        BridgeSignal s = obs.bridge().signal(BridgeSignal.Id.TRIP_A_DISTANCE_KM);
        assertFalse(s.valido);
        assertNull("ausente nunca vira 0", s.valor);
        assertTrue(s.motivo, s.motivo.contains("leitor NWD parado"));
    }

    @Test public void sinalVenceAposOTtlDa60s() {
        obs.onFrame(H34A, mono.nowMs(), wall[0], false);
        mono.advance(NwdTripStore.TTL_MS + 1);
        BridgeSignal s = obs.bridge().signal(BridgeSignal.Id.TRIP_A_DISTANCE_KM);
        assertFalse(s.valido);
        assertTrue(s.motivo, s.motivo.startsWith("vencido"));
    }

    // ------------------------------------------------------------------ replay (fixtures do flavor eval)

    private static String asset(String n) throws IOException {
        File f = new File(OwnershipConsumersTest.srcRoot(), "eval/assets/bridge/replay_" + n + ".txt");
        return new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8);
    }

    @Test public void replayBasicEntraComoSimuladoEDiagnosticoRotulaExperimental() throws Exception {
        RaiseObservation.ReplayResult r = obs.replayFor(asset("basic"), false);
        assertFalse(r.refused);
        assertEquals(3, r.lines);
        assertEquals(3, r.accepted);
        assertEquals(0, r.rejected);
        BridgeSignal a = obs.bridge().signal(BridgeSignal.Id.TRIP_A_AVG_CONSUMPTION_L100);
        assertTrue(a.motivo, a.valido);
        assertTrue("replay é SEMPRE simulado (regra 3)", a.simulado);
        assertTrue("sentinela continua indisponível, nunca 0", obs.bridge().signal(BridgeSignal.Id.INST_DISTANCE_KM).valor == null);
        String t = obs.diagText();
        assertTrue(t, t.contains("EXPERIMENTAL"));
        assertTrue(t, t.contains("SIMULADO"));
        assertTrue(t, t.contains("não alimenta cockpit"));
        assertEquals(BridgeSignal.Id.values().length, obs.signalLines().size());
    }

    @Test public void replaySentinelaDeixaTudoIndisponivel() throws Exception {
        RaiseObservation.ReplayResult r = obs.replayFor(asset("sentinel"), false);
        assertEquals(3, r.accepted);
        for (BridgeSignal s : obs.bridge().snapshot().values()) {
            assertFalse(s.id.name(), s.valido);
            assertNull(s.valor);
        }
    }

    @Test public void replayMistoContaRecusados() throws Exception {
        RaiseObservation.ReplayResult r = obs.replayFor(asset("mixed"), false);
        assertEquals(4, r.lines);
        assertEquals(1, r.accepted);
        assertEquals(3, r.rejected);
    }
}
