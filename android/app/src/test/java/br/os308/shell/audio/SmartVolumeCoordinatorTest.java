package br.os308.shell.audio;

import static org.junit.Assert.*;
import org.junit.Test;
import br.os308.shell.audio.SmartVolumeCoordinator.Mode;
import br.os308.shell.audio.SmartVolumeCoordinator.Source;

public class SmartVolumeCoordinatorTest {
    private int last = Integer.MIN_VALUE, calls;
    private boolean ok = true;
    private SmartVolumeCoordinator mk(Mode m) {
        SmartVolumeCoordinator c = new SmartVolumeCoordinator(s -> { calls++; if (ok) last = s; return ok; });
        c.setMode(m);
        return c;
    }
    private int run(SmartVolumeCoordinator c, double kmh, int ticks) {
        long t = 10000;
        for (int i = 0; i < ticks; i++) { c.tick(t, Source.AA, kmh, true, false, false); t += 2000; }
        return c.offset();
    }

    @Test public void offByDefault() {
        SmartVolumeCoordinator c = new SmartVolumeCoordinator(s -> { calls++; return true; });
        assertEquals(0, run(c, 80, 10)); assertEquals(0, calls);
    }
    @Test public void speeds() {
        assertEquals(0, run(mk(Mode.HIGH), 0, 8));
        assertEquals(0, run(mk(Mode.HIGH), 5, 8));
        assertEquals(1, run(mk(Mode.HIGH), 20, 8));
        assertEquals(4, run(mk(Mode.HIGH), 80, 8));
        assertEquals(3, run(mk(Mode.LOW), 200, 8));
    }
    @Test public void rampOneStepPerInterval() {
        SmartVolumeCoordinator c = mk(Mode.HIGH);
        assertEquals(1, c.tick(10000, Source.AA, 80, true, false, false));
        assertEquals(1, c.tick(11000, Source.AA, 80, true, false, false));
        assertEquals(2, c.tick(12000, Source.AA, 80, true, false, false));
    }
    @Test public void hysteresisDown() {
        SmartVolumeCoordinator c = mk(Mode.HIGH);
        run(c, 20, 3);
        assertEquals(1, c.offset());
        c.tick(100000, Source.AA, 17, true, false, false);
        assertEquals(1, c.offset());
        c.tick(102000, Source.AA, 10, true, false, false);
        assertEquals(0, c.offset());
    }
    @Test public void callAndReverseReleaseImmediately() {
        SmartVolumeCoordinator c = mk(Mode.HIGH);
        run(c, 80, 8);
        c.tick(200000, Source.AA, 80, true, false, true);
        assertEquals(0, c.offset()); assertEquals(0, last);
        run(c, 80, 8);
        c.tick(300000, Source.AA, 80, true, true, false);
        assertEquals(0, c.offset());
    }
    @Test public void sourceSwitchReleasesAndNativeNeverCompensated() {
        SmartVolumeCoordinator c = mk(Mode.HIGH);
        run(c, 80, 8);
        c.tick(200000, Source.FM, 80, true, false, false);
        assertEquals(0, c.offset());
        c.tick(210000, Source.BT_NATIVE, 80, true, false, false);
        assertEquals(0, c.offset());
        c.tick(220000, Source.LOCAL, 80, true, false, false);
        assertEquals(1, c.offset());
    }
    @Test public void manualAdjustResetsBaselineWithoutSinkCall() {
        SmartVolumeCoordinator c = mk(Mode.HIGH);
        run(c, 80, 8);
        int before = calls;
        c.onManualAdjust(500000);
        assertEquals(0, c.offset()); assertEquals(before, calls);
        c.tick(500500, Source.AA, 80, true, false, false);
        assertEquals(0, c.offset());
        c.tick(502500, Source.AA, 80, true, false, false);
        assertEquals(1, c.offset());
    }
    @Test public void staleSpeedHolds() {
        SmartVolumeCoordinator c = mk(Mode.HIGH);
        run(c, 80, 3);
        int o = c.offset();
        c.tick(900000, Source.AA, 0, false, false, false);
        assertEquals(o, c.offset());
    }
    @Test public void dspUnsupportedStopsAndStaysZero() {
        ok = false;
        SmartVolumeCoordinator c = mk(Mode.HIGH);
        assertEquals(0, run(c, 80, 8));
        assertTrue(c.isUnsupported()); assertEquals(1, calls);
    }
    @Test public void modeOffReleases() {
        SmartVolumeCoordinator c = mk(Mode.HIGH);
        run(c, 80, 4);
        c.setMode(Mode.OFF);
        assertEquals(0, c.offset()); assertEquals(0, last);
    }
}
