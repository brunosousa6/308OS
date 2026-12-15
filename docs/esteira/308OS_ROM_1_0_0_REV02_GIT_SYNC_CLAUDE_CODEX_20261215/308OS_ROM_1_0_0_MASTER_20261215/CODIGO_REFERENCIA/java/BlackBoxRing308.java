import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * In-memory pre-incident ring. Standalone policy ONLY, without Android I/O/permissions.
 * The production wrapper must do event sanitization, sampling, ZIP + durable journal on worker.
 */
public final class BlackBoxRing308 {
    public static final int MAX_EVENT_BYTES = 8192;
    public static final class Entry {
        public final long monoMs;
        public final String jsonl;
        private final int cost;
        private Entry(long monoMs, String jsonl) {
            this.monoMs = monoMs; this.jsonl = jsonl;
            this.cost = jsonl.getBytes(StandardCharsets.UTF_8).length + 16;
        }
    }
    private final ArrayDeque<Entry> ring = new ArrayDeque<Entry>();
    private final int maxBytes;
    private final long maxAgeMs;
    private int bytes;
    private long dropped, evicted;
    private long lastMono = Long.MIN_VALUE;

    public BlackBoxRing308(int maxBytes, long maxAgeMs) {
        if (maxBytes < 64 || maxAgeMs <= 0) throw new IllegalArgumentException("invalid limits");
        this.maxBytes = maxBytes; this.maxAgeMs = maxAgeMs;
    }
    public synchronized boolean add(long monoMs, String jsonLine) {
        if (monoMs < 0 || jsonLine == null || jsonLine.isEmpty() || jsonLine.indexOf('\n') >= 0) { dropped++; return false; }
        Entry item = new Entry(monoMs, jsonLine);
        if (item.cost > Math.min(maxBytes, MAX_EVENT_BYTES)) { dropped++; return false; }
        if (lastMono != Long.MIN_VALUE && monoMs < lastMono) {
            // New elapsed-realtime epoch (reboot): never mix clock domains.
            ring.clear(); bytes = 0;
        }
        lastMono = monoMs;
        ring.addLast(item); bytes += item.cost;
        while (!ring.isEmpty() && (bytes > maxBytes || monoMs - ring.peekFirst().monoMs > maxAgeMs)) {
            Entry old = ring.removeFirst(); bytes -= old.cost; evicted++;
        }
        return true;
    }
    public synchronized List<Entry> snapshot() {
        return Collections.unmodifiableList(new ArrayList<Entry>(ring));
    }
    public synchronized int bytesUsed() { return bytes; }
    public synchronized long dropped() { return dropped; }
    public synchronized long evicted() { return evicted; }
    public synchronized int size() { return ring.size(); }
    public synchronized void clear() { ring.clear(); bytes=0; lastMono=Long.MIN_VALUE; }
}
