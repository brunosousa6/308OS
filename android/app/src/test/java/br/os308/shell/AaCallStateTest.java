package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.Surface;

import br.os308.shell.media.CallStateHub;
import br.os308.shell.media.MediaCommand;
import br.os308.shell.media.MediaCommandRouter;
import br.os308.shell.projection.EmbeddedAaProjection;
import br.os308.shell.vehicle.CallGuard;
import br.os308.shell.vehicle.CallMonitor;
import br.os308.shell.vehicle.CallState;

import java.util.ArrayList;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * MEDIA-01: estado de chamada no AA embutido (retido, reenviado em bind/rebind, independente do OBD, com UNKNOWN sem suspensão
 * presa) e roteamento do cartão do AA. O motor falso espelha a máscara do :aa (bit 1 ré, bit 2 chamada; zerada ao fim da sessão
 * e na morte do processo) e descarta RPC enquanto o Binder ainda não está vivo (janela de bind).
 */
public class AaCallStateTest {
    private static final int ST_CONNECTING = 1, ST_RUNNING = 2, ST_IDLE = 0;

    static final class FakeEngine implements EmbeddedAaProjection.Engine {
        boolean binding, live;
        int mask;
        final List<Integer> keys = new ArrayList<>();
        @Override public boolean present() { return true; }
        @Override public boolean bind(EmbeddedAaProjection t) { binding = true; return true; }
        @Override public void unbind() { binding = false; live = false; mask = 0; }
        @Override public boolean bound() { return live || binding; }
        @Override public void connectUsb() { }
        @Override public void releaseUpdateHold() { }
        @Override public void disconnect() { }
        @Override public void suspendForReverse(boolean on) { if (live) mask = on ? mask | 1 : mask & ~1; }
        @Override public void suspendForCall(boolean on) { if (live) mask = on ? mask | 2 : mask & ~2; }
        @Override public void setNightMode(String mode) { }
        @Override public void sendKey(int code) { if (live) keys.add(code); }
        @Override public void attachSurface(Surface s, int width, int height, int dpi) { }
        @Override public void detachSurface() { }
        @Override public void sendTouches(int a, int i, int[] ids, float[] xs, float[] ys, int n) { }
        void ready() { binding = false; live = true; }
        /** fim de sessão dentro do :aa (onEnded): máscara zerada. */
        void sessionEnded() { mask = 0; }
        /** :aa morreu e renasceu. */
        void processDied() { live = false; binding = false; mask = 0; }
    }

    static final class FakeTiming implements EmbeddedAaProjection.Timing {
        long now;
        final List<Runnable> pending = new ArrayList<>();
        @Override public long now() { return now; }
        long lastDelay = -1;
        @Override public void postDelayed(Runnable r, long d) { pending.add(r); lastDelay = d; }
        @Override public void cancel(Runnable r) { pending.remove(r); }
        void runAll() { List<Runnable> c = new ArrayList<>(pending); pending.clear(); for (Runnable r : c) r.run(); }
    }

    private FakeEngine eng;
    private FakeTiming tm;
    private EmbeddedAaProjection p;

    @Before public void setUp() {
        eng = new FakeEngine();
        tm = new FakeTiming();
        p = new EmbeddedAaProjection(eng, tm);
        p.onSelected();
        CallStateHub.shared().resetForTest();
    }

    @After public void tearDown() {
        p.onDeselected();
        CallStateHub.shared().resetForTest();
    }

    private void connectLive() {
        p.connect();
        eng.ready();
        p.onBound();
        p.onEngineState(ST_RUNNING, "");
    }

    @Test public void callBeforeConnection_isAppliedWhenTheEngineBecomesLive() {
        p.onCallState(CallState.ACTIVE);            // chamada já ativa, nenhum :aa ainda
        assertTrue(p.callSuspended());
        p.connect();                                // bind em curso: RPC cai (janela de bind)
        p.onCallState(CallState.ACTIVE);
        assertEquals(0, eng.mask);
        eng.ready();
        p.onBound();
        assertEquals(2, eng.mask);
    }

    @Test public void rebindDuringCall_resendsSuspension() {
        connectLive();
        p.onCallState(CallState.ACTIVE);
        assertEquals(2, eng.mask);
        eng.processDied();                          // :aa morre: máscara perdida
        p.onEngineDied();
        assertTrue("o Shell retém a chamada", p.callSuspended());
        p.connect();
        eng.ready();
        p.onBound();
        assertEquals(2, eng.mask);
    }

    @Test public void sessionEndInsideEngine_isReassertedOnNextState() {
        connectLive();
        p.onCallState(CallState.RINGING);
        eng.sessionEnded();                         // :aa zera a máscara ao fim da sessão
        p.onEngineState(ST_IDLE, "Sessão terminou");
        assertEquals(2, eng.mask);
    }

    @Test public void idleReleasesAtOnce_withoutObdSettleWindow() {
        connectLive();
        CallGuard guard = new CallGuard();
        CallStateHub hub = CallStateHub.shared();
        hub.addListener(s -> p.onCallState(s.state));
        CallMonitor.publish(hub, guard, true, CallState.ACTIVE, 1_000);
        assertEquals(2, eng.mask);
        CallMonitor.publish(hub, guard, true, CallState.IDLE, 5_000);
        assertEquals("AA volta já", 0, eng.mask);
        assertEquals("OBD mantém os 10 s", CallGuard.SETTLE_MS, guard.settleRemainingMs(5_000));
    }

    @Test public void aaGetsCallState_evenWithObdOffAndPausePreferenceOff() {
        connectLive();
        CallGuard guard = new CallGuard();          // OBD sem necessidade (sem provedor / pausa desligada)
        CallStateHub hub = CallStateHub.shared();
        hub.addListener(s -> p.onCallState(s.state));
        CallMonitor.publish(hub, guard, false, CallState.ACTIVE, 10);
        assertEquals(2, eng.mask);
        assertEquals("o guarda do OBD não foi alimentado", 0, guard.episodes());
        assertFalse(guard.paused(10));
        CallMonitor.publish(hub, guard, false, CallState.IDLE, 20);
        assertEquals(0, eng.mask);
    }

    @Test public void listenerAddedDuringCall_receivesCurrentStateAtOnce() {
        CallStateHub hub = CallStateHub.shared();
        hub.update(CallState.ACTIVE, 5);            // chamada começou antes de qualquer consumidor
        connectLive();
        hub.addListener(s -> p.onCallState(s.state));   // bind/rebind do AA
        assertEquals(2, eng.mask);
    }

    @Test public void reverseAndCall_endInEitherOrder() {
        connectLive();
        p.onReverse(true);
        p.onCallState(CallState.ACTIVE);
        assertEquals(3, eng.mask);
        p.onReverse(false);                         // ré termina primeiro: segue suspenso pela chamada
        assertEquals(2, eng.mask);
        p.onCallState(CallState.IDLE);
        assertEquals(0, eng.mask);

        p.onCallState(CallState.ACTIVE);
        p.onReverse(true);
        assertEquals(3, eng.mask);
        p.onCallState(CallState.IDLE);              // chamada termina primeiro: segue suspenso pela ré
        assertEquals(1, eng.mask);
        p.onReverse(false);
        assertEquals(0, eng.mask);
    }

    /** O timer de UNKNOWN solta a suspensao quando dispara: nao fica presa sem leitura valida. */
    @Test public void unknownDuringCall_releasesWhenTheTimerFires() {
        connectLive();
        p.onCallState(CallState.ACTIVE);
        p.onCallState(CallState.UNKNOWN);
        assertEquals("carência: ainda suspenso", 2, eng.mask);
        assertEquals(1, tm.pending.size());
        tm.runAll();
        assertEquals("sem leitura válida: solta, não fica presa", 0, eng.mask);
        assertFalse(p.callSuspended());
    }

    /** REVISÃO 2026-12-07 (item 5): UNKNOWN depois de chamada CONFIRMADA não solta em 5 s (teto do CallGuard); reentrega velha sim. */
    @Test public void unknownAfterConfirmedCall_holdsUntilCeiling_notFiveSeconds() {
        connectLive();
        p.onCallState(CallState.ACTIVE, true);
        p.onCallState(CallState.UNKNOWN, true);
        assertEquals(EmbeddedAaProjection.UNKNOWN_CONFIRMED_HOLD_MS, tm.lastDelay);
        assertTrue(EmbeddedAaProjection.UNKNOWN_CONFIRMED_HOLD_MS > EmbeddedAaProjection.UNKNOWN_GRACE_MS);
        assertEquals(2, eng.mask);
        p.onCallState(CallState.IDLE, true);                  // IDLE confirmado solta já
        assertEquals(0, eng.mask);
    }

    @Test public void callFromStaleReplay_keepsShortGraceOnUnknown() {
        connectLive();
        p.onCallState(CallState.ACTIVE, false);               // reentrega velha do hub: não confirmada
        p.onCallState(CallState.UNKNOWN, true);
        assertEquals(EmbeddedAaProjection.UNKNOWN_GRACE_MS, tm.lastDelay);
        tm.runAll();
        assertFalse(p.callSuspended());
    }

    @Test public void unknownThenValidReading_cancelsTheGraceTimer() {
        connectLive();
        p.onCallState(CallState.ACTIVE);
        p.onCallState(CallState.UNKNOWN);
        p.onCallState(CallState.ACTIVE);
        assertTrue(tm.pending.isEmpty());
        assertEquals(2, eng.mask);
        p.onCallState(CallState.UNKNOWN);
        p.onCallState(CallState.IDLE);
        assertTrue(tm.pending.isEmpty());
        assertEquals(0, eng.mask);
    }

    @Test public void unknownWithoutPriorCall_neverSuspends() {
        connectLive();
        p.onCallState(CallState.UNKNOWN);
        assertEquals(0, eng.mask);
        assertTrue(tm.pending.isEmpty());
        assertFalse(p.callSuspended());
    }

    @Test public void legacyOnCallBoolean_isRetainedToo() {
        p.onCall(true);
        assertTrue(p.callSuspended());
        p.onCall(false);
        assertFalse(p.callSuspended());
    }

    // ---- roteamento do cartão do AA

    @Test public void aaCardKey_goesToAaOnly_neverToOtherSources() {
        connectLive();
        final int[] radio = {0};
        MediaCommandRouter r = MediaCommandRouter.shared();
        MediaCommandRouter.Sink radioSink = c -> { radio[0]++; return true; };
        r.setSink(MediaCommand.Target.RADIO, radioSink);       // FM "tocando"
        try {
            p.sendMediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
            assertEquals(1, eng.keys.size());
            assertEquals(android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, (int) eng.keys.get(0));
            assertEquals(0, radio[0]);
        } finally {
            r.clearSink(MediaCommand.Target.RADIO, radioSink);
        }
    }

    @Test public void aaCardKey_whenAaSuspendedOrGone_isNotRedirected() {
        connectLive();
        final int[] other = {0};
        MediaCommandRouter r = MediaCommandRouter.shared();
        MediaCommandRouter.Sink s = c -> { other[0]++; return true; };
        r.setSink(MediaCommand.Target.RADIO, s);
        r.setSink(MediaCommand.Target.BLUETOOTH, s);
        r.setSink(MediaCommand.Target.SESSION, s);
        try {
            p.onReverse(true);                                  // AA suspenso
            p.sendMediaKey(android.view.KeyEvent.KEYCODE_MEDIA_NEXT);
            p.onReverse(false);
            p.onDeselected();                                   // AA desconectado/deselecionado
            p.sendMediaKey(android.view.KeyEvent.KEYCODE_MEDIA_NEXT);
            assertEquals(0, eng.keys.size());
            assertEquals("nenhum comando pendente foi redirecionado", 0, other[0]);
            assertEquals(MediaCommandRouter.Result.NO_SINK, r.dispatch(MediaCommand.aaCard(MediaCommand.Action.NEXT)));
        } finally {
            r.setSink(MediaCommand.Target.RADIO, null);
            r.setSink(MediaCommand.Target.BLUETOOTH, null);
            r.setSink(MediaCommand.Target.SESSION, null);
        }
    }
}
