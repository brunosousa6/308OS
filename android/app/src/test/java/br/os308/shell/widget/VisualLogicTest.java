package br.os308.shell.widget;

import static org.junit.Assert.*;

import br.os308.shell.core.Motion;

import org.junit.Test;

public class VisualLogicTest {
    @Test public void roadStopsWhenStoppedOrStale() {
        assertTrue(StageView.running(40f, 500));
        assertFalse(StageView.running(0f, 0));
        assertFalse(StageView.running(40f, StageView.STALE_MS));
        float o = StageView.advance(0.95f, 200f, 60_000);
        assertTrue(o >= 0f && o < 1f);
    }

    @Test public void sweepReturnsToZero() {
        assertEquals(0f, DashGauge.sweepAt(0), 0.001f);
        assertEquals(1f, DashGauge.sweepAt(700), 0.001f);
        assertEquals(0f, DashGauge.sweepAt(5000), 0f);
    }

    @Test public void faderAndStageClamp() {
        assertEquals(14, FaderView.valueAt(-50, 20, 220, 14));
        assertEquals(0, FaderView.valueAt(900, 20, 220, 14));
        assertEquals(7, FaderView.valueAt(120, 20, 220, 14));
        assertEquals(0, SoundStageView.step(-1f, 14, false));
        assertEquals(14, SoundStageView.step(-1f, 14, true));
    }

    @Test public void direction() {
        assertEquals(1, Motion.direction(0, 3));
        assertEquals(-1, Motion.direction(3, 0));
        assertEquals(0, Motion.direction(-1, 2));
    }

    @Test public void segmentGroups() {
        assertNull(SegmentBar.groupOf("home"));
        assertEquals(1, SegmentBar.indexIn(SegmentBar.groupOf("trip"), "trip"));
        assertEquals(0, SegmentBar.indexIn(SegmentBar.groupOf("bordo"), "bordo"));
        assertEquals(2, SegmentBar.indexIn(SegmentBar.groupOf("tripab"), "tripab"));
        assertEquals(3, SegmentBar.indexIn(SegmentBar.groupOf("obd"), "obd"));   // aba Motor
        assertEquals(4, SegmentBar.indexIn(SegmentBar.groupOf("obd"), "car_more"));
        assertEquals(3, SegmentBar.indexIn(SegmentBar.groupOf("eq"), "eq"));
    }

    @Test public void dialFrequencyClamps() {
        assertEquals(10000, RadioDial.freqAt(10000, 0, 1f));
        assertEquals(8750, RadioDial.freqAt(9000, -9999, 1f));
        assertEquals(10800, RadioDial.freqAt(10700, 9999, 1f));
    }

    @Test public void calloutOnlyForVisibleSide() {
        int n = 0;
        for (br.os308.shell.vehicle.VehicleBodyState.Opening o : br.os308.shell.vehicle.VehicleBodyState.Opening.values()) if (PhotoCarView.calloutPoint(o) != null) n++;
        assertEquals(3, n);
    }
}
