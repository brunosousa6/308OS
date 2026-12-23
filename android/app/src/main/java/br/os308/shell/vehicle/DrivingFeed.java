package br.os308.shell.vehicle;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Alimenta desempenho (K03), marcha (K04) e saúde do motor (K05) com as leituras REAIS do OBD, um coletor por processo. Cada
 * amostra vale pelo instante em que foi lida; repetida, vencida ou simulada não conta. Disco só ao guardar uma medida e ao fechar
 * a viagem.
 */
public final class DrivingFeed {
    public static final int RUN_0_60 = 0, RUN_0_100 = 1, RUN_60_100 = 2, RUN_BRAKE = 3;
    public static final int GEARS = 5;

    public static final class Run {
        public final long atWallMs;
        public final double seconds, minSeconds, maxSeconds;
        public final boolean rough;

        Run(long atWallMs, double seconds, double min, double max) {
            this.atWallMs = atWallMs;
            this.seconds = seconds;
            this.minSeconds = min;
            this.maxSeconds = max;
            this.rough = max - min > 0.5 * seconds;
        }

        String save() { return atWallMs + "," + String.format(Locale.US, "%.3f,%.3f,%.3f", seconds, minSeconds, maxSeconds); }

        static Run parse(String s) {
            try {
                String[] f = s.split(",");
                return new Run(Long.parseLong(f[0]), Double.parseDouble(f[1]), Double.parseDouble(f[2]), Double.parseDouble(f[3]));
            } catch (RuntimeException bad) { return null; }
        }
    }

    private static DrivingFeed instance;
    private Core core;

    private DrivingFeed() { }

    public static synchronized DrivingFeed get() {
        if (instance == null) instance = new DrivingFeed();
        return instance;
    }

    public void attach(Context appContext) {
        final VehicleApi api;
        final Core c;
        final SharedPreferences app;
        synchronized (this) {
            if (core != null || appContext == null) return;
            Context ctx = appContext.getApplicationContext();
            final SharedPreferences prefs = ctx.getSharedPreferences("driving_feed", Context.MODE_PRIVATE);
            app = ctx.getSharedPreferences("os308", Context.MODE_PRIVATE);
            c = core = new Core(new Store() {
                @Override public String load(String key) { return prefs.getString(key, null); }
                @Override public void save(String key, String value) { prefs.edit().putString(key, value).apply(); }
            });
            api = VehicleApi.get();
        }
        api.addListener(s -> {
            c.onObd(api.lastObd(), MonoClock.SYSTEM.nowMs(), System.currentTimeMillis());
            MyTripRecorder rec = MyTripService.get().recorder();
            if (rec == null) return;
            boolean active = rec.active();
            Object closed = rec.lastClosed();
            if (c.tripClosed(active, closed)) c.finishTrip(System.currentTimeMillis(), ethanolPct(app), closed != null);
        });
    }

    /** Último abastecimento; sem lançamento, o ajuste de combustível do app (mesmo padrão do computador de bordo). */
    private static int ethanolPct(SharedPreferences app) {
        FuelLog log = BoardFeed.get().fuelLog();
        FuelLog.Entry last = null;
        if (log != null) for (FuelLog.Entry e : log.entries()) if (last == null || e.atMs >= last.atMs) last = e;
        return last != null ? last.ethanolPct : app.getInt(BoardFeed.KEY_FUEL, BoardFeed.fuelGasoline());
    }

    private synchronized Core core() { return core; }

    public List<Run> runs(int kind) { Core c = core(); return c == null ? new ArrayList<>() : c.runs(kind); }

    public Run best(int kind) { Core c = core(); return c == null ? null : c.best(kind); }

    public String gearText() { Core c = core(); return c == null ? "–" : c.gearText(MonoClock.SYSTEM.nowMs()); }

    public List<EngineHealth.Trip> healthTrips() { Core c = core(); return c == null ? new ArrayList<>() : c.healthTrips(); }

    public List<EngineHealth.Finding> healthFindings() { Core c = core(); return c == null ? new ArrayList<>() : c.healthFindings(); }

    interface Store {
        String load(String key);
        void save(String key, String value);
    }

    /** Lógica pura, testada na JVM. */
    static final class Core {
        static final int KEEP = 20;
        static final double FULL_THROTTLE_PCT = 70;
        static final long PAIR_MS = 600, GEAR_STALE_MS = 2500;

        private final Store store;
        private final SprintTimer[] timers = {new SprintTimer(0, 60), new SprintTimer(0, 100), new SprintTimer(60, 100)};
        private final double[] timerThrottle = new double[3];
        private final Braking braking = new Braking();
        private final GearLearner gears = new GearLearner(GEARS);
        private final EngineHealth health = new EngineHealth();
        private final List<List<Run>> runs = new ArrayList<>();
        private final Run[] best = new Run[4];

        private long speedAt = Long.MIN_VALUE, rpmAt = Long.MIN_VALUE, throttleAt = Long.MIN_VALUE, shortAt = Long.MIN_VALUE,
                longAt = Long.MIN_VALUE, pairSpeedAt = Long.MIN_VALUE, pairRpmAt = Long.MIN_VALUE, gearAt;
        /** Maior borboleta lida desde a amostra de velocidade anterior; -1 = nenhuma. */
        private double throttleWindow = -1;
        private int gear;
        private boolean wasActive;
        private Object lastClosed;

        Core(Store store) {
            this.store = store;
            for (int k = 0; k < 4; k++) {
                List<Run> l = new ArrayList<>();
                String s = store.load("runs" + k);
                if (s != null) for (String row : s.split(";")) {
                    Run r = Run.parse(row);
                    if (r != null && l.size() < KEEP) l.add(r);
                }
                runs.add(l);
                String b = store.load("best" + k);
                if (b != null) best[k] = Run.parse(b);
            }
            gears.restore(store.load("gear"));
            health.restore(store.load("health"));
        }

        private static VehicleSnapshot.Signal live(VehicleSnapshot s, String id) {
            VehicleSnapshot.Signal g = s == null ? null : s.signals.get(id);
            return g == null || g.state != SignalBank.State.LIVE || g.value == null ? null : g;
        }

        private static Double value(VehicleSnapshot.Signal g) { return g == null ? null : (double) g.value; }

        synchronized void onObd(VehicleSnapshot obd, long nowElapsed, long wallMs) {
            VehicleSnapshot s = obd == null || obd.simulated || !Obd2VehicleProvider.SOURCE_REAL.equals(obd.source) ? null : obd;
            VehicleSnapshot.Signal speed = live(s, "speed_kmh"), rpm = live(s, "rpm"), thr = live(s, "throttle_pct");
            if (thr != null && thr.readAtElapsed > throttleAt) {
                throttleAt = thr.readAtElapsed;
                throttleWindow = Math.max(throttleWindow, thr.value);
                for (int i = 0; i < 3; i++) if (timers[i].running()) timerThrottle[i] = Math.max(timerThrottle[i], thr.value);
            }
            if (speed == null) {
                for (SprintTimer t : timers) t.cancel();
                braking.cancel();
            } else if (speed.readAtElapsed > speedAt) {
                speedAt = speed.readAtElapsed;
                onSpeed(speed.value, speedAt, wallMs, thr == null ? -1 : thr.value);
            }
            gear(speed, rpm, nowElapsed);
            if (rpm != null && rpm.readAtElapsed > rpmAt) {
                rpmAt = rpm.readAtElapsed;
                VehicleSnapshot.Signal st = live(s, "fuel_trim_short_pct"), lt = live(s, "fuel_trim_long_pct");
                Double shortPct = null, longPct = null;
                if (st != null && st.readAtElapsed > shortAt) { shortAt = st.readAtElapsed; shortPct = value(st); }
                if (lt != null && lt.readAtElapsed > longAt) { longAt = lt.readAtElapsed; longPct = value(lt); }
                health.onSample(rpmAt, value(live(s, "coolant_temp_c")), value(rpm), value(speed), longPct, shortPct);
            }
        }

        private void onSpeed(double kmh, long at, long wallMs, double throttleNow) {
            double window = Math.max(throttleWindow, throttleNow);
            for (int i = 0; i < 3; i++) {
                boolean was = timers[i].running();
                SprintTimer.Result r = timers[i].onSpeed(kmh, at);
                double max = was ? Math.max(timerThrottle[i], window) : window;
                timerThrottle[i] = max;
                if (r != null && max > FULL_THROTTLE_PCT) add(i, new Run(wallMs, r.seconds, r.minSeconds, r.maxSeconds));
            }
            throttleWindow = throttleNow;
            Run b = braking.onSpeed(kmh, at, wallMs);
            if (b != null) add(RUN_BRAKE, b);
        }

        private void gear(VehicleSnapshot.Signal speed, VehicleSnapshot.Signal rpm, long now) {
            if (speed == null || rpm == null) {
                gear = 0;
                gearAt = Long.MIN_VALUE;
                gears.learn(null, null);
                return;
            }
            long a = speed.readAtElapsed, b = rpm.readAtElapsed;
            if (Math.abs(a - b) > PAIR_MS) {
                // uma das duas ainda é da passada anterior: espera o par; o que está na tela vence sozinho por idade
                return;
            }
            if (a <= pairSpeedAt || b <= pairRpmAt) return;
            if (pairSpeedAt != Long.MIN_VALUE && a - pairSpeedAt > GEAR_STALE_MS) gears.learn(null, null);
            pairSpeedAt = a;
            pairRpmAt = b;
            gears.learn(value(speed), value(rpm));
            gear = gears.gear(value(speed), value(rpm));
            gearAt = Math.min(a, b);
        }

        synchronized String gearText(long nowElapsed) {
            boolean fresh = gearAt != Long.MIN_VALUE && pairSpeedAt != Long.MIN_VALUE && nowElapsed - gearAt <= GEAR_STALE_MS;
            if (!gears.ready()) return gears.learned() < GEARS ? "aprendendo: " + gears.learned() + " de " + GEARS : "–";
            return fresh && gear > 0 ? gear + "ª (estimada)" : "–";
        }

        private void add(int kind, Run r) {
            List<Run> l = runs.get(kind);
            l.add(0, r);
            if (l.size() > KEEP) l.remove(l.size() - 1);
            StringBuilder b = new StringBuilder();
            for (Run x : l) b.append(b.length() == 0 ? "" : ";").append(x.save());
            store.save("runs" + kind, b.toString());
            if (best[kind] == null || r.seconds < best[kind].seconds) {
                best[kind] = r;
                store.save("best" + kind, r.save());
            }
        }

        /** true uma única vez por fechamento da Minha viagem (inclusive a descartada por curta). */
        synchronized boolean tripClosed(boolean active, Object closed) {
            boolean out = closed != null ? closed != lastClosed : wasActive && !active;
            wasActive = active;
            lastClosed = closed;
            return out;
        }

        /** @param kept false = a Minha viagem descartou o trecho: zera o acumulado sem guardar resumo. */
        synchronized void finishTrip(long wallMs, int ethanolPct, boolean kept) {
            String before = kept ? null : health.save();
            health.finish(wallMs, ethanolPct);
            if (!kept) health.restore(before);
            store.save("health", health.save());
            store.save("gear", gears.save());
        }

        synchronized List<Run> runs(int kind) { return new ArrayList<>(runs.get(kind)); }

        synchronized Run best(int kind) { return best[kind]; }

        synchronized List<EngineHealth.Trip> healthTrips() { return health.trips(); }

        synchronized List<EngineHealth.Finding> healthFindings() { return health.findings(); }
    }

    /** 100 a 0 (o SprintTimer só mede subindo): mesmas regras de margem, intervalo máximo e desistência. */
    private static final class Braking {
        private long lastAt = Long.MIN_VALUE, startLo, startHi;
        private double last, low, start;
        private boolean running;

        void cancel() { running = false; lastAt = Long.MIN_VALUE; }

        Run onSpeed(double kmh, long at, long wallMs) {
            Run out = null;
            if (lastAt == Long.MIN_VALUE || at - lastAt > SprintTimer.MAX_GAP_MS) running = false;
            else {
                if (running && (kmh > low + SprintTimer.DROP_KMH || at - startLo > SprintTimer.MAX_RUN_MS)) running = false;
                if (!running && last >= 100 && kmh < 100) {
                    running = true;
                    startLo = lastAt;
                    startHi = at;
                    start = lastAt + (at - lastAt) * (last - 100) / (last - kmh);
                    low = kmh;
                }
                if (running) {
                    low = Math.min(low, kmh);
                    if (kmh <= SprintTimer.STOPPED_KMH) {
                        running = false;
                        double end = (lastAt + at) / 2.0;
                        if (end > start) out = new Run(wallMs, (end - start) / 1000, Math.max(0, lastAt - startHi) / 1000.0, (at - startLo) / 1000.0);
                    }
                }
            }
            last = kmh;
            lastAt = at;
            return out;
        }
    }
}
