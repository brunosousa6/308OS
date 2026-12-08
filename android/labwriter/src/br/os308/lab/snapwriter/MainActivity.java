package br.os308.lab.snapwriter;

import android.app.Activity;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.os.Bundle;
import android.os.Handler;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.widget.TextView;
import java.util.Random;
import java.util.concurrent.atomic.AtomicLong;

/** Escritor sintetico multithread (3 threads) em WAL, esquema = TripDbSchema v1. Activity em primeiro plano com input continuo. */
public class MainActivity extends Activity {
    static final String DDL_TRIPS = "CREATE TABLE trips (id TEXT PRIMARY KEY, start_ms INTEGER NOT NULL, end_ms INTEGER NOT NULL DEFAULT 0, closed INTEGER NOT NULL DEFAULT 0, reason TEXT, checkpoint_ms INTEGER NOT NULL DEFAULT 0, last_speed REAL NOT NULL DEFAULT 0, dist_km REAL NOT NULL DEFAULT 0, moving_ms INTEGER NOT NULL DEFAULT 0, stopped_ms INTEGER NOT NULL DEFAULT 0, gap_ms INTEGER NOT NULL DEFAULT 0, obd_fuel_l REAL NOT NULL DEFAULT 0, obd_fuel_km REAL NOT NULL DEFAULT 0, raise_l REAL NOT NULL DEFAULT 0, raise_km REAL NOT NULL DEFAULT 0, raise_obd_l REAL NOT NULL DEFAULT 0, raise_obd_km REAL NOT NULL DEFAULT 0, raise_trip TEXT NOT NULL DEFAULT '', price_per_l REAL, price_src TEXT NOT NULL DEFAULT '', simulated INTEGER NOT NULL DEFAULT 0, speed_src TEXT, resumes INTEGER NOT NULL DEFAULT 0, origin TEXT NOT NULL DEFAULT 'auto', ignition_seen INTEGER NOT NULL DEFAULT 0, no_ign_start INTEGER NOT NULL DEFAULT 0)";
    static final String DDL_SEGS = "CREATE TABLE trip_segments (trip_id TEXT NOT NULL, idx INTEGER NOT NULL, start_ms INTEGER NOT NULL, km REAL NOT NULL, fuel_l REAL NOT NULL, fuel_km REAL NOT NULL, PRIMARY KEY (trip_id, idx))";
    final AtomicLong commits = new AtomicLong();
    final AtomicLong touches = new AtomicLong();
    volatile boolean run = true;
    TextView tv;

    static class Helper extends SQLiteOpenHelper {
        Helper(android.content.Context c) { super(c, "mytrips.db", null, 1); }
        @Override public void onConfigure(SQLiteDatabase db) { db.enableWriteAheadLogging(); }
        @Override public void onCreate(SQLiteDatabase db) { db.execSQL(DDL_TRIPS); db.execSQL(DDL_SEGS); }
        @Override public void onUpgrade(SQLiteDatabase db, int a, int b) { }
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        tv = new TextView(this);
        tv.setTextSize(24);
        setContentView(tv);
        final SQLiteDatabase db = new Helper(this).getWritableDatabase();
        for (int t = 0; t < 3; t++) {
            final int tid = t;
            Thread th = new Thread(new Runnable() { public void run() { writer(db, tid); } }, "snapwriter-" + t);
            th.start();
        }
        final Handler h = new Handler();
        h.post(new Runnable() { public void run() {
            tv.setText("commits=" + commits.get() + " touches=" + touches.get());
            h.postDelayed(this, 50);
        } });
    }

    void writer(SQLiteDatabase db, int tid) {
        Random rnd = new Random(7 + tid);
        while (run) {
            try {
                db.beginTransaction();
                try {
                    long n = 1;
                    Cursor c = db.rawQuery("SELECT COALESCE(MAX(start_ms),0)+1 FROM trips", null);
                    if (c.moveToFirst()) n = c.getLong(0);
                    c.close();
                    int k = 1 + rnd.nextInt(4);
                    String id = String.format("T%08d", n);
                    ContentValues v = new ContentValues();
                    v.put("id", id); v.put("start_ms", n); v.put("closed", 1); v.put("resumes", k);
                    db.insertOrThrow("trips", null, v);
                    for (int i = 0; i < k; i++) {
                        ContentValues s = new ContentValues();
                        s.put("trip_id", id); s.put("idx", i); s.put("start_ms", n);
                        s.put("km", rnd.nextDouble() * 9); s.put("fuel_l", rnd.nextDouble()); s.put("fuel_km", rnd.nextDouble() * 5);
                        db.insertOrThrow("trip_segments", null, s);
                    }
                    db.setTransactionSuccessful();
                } finally { db.endTransaction(); }
                commits.incrementAndGet();
                Thread.sleep(3 + rnd.nextInt(8));
            } catch (InterruptedException e) { return; } catch (RuntimeException e) { try { Thread.sleep(20); } catch (InterruptedException x) { return; } }
        }
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) { touches.incrementAndGet(); return super.dispatchTouchEvent(e); }
    @Override protected void onDestroy() { run = false; super.onDestroy(); }
}
