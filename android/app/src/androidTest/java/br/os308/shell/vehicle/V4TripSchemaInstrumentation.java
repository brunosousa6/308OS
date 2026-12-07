package br.os308.shell.vehicle;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.os.Build;
import android.os.Bundle;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Exercises first open and reopen on Android's SQLite WAL using synthetic, isolated databases. */
public final class V4TripSchemaInstrumentation extends Instrumentation {
    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    @Override public void onStart() {
        StringBuilder result = new StringBuilder("\nV4 SQLite schema\n");
        int code = Activity.RESULT_OK;
        try {
            Context ctx = getTargetContext();
            require(Build.VERSION.SDK_INT == 25 && "ranchu".equals(Build.HARDWARE)
                    && "generic_x86_64".equals(Build.DEVICE), "API 25 x86_64 AVD required");
            require("br.os308.shell.eval".equals(ctx.getPackageName()), "Eval package required");
            for (boolean legacy : new boolean[] {false, true}) {
                String name = "v4-trip-schema-" + UUID.randomUUID() + ".db";
                try {
                    if (legacy) createLegacyDb(ctx, name);
                    checkFirstOpen(ctx, name, legacy);
                    checkReopen(ctx, name, legacy);
                    result.append(legacy ? "PASS vc27 migration and reopen\n" : "PASS fresh create and reopen\n");
                } finally {
                    ctx.deleteDatabase(name);
                }
            }
        } catch (Exception | AssertionError failure) {
            code = Activity.RESULT_CANCELED;
            StringWriter stack = new StringWriter();
            failure.printStackTrace(new PrintWriter(stack));
            result.append("FAIL ").append(stack);
        }
        Bundle output = new Bundle();
        output.putString(REPORT_KEY_STREAMRESULT, result.toString());
        finish(code, output);
    }

    private void createLegacyDb(Context ctx, String name) throws Exception {
        try (SQLiteDatabase db = ctx.openOrCreateDatabase(name, Context.MODE_ENABLE_WRITE_AHEAD_LOGGING, null);
             BufferedReader ddl = new BufferedReader(new InputStreamReader(getContext().getAssets().open("vc27_schema.sql"),
                     StandardCharsets.UTF_8))) {
            for (String sql; (sql = ddl.readLine()) != null; ) db.execSQL(sql);
            db.execSQL("INSERT INTO trips (id, start_ms, closed, dist_km) VALUES ('old', 1, 1, 42.5)");
            db.setVersion(1);
        }
    }

    private static void checkFirstOpen(Context ctx, String name, boolean legacy) {
        try (SqliteTripRepository repo = new SqliteTripRepository(ctx, name)) {
            repo.probe();
            checkHealthy(repo);
            require(repo.getReadableDatabase().getVersion() == 1, "user_version changed on first open");
            if (legacy) checkLegacyRow(repo);

            MyTrip trip = new MyTrip();
            trip.id = "new";
            trip.startMs = 10;
            trip.endMs = 20;
            trip.closed = true;
            trip.calcVersion = MyTrip.CALC_VERSION;
            trip.quality = MyTrip.QUALITY_V2;
            trip.retainedMs = 1234;
            require(repo.commit(trip, null), "commit failed: " + repo.writeError());
            checkNewRow(repo);
        }
    }

    private static void checkReopen(Context ctx, String name, boolean legacy) {
        try (SqliteTripRepository repo = new SqliteTripRepository(ctx, name)) {
            repo.probe();
            require(repo.getReadableDatabase().getVersion() == 1, "user_version changed on reopen");
            checkNewRow(repo);
            if (legacy) checkLegacyRow(repo);
            checkHealthy(repo);
        }
    }

    private static void checkNewRow(SqliteTripRepository repo) {
        MyTrip trip = repo.get("new");
        require(trip != null && trip.closed && trip.calcVersion == MyTrip.CALC_VERSION
                && MyTrip.QUALITY_V2.equals(trip.quality) && trip.retainedMs == 1234, "current trip fields missing");
        checkHealthy(repo);
    }

    private static void checkLegacyRow(SqliteTripRepository repo) {
        MyTrip trip = repo.get("old");
        require(trip != null && trip.closed && trip.distKm == 42.5 && trip.calcVersion == 0
                && MyTrip.QUALITY_LEGACY.equals(trip.quality) && trip.fuelGapMs == -1, "legacy trip or its defaults changed");
        checkHealthy(repo);
    }

    private static void checkHealthy(SqliteTripRepository repo) {
        require(repo.healthy() && repo.writeError() == null && repo.readError() == null,
                "repository errors: write=" + repo.writeError() + ", read=" + repo.readError());
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
