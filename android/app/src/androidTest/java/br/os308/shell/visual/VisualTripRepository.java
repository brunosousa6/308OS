package br.os308.shell.visual;

import java.util.ArrayList;
import java.util.List;

import br.os308.shell.vehicle.MyTrip;
import br.os308.shell.vehicle.SqliteTripRepository;
import br.os308.shell.vehicle.TripPurge;
import br.os308.shell.vehicle.TripRepository;
import br.os308.shell.vehicle.TripSegment;

/** Read-only access to the explicitly seeded rows for the lifetime of one visual case. */
final class VisualTripRepository implements TripRepository {
    private final SqliteTripRepository db;
    private final List<String> history;

    VisualTripRepository(SqliteTripRepository db, List<String> history) {
        this.db = db;
        this.history = new ArrayList<>(history);
    }

    @Override public List<MyTrip> listClosed() {
        if (history.isEmpty()) return db.listClosed();
        // The normal repository excludes simulated history. Preserve that filter and fetch only
        // the known laboratory rows by ID for this recorded screen, in newest-first seed order.
        List<MyTrip> rows = new ArrayList<>(history.size());
        for (String id : history) {
            MyTrip t = db.get(id);
            if (db.readError() != null) return rows;
            if (t != null && t.closed && t.simulated) rows.add(t);
        }
        return rows;
    }

    @Override public boolean commit(MyTrip trip, List<TripSegment> segments) { return false; }
    @Override public void commitAsync(MyTrip trip, List<TripSegment> segments, Done cb) {
        if (cb != null) cb.done(false);
    }
    @Override public void delete(String id) { }
    @Override public void deleteAll() { }
    /** Read-only view: same refusal as {@link #commit} (never deletes seeded rows). */
    @Override public TripPurge.Result deleteClosed(List<String> ids) {
        return TripPurge.Result.failed(ids == null ? 0 : ids.size(), "somente leitura");
    }
    @Override public boolean healthy() { return db.healthy(); }
    @Override public String readError() { return db.readError(); }
    @Override public String writeError() { return db.writeError(); }
    @Override public long version() { return db.version(); }
    @Override public List<MyTrip> listOpen() { return db.listOpen(); }
    @Override public MyTrip get(String id) { return db.get(id); }
    @Override public boolean exists(String id) { return db.exists(id); }
    @Override public List<TripSegment> segments(String id) { return db.segments(id); }
}
