package br.os308.shell.vehicle;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Esquema do banco de "Minha viagem" (SQLite, versão em {@code PRAGMA user_version}) e o mapeamento linha &lt;-&gt; {@link MyTrip},
 * sem nenhuma chamada Android: é a parte testável na JVM. O {@link SqliteTripRepository} só executa estes textos.
 *
 * <p>Esquema v1: {@code trips} (uma linha por viagem; aberta = {@code closed=0}, é o checkpoint) e {@code trip_segments}
 * (trechos de ~1 km para o gráfico). Migração futura: incremente {@link #VERSION} e acrescente o ALTER em {@link #upgrade}.
 *
 * <p>TRIP-01 (colunas aditivas, SEM subir {@link #VERSION}): subir {@code user_version} faria o SQLiteOpenHelper da vc 27 lançar
 * onDowngrade e esconder o histórico ao reverter o APK. Em vez disso o repositório, ao abrir, lê {@code PRAGMA table_info} e
 * aplica {@link #addMissingColumns} (ALTER TABLE ADD COLUMN só das ausentes, idempotente, com defaults "legado/desconhecido":
 * {@code fuel_gap_ms=-1}, {@code calc_ver=0}, {@code quality='legado'}). O código antigo lê com lista explícita de colunas
 * (colunas extras são ignoradas) e grava com REPLACE (a linha reescrita volta aos defaults legados, o que é o sentido correto).
 */
public final class TripDbSchema {
    public static final String DB_NAME = "mytrips.db";
    public static final int VERSION = 1;

    public static final String T_TRIPS = "trips", T_SEGS = "trip_segments";

    /** Colunas de {@code trips}, na ordem do DDL. */
    public static final String[] TRIP_COLS_V1 = {
        "id", "start_ms", "end_ms", "closed", "reason", "checkpoint_ms", "last_speed", "dist_km", "moving_ms", "stopped_ms",
        "gap_ms", "obd_fuel_l", "obd_fuel_km", "raise_l", "raise_km", "raise_obd_l", "raise_obd_km", "raise_trip", "price_per_l",
        "price_src", "simulated", "speed_src", "resumes", "origin", "ignition_seen", "no_ign_start"};

    /** Colunas aditivas do TRIP-01 e o fragmento de DDL (tipo + DEFAULT legado/desconhecido), na ordem do ALTER. */
    static final String[][] EXTRA_COLS = {
        {"calc_ver", "INTEGER NOT NULL DEFAULT 0"},
        {"quality", "TEXT NOT NULL DEFAULT 'legado'"},
        {"fuel_known_ms", "INTEGER NOT NULL DEFAULT 0"},
        {"fuel_zero_ms", "INTEGER NOT NULL DEFAULT 0"},
        {"fuel_gap_ms", "INTEGER NOT NULL DEFAULT -1"},
        {"fuel_gap_km", "REAL NOT NULL DEFAULT -1"},
        {"raise_gap_ms", "INTEGER NOT NULL DEFAULT 0"},
        {"raise_gap_km", "REAL NOT NULL DEFAULT 0"},
        {"fuel_method", "TEXT NOT NULL DEFAULT ''"},
        {"fuel_params", "TEXT NOT NULL DEFAULT ''"},
        {"civil_jumps", "INTEGER NOT NULL DEFAULT 0"},
        {"retained_ms", "INTEGER NOT NULL DEFAULT 0"},
        {"retained_km", "REAL NOT NULL DEFAULT 0"},
        {"retained_stopped_ms", "INTEGER NOT NULL DEFAULT 0"},
        // Motor de viagens (CALC 4, 2026-12-10): defaults = "sem esta contabilidade" (priced_* = -1 mantém a fórmula antiga de custo)
        {"engine_ms", "INTEGER NOT NULL DEFAULT 0"},
        {"engine_on", "INTEGER NOT NULL DEFAULT 0"},
        {"start_basis", "TEXT NOT NULL DEFAULT ''"},
        {"priced_l", "REAL NOT NULL DEFAULT -1"},
        {"priced_brl", "REAL NOT NULL DEFAULT -1"},
        {"price_changes", "INTEGER NOT NULL DEFAULT 0"}};

    /**
     * Colunas que a LEITURA pode pedir dadas as que existem em {@code trips}: v1 (piso) + as aditivas presentes, na ordem do
     * esquema. Migração falha ou banco só-leitura: lê só o que há (campos novos = legado/0) em vez de um SELECT inválido que
     * apareceria como histórico vazio. null/vazio (PRAGMA falhou) = só v1.
     */
    public static String[] readableCols(java.util.Collection<String> have) {
        java.util.List<String> out = new java.util.ArrayList<>(java.util.Arrays.asList(TRIP_COLS_V1));
        if (have != null) for (String[] e : EXTRA_COLS) if (have.contains(e[0])) out.add(e[0]);
        return out.toArray(new String[0]);
    }

    /** Todas as colunas de {@code trips} lidas/gravadas hoje (v1 + aditivas). */
    public static final String[] TRIP_COLS = concat(TRIP_COLS_V1, extraNames());

    private static String[] extraNames() {
        String[] n = new String[EXTRA_COLS.length];
        for (int i = 0; i < n.length; i++) n[i] = EXTRA_COLS[i][0];
        return n;
    }

    private static String[] concat(String[] a, String[] b) {
        String[] r = new String[a.length + b.length];
        System.arraycopy(a, 0, r, 0, a.length);
        System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }

    public static final String[] SEG_COLS = {"trip_id", "idx", "start_ms", "km", "fuel_l", "fuel_km"};

    public static final String DDL_TRIPS = "CREATE TABLE trips ("
            + "id TEXT PRIMARY KEY, start_ms INTEGER NOT NULL, end_ms INTEGER NOT NULL DEFAULT 0, closed INTEGER NOT NULL DEFAULT 0, "
            + "reason TEXT, checkpoint_ms INTEGER NOT NULL DEFAULT 0, last_speed REAL NOT NULL DEFAULT 0, dist_km REAL NOT NULL DEFAULT 0, "
            + "moving_ms INTEGER NOT NULL DEFAULT 0, stopped_ms INTEGER NOT NULL DEFAULT 0, gap_ms INTEGER NOT NULL DEFAULT 0, "
            + "obd_fuel_l REAL NOT NULL DEFAULT 0, obd_fuel_km REAL NOT NULL DEFAULT 0, raise_l REAL NOT NULL DEFAULT 0, "
            + "raise_km REAL NOT NULL DEFAULT 0, raise_obd_l REAL NOT NULL DEFAULT 0, raise_obd_km REAL NOT NULL DEFAULT 0, "
            + "raise_trip TEXT NOT NULL DEFAULT '', price_per_l REAL, price_src TEXT NOT NULL DEFAULT '', simulated INTEGER NOT NULL DEFAULT 0, speed_src TEXT, "
            + "resumes INTEGER NOT NULL DEFAULT 0, origin TEXT NOT NULL DEFAULT 'auto', ignition_seen INTEGER NOT NULL DEFAULT 0, "
            + "no_ign_start INTEGER NOT NULL DEFAULT 0" + extraDdl() + ")";
    private static String extraDdl() {
        StringBuilder b = new StringBuilder();
        for (String[] c : EXTRA_COLS) b.append(", ").append(c[0]).append(' ').append(c[1]);
        return b.toString();
    }

    /** DDL v1 original (banco criado pela vc 27 e anteriores): base dos testes de migração. */
    public static final String DDL_TRIPS_V1 = DDL_TRIPS.substring(0, DDL_TRIPS.length() - extraDdl().length() - 1) + ")";

    public static final String DDL_SEGS = "CREATE TABLE trip_segments ("
            + "trip_id TEXT NOT NULL, idx INTEGER NOT NULL, start_ms INTEGER NOT NULL, km REAL NOT NULL, fuel_l REAL NOT NULL, "
            + "fuel_km REAL NOT NULL, PRIMARY KEY (trip_id, idx))";
    public static final String DDL_INDEX = "CREATE INDEX idx_trips_closed_start ON trips (closed, start_ms)";

    private TripDbSchema() { }

    /** Instruções de criação (executar em transação). */
    public static String[] create() { return new String[] {DDL_TRIPS, DDL_SEGS, DDL_INDEX}; }

    /** Instruções para ir de {@code from} até {@link #VERSION}; vazio na v1. */
    public static String[] upgrade(int from) {
        // v1 é a primeira versão: nada a migrar. Futuro: if (from < 2) -> "ALTER TABLE trips ADD COLUMN ..."
        return new String[0];
    }

    /**
     * ALTER TABLE ADD COLUMN apenas das colunas aditivas ausentes em {@code existing} (nomes de {@code PRAGMA table_info(trips)}).
     * Idempotente: com todas presentes devolve vazio. Defaults = legado/desconhecido (linhas antigas nunca viram "completas").
     */
    public static String[] addMissingColumns(java.util.Collection<String> existing) {
        java.util.Set<String> have = new java.util.HashSet<>();
        if (existing != null) for (String e : existing) if (e != null) have.add(e.toLowerCase(java.util.Locale.ROOT));
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String[] c : EXTRA_COLS) {
            if (!have.contains(c[0])) out.add("ALTER TABLE " + T_TRIPS + " ADD COLUMN " + c[0] + " " + c[1]);
        }
        return out.toArray(new String[0]);
    }

    // ---- mapeamento (valores Long, Double, String ou null; booleanos como 0/1)

    public static Map<String, Object> toRow(MyTrip t) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", t.id);
        m.put("start_ms", t.startMs);
        m.put("end_ms", t.endMs);
        m.put("closed", t.closed ? 1L : 0L);
        m.put("reason", t.reason.name());
        m.put("checkpoint_ms", t.checkpointMs);
        m.put("last_speed", t.lastSpeed);
        m.put("dist_km", t.distKm);
        m.put("moving_ms", t.movingMs);
        m.put("stopped_ms", t.stoppedMs);
        m.put("gap_ms", t.gapMs);
        m.put("obd_fuel_l", t.obdFuelL);
        m.put("obd_fuel_km", t.obdFuelKm);
        m.put("raise_l", t.raiseL);
        m.put("raise_km", t.raiseKm);
        m.put("raise_obd_l", t.raiseObdL);
        m.put("raise_obd_km", t.raiseObdKm);
        m.put("raise_trip", t.raiseTrip == null ? "" : t.raiseTrip);
        m.put("price_per_l", t.pricePerL);
        m.put("price_src", t.priceSrc == null ? "" : t.priceSrc);
        m.put("simulated", t.simulated ? 1L : 0L);
        m.put("speed_src", t.speedSrc);
        m.put("resumes", (long) t.resumes);
        m.put("origin", t.origin);
        m.put("ignition_seen", t.ignitionSeen ? 1L : 0L);
        m.put("no_ign_start", t.startedWithoutIgnition ? 1L : 0L);
        m.put("calc_ver", (long) t.calcVersion);
        m.put("quality", t.quality == null ? MyTrip.QUALITY_LEGACY : t.quality);
        m.put("fuel_known_ms", t.fuelKnownMs);
        m.put("fuel_zero_ms", t.fuelZeroMs);
        m.put("fuel_gap_ms", t.fuelGapMs);
        m.put("fuel_gap_km", t.fuelGapKm);
        m.put("raise_gap_ms", t.raiseGapMs);
        m.put("raise_gap_km", t.raiseGapKm);
        m.put("fuel_method", t.fuelMethod == null ? "" : t.fuelMethod);
        m.put("fuel_params", t.fuelParams == null ? "" : t.fuelParams);
        m.put("civil_jumps", (long) t.civilJumps);
        m.put("retained_ms", t.retainedMs);
        m.put("retained_km", t.retainedKm);
        m.put("retained_stopped_ms", t.retainedStoppedMs);
        m.put("engine_ms", t.engineMs);
        m.put("engine_on", t.engineOn ? 1L : 0L);
        m.put("start_basis", t.startBasis == null ? "" : t.startBasis);
        m.put("priced_l", t.pricedL);
        m.put("priced_brl", t.pricedBrl);
        m.put("price_changes", (long) t.priceChanges);
        return m;
    }

    private static long l(Object o) { return o instanceof Number ? ((Number) o).longValue() : 0; }

    private static double d(Object o) { return o instanceof Number ? ((Number) o).doubleValue() : 0; }

    public static MyTrip fromRow(Map<String, Object> m) {
        MyTrip t = new MyTrip();
        t.id = (String) m.get("id");
        t.startMs = l(m.get("start_ms"));
        t.endMs = l(m.get("end_ms"));
        t.closed = l(m.get("closed")) != 0;
        t.reason = MyTrip.CloseReason.of((String) m.get("reason"));
        t.checkpointMs = l(m.get("checkpoint_ms"));
        t.lastSpeed = d(m.get("last_speed"));
        t.distKm = d(m.get("dist_km"));
        t.movingMs = l(m.get("moving_ms"));
        t.stoppedMs = l(m.get("stopped_ms"));
        t.gapMs = l(m.get("gap_ms"));
        t.obdFuelL = d(m.get("obd_fuel_l"));
        t.obdFuelKm = d(m.get("obd_fuel_km"));
        t.raiseL = d(m.get("raise_l"));
        t.raiseKm = d(m.get("raise_km"));
        t.raiseObdL = d(m.get("raise_obd_l"));
        t.raiseObdKm = d(m.get("raise_obd_km"));
        String rt = (String) m.get("raise_trip");
        t.raiseTrip = rt == null ? "" : rt;
        Object p = m.get("price_per_l");
        t.pricePerL = p instanceof Number ? Double.valueOf(((Number) p).doubleValue()) : null;
        String ps = (String) m.get("price_src");
        t.priceSrc = ps == null ? "" : ps;
        t.simulated = l(m.get("simulated")) != 0;
        String ss = (String) m.get("speed_src");
        t.speedSrc = ss == null ? TripHistory.SRC_OTHER : ss;
        t.resumes = (int) l(m.get("resumes"));
        String o = (String) m.get("origin");
        t.origin = o == null ? MyTrip.ORIGIN_AUTO : o;
        t.ignitionSeen = l(m.get("ignition_seen")) != 0;
        t.startedWithoutIgnition = l(m.get("no_ign_start")) != 0;
        // aditivas (TRIP-01): linha de banco v1 (colunas ausentes/nulas) = legado/desconhecido, nunca "completo"
        t.calcVersion = (int) l(m.get("calc_ver"));
        String q = (String) m.get("quality");
        t.quality = q == null || q.isEmpty() ? MyTrip.QUALITY_LEGACY : q;
        t.fuelKnownMs = l(m.get("fuel_known_ms"));
        t.fuelZeroMs = l(m.get("fuel_zero_ms"));
        t.fuelGapMs = m.get("fuel_gap_ms") instanceof Number ? l(m.get("fuel_gap_ms")) : -1;
        t.fuelGapKm = m.get("fuel_gap_km") instanceof Number ? d(m.get("fuel_gap_km")) : -1;
        t.raiseGapMs = l(m.get("raise_gap_ms"));
        t.raiseGapKm = d(m.get("raise_gap_km"));
        String fm = (String) m.get("fuel_method");
        t.fuelMethod = fm == null ? "" : fm;
        String fp = (String) m.get("fuel_params");
        t.fuelParams = fp == null ? "" : fp;
        t.civilJumps = (int) l(m.get("civil_jumps"));
        t.retainedMs = l(m.get("retained_ms"));
        t.retainedKm = d(m.get("retained_km"));
        t.retainedStoppedMs = l(m.get("retained_stopped_ms"));
        // CALC 4: coluna ausente/nula = sem a contabilidade (pricedL -1), nunca 0 (0 seria "viagem v4 sem litros com preço")
        t.engineMs = l(m.get("engine_ms"));
        t.engineOn = l(m.get("engine_on")) != 0;
        String sb = (String) m.get("start_basis");
        t.startBasis = sb == null ? "" : sb;
        t.pricedL = m.get("priced_l") instanceof Number ? d(m.get("priced_l")) : -1;
        t.pricedBrl = m.get("priced_brl") instanceof Number ? d(m.get("priced_brl")) : -1;
        t.priceChanges = (int) l(m.get("price_changes"));
        return t;
    }

    public static Map<String, Object> segToRow(String tripId, TripSegment s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("trip_id", tripId);
        m.put("idx", (long) s.idx);
        m.put("start_ms", s.startMs);
        m.put("km", s.km);
        m.put("fuel_l", s.fuelL);
        m.put("fuel_km", s.fuelKm);
        return m;
    }

    public static TripSegment segFromRow(Map<String, Object> m) {
        return new TripSegment((int) l(m.get("idx")), l(m.get("start_ms")), d(m.get("km")), d(m.get("fuel_l")), d(m.get("fuel_km")));
    }
}
