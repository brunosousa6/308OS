package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.KeyEvent;
import android.view.Surface;

import br.os308.shell.keys.KeyEventAdapter;
import br.os308.shell.keys.KeyEventLog;
import br.os308.shell.keys.SteeringKeyMap;
import br.os308.shell.media.MediaCommand;
import br.os308.shell.media.MediaCommandRouter;
import br.os308.shell.media.MediaSourcePolicy;
import br.os308.shell.media.NwdMediaDecode;
import br.os308.shell.projection.EmbeddedAaProjection;

import java.util.ArrayList;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** ROM 1.0.0 T04: ponte tipada do volante ao AA (chave wheel_typed_bridge, padrão desligada) e observador do KeyEventAdapter. */
public class WheelTypedBridgeTest {
    static final class Eng implements EmbeddedAaProjection.Engine {
        final List<Integer> keys = new ArrayList<>();
        final List<long[]> wheel = new ArrayList<>();   // {code,type,mono,src,role,prov,phase}
        final List<String> ids = new ArrayList<>();
        boolean overrideWheel = true;
        @Override public boolean present() { return true; }
        @Override public boolean bind(EmbeddedAaProjection t) { return true; }
        @Override public void unbind() { }
        @Override public boolean bound() { return true; }
        @Override public void connectUsb() { }
        @Override public void releaseUpdateHold() { }
        @Override public void disconnect() { }
        @Override public void suspendForReverse(boolean on) { }
        @Override public void suspendForCall(boolean on) { }
        @Override public void setNightMode(String mode) { }
        @Override public void sendKey(int code) { keys.add(code); }
        @Override public void sendWheelEvent(int k, int ty, long mono, int s, int r, int pv, int ph, String id) {
            if (!overrideWheel) { EmbeddedAaProjection.Engine.super.sendWheelEvent(k, ty, mono, s, r, pv, ph, id); return; }
            wheel.add(new long[] {k, ty, mono, s, r, pv, ph});
            ids.add(id);
        }
        @Override public void attachSurface(Surface s, int w, int h, int dpi) { }
        @Override public void detachSurface() { }
        @Override public void sendTouches(int a, int i, int[] ids, float[] xs, float[] ys, int n) { }
    }

    static final class Tm implements EmbeddedAaProjection.Timing {
        long now = 777;
        @Override public long now() { return now; }
        @Override public void postDelayed(Runnable r, long d) { }
        @Override public void cancel(Runnable r) { }
    }

    private Eng eng;
    private EmbeddedAaProjection p;
    private final MediaCommandRouter router = MediaCommandRouter.shared();

    @Before public void setUp() {
        eng = new Eng();
        p = new EmbeddedAaProjection(eng, new Tm());
        p.onSelected();
        p.connect();
        p.onBound();
        p.onEngineState(2, "");   // RUNNING => CONNECTED
        router.setPolicy(null);
    }

    @After public void tearDown() {
        router.setPolicy(null);
        p.onDeselected();
    }

    private void policy(final NwdMediaDecode.A2dp a2dp) {
        router.setPolicy(c -> MediaSourcePolicy.resolveSteering(c.action, NwdMediaDecode.Call.NONE, false, false, a2dp, true, false));
    }

    /** UD-08s: padrão passou a LIGADO; DESLIGADO explícito mantém o sendKey (nunca os dois caminhos). */
    @Test public void defaultOn_UD08s() { assertTrue(p.wheelTypedBridge()); }

    @Test public void explicitOff_usesLegacySendKey() {
        policy(NwdMediaDecode.A2dp.DISCONNECTED);
        p.setWheelTypedBridge(false);
        assertFalse(p.wheelTypedBridge());
        assertEquals(MediaCommandRouter.Result.DELIVERED, router.dispatch(MediaCommand.steering(MediaCommand.Action.NEXT)));
        assertEquals(1, eng.keys.size());
        assertEquals(KeyEvent.KEYCODE_MEDIA_NEXT, (int) eng.keys.get(0));
        assertTrue(eng.wheel.isEmpty());
    }

    @Test public void on_replacesSendKeyWithTypedEvent_phaseUnknownForNwdBroadcast() {
        policy(NwdMediaDecode.A2dp.DISCONNECTED);
        p.setWheelTypedBridge(true);
        assertEquals(MediaCommandRouter.Result.DELIVERED, router.dispatch(MediaCommand.steering(MediaCommand.Action.NEXT)));
        assertTrue("não duplica o envio antigo", eng.keys.isEmpty());
        assertEquals(1, eng.wheel.size());
        long[] w = eng.wheel.get(0);
        assertEquals(KeyEvent.KEYCODE_MEDIA_NEXT, w[0]);
        assertEquals(2, w[1]);      // keyType = volante
        assertEquals(777, w[2]);    // mono do Timing
        assertEquals(0, w[3]);      // SRC_NWD_BROADCAST
        assertEquals(0, w[4]);      // ROLE_AA
        assertEquals(0, w[5]);      // PROV_FIELD
        assertEquals(0, w[6]);      // PHASE_UNKNOWN (regra 1)
        router.dispatch(MediaCommand.steering(MediaCommand.Action.PLAY_PAUSE));
        assertEquals(2, eng.ids.size());
        assertFalse("eventId único", eng.ids.get(0).equals(eng.ids.get(1)));
    }

    @Test public void on_butA2dpConnected_nextPrevNotResent() {      // regra vc53: o roteador recusa, nada sai (nem tipado)
        policy(NwdMediaDecode.A2dp.CONNECTED);
        p.setWheelTypedBridge(true);
        router.dispatch(MediaCommand.steering(MediaCommand.Action.NEXT));
        router.dispatch(MediaCommand.steering(MediaCommand.Action.PREVIOUS));
        assertTrue(eng.keys.isEmpty());
        assertTrue(eng.wheel.isEmpty());
        router.dispatch(MediaCommand.steering(MediaCommand.Action.PLAY_PAUSE));   // play/pausa segue ao AA
        assertEquals(1, eng.wheel.size());
    }

    @Test public void on_cardKeysStayLegacy() {
        p.setWheelTypedBridge(true);
        router.dispatch(MediaCommand.aaCard(MediaCommand.Action.NEXT));
        assertEquals(1, eng.keys.size());
        assertTrue(eng.wheel.isEmpty());
    }

    @Test public void engineDefaultMethodFallsBackToSendKey() {
        eng.overrideWheel = false;
        p.setWheelTypedBridge(true);
        policy(NwdMediaDecode.A2dp.DISCONNECTED);
        router.dispatch(MediaCommand.steering(MediaCommand.Action.NEXT));
        assertEquals(1, eng.keys.size());
    }

    // ---- observador do adaptador de teclas

    @Test public void observer_seesEveryEvent_withoutChangingTheDecision() {
        final List<String> seen = new ArrayList<>();
        final List<MediaCommand> sentA = new ArrayList<>(), sentB = new ArrayList<>();
        SteeringKeyMap map = SteeringKeyMap.production();
        KeyEventAdapter withObs = new KeyEventAdapter(new KeyEventLog(), map, c -> { sentA.add(c); return MediaCommandRouter.Result.DELIVERED; },
                (now, code, type, phase, fwd) -> seen.add(code + "/" + type + "/" + phase + "/" + fwd));
        KeyEventAdapter plain = new KeyEventAdapter(new KeyEventLog(), map, c -> { sentB.add(c); return MediaCommandRouter.Result.DELIVERED; });
        long t = 1000;
        for (int i = 0; i < 4; i++, t += 500) {
            withObs.onEvent(t, "a", Byte.valueOf((byte) 5), Byte.valueOf((byte) 2), "", "S");
            plain.onEvent(t, "a", Byte.valueOf((byte) 5), Byte.valueOf((byte) 2), "", "S");
        }
        assertEquals(4, seen.size());
        assertEquals(sentB.size(), sentA.size());
        assertTrue(seen.get(0).startsWith("5/2/FIRST/"));
    }

    @Test public void observer_failureIsIgnored() {
        final List<MediaCommand> sent = new ArrayList<>();
        KeyEventAdapter a = new KeyEventAdapter(new KeyEventLog(), SteeringKeyMap.production(),
                c -> { sent.add(c); return MediaCommandRouter.Result.DELIVERED; },
                (now, code, type, phase, fwd) -> { throw new IllegalStateException("x"); });
        a.onEvent(1000, "a", Byte.valueOf((byte) 6), Byte.valueOf((byte) 2), "", "S");
        assertEquals(1, sent.size());
    }
}
