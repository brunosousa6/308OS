package br.os308.shell.diagnostics;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class BlackBoxRingTest {
    private static final class FakeClock implements BlackBoxRing.Clock {
        long now;
        @Override public long monoMs() { return now; }
    }

    @Test public void retainsOrderedEventsWithinByteLimitAfterOneHundredThousandAppends() {
        FakeClock clock = new FakeClock(); clock.now = 100000;
        BlackBoxRing ring = new BlackBoxRing(4 * 1024 * 1024, 5 * 60 * 1000L, clock);
        for (int i = 0; i < 100000; i++) assertTrue(ring.append(new BlackBoxEvent(i, i, "test", "event", "payload-" + i)));
        assertTrue(ring.bytesUsed() <= 4 * 1024 * 1024);
        List<BlackBoxEvent> all = ring.snapshot(0, 100000);
        for (int i = 1; i < all.size(); i++) assertTrue(all.get(i - 1).monoMs <= all.get(i).monoMs);
        assertTrue(ring.discardedCount() > 0);
    }

    @Test public void expiresEventsOlderThanFiveMinutes() {
        FakeClock clock = new FakeClock(); clock.now = 1000;
        BlackBoxRing ring = new BlackBoxRing(4096, 300000, clock);
        assertTrue(ring.append(new BlackBoxEvent(1, 1000, "s", "t", "p")));
        clock.now = 301001;
        assertTrue(ring.snapshot(0, 400000).isEmpty());
        assertEquals(1, ring.discardedCount());
    }

    @Test public void truncatesPayloadWithMarkerAt512Characters() {
        StringBuilder value = new StringBuilder();
        for (int i = 0; i < 600; i++) value.append('x');
        BlackBoxEvent event = new BlackBoxEvent(1, 1, "s", "t", value.toString());
        assertTrue(event.truncated);
        assertEquals(512, event.payload.length());
        assertTrue(event.payload.endsWith(BlackBoxEvent.TRUNCATION_MARKER));
    }

    @Test public void snapshotsRequestedMinusFiveMinutesThroughPlusSixtySecondsWindow() {
        FakeClock clock = new FakeClock(); clock.now = 600000;
        BlackBoxRing ring = new BlackBoxRing(4096, 360000, clock);
        ring.append(new BlackBoxEvent(1, 299999, "s", "t", "before"));
        ring.append(new BlackBoxEvent(2, 300000, "s", "t", "start"));
        ring.append(new BlackBoxEvent(3, 660000, "s", "t", "end"));
        ring.append(new BlackBoxEvent(4, 660001, "s", "t", "after"));
        List<BlackBoxEvent> result = ring.snapshot(300000, 660000);
        assertEquals(2, result.size());
        assertEquals("start", result.get(0).payload);
        assertEquals("end", result.get(1).payload);
    }
}
