package br.os308.shell.visual;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.os.Build;
import android.os.SystemClock;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import br.os308.shell.vehicle.MyTrip;
import br.os308.shell.vehicle.MyTripRecorder;
import br.os308.shell.vehicle.MyTripService;
import br.os308.shell.vehicle.SqliteTripRepository;
import br.os308.shell.vehicle.TripDbSchema;
import br.os308.shell.vehicle.TripHistory;
import br.os308.shell.vehicle.TripSegment;
import br.os308.shell.widget.TripPresenter;

/** Seeds the production screens from disposable data, only inside the guarded Eval visual runner. */
final class VisualTripFixture {
    private static final String TARGET = "br.os308.shell.eval";
    private static final String DIRECTORY = "v4_visual_trip_SIMULADO";
    private static final String DB_NAME = "fixture.db";
    private static final long EPOCH = 1_780_310_400_000L;
    private static final long MINUTE = 60_000L;
    private static final long DAY = 24L * 60 * MINUTE;
    private static final String COMPLETE = "SIMULADO-completa";
    private static final String PARTIAL = "SIMULADO-parcial";
    private static final String LEGACY = "SIMULADO-legado";
    private static SqliteTripRepository installedDb;

    private VisualTripFixture() { }

    /** Install before the first MainActivity, so BoardFeed never attaches the user's trip database. */
    static String prepare(Context context, String id) throws Exception {
        State state = State.forCase(id);
        if (state == null) return null;
        assertTarget(context);
        MyTripService service = MyTripService.get();
        synchronized (service) {
            Field repository = serviceField("repo");
            Field recorder = serviceField("rec");
            Field persistent = serviceField("persistent");
            check(!service.ready() && !serviceField("attaching").getBoolean(service) && service.repo() == null,
                    "o serviço de viagens já foi inicializado; inicie a instrumentação em processo novo");
            File dir = directory(context);
            check(dir.mkdir(), "cache de viagem ocupado; execute case=cleanup antes de semear");
            try {
                String path = new File(dir, DB_NAME).getAbsolutePath();
                // Start with an on-disk lab schema. Compatibility of Android's first open / migration is an independent gate.
                try (SQLiteDatabase sql = SQLiteDatabase.openOrCreateDatabase(path, null)) {
                    for (String ddl : TripDbSchema.create()) sql.execSQL(ddl);
                    sql.setVersion(TripDbSchema.VERSION);
                }
                SqliteTripRepository db = new SqliteTripRepository(context, path);
                installedDb = db;
                db.probe();
                List<String> history = seed(db, state);
                VisualTripRepository lab = new VisualTripRepository(db, history);
                MyTripRecorder rec = new MyTripRecorder(lab);
                if (state == State.COMPLETE || state == State.PARTIAL) {
                    resumeFixture(db, rec, state == State.PARTIAL);
                } else if (state.r2) {
                    resumeR2(db, rec, state);
                }
                if (state == State.ERROR) injectErrors(db, path);
                String evidence = verifyData(db, lab, rec, state);
                repository.set(service, lab);
                persistent.setBoolean(service, true);
                recorder.set(service, rec);
                return "fixture MyTrip SIMULADO " + state.name() + ": " + evidence;
            } catch (Exception | Error failure) {
                try {
                    cleanup(context);
                } catch (Exception cleanupFailure) {
                    failure.addSuppressed(cleanupFailure);
                }
                throw failure;
            }
        }
    }

    static String verify(Context context) throws Exception {
        StringBuilder evidence = new StringBuilder();
        for (String id : Arrays.asList("UI-01", "UI-05", "UI-06", "UI-12", "trip-empty", "UI-17")) {
            try {
                evidence.append(id).append(' ').append(prepare(context, id)).append('\n');
            } finally {
                cleanup(context);
            }
            check(!directory(context).exists() && !MyTripService.get().ready() && MyTripService.get().repo() == null,
                    "cleanup deixou arquivo ou serviço de fixture instalado");
        }
        cleanup(context);
        return evidence.append("cleanup removido e idempotente").toString();
    }

    static void cleanup(Context context) throws Exception {
        assertTarget(context);
        MyTripService service = MyTripService.get();
        synchronized (service) {
            if (service.repo() instanceof VisualTripRepository) {
                serviceField("rec").set(service, null);
                serviceField("repo").set(service, null);
                serviceField("persistent").setBoolean(service, false);
            }
            if (installedDb != null) {
                installedDb.close();
                installedDb = null;
            }
            File dir = directory(context);
            if (!dir.exists()) return;
            File[] files = dir.listFiles();
            check(files != null, "cache de viagem inacessível");
            for (File file : files) {
                String name = file.getName();
                check(file.isFile() && (DB_NAME.equals(name) || name.equals(DB_NAME + "-journal")
                                || name.equals(DB_NAME + "-wal") || name.equals(DB_NAME + "-shm")),
                        "arquivo inesperado em cache de viagem: " + name);
            }
            for (File file : files) check(file.delete() || !file.exists(), "não removeu " + file.getName());
            check(dir.delete(), "não removeu o cache de viagem");
        }
    }

    private static void assertTarget(Context context) {
        check(TARGET.equals(context.getPackageName()) && Build.VERSION.SDK_INT == 25,
                "fixture MyTrip exige Eval em API 25 e guardas do runner de laboratório");
    }

    private static File directory(Context context) throws IOException {
        File cache = context.getCacheDir().getCanonicalFile();
        File dir = new File(cache, DIRECTORY);
        check(dir.equals(dir.getCanonicalFile()), "cache de viagem redirecionado");
        return dir;
    }

    private static Field serviceField(String name) throws NoSuchFieldException {
        // Keep the fixture seam entirely in the test APK. There is no test hook in the application.
        Field field = MyTripService.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static List<String> seed(SqliteTripRepository db, State state) {
        if (state == State.HISTORY) {
            commit(db, modern(COMPLETE, EPOCH - DAY, false));
            commit(db, modern(PARTIAL, EPOCH - 2 * DAY, true));
        }
        if (state == State.HISTORY || state == State.LEGACY) {
            MyTrip legacy = base(LEGACY, EPOCH - 3 * DAY, 8 * MINUTE, 4.5);
            legacy.origin = MyTrip.ORIGIN_MIGRATED;
            legacy.reason = MyTrip.CloseReason.LEGACY;
            legacy.movingMs = -1;
            legacy.stoppedMs = -1;
            legacy.gapMs = -1;
            commit(db, legacy);
        }
        if (state == State.HISTORY) return Arrays.asList(COMPLETE, PARTIAL, LEGACY);
        if (state == State.LEGACY) return Collections.singletonList(LEGACY);
        return Collections.emptyList();
    }

    private static void resumeFixture(SqliteTripRepository db, MyTripRecorder rec, boolean partial) {
        MyTrip active = modern(partial ? PARTIAL : COMPLETE, EPOCH, partial);
        active.closed = false;
        active.endMs = 0;
        active.reason = MyTrip.CloseReason.NONE;
        active.lastSpeed = 36;
        commit(db, active);
        rec.setPrice(active.pricePerL, active.priceSrc);
        rec.loadOrphans(db.listOpen());
        // No artificial clock jump or live driving is required. The normal resume path reads the
        // synthetic checkpoint at its exact civil timestamp. Later simulated ticks do not integrate.
        rec.feed(active.checkpointMs, SystemClock.elapsedRealtime(), active.lastSpeed, false, null,
                0, 0, 0, 0, 0, null, active.speedSrc);
    }

    /** R2: viagem ABERTA sintética com km/litros escolhidos (12 km; litros a 9,5 / 10,1 / 11,1 L/100 km: vs. semana simulada de 10,06 L/100 km = MELHOR / NA REFERÊNCIA (-0,4%) / PIOR) ou só marcha lenta (0 km). */
    private static void resumeR2(SqliteTripRepository db, MyTripRecorder rec, State state) {
        MyTrip active = modern(COMPLETE, EPOCH, false);
        active.closed = false;
        active.endMs = 0;
        active.reason = MyTrip.CloseReason.NONE;
        active.engineMs = 20 * MINUTE;      // motor ligado comprovado: sem isto o ECO fica em "aguardando dados"
        active.priceSrc = "usuario";        // preço definido (não "padrao"): a Home só mostra o gasto com preço do usuário
        if (state == State.R2_IDLE) {
            active.distKm = 0;
            active.obdFuelKm = 0;
            active.obdFuelL = 0.18;
            active.movingMs = 0;
            active.stoppedMs = 20 * MINUTE;
            // lastSpeed > 5 km/h só serve ao gate de retomada de órfã (canResume); a viagem continua com 0 km (marcha lenta)
            active.lastSpeed = 36;
        } else {
            active.obdFuelL = 12.0 * state.l100 / 100.0;
            active.lastSpeed = 36;
        }
        active.pricedL = active.obdFuelL;                  // litros com preço: sem isto o gasto/preço da Home ficam "—"
        active.pricedBrl = active.obdFuelL * active.pricePerL;
        commit(db, active);
        rec.setPrice(active.pricePerL, active.priceSrc);
        rec.loadOrphans(db.listOpen());
        rec.feed(active.checkpointMs, SystemClock.elapsedRealtime(), active.lastSpeed, false, null,
                0, 0, 0, 0, 0, null, active.speedSrc);
    }

    private static MyTrip modern(String id, long start, boolean partial) {
        MyTrip t = base(id, start, 20 * MINUTE, 12);
        t.calcVersion = MyTrip.CALC_VERSION;
        t.quality = MyTrip.QUALITY_V2;
        t.movingMs = 18 * MINUTE;
        t.stoppedMs = 2 * MINUTE;
        t.obdFuelKm = partial ? 6 : 12;
        t.obdFuelL = partial ? 0.75 : 1.2;
        t.fuelKnownMs = partial ? 10 * MINUTE : 20 * MINUTE;
        t.fuelGapMs = partial ? 10 * MINUTE : 0;
        t.fuelGapKm = partial ? 6 : 0;
        t.fuelMethod = "maf";
        t.fuelParams = "SIMULADO";
        t.pricePerL = 6.0;
        t.priceSrc = "padrao";
        if (partial) {
            t.retainedKm = 1.2;
            t.retainedMs = 3 * MINUTE;
        }
        return t;
    }

    private static MyTrip base(String id, long start, long duration, double km) {
        MyTrip t = new MyTrip();
        t.id = id;
        t.startMs = start;
        t.endMs = start + duration;
        t.checkpointMs = t.endMs;
        t.closed = true;
        t.reason = MyTrip.CloseReason.MANUAL;
        t.simulated = true;
        t.distKm = km;
        t.speedSrc = TripHistory.SRC_OBD;
        return t;
    }

    private static void commit(SqliteTripRepository db, MyTrip t) {
        List<TripSegment> segments = Collections.singletonList(
                new TripSegment(0, t.startMs, t.distKm, t.obdFuelL, t.obdFuelKm));
        check(db.commit(t, segments), "não semeou " + t.id + ": " + db.writeError());
    }

    private static void injectErrors(SqliteTripRepository db, String path) {
        commit(db, modern(COMPLETE, EPOCH - DAY, false));
        try (SQLiteDatabase sql = SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READWRITE)) {
            sql.execSQL("CREATE TRIGGER visual_bloquear BEFORE INSERT ON trips "
                    + "BEGIN SELECT RAISE(ABORT, 'SIMULADO: gravação bloqueada'); END");
        }
        MyTrip refused = modern(PARTIAL, EPOCH, true);
        List<TripSegment> refusedSegments = Collections.singletonList(
                new TripSegment(0, refused.startMs, 1, 0.125, 1));
        check(!db.commit(refused, refusedSegments) && db.writeError() != null && !db.healthy(),
                "erro SQLite de escrita precisa recusar commit e marcar indisponibilidade");
        check(db.get(COMPLETE) != null && db.get(PARTIAL) == null && db.segments(PARTIAL).isEmpty()
                        && db.readError() == null,
                "erro de escrita deve preservar a linha anterior e recusar a nova viagem e seus trechos");
        try (SQLiteDatabase sql = SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READWRITE)) {
            sql.execSQL("ALTER TABLE trips RENAME TO trips_SIMULADO_ilegivel");
        }
        check(db.listClosed().isEmpty() && db.readError() != null, "erro SQLite de leitura precisa aparecer com lista vazia");
    }

    private static String verifyData(SqliteTripRepository db, VisualTripRepository lab, MyTripRecorder rec, State state) {
        if (state == State.ERROR) {
            check(lab.listClosed().isEmpty() && lab.readError() != null && lab.writeError() != null && !lab.healthy(),
                    "fixture de erro precisa expor falhas de leitura e gravação");
            return "lista vazia com readError e writeError de SQLite";
        }
        check(db.listClosed().isEmpty() && db.readError() == null,
                "histórico de produção deve excluir todos os registros simulados");
        List<MyTrip> rows = lab.listClosed();
        check(lab.readError() == null && lab.writeError() == null,
                "fixture saudável tem erro de SQLite: leitura=" + lab.readError() + ", gravação=" + lab.writeError());
        switch (state) {
            case COMPLETE:
                check(rows.isEmpty(), "a fixture atual não deve listar a viagem em andamento");
                return verifyModern(rec.current(), false);
            case PARTIAL:
                check(rows.isEmpty(), "a fixture atual não deve listar a viagem em andamento");
                return verifyModern(rec.current(), true);
            case HISTORY:
                check(rows.size() == 3, "histórico deve ter 3 viagens fechadas");
                return verifyModern(rows.get(0), false) + "; " + verifyModern(rows.get(1), true)
                        + "; " + verifyLegacy(rows.get(2));
            case LEGACY:
                check(rows.size() == 1, "histórico legado deve ter uma viagem fechada");
                return verifyLegacy(rows.get(0));
            case R2_FULL: case R2_PLUS: case R2_NORMAL: case R2_ALTO: case R2_IDLE:
                check(rows.isEmpty() && rec.current() != null && rec.current().simulated, "viagem R2 aberta SIMULADA ausente");
                return "R2 " + state.name() + " " + TripPresenter.myTrip(rec.current()).summary();
            case EMPTY:
                check(rows.isEmpty() && rec.current() == null && TripPresenter.avgText(null).equals("—"),
                        "estado vazio deve manter viagem e média ausentes");
                return "nenhuma viagem, média — e nenhum erro";
            default:
                throw new IllegalStateException("estado MyTrip desconhecido " + state);
        }
    }

    private static String verifyModern(MyTrip t, boolean partial) {
        String id = partial ? PARTIAL : COMPLETE;
        check(t != null && t.simulated && id.equals(t.id), "viagem moderna esperada ausente: " + id);
        TripPresenter.MyTripView view = TripPresenter.myTrip(t);
        check("12,0 km".equals(view.distance) && "20 min".equals(view.duration) && view.estimated && view.partial == partial,
                "distância, duração ou qualidade divergente: " + view.summary());
        if (partial) {
            check("8,0~*".equals(view.avg) && "0,75*".equals(view.liters) && "Parcial".equals(view.coverageState)
                            && view.coverage.startsWith("cobertura 50% da distância · 50% do tempo")
                            && "+1,2 km retidos (estimado)".equals(view.retention) && t.cost() == null,
                    "viagem parcial deve usar somente trecho coberto, informar retenção e omitir custo");
        } else {
            check("10,0~".equals(view.avg) && "1,20".equals(view.liters) && "Completa".equals(view.coverageState)
                            && view.retention.isEmpty() && t.cost() != null && Math.abs(t.cost() - 7.2) < 0.001,
                    "viagem completa deve permanecer estimada e ter custo de R$ 7,20");
        }
        return view.summary() + " · " + view.coverageState + (t.cost() == null ? " · custo ausente" : " · R$ 7,20");
    }

    private static String verifyLegacy(MyTrip t) {
        check(t.closed && t.simulated && LEGACY.equals(t.id) && MyTrip.ORIGIN_MIGRATED.equals(t.origin)
                        && t.fuelGapMs == -1 && t.fuelGapKm == -1,
                "legado deve preservar origem migrada e lacunas desconhecidas");
        TripPresenter.MyTripView view = TripPresenter.myTrip(t);
        check(view.legacy && "—".equals(view.avg) && "—".equals(view.liters) && view.avgUnit.isEmpty()
                        && "Desconhecida (legado)".equals(view.coverageState) && t.cost() == null,
                "legado deve manter média, litros e custo ausentes");
        return "legado migrado · média — · custo ausente";
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }

    private enum State {
        COMPLETE, PARTIAL, HISTORY, LEGACY, EMPTY, ERROR,
        R2_FULL(10.0), R2_PLUS(9.5), R2_NORMAL(10.1), R2_ALTO(11.1), R2_IDLE(0);

        final double l100;
        final boolean r2;

        State() { this(-1); }

        State(double l100) { this.l100 = l100; this.r2 = l100 >= 0; }

        static State forCase(String id) {
            if (id == null) return null;
            switch (id) {
                case "UI-01": case "UI-02": case "UI-03": case "UI-04": return COMPLETE;
                case "UI-06": case "UI-09": case "UI-10": case "UI-11": return PARTIAL;
                case "UI-05": return HISTORY;
                case "UI-12": return LEGACY;
                case "trip-empty": return EMPTY;
                case "r2-full": return R2_FULL;
                case "r2-plus": return R2_PLUS;
                case "r2-normal": return R2_NORMAL;
                case "r2-alto": return R2_ALTO;
                case "r2-idle": return R2_IDLE;
                case "UI-17": return ERROR;
                default: return null;
            }
        }
    }
}
