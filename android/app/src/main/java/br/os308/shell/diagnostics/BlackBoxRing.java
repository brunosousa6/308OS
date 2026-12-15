package br.os308.shell.diagnostics;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Thread-safe bounded in-memory event ring. */
public final class BlackBoxRing {
    public static final int DEFAULT_MAX_BYTES = 4 * 1024 * 1024;
    public static final long DEFAULT_MAX_AGE_MS = 5 * 60 * 1000L;
    private static final int EVENT_OVERHEAD_BYTES = 32;

    public interface Clock { long monoMs(); }

    private final ArrayDeque<Stored> events = new ArrayDeque<Stored>();
    private final int maxBytes;
    private final long maxAgeMs;
    private final Clock clock;
    private int bytes;
    private long discarded;

    public BlackBoxRing() { this(DEFAULT_MAX_BYTES, DEFAULT_MAX_AGE_MS, new Clock() {
        @Override public long monoMs() { return System.nanoTime() / 1000000L; }
    }); }

    public BlackBoxRing(int maxBytes, long maxAgeMs, Clock clock) {
        if (maxBytes < EVENT_OVERHEAD_BYTES || maxAgeMs <= 0 || clock == null) throw new IllegalArgumentException("invalid limits or clock");
        this.maxBytes = maxBytes;
        this.maxAgeMs = maxAgeMs;
        this.clock = clock;
    }

    /** Never propagates failures to callers. */
    public synchronized boolean append(BlackBoxEvent event) {
        try {
            if (event == null) { discarded++; return false; }
            long now = clock.monoMs();
            expire(now);
            int cost = cost(event);
            if (cost > maxBytes) { discarded++; return false; }
            Stored stored = new Stored(event, cost);
            // Insert by monotonic timestamp so snapshots stay ordered even for concurrent producers.
            if (events.isEmpty() || events.peekLast().event.monoMs <= event.monoMs) {
                events.addLast(stored);
            } else {
                ArrayDeque<Stored> sorted = new ArrayDeque<Stored>();
                boolean inserted = false;
                for (Stored item : events) {
                    if (!inserted && event.monoMs < item.event.monoMs) { sorted.addLast(stored); inserted = true; }
                    sorted.addLast(item);
                }
                if (!inserted) sorted.addLast(stored);
                events.clear(); events.addAll(sorted);
            }
            bytes += cost;
            while (bytes > maxBytes && !events.isEmpty()) { bytes -= events.removeFirst().bytes; discarded++; }
            expire(now);
            return true;
        } catch (Throwable ignored) {
            discarded++;
            return false;
        }
    }

    public synchronized List<BlackBoxEvent> snapshot(long fromMonoMs, long toMonoMs) {
        try {
            expire(clock.monoMs());
            if (toMonoMs < fromMonoMs) return Collections.emptyList();
            List<BlackBoxEvent> result = new ArrayList<BlackBoxEvent>();
            for (Stored item : events) if (item.event.monoMs >= fromMonoMs && item.event.monoMs <= toMonoMs) result.add(item.event);
            return Collections.unmodifiableList(result);
        } catch (Throwable ignored) { return Collections.emptyList(); }
    }

    public synchronized int bytesUsed() { return bytes; }
    public synchronized int size() { return events.size(); }
    public synchronized long discardedCount() { return discarded; }

    private void expire(long now) {
        while (!events.isEmpty() && now >= events.peekFirst().event.monoMs && now - events.peekFirst().event.monoMs > maxAgeMs) {
            bytes -= events.removeFirst().bytes;
            discarded++;
        }
    }

    private static int cost(BlackBoxEvent event) {
        String text = event.source + event.type + event.payload;
        return text.getBytes(StandardCharsets.UTF_8).length + EVENT_OVERHEAD_BYTES;
    }

    private static final class Stored {
        final BlackBoxEvent event; final int bytes;
        Stored(BlackBoxEvent event, int bytes) { this.event = event; this.bytes = bytes; }
    }
}
