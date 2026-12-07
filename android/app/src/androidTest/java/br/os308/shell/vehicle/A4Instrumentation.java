package br.os308.shell.vehicle;

import android.app.Instrumentation;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.os.Bundle;
import android.os.Process;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * P2-10: ensaio de armazenamento em SQLite REAL (API 25), sem dependências AndroidX. Roda no uid do app (por isso lê/grava o
 * banco direto, sem run-as/cp). Cada fase é um processo novo: {@code am instrument -w -e phase <fase> pkg.test/<esta classe>}.
 * Saída: linhas {@code PASS/FAIL/INFO} no {@code stream}; resultCode 0 só se não houve FAIL. DADOS SINTÉTICOS.
 */
public class A4Instrumentation extends Instrumentation {
    /** Banco de ENSAIO: nunca o banco real (mytrips.db). */
    static final String LAB_DB = "a4_lab.db";
    private Bundle args;
    private final StringBuilder out = new StringBuilder();
    private final AtomicInteger fails = new AtomicInteger();
    private Context ctx;

    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        args = arguments == null ? new Bundle() : arguments;
        start();
    }

    @Override public void onStart() {
        super.onStart();
        ctx = getTargetContext();
        String phase = args.getString("phase", "info");
        try {
            run(phase);
        } catch (Throwable t) {
            fail("fase " + phase + " lançou " + t);
            java.io.StringWriter sw = new java.io.StringWriter();
            t.printStackTrace(new java.io.PrintWriter(sw));
            out.append(sw.toString().length() > 1500 ? sw.toString().substring(0, 1500) : sw.toString());
        }
        Bundle b = new Bundle();
        b.putString(Instrumentation.REPORT_KEY_STREAMRESULT, "\nA4[" + phase + "] fails=" + fails.get() + "\n" + out);
        finish(fails.get() == 0 ? 0 : 1, b);
    }

    // ---- util
    private void info(String s) { out.append("INFO  ").append(s).append('\n'); }
    private void pass(String s) { out.append("PASS  ").append(s).append('\n'); }
    private void fail(String s) { fails.incrementAndGet(); out.append("FAIL  ").append(s).append('\n'); }
    private void check(boolean ok, String what) { if (ok) pass(what); else fail(what); }
    private void eq(Object exp, Object act, String what) {
        if (String.valueOf(exp).equals(String.valueOf(act))) pass(what + " = " + act); else fail(what + ": esperado " + exp + " obtido " + act);
    }

    private File db(String name) { return ctx.getDatabasePath(name); }
    private File expectFile() { return new File(ctx.getFilesDir(), "a4_expect.txt"); }

    private void wipe(String name) {
        File f = db(name);
        new File(f.getPath() + "-wal").delete();
        new File(f.getPath() + "-shm").delete();
        new File(f.getPath() + "-journal").delete();
        f.delete();
    }

    private void saveExpect(Map<String, String> m) throws Exception {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : m.entrySet()) b.append(e.getKey()).append('=').append(e.getValue()).append('\n');
        try (FileOutputStream o = new FileOutputStream(expectFile())) { o.write(b.toString().getBytes(StandardCharsets.UTF_8)); }
    }

    private Map<String, String> loadExpect() throws Exception {
        Map<String, String> m = new LinkedHashMap<>();
        try (BufferedReader r = new BufferedReader(new FileReader(expectFile()))) {
            String l;
            while ((l = r.readLine()) != null) { int i = l.indexOf('='); if (i > 0) m.put(l.substring(0, i), l.substring(i + 1)); }
        }
        return m;
    }

    private String asset(String n) throws Exception {
        try (InputStream in = getContext().getAssets().open(n); BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            StringBuilder b = new StringBuilder();
            String l;
            while ((l = r.readLine()) != null) b.append(l).append('\n');
            return b.toString();
        }
    }

    /** Banco "como a vc 27 o cria": SQLiteOpenHelper v1 + WAL, DDL literal extraído do commit 1f1526e (assets/vc27_schema.sql). */
    private final class Vc27Helper extends SQLiteOpenHelper {
        private final String[] ddl;
        Vc27Helper(String name, String[] ddl) { super(ctx, name, null, 1); this.ddl = ddl; }
        @Override public void onConfigure(SQLiteDatabase d) { super.onConfigure(d); d.enableWriteAheadLogging(); }
        @Override public void onCreate(SQLiteDatabase d) { for (String s : ddl) d.execSQL(s); }
        @Override public void onUpgrade(SQLiteDatabase d, int o, int n) { }
    }

    private void trip(SQLiteDatabase d, String id, long start, long end, int closed, String reason, long ckpt, double speed,
                      double km, Double price, String priceSrc, int sim, String speedSrc, String origin) {
        ContentValues v = new ContentValues();
        v.put("id", id); v.put("start_ms", start); v.put("end_ms", end); v.put("closed", closed); v.put("reason", reason);
        v.put("checkpoint_ms", ckpt); v.put("last_speed", speed); v.put("dist_km", km); v.put("moving_ms", 600000L);
        v.put("stopped_ms", 120000L); v.put("gap_ms", 0L); v.put("obd_fuel_l", km / 12.0); v.put("obd_fuel_km", km);
        v.put("raise_l", 0.0); v.put("raise_km", 0.0); v.put("raise_obd_l", 0.0); v.put("raise_obd_km", 0.0);
        v.put("raise_trip", ""); if (price == null) v.putNull("price_per_l"); else v.put("price_per_l", price);
        v.put("price_src", priceSrc); v.put("simulated", sim); if (speedSrc == null) v.putNull("speed_src"); else v.put("speed_src", speedSrc);
        v.put("resumes", 0); v.put("origin", origin); v.put("ignition_seen", 1); v.put("no_ign_start", 0);
        if (d.insertOrThrow("trips", null, v) < 0) throw new IllegalStateException("insert " + id);
    }

    private void seg(SQLiteDatabase d, String id, int idx, long start, double km) {
        ContentValues v = new ContentValues();
        v.put("trip_id", id); v.put("idx", idx); v.put("start_ms", start); v.put("km", km); v.put("fuel_l", km / 12.0); v.put("fuel_km", km);
        d.insertOrThrow("trip_segments", null, v);
    }

    // ---- leitura crua (verdade do arquivo, independente do repositório)
    private Map<String, String> raw(File f) throws Exception {
        Map<String, String> m = new LinkedHashMap<>();
        SQLiteDatabase d = SQLiteDatabase.openDatabase(f.getPath(), null, SQLiteDatabase.OPEN_READONLY);
        try {
            List<String> ids = new ArrayList<>();
            StringBuilder rows = new StringBuilder();
            Cursor c = d.rawQuery("SELECT id, closed, simulated FROM trips ORDER BY id", null);
            long closed = 0, open = 0, sim = 0;
            try {
                while (c.moveToNext()) {
                    ids.add(c.getString(0));
                    if (c.getLong(1) == 1) closed++; else open++;
                    if (c.getLong(2) == 1) sim++;
                }
            } finally { c.close(); }
            m.put("n", String.valueOf(ids.size())); m.put("closed", String.valueOf(closed)); m.put("open", String.valueOf(open));
            m.put("sim", String.valueOf(sim)); m.put("ids", idsHash(ids));
            Cursor s = d.rawQuery("SELECT COUNT(*), COALESCE(SUM(km),0) FROM trip_segments", null);
            try { s.moveToFirst(); m.put("segs", String.valueOf(s.getLong(0))); m.put("segkm", String.format(java.util.Locale.ROOT, "%.3f", s.getDouble(1))); } finally { s.close(); }
            m.put("uv", String.valueOf(d.getVersion()));
            m.put("cols", String.valueOf(columns(d).size()));
        } finally { d.close(); }
        return m;
    }

    private List<String> columns(SQLiteDatabase d) {
        List<String> l = new ArrayList<>();
        Cursor c = d.rawQuery("PRAGMA table_info(trips)", null);
        try { while (c.moveToNext()) l.add(c.getString(c.getColumnIndex("name"))); } finally { c.close(); }
        return l;
    }

    /** Linha crua de uma viagem: colunas pedidas, "col=valor;..." */
    private String rowOf(File f, String id, String... cols) {
        SQLiteDatabase d = SQLiteDatabase.openDatabase(f.getPath(), null, SQLiteDatabase.OPEN_READONLY);
        try {
            StringBuilder q = new StringBuilder("SELECT ");
            for (int i = 0; i < cols.length; i++) q.append(i > 0 ? "," : "").append(cols[i]);
            q.append(" FROM trips WHERE id=?");
            Cursor c = d.rawQuery(q.toString(), new String[] {id});
            try {
                if (!c.moveToFirst()) return "(ausente)";
                StringBuilder b = new StringBuilder();
                for (int i = 0; i < cols.length; i++) b.append(i > 0 ? ";" : "").append(cols[i]).append('=').append(c.isNull(i) ? "NULL" : c.getString(i));
                return b.toString();
            } finally { c.close(); }
        } catch (RuntimeException e) {
            return "(erro " + e.getMessage() + ")";
        } finally { d.close(); }
    }

    /** PRAGMA integrity_check numa CÓPIA do arquivo (+ -wal se houver): nunca no banco vivo. */
    private String integrityOfCopy(File f) throws Exception {
        File cp = new File(ctx.getCacheDir(), "a4_integrity_copy.db");
        for (String sfx : new String[] {"", "-wal", "-shm"}) new File(cp.getPath() + sfx).delete();
        copyFile(f, cp);
        File wal = new File(f.getPath() + "-wal");
        if (wal.exists() && wal.length() > 0) copyFile(wal, new File(cp.getPath() + "-wal"));
        SQLiteDatabase d = SQLiteDatabase.openDatabase(cp.getPath(), null, SQLiteDatabase.OPEN_READWRITE);
        try {
            Cursor c = d.rawQuery("PRAGMA integrity_check", null);
            try { return c.moveToFirst() ? c.getString(0) : "?"; } finally { c.close(); }
        } finally {
            d.close();
            for (String sfx : new String[] {"", "-wal", "-shm"}) new File(cp.getPath() + sfx).delete();
        }
    }

    // Cópias locais (a fase vc27 roda contra o APK da vc 27, que NÃO tem TripBackup)
    private static void copyFile(File a, File b) throws Exception {
        try (java.io.FileInputStream in = new java.io.FileInputStream(a); FileOutputStream o = new FileOutputStream(b)) {
            byte[] buf = new byte[16384]; int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            o.getFD().sync();
        }
    }

    private static String idsHash(List<String> ids) throws Exception {
        List<String> s = new ArrayList<>(ids);
        java.util.Collections.sort(s);
        java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
        for (String id : s) { md.update(id.getBytes(StandardCharsets.UTF_8)); md.update((byte) 10); }
        StringBuilder b = new StringBuilder();
        for (byte x : md.digest()) b.append(String.format("%02x", x));
        return b.toString();
    }

    private String pkgInfo() {
        try {
            android.content.pm.PackageInfo p = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            return ctx.getPackageName() + " versionName=" + p.versionName + " versionCode=" + p.versionCode;
        } catch (Exception e) { return "?"; }
    }

    private static boolean isEmulator() {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            return "1".equals(String.valueOf(sp.getMethod("get", String.class).invoke(null, "ro.kernel.qemu")));
        } catch (Exception e) { return false; }
    }

    // ---- fases
    private void run(String phase) throws Exception {
        if (!isEmulator()) { fail("RECUSADO: não é emulador (ro.kernel.qemu != 1); este ensaio apaga/recria bancos de laboratório"); return; }
        info("pacote alvo: " + pkgInfo());
        info("android sdk=" + android.os.Build.VERSION.SDK_INT + " qemu=" + System.getProperty("ro.kernel.qemu") + " pid=" + Process.myPid());
        switch (phase) {
            case "seed": seed(); break;
            case "upgrade": upgrade(); break;
            case "check": check(); break;
            case "fail_modes": failModes(); break;
            case "crash_begin": crashBegin(); break;
            case "crash_check": crashCheck(); break;
            case "backup": backup(); break;
            case "restore": restore(); break;
            case "gate": gate(); break;
            case "boot_mark": bootMark(); break;
            case "boot_check": bootCheck(); break;
            case "vc27": vc27(); break;
            case "v4legacy": v4Legacy(); break;
            default: info("fase desconhecida");
        }
    }

    private String legacyBroadcast(String action) throws InterruptedException {
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        String[] response = {null};
        android.content.Intent intent = new android.content.Intent("br.os308.shell.action." + action)
                .setClassName(ctx.getPackageName(), "br.os308.shell.PrepareUpdateReceiver");
        ctx.sendOrderedBroadcast(intent, null, new android.content.BroadcastReceiver() {
            @Override public void onReceive(Context context, android.content.Intent completed) {
                response[0] = getResultData();
                done.countDown();
            }
        }, null, 0, null, null);
        if (!done.await(30, java.util.concurrent.TimeUnit.SECONDS)) {
            throw new IllegalStateException(action + " excedeu 30 s");
        }
        return response[0];
    }

    private static byte[] fileDigest(File file) throws Exception {
        java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
        try (InputStream in = new java.io.FileInputStream(file)) {
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) != -1;) md.update(buf, 0, n);
        }
        return md.digest();
    }

    private static String scalar(SQLiteDatabase db, String query) {
        try (Cursor c = db.rawQuery(query, null)) {
            if (!c.moveToFirst()) throw new IllegalStateException(query);
            return c.getString(0);
        }
    }

    private void v4Legacy() throws Exception {
        if (android.os.Build.VERSION.SDK_INT != 25 || !"br.os308.shell.eval".equals(ctx.getPackageName())
                || ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionCode != 27) {
            throw new IllegalStateException("v4legacy exige Eval vc27 no emulador API 25");
        }
        info("SIMULADO simulated=true: viagens sintéticas em bancos descartáveis");
        try {
            String result = legacyBroadcast("PREPARE_UPDATE");
            info("PREPARE_UPDATE: " + result);
            java.util.Map<String, String> fields = new java.util.HashMap<>();
            if (result != null) for (String field : result.split(";")) {
                String[] kv = field.split("=", 2);
                if (kv.length == 2) fields.put(kv[0], kv[1]);
            }
            for (String key : new String[]{"aa", "usb", "audio", "obd"}) {
                check(fields.containsKey(key), "PREPARE_UPDATE devolveu " + key);
            }
            boolean producedBackup = false;
            for (String key : fields.keySet()) if (key.startsWith("trip_")) producedBackup = true;
            check(!producedBackup, "vc27 sem campos trip_*");
        } finally {
            info("CANCEL_UPDATE: " + legacyBroadcast("CANCEL_UPDATE"));
        }

        String source = "v4_writer_lab.db", copy = "v4_copy_lab.db", restored = "v4_restored_lab.db";
        wipe(source);
        wipe(copy);
        wipe(restored);
        File live = db(source), wal = new File(live + "-wal"), scratch = db(copy), restore = db(restored);
        try (Vc27Helper helper = new Vc27Helper(source, asset("vc27_schema.sql").trim().split("\n"))) {
            SQLiteDatabase writer = helper.getWritableDatabase();
            info("sqlite=" + scalar(writer, "SELECT sqlite_version()"));
            eq("wal", scalar(writer, "PRAGMA journal_mode"), "modo WAL");
            eq("0", scalar(writer, "PRAGMA wal_checkpoint(TRUNCATE)"), "checkpoint inicial livre");
            trip(writer, "v4-1", 1000, 2000, 1, "LAB", 2000, 0, 1, null, "", 1, "gps", "lab");
            seg(writer, "v4-1", 0, 1000, 1);
            check(wal.length() > 0, "commits no WAL com escritor aberto");
            copyFile(live, scratch);
            try (SQLiteDatabase onlyMain = SQLiteDatabase.openDatabase(scratch.getPath(), null, SQLiteDatabase.OPEN_READWRITE)) {
                eq("0", scalar(onlyMain, "SELECT COUNT(*) FROM trips"), "arquivo principal isolado perdeu a viagem");
                eq("ok", scalar(onlyMain, "PRAGMA integrity_check"), "cópia desatualizada ainda tem integridade estrutural");
            }
            wipe(copy);
            copyFile(live, scratch);
            File copyWal = new File(scratch + "-wal");
            copyFile(wal, copyWal);   // o ensaio controla o único escritor durante esta janela
            check(java.util.Arrays.equals(fileDigest(live), fileDigest(scratch)), "DB igual durante a pausa controlada");
            check(java.util.Arrays.equals(fileDigest(wal), fileDigest(copyWal)), "WAL igual durante a pausa controlada");
            copyFile(scratch, restore);
            copyFile(copyWal, new File(restore + "-wal"));
            trip(writer, "v4-2", 3000, 4000, 1, "LAB", 4000, 0, 2, null, "", 1, "gps", "lab");
            check(!java.util.Arrays.equals(fileDigest(wal), fileDigest(copyWal)), "novo commit muda o hash do WAL");
            try (SQLiteDatabase saved = SQLiteDatabase.openDatabase(restore.getPath(), null, SQLiteDatabase.OPEN_READWRITE)) {
                eq("1", scalar(saved, "SELECT COUNT(*) FROM trips"), "restauração da pausa em outro banco");
                eq("v4-1", scalar(saved, "SELECT id FROM trips"), "ID preservado");
                eq("1", scalar(saved, "SELECT COUNT(*) FROM trip_segments"), "trecho preservado");
                eq("ok", scalar(saved, "PRAGMA integrity_check"), "restauração íntegra no laboratório");
                saved.beginTransaction();
                try {
                    saved.delete("trips", null, null);
                } finally {
                    saved.endTransaction();   // sem commit
                }
                eq("1", scalar(saved, "SELECT COUNT(*) FROM trips"), "rollback no destino descartável");
            }
            eq("2", scalar(writer, "SELECT COUNT(*) FROM trips"), "escritor avançou após snapshot");
            // O escritor faz checkpoint ENTRE as duas leituras sequenciais. O WAL novo só altera trechos.
            wipe(copy);
            byte[] originalMain = fileDigest(live);
            copyFile(live, scratch);
            eq("0", scalar(writer, "PRAGMA wal_checkpoint(TRUNCATE)"), "checkpoint entre DB e WAL");
            seg(writer, "v4-2", 0, 3000, 2);
            copyFile(wal, copyWal);
            check(!java.util.Arrays.equals(originalMain, fileDigest(live)), "DB mudou entre hash e cópia do WAL");
            try (SQLiteDatabase mixed = SQLiteDatabase.openDatabase(scratch.getPath(), null, SQLiteDatabase.OPEN_READWRITE)) {
                eq("ok", scalar(mixed, "PRAGMA integrity_check"), "cópia de gerações diferentes ainda passa integrity_check");
                eq("0", scalar(mixed, "SELECT COUNT(*) FROM trips"), "cópia mista perdeu os IDs das viagens");
                eq("2", scalar(mixed, "SELECT COUNT(*) FROM trip_segments"), "cópia mista contém trechos sem viagens");
            }
            copyFile(live, scratch);
            try (java.io.RandomAccessFile partial = new java.io.RandomAccessFile(scratch, "rw")) {
                partial.setLength(scratch.length() / 2);
            }
            check(!java.util.Arrays.equals(fileDigest(live), fileDigest(scratch)), "transferência truncada diverge");
        } finally {
            wipe(source);
            wipe(copy);
            wipe(restored);
        }
    }

    private void seed() throws Exception {
        String[] ddl = asset("vc27_schema.sql").trim().split("\n");
        wipe(LAB_DB);
        Vc27Helper h = new Vc27Helper(LAB_DB, ddl);
        SQLiteDatabase d = h.getWritableDatabase();
        d.execSQL("PRAGMA synchronous=FULL");
        long t0 = 1_760_000_000_000L;
        d.beginTransaction();
        try {
            trip(d, "t-closed-1", t0, t0 + 1_800_000, 1, "IGNITION", t0 + 1_800_000, 0, 12.5, 5.89, "usuario", 0, "obd", "auto");
            trip(d, "t-closed-2", t0 + 86_400_000L, t0 + 86_400_000L + 900_000, 1, "POWER_LOSS", t0 + 86_400_000L + 900_000, 0, 6.2, null, "", 0, null, "auto");
            trip(d, "t-legacy-1", t0 - 86_400_000L, t0 - 86_400_000L + 3_600_000, 1, "LEGACY", t0 - 86_400_000L + 3_600_000, 0, 40.0, 5.5, "padrao", 0, "gps", "migrado");
            trip(d, "t-sim-1", t0 + 5, t0 + 600_000, 1, "MANUAL", t0 + 600_000, 0, 3.0, 6.0, "padrao", 1, "sim", "auto");
            trip(d, "t-open-1", t0 + 2 * 86_400_000L, 0, 0, "NONE", t0 + 2 * 86_400_000L + 300_000, 52.0, 4.4, 5.89, "usuario", 0, "obd", "auto");
            for (int i = 0; i < 3; i++) seg(d, "t-closed-1", i, t0 + i * 600_000L, 4.0 + i * 0.25);
            for (int i = 0; i < 2; i++) seg(d, "t-open-1", i, t0 + 2 * 86_400_000L + i * 150_000L, 2.2);
            d.setTransactionSuccessful();
        } finally { d.endTransaction(); }
        d.close();
        Map<String, String> r = raw(db(LAB_DB));
        info("semente vc27: " + r);
        eq(5, r.get("n"), "viagens semeadas"); eq(1, r.get("open"), "aberta"); eq(1, r.get("sim"), "simulada"); eq(5, r.get("segs"), "trechos");
        eq(1, r.get("uv"), "user_version"); eq(26, r.get("cols"), "colunas v1");
        eq("ok", integrityOfCopy(db(LAB_DB)), "integrity_check (cópia)");
        r.put("phase", "seed");
        saveExpect(r);
    }

    private SqliteTripRepository open(String name) {
        SqliteTripRepository r = new SqliteTripRepository(ctx, name);
        r.setAsync(false);
        r.probe();
        return r;
    }

    private void upgrade() throws Exception {
        Map<String, String> ex = loadExpect();
        SqliteTripRepository repo = open(LAB_DB);
        File f = db(LAB_DB);
        Map<String, String> r = raw(f);
        info("após abrir com o código novo: " + r);
        eq(ex.get("ids"), r.get("ids"), "mesmos IDs"); eq(ex.get("n"), r.get("n"), "mesma contagem"); eq(ex.get("segs"), r.get("segs"), "mesmos trechos");
        eq(ex.get("segkm"), r.get("segkm"), "mesma soma de km dos trechos");
        eq(1, r.get("uv"), "user_version continua 1 (sem onDowngrade na vc27)");
        eq(26 + TripDbSchema.EXTRA_COLS.length, r.get("cols"), "colunas = v1 + aditivas");
        eq("calc_ver=0;quality=legado;fuel_gap_ms=-1;fuel_gap_km=-1;retained_ms=0;fuel_method=;civil_jumps=0",
                rowOf(f, "t-closed-1", "calc_ver", "quality", "fuel_gap_ms", "fuel_gap_km", "retained_ms", "fuel_method", "civil_jumps"), "defaults legados");
        eq("dist_km=12.5;price_per_l=5.89;price_src=usuario;speed_src=obd", rowOf(f, "t-closed-1", "dist_km", "price_per_l", "price_src", "speed_src"), "campos antigos (fechada)");
        eq("price_per_l=NULL;speed_src=NULL", rowOf(f, "t-closed-2", "price_per_l", "speed_src"), "NULL antigo preservado");
        eq("origin=migrado;reason=LEGACY", rowOf(f, "t-legacy-1", "origin", "reason"), "legado migrado");
        eq(3, repo.listClosed().size(), "listClosed (3 reais; a simulada fica fora)");
        eq(1, repo.listOpen().size(), "listOpen");
        eq("t-open-1", repo.listOpen().get(0).id, "viagem aberta intacta");
        eq(52.0, repo.listOpen().get(0).lastSpeed, "velocidade da aberta");
        eq(3, repo.segments("t-closed-1").size(), "trechos da fechada");
        eq(MyTrip.QUALITY_LEGACY, repo.get("t-closed-1").quality, "qualidade mapeada = legado");
        eq(0, repo.get("t-closed-1").calcVersion, "calcVersion legado");
        eq(null, repo.readError(), "sem erro de leitura"); eq(null, repo.writeError(), "sem erro de escrita"); check(repo.healthy(), "healthy");

        // escrita com o código novo
        MyTrip n = new MyTrip();
        n.id = "t-new-3"; n.startMs = 1_760_000_000_000L + 3 * 86_400_000L; n.closed = true; n.endMs = n.startMs + 1_200_000;
        n.reason = MyTrip.CloseReason.IGNITION; n.checkpointMs = n.endMs; n.distKm = 9.9; n.calcVersion = MyTrip.CALC_VERSION;
        n.quality = MyTrip.QUALITY_V2; n.retainedMs = 7000; n.retainedKm = 0.12; n.fuelGapMs = 0; n.fuelGapKm = 0; n.pricePerL = 6.1; n.priceSrc = "usuario";
        List<TripSegment> segs = new ArrayList<>();
        segs.add(new TripSegment(0, n.startMs, 5.0, 0.4, 5.0)); segs.add(new TripSegment(1, n.startMs + 600_000, 4.9, 0.4, 4.9));
        check(repo.commit(n, segs), "commit de viagem nova (calc_ver 3)");
        // checkpoint da aberta e depois FECHAMENTO; um checkpoint ANTIGO chegando depois não pode reabrir
        MyTrip o = repo.get("t-open-1");
        MyTrip stale = o.copy();
        o.checkpointMs += 60_000; o.distKm = 5.0;
        check(repo.commit(o, null), "checkpoint da aberta");
        MyTrip closed = o.copy();
        closed.closed = true; closed.endMs = closed.checkpointMs; closed.reason = MyTrip.CloseReason.POWER_LOSS; closed.calcVersion = MyTrip.CALC_VERSION;
        closed.quality = MyTrip.QUALITY_V2; closed.retainedMs = 4242;
        check(repo.commit(closed, null), "fechamento da aberta");
        stale.checkpointMs += 30_000;
        check(repo.commit(stale, null), "checkpoint antigo depois do fechamento: aceito sem efeito (não é erro)");
        eq(1, repo.supersededCount(), "descartado por já estar fechada");
        check(repo.get("t-open-1").closed, "fechamento NÃO foi reaberto pelo checkpoint antigo");
        eq(5.0, repo.get("t-open-1").distKm, "dados do fechamento preservados");
        eq(4242L, repo.get("t-open-1").retainedMs, "retained_ms do fechamento preservado");
        eq(5, repo.listClosed().size(), "5 fechadas reais");
        eq(0, repo.listOpen().size(), "sem abertas");
        Map<String, String> r2 = raw(f);
        eq("ok", integrityOfCopy(f), "integrity_check da cópia após escrita nova");
        r2.put("phase", "upgrade");
        saveExpect(r2);
        info("estado final: " + r2);
        // o processo termina logo após esta fase (sem close): reinício real
    }

    private void check() throws Exception {
        Map<String, String> ex = loadExpect();
        File f = db(LAB_DB);
        Map<String, String> r = raw(f);
        info("estado lido: " + r + " esperado(fase " + ex.get("phase") + ")=" + ex);
        for (String k : new String[] {"n", "closed", "open", "ids", "segs", "segkm"}) eq(ex.get(k), r.get(k), "persistiu após reinício: " + k);
        eq("ok", integrityOfCopy(f), "integrity_check da cópia");
        info("t-new-3: " + rowOf(f, "t-new-3", "calc_ver", "quality", "retained_ms", "fuel_gap_ms", "price_per_l"));
        info("t-open-1: " + rowOf(f, "t-open-1", "closed", "reason", "calc_ver", "quality", "retained_ms"));
        info("t-closed-1: " + rowOf(f, "t-closed-1", "calc_ver", "quality", "retained_ms"));
        if (args.getString("repo", "1").equals("1")) {
            SqliteTripRepository repo = open(LAB_DB);
            eq(ex.get("closed"), repo.listClosed().size() + Integer.parseInt(ex.get("sim")), "listClosed (+simuladas) = fechadas cruas");
            eq(ex.get("open"), repo.listOpen().size(), "listOpen = abertas cruas");
        }
    }

    private void failModes() throws Exception {
        String[] ddl = asset("vc27_schema.sql").trim().split("\n");
        // (a) somente leitura
        wipe("a4_ro.db");
        Vc27Helper h = new Vc27Helper("a4_ro.db", ddl);
        SQLiteDatabase d = h.getWritableDatabase();
        trip(d, "ro-1", 1_000, 2_000, 1, "IGNITION", 2_000, 0, 1.5, 5.0, "usuario", 0, "obd", "auto");
        seg(d, "ro-1", 0, 1_000, 1.5);
        d.close();
        File ro = db("a4_ro.db");
        new File(ro.getPath() + "-wal").delete(); new File(ro.getPath() + "-shm").delete();
        check(ro.setWritable(false, false), "arquivo marcado somente leitura");
        SqliteTripRepository rr = new SqliteTripRepository(ctx, "a4_ro.db");
        rr.setAsync(false);
        try { rr.probe(); info("probe abriu (sem exceção)"); } catch (RuntimeException e) { info("probe falhou como esperado: " + e.getClass().getSimpleName() + " " + e.getMessage()); }
        List<MyTrip> l = rr.listClosed();
        info("somente leitura: listClosed=" + l.size() + " readError=" + rr.readError() + " writeError=" + rr.writeError());
        check(l.size() == 1 || rr.readError() != null, "RO: histórico legível OU erro de leitura visível (nunca vazio silencioso)");
        MyTrip nt = new MyTrip(); nt.id = "ro-2"; nt.startMs = 5; nt.closed = true;
        boolean ok = rr.commit(nt, null);
        check(!ok, "RO: commit devolve false (não 'salvo')");
        check(!rr.healthy() && rr.writeError() != null, "RO: healthy=false e writeError visível: " + rr.writeError());
        check(rr.listClosed().size() == 1 || rr.readError() != null, "RO: leitura continua após falha de escrita (" + rr.listClosed().size() + ")");
        ro.setWritable(true, false);

        // (b) escrita falha (gatilho) com histórico anterior legível
        wipe("a4_fail.db");
        SqliteTripRepository fr = new SqliteTripRepository(ctx, "a4_fail.db");
        fr.setAsync(false);
        fr.probe();
        MyTrip a = new MyTrip(); a.id = "f-1"; a.startMs = 10; a.closed = true; a.endMs = 20; a.reason = MyTrip.CloseReason.IGNITION;
        check(fr.commit(a, null), "antes da falha: grava");
        SQLiteDatabase raw = SQLiteDatabase.openDatabase(db("a4_fail.db").getPath(), null, SQLiteDatabase.OPEN_READWRITE);
        raw.execSQL("CREATE TRIGGER a4_block BEFORE INSERT ON trips BEGIN SELECT RAISE(ABORT, 'a4: escrita bloqueada'); END");
        raw.close();
        MyTrip b = new MyTrip(); b.id = "f-2"; b.startMs = 30; b.closed = true; b.endMs = 40;
        List<TripSegment> sg = new ArrayList<>(); sg.add(new TripSegment(0, 30, 1.0, 0.1, 1.0));
        check(!fr.commit(b, sg), "escrita bloqueada: commit devolve false");
        check(!fr.healthy(), "healthy=false");
        info("writeError=" + fr.writeError());
        check(fr.writeError() != null, "writeError visível");
        eq(1, fr.listClosed().size(), "histórico anterior legível");
        check(fr.get("f-2") == null, "viagem recusada não existe");
        eq(0, fr.segments("f-2").size(), "trechos da recusada não existem (atômico)");

        // (c) arquivo corrompido: erro de leitura visível, não "histórico vazio"
        wipe("a4_bad.db");
        try (FileOutputStream o = new FileOutputStream(db("a4_bad.db"))) { byte[] g = new byte[8192]; java.util.Arrays.fill(g, (byte) 0x41); o.write(g); }
        SqliteTripRepository br = new SqliteTripRepository(ctx, "a4_bad.db");
        br.setAsync(false);
        List<MyTrip> bl = br.listClosed();
        info("corrompido: lista=" + bl.size() + " readError=" + br.readError());
        check(bl.isEmpty() && br.readError() != null, "corrompido: vazio COM readError (a UI não pode dizer 'sem viagens')");
        String[] kept = db("a4_bad.db").getParentFile().list(new java.io.FilenameFilter() {
            @Override public boolean accept(File dir, String n) { return n.startsWith("a4_bad.db.corrompido-"); }
        });
        check(kept != null && kept.length == 1, "arquivo corrompido PRESERVADO (não apagado pelo tratador padrão do Android): " + java.util.Arrays.toString(kept));
        MyTrip nb = new MyTrip(); nb.id = "bad-new"; nb.startMs = 1; nb.closed = true; nb.endMs = 2;
        check(br.commit(nb, null), "depois da quarentena o app volta a gravar num banco novo");
        check(br.readError() != null, "e o aviso de histórico anterior ilegível continua");
        if (kept != null) for (String k : kept) new File(db("a4_bad.db").getParentFile(), k).delete();
        wipe("a4_ro.db"); wipe("a4_fail.db"); wipe("a4_bad.db");
    }

    private void crashBegin() throws Exception {
        SqliteTripRepository repo = open(LAB_DB);
        Map<String, String> before = raw(db(LAB_DB));
        saveExpect(before);
        SQLiteDatabase d = SQLiteDatabase.openDatabase(db(LAB_DB).getPath(), null, SQLiteDatabase.OPEN_READWRITE);
        d.enableWriteAheadLogging();
        d.beginTransaction();
        ContentValues v = new ContentValues();
        v.put("id", "t-crash-1"); v.put("start_ms", 77L);
        d.insertOrThrow("trips", null, v);
        ContentValues s = new ContentValues();
        s.put("trip_id", "t-crash-1"); s.put("idx", 0); s.put("start_ms", 77L); s.put("km", 1.0); s.put("fuel_l", 0.1); s.put("fuel_km", 1.0);
        d.insertOrThrow("trip_segments", null, s);
        info("transação aberta com 1 viagem + 1 trecho, sem commit; matando o processo " + Process.myPid());
        out.append("A4_CRASH_AT_BOUNDARY\n");
        System.out.println(out);
        Process.killProcess(Process.myPid());
        Thread.sleep(5000);
    }

    private void crashCheck() throws Exception {
        Map<String, String> ex = loadExpect();
        File f = db(LAB_DB);
        Map<String, String> r = raw(f);
        for (String k : new String[] {"n", "ids", "segs"}) eq(ex.get(k), r.get(k), "interrupção no meio da transação: nada parcial (" + k + ")");
        check(rowOf(f, "t-crash-1", "id").startsWith("(ausente"), "viagem da transação interrompida não existe");
        eq("ok", integrityOfCopy(f), "integrity_check");
        SqliteTripRepository repo = open(LAB_DB);
        eq(ex.get("closed"), repo.listClosed().size() + Integer.parseInt(ex.get("sim")), "repositório lê as fechadas após a interrupção");
    }

    private File backupDir() { return new File(SqliteTripRepository.defaultBackupDir(ctx), "a4_lab"); }

    private void backup() throws Exception {
        SqliteTripRepository repo = new SqliteTripRepository(ctx, LAB_DB);
        repo.setAsync(true);
        repo.probe();
        File dir = backupDir();
        info("destino: " + dir);
        // escritas na fila ANTES do pedido de backup: a fila precisa estar drenada dentro do backup
        MyTrip q = new MyTrip(); q.id = "t-queue-1"; q.startMs = 9_000; q.closed = true; q.endMs = 9_500; q.reason = MyTrip.CloseReason.MANUAL;
        final boolean[] done = new boolean[1];
        repo.commitAsync(q, null, new TripRepository.Done() { @Override public void done(boolean ok) { done[0] = ok; } });
        Map<String, String> f = repo.exportBackup(dir, 8000);
        info("resultado: " + TripBackup.line(f));
        eq("ok", f.get("trip_backup"), "backup ok"); eq("drained", f.get("trip_queue"), "fila drenada"); eq("ok", f.get("trip_integrity"), "integridade da cópia");
        eq("true", f.get("trip_coherent"), "contagens/IDs da cópia = banco vivo"); eq("0", f.get("trip_wal_after"), "WAL vazio após checkpoint TRUNCATE");
        eq("0", f.get("trip_ckpt_busy"), "checkpoint sem busy");
        check(repo.get("t-queue-1") != null, "escrita enfileirada antes do backup estava no banco/cópia");
        File cp = new File(dir, f.get("trip_file"));
        eq(f.get("trip_sha256"), TripBackup.sha256(cp), "sha256 do arquivo = manifesto");
        check(new File(dir, f.get("trip_file") + ".manifest").isFile(), "manifesto presente");
        check(TripBackup.confirmed(TripBackup.parse(TripBackup.line(f) + ";aa=prepared;usb=released;audio=released;obd=released")), "contrato por campos confirma");
        Map<String, String> live = raw(db(LAB_DB));
        eq(live.get("n"), f.get("trip_n"), "contagem do backup = vivo"); eq(live.get("ids"), f.get("trip_ids_sha256"), "IDs do backup = vivo");
        // novas escritas continuam funcionando depois do backup (nada ficou congelado)
        MyTrip q2 = new MyTrip(); q2.id = "t-after-backup"; q2.startMs = 9_900; q2.closed = true; q2.endMs = 9_990;
        check(repo.commit(q2, null), "escrita após o backup funciona");
        saveExpect(raw(db(LAB_DB)));
        info("backup_file=" + cp.getPath());
    }

    private void restore() throws Exception {
        File dir = backupDir();
        File[] mf = dir.listFiles();
        File best = null;
        if (mf != null) for (File x : mf) if (x.getName().endsWith(".db") && (best == null || x.getName().compareTo(best.getName()) > 0)) best = x;
        check(best != null, "há backup para restaurar");
        if (best == null) return;
        Map<String, String> man = new LinkedHashMap<>();
        try (BufferedReader r = new BufferedReader(new FileReader(new File(dir, best.getName() + ".manifest")))) {
            String l; while ((l = r.readLine()) != null) { int i = l.indexOf('='); if (i > 0) man.put(l.substring(0, i), l.substring(i + 1)); }
        }
        eq(man.get("trip_sha256"), TripBackup.sha256(best), "arquivo de backup confere com o manifesto");
        wipe("a4_restored.db");
        TripBackup.copyDurable(best, db("a4_restored.db"));   // ambiente DESCARTÁVEL: outro nome de banco, nunca o banco real
        SqliteTripRepository rr = open("a4_restored.db");
        Map<String, String> r = raw(db("a4_restored.db"));
        eq(man.get("trip_n"), r.get("n"), "restaurado: contagem"); eq(man.get("trip_ids_sha256"), r.get("ids"), "restaurado: IDs");
        eq(man.get("trip_segs"), r.get("segs"), "restaurado: trechos");
        eq(man.get("trip_closed"), String.valueOf(rr.listClosed().size() + Integer.parseInt(r.get("sim"))), "restaurado: listClosed via repositório");
        eq(null, rr.readError(), "restaurado: sem erro de leitura");
        eq("ok", integrityOfCopy(db("a4_restored.db")), "restaurado: integrity_check");
        MyTrip x = new MyTrip(); x.id = "t-restored-write"; x.startMs = 1; x.closed = true; x.endMs = 2;
        check(rr.commit(x, null), "restaurado: aceita escrita");
        wipe("a4_restored.db");
    }

    /** "Cancelar/abortar preparação não congela": fila ocupada + timeout curto -> timeout visível; depois tudo volta ao normal. */
    private void gate() throws Exception {
        final SqliteTripRepository repo = new SqliteTripRepository(ctx, LAB_DB);
        repo.setAsync(true);
        repo.probe();
        final java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        MyTrip a = new MyTrip(); a.id = "t-gate-1"; a.startMs = 100; a.closed = true; a.endMs = 200;
        repo.commitAsync(a, null, new TripRepository.Done() {   // o callback segura a thread de escrita (disco lento simulado)
            @Override public void done(boolean ok) { try { release.await(6, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }
        });
        long t0 = SystemClock.elapsedRealtime();
        Map<String, String> f = repo.exportBackup(backupDir(), 1000);
        long ms = SystemClock.elapsedRealtime() - t0;
        info("com a fila presa: " + TripBackup.line(f) + " em " + ms + " ms");
        eq("timeout", f.get("trip_backup"), "timeout declarado (NÃO é liberação)");
        check(!TripBackup.confirmed(TripBackup.parse(TripBackup.line(f) + ";aa=prepared;usb=released;audio=released;obd=released")), "contrato por campos NÃO confirma com timeout");
        check(ms < 3500, "retornou no prazo (não congelou o chamador)");
        File dir = backupDir();
        String[] before = dir.list();
        release.countDown();
        MyTrip b = new MyTrip(); b.id = "t-gate-2"; b.startMs = 300; b.closed = true; b.endMs = 400;
        final boolean[] ok = new boolean[1];
        final java.util.concurrent.CountDownLatch dn = new java.util.concurrent.CountDownLatch(1);
        repo.commitAsync(b, null, new TripRepository.Done() { @Override public void done(boolean o) { ok[0] = o; dn.countDown(); } });
        check(dn.await(5, java.util.concurrent.TimeUnit.SECONDS) && ok[0], "escrita posterior ao cancelamento conclui (retomada)");
        Thread.sleep(500);
        eq(before == null ? 0 : before.length, dir.list() == null ? 0 : dir.list().length, "tarefa abandonada não gerou backup tardio");
        eq(1, count(raw(db(LAB_DB)), "t-gate-1"), "retomada não duplica (t-gate-1 uma vez)");
        Map<String, String> g = repo.exportBackup(backupDir(), 5000);
        eq("ok", g.get("trip_backup"), "novo backup após a retomada");
    }

    private int count(Map<String, String> unused, String id) {
        SQLiteDatabase d = SQLiteDatabase.openDatabase(db(LAB_DB).getPath(), null, SQLiteDatabase.OPEN_READONLY);
        try {
            Cursor c = d.rawQuery("SELECT COUNT(*) FROM trips WHERE id=?", new String[] {id});
            try { c.moveToFirst(); return (int) c.getLong(0); } finally { c.close(); }
        } finally { d.close(); }
    }

    // MyTripService expõe isso como package-private: o APK de teste tem outro ClassLoader (pacote de runtime distinto) -> reflexão.
    private static long bootEpoch(long wall, long el) throws Exception {
        Method m = MyTripService.class.getDeclaredMethod("bootEpoch", long.class, long.class);
        m.setAccessible(true);
        return (Long) m.invoke(null, wall, el);
    }

    private static boolean planned(long pe, long pep, long ne, long nep) throws Exception {
        Method m = MyTripService.class.getDeclaredMethod("isPlannedRestart", long.class, long.class, long.class, long.class);
        m.setAccessible(true);
        return (Boolean) m.invoke(null, pe, pep, ne, nep);
    }

    private void bootMark() throws Exception {
        long el = SystemClock.elapsedRealtime();
        long epoch = bootEpoch(System.currentTimeMillis(), el);
        Map<String, String> m = new LinkedHashMap<>();
        m.put("el", String.valueOf(el)); m.put("epoch", String.valueOf(epoch)); m.put("phase", "boot");
        saveExpect(m);
        File bid = new File("/proc/sys/kernel/random/boot_id");
        info("boot_id existe=" + bid.exists() + " legível=" + bid.canRead() + " (vale só para o EMULADOR; ROM da central: NÃO VERIFICADO)");
        info("marca gravada el=" + el + " epoch=" + epoch);
    }

    private void bootCheck() throws Exception {
        Map<String, String> m = loadExpect();
        long pe = Long.parseLong(m.get("el")), pep = Long.parseLong(m.get("epoch"));
        long el = SystemClock.elapsedRealtime();
        long ep = bootEpoch(System.currentTimeMillis(), el);
        info("depois do reinício do processo: elapsed " + pe + " -> " + el + "; epoch " + pep + " -> " + ep + " (delta " + (ep - pep) + " ms)");
        check(el >= pe, "elapsedRealtime não regrediu (mesmo boot)");
        check(planned(pe, pep, el, ep), "reinício de processo no MESMO boot = planejado (true)");
        check(!planned(pe, pep, el, ep + 3_600_000L), "época diferente (boot novo) = NÃO planejado");
        check(!planned(pe, 0L, el, ep), "marca sem época = NÃO planejada");
        check(!planned(el + 1000, pep, el, ep), "elapsed regrediu = NÃO planejado");
    }

    /** Roda com o APK da vc 27 instalado: reflexão sobre as classes DO APP ALVO (código da vc 27), sem linkar com o novo. */
    private void vc27() throws Exception {
        // O código da vc27 só conhece o nome fixo mytrips.db: em EMULADOR (guarda em run), o banco de laboratório é copiado para lá.
        wipe("mytrips.db");
        copyFile(db(LAB_DB), db("mytrips.db"));
        if (new File(db(LAB_DB).getPath() + "-wal").exists()) copyFile(new File(db(LAB_DB).getPath() + "-wal"), new File(db("mytrips.db").getPath() + "-wal"));
        ClassLoader cl = ctx.getClassLoader();
        Class<?> rc = Class.forName("br.os308.shell.vehicle.SqliteTripRepository", true, cl);
        Object repo = rc.getConstructor(Context.class).newInstance(ctx);
        Method probe = rc.getMethod("probe"), lc = rc.getMethod("listClosed"), lo = rc.getMethod("listOpen"),
                get = rc.getMethod("get", String.class), seg = rc.getMethod("segments", String.class);
        boolean hasEx = false;
        try { Class.forName("br.os308.shell.vehicle.TripBackup", false, cl); hasEx = true; } catch (ClassNotFoundException e) { /* vc27 não tem */ }
        info("código alvo tem TripBackup (novo)? " + hasEx);
        probe.invoke(repo);
        File f = db("mytrips.db");
        Map<String, String> before = raw(f);
        info("vc27 abriu o banco já com as colunas aditivas: " + before);
        List<?> closed = (List<?>) lc.invoke(repo);
        List<?> open = (List<?>) lo.invoke(repo);
        info("vc27 lê: listClosed=" + closed.size() + " listOpen=" + open.size() + " segs(t-closed-1)=" + ((List<?>) seg.invoke(repo, "t-closed-1")).size());
        eq(before.get("closed"), closed.size() + Integer.parseInt(before.get("sim")), "vc27: histórico visível (colunas extras ignoradas)");
        eq(1, before.get("uv"), "vc27: user_version continua 1 (sem downgrade)");
        info("antes do REPLACE da vc27 (t-new-3): " + rowOf(f, "t-new-3", "calc_ver", "quality", "retained_ms", "retained_km", "fuel_gap_ms", "price_per_l"));
        info("antes do REPLACE da vc27 (t-open-1): " + rowOf(f, "t-open-1", "closed", "calc_ver", "quality", "retained_ms"));
        // a vc27 reescreve linhas (checkpoint/fechamento/migração usam REPLACE): reproduz o commit(trip, null) da vc27
        Method commit = rc.getMethod("commit", Class.forName("br.os308.shell.vehicle.MyTrip", true, cl), List.class);
        Object t = get.invoke(repo, "t-new-3");
        boolean ok = (Boolean) commit.invoke(repo, t, null);
        check(ok, "vc27 regravou t-new-3 (REPLACE)");
        Object t2 = get.invoke(repo, "t-open-1");
        check((Boolean) commit.invoke(repo, t2, null), "vc27 regravou t-open-1 (REPLACE)");
        info("após o REPLACE da vc27 (t-new-3): " + rowOf(f, "t-new-3", "calc_ver", "quality", "retained_ms", "retained_km", "fuel_gap_ms", "price_per_l"));
        info("após o REPLACE da vc27 (t-open-1): " + rowOf(f, "t-open-1", "closed", "calc_ver", "quality", "retained_ms"));
        eq("calc_ver=0;quality=legado;retained_ms=0", rowOf(f, "t-new-3", "calc_ver", "quality", "retained_ms"), "PERDA LIMITADA: colunas novas da linha regravada voltam ao legado");
        eq("price_per_l=6.1", rowOf(f, "t-new-3", "price_per_l"), "campos antigos da mesma linha preservados");
        Map<String, String> after = raw(f);
        eq(before.get("n"), after.get("n"), "contagem igual após REPLACE da vc27"); eq(before.get("ids"), after.get("ids"), "IDs iguais"); eq(before.get("segs"), after.get("segs"), "trechos intactos");
        eq("ok", integrityOfCopy(f), "integrity_check da cópia após a vc27");
        // linhas NÃO regravadas conservam os campos novos
        info("linha não regravada pela vc27 (t-closed-2): " + rowOf(f, "t-closed-2", "calc_ver", "quality"));
        saveExpect(after);
    }
}
