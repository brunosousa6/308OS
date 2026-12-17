package br.os308.shell.audio;

/**
 * Smart Audio: speed-compensated volume offset (steps above the user's baseline).
 * Pure Java (no Android). Single owner: only this class decides the offset; the Sink applies it.
 * Disabled by default; no production wiring until a caller constructs it and calls tick().
 * Only AA/LOCAL sources are compensated (NWD global EQ is never touched; FM/BT native -> 0).
 * Ramp: 1 step per MIN_APPLY_INTERVAL_MS. Hysteresis on the way down. Reverse/call/source-out: immediate release to 0.
 */
public final class SmartVolumeCoordinator {
    public enum Mode {
        OFF(0, 0), LOW(30, 3), HIGH(20, 5);
        final int kmhPerStep, maxSteps;
        Mode(int k, int m) { kmhPerStep = k; maxSteps = m; }
    }
    public enum Source { AA, LOCAL, FM, BT_NATIVE, CALL, UNKNOWN }

    /** Applies absolute offset (steps over baseline). Returns false if unsupported/failed. */
    public interface Sink {
        boolean applyOffset(int steps);
        default int currentOffset() { return 0; }
        default boolean disable() { return applyOffset(0); }
        default void cancelResume() { }
    }

    public static final double HYSTERESIS_KMH = 5.0;
    public static final long MIN_APPLY_INTERVAL_MS = 2000;

    private static final ThreadLocal<Boolean> DISABLING = new ThreadLocal<>();

    private final Sink sink;
    private Mode mode = Mode.OFF;      // default: disabled
    private int offset;                // steps currently applied
    private long lastAppliedMs = -1;
    private boolean unsupported;

    public SmartVolumeCoordinator(Sink sink) {
        this.sink = sink;
        offset = sink == null ? 0 : Math.max(0, sink.currentOffset());
    }

    public synchronized void setMode(Mode m) {
        Mode n = m == null ? Mode.OFF : m;
        if (n == mode) {
            if (n == Mode.OFF) {
                if (offset != 0) disable();
                offset = 0;
                if (sink != null) sink.cancelResume();
            }
            return;
        }
        mode = n;
        unsupported = false;
        if (n == Mode.OFF) disable();
        else if (offset > 0) apply(offset, -1);
    }
    public synchronized Mode mode() { return mode; }
    public synchronized int offset() { return offset; }
    public synchronized boolean isUnsupported() { return unsupported; }

    /** User changed volume manually: current level is the new baseline; drop offset without touching the sink. */
    public synchronized void onManualAdjust(long nowMs) {
        offset = 0;
        lastAppliedMs = nowMs;
    }

    public synchronized int tick(long nowMs, Source source, double speedKmh, boolean speedFresh,
                                 boolean reversing, boolean inCall) {
        if (mode == Mode.OFF || unsupported) return offset;
        boolean eligible = (source == Source.AA || source == Source.LOCAL) && !reversing && !inCall;
        if (!eligible) { release(); return offset; }
        if (!speedFresh || Double.isNaN(speedKmh) || Double.isInfinite(speedKmh) || speedKmh < 0) return offset;
        int up = (int) Math.floor(speedKmh / mode.kmhPerStep);
        int down = (int) Math.floor((speedKmh + HYSTERESIS_KMH) / mode.kmhPerStep);
        int raw = up > offset ? up : down < offset ? down : offset;
        int target = Math.max(0, Math.min(mode.maxSteps, raw));
        if (target == offset) return offset;
        if (lastAppliedMs >= 0 && nowMs - lastAppliedMs < MIN_APPLY_INTERVAL_MS) return offset;
        apply(offset + Integer.signum(target - offset), nowMs);
        return offset;
    }

    private void release() { if (offset != 0) apply(0, -1); }

    private void disable() {
        if (offset == 0) return;
        boolean ok;
        DISABLING.set(Boolean.TRUE);
        try { ok = sink != null && sink.disable(); }
        finally { DISABLING.remove(); }
        if (!ok) { unsupported = true; return; }
        offset = 0;
        lastAppliedMs = -1;
    }

    static boolean isDisabling() { return Boolean.TRUE.equals(DISABLING.get()); }

    private void apply(int steps, long nowMs) {
        boolean ok = sink != null && sink.applyOffset(steps);
        if (!ok) { unsupported = true; return; }
        offset = steps;
        if (nowMs >= 0) lastAppliedMs = nowMs;
    }
}
