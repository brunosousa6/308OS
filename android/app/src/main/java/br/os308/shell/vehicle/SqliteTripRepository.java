package br.os308.shell.vehicle;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import android.database.sqlite.SQLiteOpenHelper;
import android.util.Log;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * {@link TripRepository} sobre SQLite (sem biblioteca extra). Casca fina: DDL, nomes de coluna e mapeamento vêm de
 * {@link TripDbSchema} (testado na JVM); aqui só se executa. NÃO é exercitado em teste JVM (o projeto não tem Robolectric e
 * {@code returnDefaultValues} faria o SQLiteOpenHelper "passar" vazio): validar no aparelho. Escritas em transação, em
 * thread própria (o tick de 1 s não espera o disco); WAL + synchronous=FULL (a queda de energia é o fim normal da viagem).
 * {@link #setAsync(boolean)} desligado = escrita síncrona (migração/recuperação na inicialização).
 */
public final class SqliteTripRepository extends SQLiteOpenHelper implements TripRepository {
    private static final String TAG = "308os.mytrip";

    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "mytrip-db");
        t.setDaemon(true);
        return t;
    });
    private volatile long version;
    private volatile boolean async;

    public SqliteTripRepository(Context ctx) {
        super(ctx.getApplicationContext(), TripDbSchema.DB_NAME, null, TripDbSchema.VERSION);
    }

    public void setAsync(boolean on) { async = on; }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        super.onConfigure(db);
        db.enableWriteAheadLogging();
    }

    @Override
    public void onOpen(SQLiteDatabase db) {
        super.onOpen(db);
        if (!db.isReadOnly()) db.execSQL("PRAGMA synchronous=FULL");
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        for (String s : TripDbSchema.create()) db.execSQL(s);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        for (String s : TripDbSchema.upgrade(oldVersion)) db.execSQL(s);
    }

    // ---- escrita

    @Override
    public void commit(final MyTrip trip, final List<TripSegment> newSegments) {
        final MyTrip copy = trip.copy();
        final List<TripSegment> segs = newSegments == null ? new ArrayList<TripSegment>() : new ArrayList<>(newSegments);
        run(() -> {
            SQLiteDatabase db = getWritableDatabase();
            db.beginTransaction();
            try {
                db.insertWithOnConflict(TripDbSchema.T_TRIPS, null, values(TripDbSchema.toRow(copy)), SQLiteDatabase.CONFLICT_REPLACE);
                for (TripSegment s : segs) {
                    db.insertWithOnConflict(TripDbSchema.T_SEGS, null, values(TripDbSchema.segToRow(copy.id, s)), SQLiteDatabase.CONFLICT_REPLACE);
                }
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
        });
    }

    @Override
    public void delete(final String id) {
        run(() -> {
            SQLiteDatabase db = getWritableDatabase();
            db.beginTransaction();
            try {
                db.delete(TripDbSchema.T_SEGS, "trip_id=?", new String[] {id});
                db.delete(TripDbSchema.T_TRIPS, "id=?", new String[] {id});
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
        });
    }

    @Override
    public void deleteAll() {
        run(() -> {
            SQLiteDatabase db = getWritableDatabase();
            db.beginTransaction();
            try {
                db.delete(TripDbSchema.T_SEGS, null, null);
                db.delete(TripDbSchema.T_TRIPS, null, null);
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
        });
    }

    private void run(final Runnable w) {
        Runnable safe = () -> {
            try {
                w.run();
            } catch (SQLiteException e) {
                Log.w(TAG, "escrita falhou: " + e.getMessage());   // nunca derruba o app nem a leitura do carro
            }
            version++;
        };
        if (async) io.execute(safe);
        else safe.run();
    }

    private static ContentValues values(Map<String, Object> row) {
        ContentValues cv = new ContentValues();
        for (Map.Entry<String, Object> e : row.entrySet()) {
            Object v = e.getValue();
            if (v == null) cv.putNull(e.getKey());
            else if (v instanceof Long) cv.put(e.getKey(), (Long) v);
            else if (v instanceof Double) cv.put(e.getKey(), (Double) v);
            else cv.put(e.getKey(), v.toString());
        }
        return cv;
    }

    // ---- leitura

    private static Map<String, Object> rowOf(Cursor c, String[] cols) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < cols.length; i++) {
            if (c.isNull(i)) m.put(cols[i], null);
            else if (c.getType(i) == Cursor.FIELD_TYPE_INTEGER) m.put(cols[i], c.getLong(i));
            else if (c.getType(i) == Cursor.FIELD_TYPE_FLOAT) m.put(cols[i], c.getDouble(i));
            else m.put(cols[i], c.getString(i));
        }
        return m;
    }

    private List<MyTrip> query(String where, String[] args, String order) {
        List<MyTrip> out = new ArrayList<>();
        try {
            Cursor c = getReadableDatabase().query(TripDbSchema.T_TRIPS, TripDbSchema.TRIP_COLS, where, args, null, null, order);
            try {
                while (c.moveToNext()) out.add(TripDbSchema.fromRow(rowOf(c, TripDbSchema.TRIP_COLS)));
            } finally {
                c.close();
            }
        } catch (SQLiteException e) {
            Log.w(TAG, "leitura falhou: " + e.getMessage());
        }
        return out;
    }

    @Override public List<MyTrip> listClosed() { return query("closed=1 AND simulated=0", null, "start_ms DESC"); }

    @Override public List<MyTrip> listOpen() { return query("closed=0", null, "start_ms ASC"); }

    @Override
    public MyTrip get(String id) {
        List<MyTrip> l = query("id=?", new String[] {id}, null);
        return l.isEmpty() ? null : l.get(0);
    }

    @Override public boolean exists(String id) { return get(id) != null; }

    @Override
    public List<TripSegment> segments(String tripId) {
        List<TripSegment> out = new ArrayList<>();
        try {
            Cursor c = getReadableDatabase().query(TripDbSchema.T_SEGS, TripDbSchema.SEG_COLS, "trip_id=?", new String[] {tripId},
                    null, null, "idx ASC");
            try {
                while (c.moveToNext()) out.add(TripDbSchema.segFromRow(rowOf(c, TripDbSchema.SEG_COLS)));
            } finally {
                c.close();
            }
        } catch (SQLiteException e) {
            Log.w(TAG, "leitura de trechos falhou: " + e.getMessage());
        }
        return out;
    }

    @Override public long version() { return version; }
}
