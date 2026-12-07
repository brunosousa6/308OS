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
    private volatile boolean failed;
    /** Colunas que a leitura pede: v1 até o PRAGMA provar as aditivas (migração falha/banco só-leitura = lê v1, campos novos = legado). */
    private volatile String[] readCols = TripDbSchema.TRIP_COLS_V1;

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
        if (!db.isReadOnly()) {
            db.execSQL("PRAGMA synchronous=FULL");
            addMissingColumns(db);
        }
        readCols = TripDbSchema.readableCols(columnsOf(db));   // também com banco só-leitura: a leitura nunca fica "vazia"
    }

    /** Colunas atuais de {@code trips}; null se o PRAGMA falhar. */
    private static java.util.List<String> columnsOf(SQLiteDatabase db) {
        try {
            java.util.List<String> have = new ArrayList<>();
            Cursor c = db.rawQuery("PRAGMA table_info(" + TripDbSchema.T_TRIPS + ")", null);
            try {
                int ni = c.getColumnIndex("name");
                while (c.moveToNext()) have.add(c.getString(ni));
            } finally {
                c.close();
            }
            return have;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Migração ADITIVA e idempotente (TRIP-01) SEM subir user_version (a vc 27 reverteria com onDowngrade): lê as colunas atuais
     * de {@code trips} e acrescenta só as ausentes, com defaults "legado/desconhecido" ({@link TripDbSchema#addMissingColumns}).
     * Em transação: falha no meio não deixa metade das colunas. Falha geral é registrada e o repositório segue legível (as
     * consultas pedem colunas ausentes -> a leitura devolve vazio e {@code healthy} cai pela escrita, nunca derruba o app).
     */
    private void addMissingColumns(SQLiteDatabase db) {
        try {
            java.util.List<String> have = new ArrayList<>();
            Cursor c = db.rawQuery("PRAGMA table_info(" + TripDbSchema.T_TRIPS + ")", null);
            try {
                int ni = c.getColumnIndex("name");
                while (c.moveToNext()) have.add(c.getString(ni));
            } finally {
                c.close();
            }
            String[] alters = TripDbSchema.addMissingColumns(have);
            if (alters.length == 0) return;
            db.beginTransaction();
            try {
                for (String a : alters) db.execSQL(a);
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
            Log.i(TAG, "migração aditiva: " + alters.length + " coluna(s) acrescentada(s) em trips");
        } catch (RuntimeException e) {
            Log.w(TAG, "migração aditiva falhou: " + e.getMessage());
            failed = true;
        }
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

    /** Abre/cria o banco agora; lança se o armazenamento estiver indisponível (o serviço então usa memória). */
    public void probe() { getWritableDatabase(); }

    @Override
    public boolean commit(final MyTrip trip, final List<TripSegment> newSegments) { return exec(commitTask(trip, newSegments)); }

    @Override
    public void commitAsync(final MyTrip trip, final List<TripSegment> newSegments, final Done cb) {
        final Runnable w = commitTask(trip, newSegments);
        if (!async) {
            boolean ok = exec(w);
            if (cb != null) cb.done(ok);
            return;
        }
        io.execute(() -> {
            boolean ok = exec(w);
            if (cb != null) cb.done(ok);
        });
    }

    @Override public boolean healthy() { return !failed; }

    private Runnable commitTask(final MyTrip trip, final List<TripSegment> newSegments) {
        final MyTrip copy = trip.copy();
        final List<TripSegment> segs = newSegments == null ? new ArrayList<TripSegment>() : new ArrayList<>(newSegments);
        return () -> {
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
        };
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
        if (async) io.execute(() -> exec(w));
        else exec(w);
    }

    private boolean exec(Runnable w) {
        boolean ok = true;
        try {
            w.run();
        } catch (RuntimeException e) {   // SQLiteException e afins: nunca derruba o app, mas FICA registrado (healthy=false)
            Log.w(TAG, "escrita falhou: " + e.getMessage());
            failed = true;
            ok = false;
        }
        version++;
        return ok;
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
            SQLiteDatabase db = getReadableDatabase();   // abre (e calcula readCols no onOpen) ANTES de ler o campo
            final String[] cols = readCols;
            Cursor c = db.query(TripDbSchema.T_TRIPS, cols, where, args, null, null, order);
            try {
                while (c.moveToNext()) out.add(TripDbSchema.fromRow(rowOf(c, cols)));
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
