package br.os308.shell.keys;

import static org.junit.Assert.assertEquals;

import br.os308.shell.keys.WheelGesturePolicy.Action;
import br.os308.shell.keys.WheelGesturePolicy.Source;

import org.junit.Test;

/** UD-08s: regras do único decisor de gesto do volante (códigos Android KeyEvent). */
public class WheelGesturePolicyTest {
    private static final int NEXT = 87, VOL_UP = 24, CALL = 5, ENDCALL = 6;
    private final WheelGesturePolicy p = new WheelGesturePolicy();

    private Action at(long t, int code) { return p.decide(t, code, Source.NWD_BROADCAST, null).action; }

    private int count(Action wanted, int code, long start, long step, int n) {
        int acts = 0;
        for (int i = 0; i < n; i++) if (at(start + i * step, code) == wanted) acts++;
        return acts;
    }

    @Test public void constantsAreFixed() {
        assertEquals(40, WheelGesturePolicy.DUP_MS);
        assertEquals(260, WheelGesturePolicy.HOLD_CADENCE_MS);
        assertEquals(3, WheelGesturePolicy.HOLD_RUN_MIN);
    }

    @Test public void singleTapActs() { assertEquals(Action.ACT, at(1000, NEXT)); }

    @Test public void twoTapsAt150_250_340AreTwoActions() {
        long t = 1000;
        for (long gap : new long[] {150, 250, 340}) {
            WheelGesturePolicy q = new WheelGesturePolicy();
            assertEquals(Action.ACT, q.decide(t, NEXT, Source.NWD_BROADCAST, null).action);
            assertEquals("gap " + gap, Action.ACT, q.decide(t + gap, NEXT, Source.NWD_BROADCAST, null).action);
        }
    }

    @Test public void doubleDeliveryAt10And30msIsOneAction() {
        for (long gap : new long[] {10, 30, 40}) {
            WheelGesturePolicy q = new WheelGesturePolicy();
            assertEquals(Action.ACT, q.decide(1000, NEXT, Source.NWD_BROADCAST, null).action);
            assertEquals("gap " + gap, Action.DROP_DUPLICATE, q.decide(1000 + gap, NEXT, Source.ANDROID_KEYEVENT, null).action);
        }
        WheelGesturePolicy q = new WheelGesturePolicy();
        q.decide(1000, NEXT, Source.NWD_BROADCAST, null);
        assertEquals("41 ms ja e outro toque", Action.ACT, q.decide(1041, NEXT, Source.NWD_BROADCAST, null).action);
    }

    @Test public void sameEventIdOverTwoRoutesIsOneAction() {
        assertEquals(Action.ACT, p.decide(1000, NEXT, Source.NWD_BROADCAST, "w1").action);
        assertEquals(Action.DROP_DUPLICATE, p.decide(1500, NEXT, Source.ANDROID_KEYEVENT, "w1").action);   // mesmo id, tempo longe
        assertEquals(Action.ACT, p.decide(2500, NEXT, Source.NWD_BROADCAST, "w2").action);
    }

    @Test public void holdingNextActsAtMostTwice() {
        assertEquals(2, count(Action.ACT, NEXT, 1000, 200, 8));
        WheelGesturePolicy q = new WheelGesturePolicy();
        int drops = 0;
        for (int i = 0; i < 8; i++) if (q.decide(1000 + i * 200L, NEXT, Source.NWD_BROADCAST, null).action == Action.DROP_HOLD_REPEAT) drops++;
        assertEquals(6, drops);
    }

    @Test public void holdingCallKeysIsAlsoLimited() {
        assertEquals(2, count(Action.ACT, CALL, 1000, 200, 8));
        assertEquals(2, count(Action.ACT, ENDCALL, 20000, 200, 8));
    }

    @Test public void holdingVolumeIsNeverSuppressed() { assertEquals(8, count(Action.ACT, VOL_UP, 1000, 200, 8)); }

    @Test public void newPressAfterPauseActsAgain() {
        count(Action.ACT, NEXT, 1000, 200, 8);
        assertEquals(Action.ACT, at(1000 + 8 * 200 + 600, NEXT));
    }

    @Test public void differentKeyResetsRun() {
        at(1000, NEXT); at(1200, NEXT);
        assertEquals(Action.ACT, at(1400, 88));
        assertEquals(Action.ACT, at(1600, NEXT));
    }
}
