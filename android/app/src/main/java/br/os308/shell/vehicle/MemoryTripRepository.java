package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** {@link TripRepository} em memória (testes JVM e fallback sem banco). Mesma semântica do SQLite. */
public final class MemoryTripRepository implements TripRepository {
    private final Map<String, MyTrip> trips = new LinkedHashMap<>();
    private final Map<String, List<TripSegment>> segs = new LinkedHashMap<>();
    private long version;
    /** Testes: quantas escritas (commit) ocorreram. */
    public int commits;
    /** Testes: simula armazenamento que recusa escritas. */
    public volatile boolean failWrites;
    /** Testes: simula armazenamento ilegível (leitura com erro). */
    public volatile boolean failReads;

    @Override
    public synchronized boolean commit(MyTrip trip, List<TripSegment> newSegments) {
        if (failWrites) return false;
        MyTrip old = trips.get(trip.id);
        if (old != null && old.closed && !trip.closed) return true;   // checkpoint antigo nunca reabre/sobrescreve o fechamento (mesma regra do SQLite)
        trips.put(trip.id, trip.copy());
        List<TripSegment> l = segs.get(trip.id);
        if (l == null) segs.put(trip.id, l = new ArrayList<>());
        if (newSegments != null) l.addAll(newSegments);
        commits++;
        version++;
        return true;
    }

    @Override
    public void commitAsync(MyTrip trip, List<TripSegment> newSegments, Done cb) {
        boolean ok = commit(trip, newSegments);
        if (cb != null) cb.done(ok);
    }

    @Override public boolean healthy() { return !failWrites; }

    @Override public String readError() { return failReads ? "leitura simulada com erro" : null; }

    @Override public String writeError() { return failWrites ? "escrita simulada com erro" : null; }

    @Override
    public synchronized void delete(String id) {
        trips.remove(id);
        segs.remove(id);
        version++;
    }

    @Override
    public synchronized void deleteAll() {
        trips.clear();
        segs.clear();
        version++;
    }

    @Override public synchronized boolean exists(String id) { return trips.containsKey(id); }

    @Override
    public synchronized List<MyTrip> listClosed() {
        List<MyTrip> out = new ArrayList<>();
        if (failReads) return out;
        for (MyTrip t : trips.values()) if (t.closed && !t.simulated) out.add(t.copy());
        Collections.sort(out, (a, b) -> Long.compare(b.startMs, a.startMs));
        return out;
    }

    @Override
    public synchronized List<MyTrip> listOpen() {
        List<MyTrip> out = new ArrayList<>();
        for (MyTrip t : trips.values()) if (!t.closed) out.add(t.copy());
        Collections.sort(out, (a, b) -> Long.compare(a.startMs, b.startMs));
        return out;
    }

    @Override public synchronized MyTrip get(String id) { MyTrip t = trips.get(id); return t == null ? null : t.copy(); }

    @Override
    public synchronized List<TripSegment> segments(String tripId) {
        List<TripSegment> l = segs.get(tripId);
        return l == null ? new ArrayList<TripSegment>() : new ArrayList<>(l);
    }

    @Override public synchronized long version() { return version; }
}
