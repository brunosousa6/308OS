package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.Surface;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import br.os308.shell.media.CallStateHub;
import br.os308.shell.projection.AaBindingGeneration;
import br.os308.shell.projection.AaMode;
import br.os308.shell.projection.AaModeController;
import br.os308.shell.projection.EmbeddedAaProjection;
import br.os308.shell.vehicle.CallState;

/**
 * P2-12 (A5): razões de suspensão por sessão/vínculo, renovação de evidência de chamada, geração de vínculo e modos sem reconexão.
 * Harness JVM com :aa FALSO (máscara, contagem de RPC) e relógio controlado: NÃO é teste de Binder/USB/Android real.
 */
public class AaSuspendReasonsTest {
    private static final int ST_CONNECTING = 1, ST_RUNNING = 2, ST_IDLE = 0;

    /** :aa falso: guarda a máscara por razão, conta RPC e pode "atrasar" o ACK/callback. */
    static final class Eng implements EmbeddedAaProjection.Engine {
        boolean binding, live;
        int mask, revRpc, callRpc, connects, disconnects;
        final List<Integer> keys = new ArrayList<>();
        @Override public boolean present() { return true; }
        @Override public boolean bind(EmbeddedAaProjection t) { binding = true; return true; }
        @Override public void unbind() { binding = false; live = false; mask = 0; }
        @Override public boolean bound() { return live || binding; }
        @Override public void connectUsb() { connects++; }
        @Override public void releaseUpdateHold() { }
        @Override public void disconnect() { disconnects++; }
        @Override public void suspendForReverse(boolean on) { revRpc++; if (live) mask = on ? mask | 1 : mask & ~1; }
        @Override public void suspendForCall(boolean on) { callRpc++; if (live) mask = on ? mask | 2 : mask & ~2; }
        @Override public void setNightMode(String mode) { }
        @Override public void sendKey(int code) { keys.add(code); }
        @Override public void attachSurface(Surface s, int width, int height, int dpi) { }
        @Override public void detachSurface() { }
        @Override public void sendTouches(int a, int i, int[] ids, float[] xs, float[] ys, int n) { }
        void ready() { binding = false; live = true; }
    }

    static final class Tm implements EmbeddedAaProjection.Timing {
        long lastDelay = -1;
        final List<Runnable> pending = new ArrayList<>();
        @Override public long now() { return 10_000; }
        @Override public void postDelayed(Runnable r, long d) { pending.add(r); lastDelay = d; }
        @Override public void cancel(Runnable r) { pending.remove(r); }
    }

    private Eng e;
    private Tm tm;
    private EmbeddedAaProjection p;

    @Before public void setUp() {
        e = new Eng(); tm = new Tm();
        p = new EmbeddedAaProjection(e, tm);
        p.onSelected();
    }

    @After public void tearDown() { p.onDeselected(); }

    private void live() { p.connect(); e.ready(); p.onBound(); p.onEngineState(ST_RUNNING, ""); }

    // ---- reprodução 1 (AaReview): ré ativa + onEnded zera máscara + nova sessão no mesmo Binder

    @Test public void reverseActive_sessionEndZeroesMask_sameBinder_isReasserted() {
        live();
        p.onReverse(true);
        assertEquals(1, e.mask);
        e.mask = 0;                                 // onEnded no :aa
        p.onEngineSuspended(0);                     // callback do :aa (ao zerar)
        assertEquals("ré reafirmada na divergência, sem esperar estado", 1, e.mask);
        e.mask = 0;                                 // caso sem o callback de máscara: só o estado novo chega
        p.onEngineState(ST_IDLE, "ended"); p.onEngineState(ST_CONNECTING, "new"); p.onEngineState(ST_RUNNING, "new");
        assertEquals(1, e.mask);
        assertTrue(p.isSuspended());
    }

    @Test public void bothReasonsSurviveSessionEndAndRebind_inAnyOrderOfRelease() {
        live();
        p.onReverse(true);
        p.onCallState(CallState.ACTIVE);
        assertEquals(3, e.mask);
        e.mask = 0; p.onEngineSuspended(0);
        assertEquals("as duas razões voltam", 3, e.mask);
        // ordem A: solta ré primeiro; chamada continua
        p.onReverse(false);
        assertEquals(2, e.mask);
        assertTrue(p.isSuspended());
        p.onCallState(CallState.IDLE);
        assertEquals(0, e.mask);
        assertFalse(p.isSuspended());
        // ordem B: solta chamada primeiro; ré continua
        p.onReverse(true); p.onCallState(CallState.ACTIVE);
        p.onCallState(CallState.IDLE);
        assertEquals(1, e.mask);
        p.onReverse(false);
        assertEquals(0, e.mask);
    }

    @Test public void rebindAfterEngineDeath_reassertsReverseWithoutWantReconnectBind() {
        live();
        p.onReverse(true);
        p.onCallState(CallState.ACTIVE);
        e.live = false; e.binding = false; e.mask = 0;
        p.onEngineDied();
        assertTrue(p.isSuspended());
        p.connect(); e.ready(); p.onBound();
        assertEquals(3, e.mask);
        // religação do Binder SEM connectUsb pendente (bind sob demanda já resolvido): ré também volta
        e.mask = 0;
        p.onBound();
        assertEquals(3, e.mask);
    }

    @Test public void staleReasonInEngine_isReleasedWhenShellNoLongerWantsIt() {
        live();
        e.mask = 1;                                  // :aa guardou ré que o Shell já soltou
        p.onEngineSuspended(1);
        assertEquals(0, e.mask);
    }

    @Test public void callRenewals_doNotTouchBinderPerTick() {
        live();
        p.onCallState(CallState.ACTIVE, true);
        int base = e.callRpc;
        for (int i = 0; i < 100; i++) p.onCallState(CallState.ACTIVE, true);
        assertEquals("renovação com o mesmo valor não faz RPC", base, e.callRpc);
        assertEquals(0, e.revRpc);
    }

    // ---- bloqueio local por intenção, antes do ACK

    @Test public void localIntent_blocksKeysAndTouchBeforeRemoteAck() {
        live();
        e.mask = 0;
        p.onCallState(CallState.ACTIVE);
        e.mask = 0;                                   // ACK/callback do :aa ainda não chegou
        assertTrue(p.isSuspended());
        p.sendKey(android.view.KeyEvent.KEYCODE_DPAD_UP);
        assertTrue("tecla bloqueada pela intenção de chamada", e.keys.isEmpty());
        assertFalse(AaModeController.get().surfaceAllowed(true, p.isSuspended()));
    }

    // ---- reprodução 2 (AaReview): ACTIVE velho reentregue, ACTIVE novo de mesmo enum, UNKNOWN

    @Test public void staleReplayThenFreshSameEnumThenUnknown_usesConfirmedHold() {
        live();
        CallStateHub hub = new CallStateHub(() -> 10_000L);
        hub.update(CallState.ACTIVE, 1L);
        List<String> ev = new ArrayList<>();
        hub.addListener(s -> { ev.add(s.state + ":" + s.fresh()); p.onCallState(s.state, s.fresh()); });
        assertEquals("reentrega velha não é fresca", "[ACTIVE:false]", ev.toString());
        hub.update(CallState.ACTIVE, 10_000L);        // leitura nova, mesmo enum
        assertEquals("renovação chega mesmo sem mudar o enum", "[ACTIVE:false, ACTIVE:true]", ev.toString());
        hub.update(CallState.ACTIVE, 10_100L);        // novas renovações NÃO notificam (sem tique)
        assertEquals(2, ev.size());
        hub.update(CallState.UNKNOWN, 11_000L);
        assertEquals(EmbeddedAaProjection.UNKNOWN_CONFIRMED_HOLD_MS, tm.lastDelay);
    }

    @Test public void staleReplayThenUnknownWithoutRenewal_keepsShortGrace() {
        live();
        CallStateHub hub = new CallStateHub(() -> 10_000L);
        hub.update(CallState.ACTIVE, 1L);
        hub.addListener(s -> p.onCallState(s.state, s.fresh()));
        hub.update(CallState.UNKNOWN, 11_000L);
        assertEquals("sem renovação a carência curta continua (não vira 600 s)", EmbeddedAaProjection.UNKNOWN_GRACE_MS, tm.lastDelay);
    }

    @Test public void freshReplayDeliveredOnce_andLaterSameEnumDoesNotRenotify() {
        CallStateHub hub = new CallStateHub(() -> 10_000L);
        hub.update(CallState.ACTIVE, 9_000L);
        List<Boolean> fresh = new ArrayList<>();
        hub.addListener(s -> fresh.add(s.fresh()));
        hub.update(CallState.ACTIVE, 9_500L);
        assertEquals(1, fresh.size());
        assertTrue(fresh.get(0));
    }

    // ---- geração de vínculo

    @Test public void oldBindingCallbackAfterNewBindingIsRefused() {
        AaBindingGeneration g = new AaBindingGeneration();
        int a = g.begin();
        assertTrue(g.accepts(a));
        g.end();                                       // A morre
        assertFalse(g.accepts(a));
        int b = g.begin();                             // B nasce
        assertTrue(g.accepts(b));
        assertFalse("callback/morte de A, entregue depois, não altera B", g.accepts(a));
        g.end();
        assertFalse("sem vínculo nada é aceito", g.accepts(b));
    }

    @Test public void rpcFailureStampedWithOldGenerationDoesNotKillNewBinding() {
        AaBindingGeneration g = new AaBindingGeneration();
        int a = g.begin();
        int stamped = g.current();                     // rpc() carimba a geração ao chamar
        g.end(); g.begin();
        assertEquals(a, stamped);
        assertFalse(g.accepts(stamped));
    }

    // ---- modos: trocar minimizado/dividido/cheio não reconecta

    @Test public void presentationModeSwitch_neverReconnects_andDoesNotSuspend() {
        live();
        int c0 = e.connects, d0 = e.disconnects;
        AaModeController c = AaModeController.get();
        c.configure(null, false, "release", "crop");
        for (AaMode m : new AaMode[] {AaMode.MINIMIZED, AaMode.SPLIT, AaMode.FULL, AaMode.MINIMIZED}) {
            c.setMode(m);
            p.setSurfaceless(c.engineStrategy());
        }
        assertEquals(c0, e.connects);
        assertEquals(d0, e.disconnects);
        assertEquals("apresentação não é razão de suspensão (minimizado mantém som)", 0, e.mask);
        assertFalse(p.isSuspended());
        c.onSessionEnded();
    }
}
