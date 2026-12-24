package br.os308.shell.vehicle;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import android.database.sqlite.SQLiteOpenHelper;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * {@link TripRepository} sobre SQLite (sem biblioteca extra). Casca fina: DDL, nomes de coluna e mapeamento vêm de
 * {@link TripDbSchema} (testado na JVM); aqui só se executa. NÃO é exercitado em teste JVM (o projeto não tem Robolectric e
 * {@code returnDefaultValues} faria o SQLiteOpenHelper "passar" vazio): validar no aparelho. Escritas em transação, em
 * thread própria (o tick de 1 s não espera o disco); {@link #deleteClosed} é a exceção: roda NA thread do chamador porque
 * a tela da purga precisa do resultado real. WAL + synchronous=FULL (a queda de energia é o fim normal da viagem).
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
    private volatile boolean migrationFailed;   // esta não se cura com uma escrita boa
    /** Último erro de escrita/migração e de leitura (null = nenhum): a UI distingue "vazio" de "ilegível" e "salvo" de "falhou". */
    private volatile String writeError;
    private volatile String readError;
    private volatile String corruption;
    /** Exclusão mútua entre escrita síncrona, escrita da fila e exportação de backup (o backup vê uma transação coerente). */
    private final Object lock = new Object();
    private final Context appCtx;
    private volatile int superseded;
    /** Colunas que a leitura pede: v1 até o PRAGMA provar as aditivas (migração falha/banco só-leitura = lê v1, campos novos = legado). */
    private volatile String[] readCols = TripDbSchema.TRIP_COLS_V1;

    public SqliteTripRepository(Context ctx) {
        this(ctx, TripDbSchema.DB_NAME);
    }

    /** Nome de banco explícito: ensaios de restauração abrem a cópia por esta mesma classe, sem tocar o banco real. */
    public SqliteTripRepository(Context ctx, String dbName) {
        this(ctx, dbName, new Quarantine());
    }

    private SqliteTripRepository(Context ctx, String dbName, Quarantine q) {
        super(ctx.getApplicationContext(), dbName, null, TripDbSchema.VERSION, q);
        appCtx = ctx.getApplicationContext();
        q.owner = this;
    }

    /**
     * Banco corrompido: o tratador PADRÃO do Android APAGA o arquivo e recria vazio (histórico perdido sem aviso). Aqui o arquivo
     * (e -wal/-shm) é só renomeado para {@code <nome>.corrompido-<ms>}: nada é destruído, o app volta a gravar num banco novo e
     * {@link #readError()} diz, enquanto o processo viver, que o histórico anterior está ilegível e onde está guardado.
     */
    private static final class Quarantine implements android.database.DatabaseErrorHandler {
        volatile SqliteTripRepository owner;

        @Override public void onCorruption(SQLiteDatabase db) {
            String path = db.getPath();
            try { db.close(); } catch (RuntimeException ignored) { /* já inutilizável */ }
            String tag = ".corrompido-" + System.currentTimeMillis();
            java.io.File main = new java.io.File(path);
            boolean moved = main.renameTo(new java.io.File(path + tag));
            for (String sfx : new String[] {"-wal", "-shm", "-journal"}) {
                java.io.File sc = new java.io.File(path + sfx);
                if (sc.exists() && !sc.renameTo(new java.io.File(path + tag + sfx))) sc.delete();
            }
            Log.e(TAG, "banco corrompido " + (moved ? "guardado como " : "NÃO movido: ") + path + tag);
            if (owner != null) owner.corruption = "banco corrompido; histórico anterior " + (moved ? "guardado em " + main.getName() + tag : "ilegível") ;
        }
    }

    /** Quantos commits de checkpoint antigo foram descartados por já existir o fechamento (diagnóstico/teste). */
    public int supersededCount() { return superseded; }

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
            readCols = addMissingColumns(db);
        } else {
            readCols = TripDbSchema.readableCols(columnsOf(db));
        }
    }

    /** Colunas atuais de {@code trips}; null se o PRAGMA falhar. */
    private static List<String> columnsOf(SQLiteDatabase db) {
        try {
            List<String> have = new ArrayList<>();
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
     * A transação fixa a inspeção e os ALTERs na conexão primária do WAL, inclusive após criar o banco. Em caso de falha,
     * a transação é revertida e a leitura continua usando as colunas que o banco expõe.
     */
    private String[] addMissingColumns(SQLiteDatabase db) {
        try {
            String[] alters;
            db.beginTransaction();
            try {
                List<String> have = columnsOf(db);
                if (have == null || have.isEmpty()) {
                    throw new SQLiteException("esquema de " + TripDbSchema.T_TRIPS + " indisponível");
                }
                alters = TripDbSchema.addMissingColumns(have);
                for (String a : alters) db.execSQL(a);
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
            if (alters.length > 0) {
                Log.i(TAG, "migração aditiva: " + alters.length + " coluna(s) acrescentada(s) em trips");
            }
            return TripDbSchema.TRIP_COLS;
        } catch (RuntimeException e) {
            Log.w(TAG, "migração aditiva falhou: " + e.getMessage());
            writeError = "migração: " + e.getClass().getSimpleName() + ": " + e.getMessage();
            failed = migrationFailed = true;
            return TripDbSchema.readableCols(columnsOf(db));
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

    @Override public String readError() { return corruption != null ? corruption : readError; }

    @Override public String writeError() { return writeError; }

    private Runnable commitTask(final MyTrip trip, final List<TripSegment> newSegments) {
        final MyTrip copy = trip.copy();
        final List<TripSegment> segs = newSegments == null ? new ArrayList<TripSegment>() : new ArrayList<>(newSegments);
        return () -> {
            SQLiteDatabase db = getWritableDatabase();
            db.beginTransaction();
            try {
                // Contrato de ordem (A3/P2-10): o fechamento nunca é sobrescrito por um checkpoint antigo (REPLACE reabriria a viagem).
                // Nenhum caminho legítimo reabre uma linha fechada (resume() só age sobre órfãs abertas).
                if (!copy.closed && isClosedRow(db, copy.id)) {
                    superseded++;
                    Log.w(TAG, "checkpoint descartado: a viagem " + copy.id + " já está fechada");
                    db.setTransactionSuccessful();
                    return;
                }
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

    private static boolean isClosedRow(SQLiteDatabase db, String id) {
        Cursor c = db.rawQuery("SELECT closed FROM " + TripDbSchema.T_TRIPS + " WHERE id=?", new String[] {id});
        try { return c.moveToFirst() && c.getLong(0) == 1L; } finally { c.close(); }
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

    /** Variáveis bind por instrução (teto do SQLite é baixo, 999 na central): 500 é folga segura para o IN da purga. */
    private static final int MAX_SQL_VARS = 500;

    /**
     * Purga do histórico (C29): apaga as viagens FECHADAS de {@code ids} com seus trechos, NA THREAD DO CHAMADOR (a tela
     * chama de thread de fundo; diferente de {@link #delete}/{@link #deleteAll} NADA entra na fila io — o chamador precisa
     * do resultado REAL para avisar). UMA ÚNICA transação: trechos primeiro, depois as viagens com o filtro
     * {@code closed=1} — a viagem EM ANDAMENTO nunca é apagada, mesmo que o id chegue aqui; {@code setTransactionSuccessful}
     * só no fim, então a falha em qualquer ponto faz rollback e NADA sai pela metade. Ids em blocos de até
     * {@value #MAX_SQL_VARS} placeholders, TODOS dentro da mesma transação. Nenhum id nem dado pessoal no log: só a
     * exceção técnica, como nos caminhos existentes.
     */
    @Override
    public TripPurge.Result deleteClosed(final List<String> ids) {
        if (ids == null || ids.isEmpty()) return TripPurge.Result.done(0, 0);   // nem abre transação
        final Set<String> want = new LinkedHashSet<>(ids);   // distintos, ordem preservada (requested = distintos)
        final int n = want.size();
        final List<List<String>> parts = chunks(want);
        int removed = 0;
        String error = null;
        try {
            synchronized (lock) {
                SQLiteDatabase db = getWritableDatabase();
                db.beginTransaction();
                try {
                    for (List<String> part : parts) {
                        db.delete(TripDbSchema.T_SEGS, purgeSegsWhere(part.size()), part.toArray(new String[0]));
                    }
                    for (List<String> part : parts) {
                        removed += db.delete(TripDbSchema.T_TRIPS, "closed=1 AND id IN (" + placeholders(part.size()) + ")",
                                part.toArray(new String[0]));
                    }
                    db.setTransactionSuccessful();   // só no fim: ou sai tudo, ou (rollback) nada
                } finally {
                    db.endTransaction();
                }
            }
        } catch (RuntimeException e) {   // SQLiteException e afins, no padrão do exec(): nunca derruba o app, FICA registrado
            Log.w(TAG, "escrita falhou: " + e.getMessage());
            error = "escrita: " + e.getClass().getSimpleName() + ": " + e.getMessage();
            writeError = error;
            failed = true;
        }
        version++;   // houve tentativa, mesmo falhando (como o exec())
        return error == null ? TripPurge.Result.done(n, removed) : TripPurge.Result.failed(n, error);
    }

    /** Fatia {@code ids} em listas de até {@link #MAX_SQL_VARS} (uma instrução IN por fatia, todas na MESMA transação). */
    private static List<List<String>> chunks(Collection<String> ids) {
        List<List<String>> out = new ArrayList<>();
        List<String> cur = new ArrayList<>();
        for (String id : ids) {
            cur.add(id);
            if (cur.size() == MAX_SQL_VARS) {
                out.add(cur);
                cur = new ArrayList<>();
            }
        }
        if (!cur.isEmpty()) out.add(cur);
        return out;
    }

    /**
     * WHERE dos trechos na purga: só de viagens FECHADAS. Sem o subselect, os trechos da viagem em andamento sairiam
     * mesmo com a viagem ficando (o filtro {@code closed=1} só valia para a tabela de viagens).
     */
    static String purgeSegsWhere(int n) {
        return "trip_id IN (" + placeholders(n) + ") AND trip_id IN (SELECT id FROM " + TripDbSchema.T_TRIPS
                + " WHERE closed=1)";
    }

    /** "?,?,...,?" com n interrogações para o IN. */
    private static String placeholders(int n) {
        StringBuilder b = new StringBuilder(n * 2);
        for (int i = 0; i < n; i++) {
            if (i > 0) b.append(',');
            b.append('?');
        }
        return b.toString();
    }

    private void run(final Runnable w) {
        if (async) io.execute(() -> exec(w));
        else exec(w);
    }

    private boolean exec(Runnable w) {
        boolean ok = true;
        try {
            synchronized (lock) { w.run(); }
            recovered();
        } catch (RuntimeException e) {   // SQLiteException e afins: nunca derruba o app, mas FICA registrado (healthy=false)
            Log.w(TAG, "escrita falhou: " + e.getMessage());
            writeError = "escrita: " + e.getClass().getSimpleName() + ": " + e.getMessage();
            failed = true;
            ok = false;
        }
        version++;
        return ok;
    }

    /** Uma escrita boa encerra o aviso da falha anterior: durante a viagem o gravador reenvia o pendente (o fechamento não é reenviado). */
    private void recovered() {
        if (migrationFailed || !failed) return;
        failed = false;
        writeError = null;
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
            readError = null;
        } catch (RuntimeException e) {   // SQLiteException, IllegalStateException (banco corrompido/ilegível...)
            Log.w(TAG, "leitura falhou: " + e.getMessage());
            readError = "leitura: " + e.getClass().getSimpleName() + ": " + e.getMessage();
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
            readError = null;
        } catch (RuntimeException e) {
            Log.w(TAG, "leitura de trechos falhou: " + e.getMessage());
            readError = "trechos: " + e.getClass().getSimpleName() + ": " + e.getMessage();
        }
        return out;
    }

    @Override public long version() { return version; }

    // ---- backup consistente (P2-10): sem VACUUM INTO nem sqlite3 no API 25

    /** Resultado do backup em campos ({@code trip_*}), pronto para entrar na linha do PREPARE_UPDATE. */
    public Map<String, String> exportBackup(final java.io.File dir, long timeoutMs) {
        final Map<String, String> f = new LinkedHashMap<>();
        final java.util.concurrent.atomic.AtomicBoolean abandoned = new java.util.concurrent.atomic.AtomicBoolean();
        // Na MESMA fila das escritas: tudo o que foi enfileirado antes termina antes (fila drenada); o que chegar depois espera
        // este passo curto. Não há "gate" persistente: cancelar/abortar não congela nada, e a espera é limitada pelo timeout.
        java.util.concurrent.Future<Map<String, String>> fut = io.submit(new java.util.concurrent.Callable<Map<String, String>>() {
            @Override public Map<String, String> call() {
                if (abandoned.get()) return null;
                return exportNow(dir);
            }
        });
        try {
            return fut.get(Math.max(1000L, timeoutMs), java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            abandoned.set(true);
            fut.cancel(false);
            f.put("trip_backup", "timeout");   // NÃO é confirmação
            f.put("trip_queue", "pending");
            return f;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            f.put("trip_backup", "interrupted");
            return f;
        } catch (java.util.concurrent.ExecutionException e) {
            f.put("trip_backup", "failed");
            f.put("trip_err", String.valueOf(e.getCause()));
            return f;
        }
    }

    private Map<String, String> exportNow(java.io.File dir) {
        Map<String, String> f = new LinkedHashMap<>();
        java.io.File dst = null;
        try {
            synchronized (lock) {
                if (dir == null || (!dir.isDirectory() && !dir.mkdirs())) {
                    f.put("trip_backup", "failed");
                    f.put("trip_err", "destino indisponível");
                    return f;
                }
                SQLiteDatabase db;
                boolean ro = false;
                try {
                    db = getWritableDatabase();
                } catch (RuntimeException e) {
                    db = getReadableDatabase();   // somente leitura: ainda dá para copiar o que existe (sem garantia de quiescência)
                    ro = true;
                }
                f.put("trip_queue", "drained");
                f.put("trip_ro", String.valueOf(ro));
                f.put("trip_sqlite", sqliteVersion(db));
                if (!ro) {
                    long[] ck = checkpoint(db);
                    f.put("trip_ckpt_busy", String.valueOf(ck[0]));
                    f.put("trip_ckpt_log", String.valueOf(ck[1]));
                    if (ck[0] != 0) {
                        f.put("trip_backup", "failed");
                        f.put("trip_err", "checkpoint ocupado (busy=" + ck[0] + ")");
                        return f;
                    }
                }
                java.io.File src = new java.io.File(db.getPath());
                java.io.File wal = new java.io.File(src.getPath() + "-wal");
                String stamp = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.ROOT).format(new java.util.Date());
                dst = new java.io.File(dir, "mytrips-" + stamp + ".db");
                // Transação de escrita (EXCLUSIVE = lock de escritor no WAL) durante a cópia: nenhum outro escritor a altera.
                Map<String, String> live;
                if (!ro) db.beginTransaction();
                try {
                    live = counts(db);
                    TripBackup.copyDurable(src, dst);
                    f.put("trip_wal_after", String.valueOf(wal.exists() ? wal.length() : 0L));
                } finally {
                    if (!ro) db.endTransaction();   // sem setTransactionSuccessful = rollback (nada foi escrito)
                }
                f.put("trip_dir", dir.getAbsolutePath());
                f.put("trip_file", dst.getName());
                f.put("trip_bytes", String.valueOf(dst.length()));
                String sha = TripBackup.sha256(dst);
                f.put("trip_sha256", sha);
                // Valida a CÓPIA, aberta somente-leitura: integridade e contagens/IDs iguais às do banco vivo no mesmo instante.
                Map<String, String> cp = verifyCopy(dst);
                f.put("trip_integrity", cp.get("integrity"));
                f.put("trip_n", cp.get("n"));
                f.put("trip_closed", cp.get("closed"));
                f.put("trip_open", cp.get("open"));
                f.put("trip_segs", cp.get("segs"));
                f.put("trip_ids_sha256", cp.get("ids"));
                f.put("trip_content_sha256", cp.get("content"));
                f.put("trip_user_version", cp.get("uv"));
                boolean coherent = live.get("n").equals(cp.get("n")) && live.get("segs").equals(cp.get("segs"))
                        && live.get("ids").equals(cp.get("ids")) && live.get("content").equals(cp.get("content")) && !ro && sha.equals(TripBackup.sha256(dst));
                f.put("trip_coherent", String.valueOf(coherent));
                boolean ok = coherent && "ok".equals(cp.get("integrity"));
                f.put("trip_backup", ok ? "ok" : "failed");
                f.put("trip_created_ms", String.valueOf(System.currentTimeMillis()));
                TripBackup.writeText(new java.io.File(dir, dst.getName() + ".manifest"), TripBackup.manifest(f));
                deleteSidecars(dst);
                prune(dir, 3);
            }
        } catch (Exception e) {   // IOException, RuntimeException: erro visível, nunca "ok"
            Log.w(TAG, "backup falhou: " + e);
            f.put("trip_backup", "failed");
            f.put("trip_err", e.getClass().getSimpleName() + ": " + e.getMessage());
            if (dst != null) deleteSidecars(dst);
        }
        return f;
    }

    private static String sqliteVersion(SQLiteDatabase db) {
        try {
            Cursor c = db.rawQuery("select sqlite_version()", null);
            try { return c.moveToFirst() ? c.getString(0) : "?"; } finally { c.close(); }
        } catch (RuntimeException e) { return "?"; }
    }

    /** PRAGMA wal_checkpoint(TRUNCATE) -> {busy, log, checkpointed}; falha de consulta = busy 1 (não confirmado). */
    private static long[] checkpoint(SQLiteDatabase db) {
        try {
            Cursor c = db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null);
            try {
                if (c.moveToFirst()) return new long[] {c.getLong(0), c.getLong(1), c.getLong(2)};
            } finally { c.close(); }
        } catch (RuntimeException e) {
            Log.w(TAG, "wal_checkpoint falhou: " + e.getMessage());
        }
        return new long[] {1, -1, -1};
    }

    /** Contagens e hash dos IDs (viagens + trechos) do banco aberto. */
    private static Map<String, String> counts(SQLiteDatabase db) {
        Map<String, String> m = new LinkedHashMap<>();
        List<String> ids = new ArrayList<>();
        long closed = 0, open = 0;
        Cursor c = db.rawQuery("SELECT id, closed FROM " + TripDbSchema.T_TRIPS, null);
        try {
            while (c.moveToNext()) { ids.add(c.getString(0)); if (c.getLong(1) == 1L) closed++; else open++; }
        } finally { c.close(); }
        long segs = 0;
        Cursor s = db.rawQuery("SELECT COUNT(*) FROM " + TripDbSchema.T_SEGS, null);
        try { if (s.moveToFirst()) segs = s.getLong(0); } finally { s.close(); }
        m.put("n", String.valueOf(ids.size()));
        m.put("closed", String.valueOf(closed));
        m.put("open", String.valueOf(open));
        m.put("segs", String.valueOf(segs));
        m.put("ids", TripBackup.idsHash(ids));
        m.put("content", contentHash(db));
        return m;
    }

    /** Hash do CONTEÚDO (id, estado, fim, checkpoint, km, litros, preço e cada trecho): contagens iguais com dados diferentes não passam. */
    private static String contentHash(SQLiteDatabase db) {
        List<String> lines = new ArrayList<>();
        Cursor c = db.rawQuery("SELECT id, closed, end_ms, checkpoint_ms, dist_km, obd_fuel_l, moving_ms, stopped_ms, price_per_l FROM "
                + TripDbSchema.T_TRIPS, null);
        try {
            while (c.moveToNext()) {
                StringBuilder b = new StringBuilder("T");
                for (int i = 0; i < 9; i++) b.append('|').append(c.isNull(i) ? "N" : c.getString(i));
                lines.add(b.toString());
            }
        } finally { c.close(); }
        Cursor s = db.rawQuery("SELECT trip_id, idx, start_ms, km, fuel_l, fuel_km FROM " + TripDbSchema.T_SEGS, null);
        try {
            while (s.moveToNext()) {
                StringBuilder b = new StringBuilder("S");
                for (int i = 0; i < 6; i++) b.append('|').append(s.getString(i));
                lines.add(b.toString());
            }
        } finally { s.close(); }
        return TripBackup.idsHash(lines);
    }

    private static Map<String, String> verifyCopy(java.io.File copy) {
        SQLiteDatabase d = SQLiteDatabase.openDatabase(copy.getPath(), null, SQLiteDatabase.OPEN_READONLY);
        try {
            Map<String, String> m = counts(d);
            String ic = "?";
            Cursor c = d.rawQuery("PRAGMA integrity_check", null);
            try { if (c.moveToFirst()) ic = c.getString(0); } finally { c.close(); }
            m.put("integrity", ic);
            m.put("uv", String.valueOf(d.getVersion()));
            return m;
        } finally {
            d.close();
        }
    }

    private static void deleteSidecars(java.io.File db) {
        new java.io.File(db.getPath() + "-wal").delete();
        new java.io.File(db.getPath() + "-shm").delete();
        new java.io.File(db.getPath() + "-journal").delete();
    }

    /** Mantém só os {@code keep} backups mais recentes (nome com data, ordem lexicográfica). */
    private static void prune(java.io.File dir, int keep) {
        String[] names = dir.list();
        if (names == null) return;
        java.util.List<String> dbs = new ArrayList<>();
        for (String n : names) if (n.startsWith("mytrips-") && n.endsWith(".db")) dbs.add(n);
        java.util.Collections.sort(dbs);
        for (int i = 0; i < dbs.size() - keep; i++) {
            new java.io.File(dir, dbs.get(i)).delete();
            new java.io.File(dir, dbs.get(i) + ".manifest").delete();
        }
    }

    /** Pasta de backup no armazenamento do app (sem permissão no API 19+); null se o armazenamento externo não estiver montado. */
    public static java.io.File defaultBackupDir(Context ctx) {
        java.io.File base = ctx.getApplicationContext().getExternalFilesDir(null);
        return base == null ? null : new java.io.File(base, "backup");
    }
}
