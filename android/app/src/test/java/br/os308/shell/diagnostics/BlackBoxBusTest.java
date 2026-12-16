package br.os308.shell.diagnostics;

import static org.junit.Assert.*;

import java.util.List;
import org.junit.Test;

public class BlackBoxBusTest {
    private static final class Clk implements BlackBoxRing.Clock, BlackBoxBus.WallClock {
        long t = 1000;
        @Override public long monoMs() { return t; }
        @Override public long wallMs() { return 1_700_000_000_000L + t; }
    }

    private static BlackBoxBus bus(Clk c, int cap, IncidentRecorder[] out) {
        BlackBoxRing ring = new BlackBoxRing(1 << 20, 600_000L, c);
        IncidentRecorder r = new IncidentRecorder(ring, 1000, 500, null);
        out[0] = r;
        return new BlackBoxBus(ring, r, c, c, cap, false);
    }

    @Test public void causalityAndMonotonicTimestamps() {
        Clk c = new Clk(); IncidentRecorder[] o = new IncidentRecorder[1];
        BlackBoxBus b = bus(c, 64, o);
        b.publish("can", "frame", "a"); c.t += 100;
        b.publish("wheel", "tap", "b"); c.t += 100;
        b.trigger(IncidentTrigger.WHEEL_DOUBLE_TAP, "keys", "double"); c.t += 300;
        b.publish("can", "frame", "after"); c.t += 600;
        b.publish("can", "frame", "late");
        b.drain();
        assertEquals(1, o[0].incidents().size());
        IncidentRecorder.Incident i = o[0].incidents().get(0);
        assertEquals(IncidentTrigger.WHEEL_DOUBLE_TAP, i.trigger);
        long prev = Long.MIN_VALUE;
        boolean sawTrigger = false;
        for (BlackBoxEvent e : i.events) {
            assertTrue(e.monoMs >= prev); prev = e.monoMs;
            assertTrue(e.monoMs >= i.triggerMonoMs - 1000 && e.monoMs <= i.triggerMonoMs + 500);
            if (e.type.equals("WHEEL_DOUBLE_TAP")) sawTrigger = true;
            assertNotEquals("late", e.payload);
        }
        assertTrue(sawTrigger);
        assertEquals("a", i.events.get(0).payload);
        assertEquals("after", i.events.get(i.events.size() - 1).payload);
    }

    @Test public void fullQueueNeverBlocksAndCountsOverflow() throws Exception {
        Clk c = new Clk(); IncidentRecorder[] o = new IncidentRecorder[1];
        final BlackBoxBus b = bus(c, 2, o);
        Thread th = new Thread(new Runnable() { @Override public void run() {
            for (int k = 0; k < 1000; k++) b.publish("s", "t", "p" + k);
        }});
        th.start(); th.join(2000);
        assertFalse(th.isAlive());
        assertEquals(2, b.queued());
        assertEquals(998, b.overflowCount());
    }

    @Test public void macIsMaskedInRingAndIncident() {
        Clk c = new Clk(); IncidentRecorder[] o = new IncidentRecorder[1];
        BlackBoxBus b = bus(c, 16, o);
        b.trigger(IncidentTrigger.SPP_STALE, "bt", "obd AA:BB:CC:DD:8D:C5 stale");
        c.t += 600; b.drain();
        IncidentRecorder.Incident i = o[0].incidents().get(0);
        assertFalse(i.detail.contains("AA:BB:CC:DD"));
        for (BlackBoxEvent e : i.events) assertFalse(e.payload.contains("AA:BB:CC:DD"));
        assertTrue(i.events.get(0).payload.contains("8D:C5"));
    }

    @Test public void reversingOnlyRecordsThenClosesAfter() {
        Clk c = new Clk(); IncidentRecorder[] o = new IncidentRecorder[1];
        BlackBoxBus b = bus(c, 16, o);
        b.setReversing(true);
        b.trigger(IncidentTrigger.CAN_AGE, "can", "age"); c.t += 900;
        b.publish("can", "x", "y"); b.drain();
        assertEquals(0, o[0].incidents().size());
        assertEquals(1, o[0].pendingCount());
        b.setReversing(false); b.drain();
        assertEquals(1, o[0].incidents().size());
    }
}
