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
    public interface Clock { long monoMs(); }

    private final ArrayDeque<Stored> events = new ArrayDeque<Stored>();
    private final int maxBytes;
    private final long maxAgeMs;
    private final Clock clock;
    private volatile IncidentManager manager;
    private int bytes;
    private long discarded;

    public BlackBoxRing() { this(DEFAULT_MAX_BYTES, DEFAULT_MAX_AGE_MS, new Clock() {
        @Override public long monoMs() { return System.nanoTime() / 1000000L; }
    }); }

    public BlackBoxRing(int maxBytes, long maxAgeMs, Clock clock) {
        if (maxBytes < 32 || maxAgeMs <= 0 || clock == null) throw new IllegalArgumentException("invalid limits or clock");
        this.maxBytes = Math.min(maxBytes, DEFAULT_MAX_BYTES);
        this.maxAgeMs = Math.min(maxAgeMs, DEFAULT_MAX_AGE_MS);
        this.clock = clock;
    }

    /** Never propagates failures to callers. */
    public boolean append(BlackBoxEvent event) {
        IncidentManager owner = manager;
        try {
            return owner == null ? appendBuffered(event) : owner.record(event);
        } catch (RuntimeException failure) {
            synchronized (this) { discarded++; }
            return false;
        }
    }

    synchronized void attach(IncidentManager owner) {
        if (manager != null) throw new IllegalStateException("Ring já possui gerente");
        manager = owner;
    }

    Clock clock() { return clock; }

    synchronized boolean appendBuffered(BlackBoxEvent event) {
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

    public synchronized int bytesUsed() { expire(clock.monoMs()); return bytes; }
    public synchronized int size() { expire(clock.monoMs()); return events.size(); }
    public synchronized long discardedCount() { return discarded; }

    private void expire(long now) {
        while (!events.isEmpty() && now >= events.peekFirst().event.monoMs && now - events.peekFirst().event.monoMs > maxAgeMs) {
            bytes -= events.removeFirst().bytes;
            discarded++;
        }
    }

    static int cost(BlackBoxEvent event) {
        return IncidentManager.jsonLine(event).getBytes(StandardCharsets.UTF_8).length;
    }

    private static final class Stored {
        final BlackBoxEvent event; final int bytes;
        Stored(BlackBoxEvent event, int bytes) { this.event = event; this.bytes = bytes; }
    }
}
