/** Standalone speed compensation policy; no I/O and no automatic control over call audio. */
public final class SmartVolumePolicy308 {
    public enum Mode {
        OFF(0,0), LOW(30,3), HIGH(20,5);
        final int kmhPerStep, maxSteps;
        Mode(int k, int m) { kmhPerStep=k; maxSteps=m; }
    }
    public enum Source { AA, LOCAL, FM, BT_NATIVE, CALL, UNKNOWN }
    public static final double HYSTERESIS_KMH = 5.0;
    public static final long MIN_APPLY_INTERVAL_MS = 2000;
    private SmartVolumePolicy308() { }

    public static int target(Mode mode, Source source, Double speedKmh, boolean speedFresh,
                             boolean reversing, boolean inCall, int currentSteps) {
        if (mode == null || source == null || mode == Mode.OFF) return 0;
        if (inCall || reversing || source == Source.CALL) return 0;
        if (!speedFresh || speedKmh == null || !Double.isFinite(speedKmh) || speedKmh < 0) return currentSteps;
        int cur = Math.max(0, Math.min(mode.maxSteps, currentSteps));
        int up = (int)Math.floor(speedKmh / mode.kmhPerStep);
        int down = (int)Math.floor((speedKmh + HYSTERESIS_KMH) / mode.kmhPerStep);
        int raw = up > cur ? up : down < cur ? down : cur;
        return Math.max(0, Math.min(mode.maxSteps, raw));
    }

    /** At most one step per call and at most one adjustment every MIN_APPLY_INTERVAL_MS. */
    public static int nextStep(int current, int target, long nowMs, long lastAppliedMs) {
        if (nowMs < 0 || (lastAppliedMs >= 0 && nowMs - lastAppliedMs < MIN_APPLY_INTERVAL_MS)) return current;
        if (target == current) return current;
        return current + Integer.signum(target-current);
    }
}
