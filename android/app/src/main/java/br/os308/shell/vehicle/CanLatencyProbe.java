package br.os308.shell.vehicle;

import android.util.Log;

import java.io.File;
import java.util.Arrays;

/**
 * CAN-01: instrumentação de latência (somente medição; não altera dados nem o tick da VehicleApi).
 * Carimbos: T0-A (onTransact do NwdCanBinderLink), T1-A (NwdCarMerger.onCarInfo), T2-A (NwdCanProvider.read),
 * T3 (BoardFeed.onVehicle). Canais: 0 = velocidade (renovação com evidência) e 1 = campo lento (temperatura externa).
 *
 * <p>Ativação: arquivo-flag {@code <getExternalFilesDir>/canlat.on} (campo: {@code adb shell touch
 * /sdcard/Android/data/br.os308.shell/files/canlat.on}; desligar com {@code rm}; no flavor eval o pacote é
 * {@code br.os308.shell.eval}). Sem pref, sem permissão, sem setprop. O flag é conferido no máximo a cada 10 s, só pelo
 * tick (nunca por quadro nem na thread do Binder); o estado é um {@code volatile boolean}: desligada, cada gancho custa
 * uma leitura de boolean.
 *
 * <p>Relógios: durações em mono SYSTEM (nanoTime/1e6); o resumo traz também civil (currentTimeMillis) e ELAPSED para
 * correlacionar com o logcat. Resumo a cada 30 s na tag {@code 308os.canlat}, em {@code key=value}.
 */
public final class CanLatencyProbe {
    public static final String TAG = "308os.canlat";
    public static final String FLAG_NAME = "canlat.on";
    static final int CAP = 256;
    static final long POLL_MS = 10_000L, SUMMARY_MS = 30_000L;

    /** Fonte do flag (injetável em teste). */
    public interface FlagSource { boolean isOn(); }

    public static final int CB_GAP = 0, SPEED_RENEW_GAP = 1, T0_T1 = 2, T0_T2_SPEED = 3, T0_T3_SPEED = 4, T2_T3 = 5,
            READ_GAP = 6, T0_T2_SLOW = 7, T0_T3_SLOW = 8;
    static final String[] NAMES = {"cb_gap", "speed_renew_gap", "t0_t1", "t0_t2_speed", "t0_t3_speed", "t2_t3", "read_gap_t2b",
            "t0_t2_slow", "t0_t3_slow"};

    private static final CanLatencyProbe INSTANCE = new CanLatencyProbe(true);
    /** Único campo lido nos ganchos quando desligada. */
    public static volatile boolean on;

    public static CanLatencyProbe get() { return INSTANCE; }

    /** Chamado uma vez (VehicleApi.attach). Dir nulo = sem flag. */
    public static void init(File dir) {
        if (dir == null) { INSTANCE.setSource(null); return; }
        final File f = new File(dir, FLAG_NAME);
        INSTANCE.setSource(new FlagSource() { @Override public boolean isOn() { return f.exists(); } });
    }

    private final boolean isStatic;
    private boolean selfOn;
    private FlagSource source;
    private long nextPoll = Long.MIN_VALUE, nextSummary;
    private final long[][] ring = new long[NAMES.length][CAP];
    private final int[] count = new int[NAMES.length];
    private long lastCb = -1, lastRenew = -1, lastRead = -1;
    private final long[] t0 = {-1, -1}, t2 = {-1, -1};
    private long overrun, callbacks, renewals;

    private CanLatencyProbe(boolean isStatic) { this.isStatic = isStatic; }

    /** Instância independente do static (testes). */
    static CanLatencyProbe forTest(FlagSource s) {
        CanLatencyProbe p = new CanLatencyProbe(false);
        p.source = s;
        return p;
    }

    synchronized void setSource(FlagSource s) { source = s; }

    boolean enabled() { return isStatic ? on : selfOn; }

    private void setEnabled(boolean v) { if (isStatic) on = v; else selfOn = v; }

    /** Tick (VehicleApi.step, ~1 Hz): reavalia o flag a cada 10 s e emite o resumo a cada 30 s. */
    public void poll(long monoMs, long wallMs, long elapsedMs) {
        FlagSource s = null;
        boolean due;
        synchronized (this) {
            due = monoMs >= nextPoll;
            if (due) { nextPoll = monoMs + POLL_MS; s = source; }
        }
        String out = null;
        if (due) {
            boolean want = false;
            if (s != null) {
                try { want = s.isOn(); } catch (RuntimeException e) { want = false; }
            }
            synchronized (this) {
                if (want != enabled()) {
                    setEnabled(want);
                    if (want) { reset(); nextSummary = monoMs + SUMMARY_MS; }
                    out = want ? "start clocks=mono(nanoTime),civil(currentTimeMillis),elapsed" : "stop";
                }
            }
        }
        if (out == null) {
            synchronized (this) {
                if (enabled() && monoMs >= nextSummary) { nextSummary = monoMs + SUMMARY_MS; out = summary(wallMs, elapsedMs); }
            }
        }
        if (out != null) Log.i(TAG, "canlat " + out);
    }

    private void reset() {
        for (long[] r : ring) Arrays.fill(r, 0);
        Arrays.fill(count, 0);
        lastCb = lastRenew = lastRead = -1;
        t0[0] = t0[1] = t2[0] = t2[1] = -1;
        overrun = callbacks = renewals = 0;
    }

    private void put(int seg, long v) {
        ring[seg][count[seg] % CAP] = v < 0 ? 0 : v;
        count[seg]++;
    }

    // ---- ganchos (chamadores testam CanLatencyProbe.on antes)

    /** T0-A: chegada do callback Binder. */
    public synchronized void onCallback(long monoMs) {
        if (!enabled()) return;
        callbacks++;
        if (lastCb >= 0) put(CB_GAP, monoMs - lastCb);
        lastCb = monoMs;
    }

    /** T1-A: entrada no merger; {@code t0Mono} = receivedAtMs (mono do T0). Renovação decidida pelo merger. */
    public synchronized void onMerge(long t0Mono, long t1Mono, boolean speedRenewed, boolean slowRenewed) {
        if (!enabled()) return;
        put(T0_T1, t1Mono - t0Mono);
        if (speedRenewed) {
            renewals++;
            if (lastRenew >= 0) put(SPEED_RENEW_GAP, t0Mono - lastRenew);
            lastRenew = t0Mono;
            arm(0, t0Mono);
        }
        if (slowRenewed) arm(1, t0Mono);
    }

    private void arm(int ch, long t) {
        if (t0[ch] >= 0) overrun++;
        t0[ch] = t;
        t2[ch] = -1;
    }

    /** T2-A: leitura do provider (também cadência do passo, T2b). */
    public synchronized void onRead(long monoMs) {
        if (!enabled()) return;
        if (lastRead >= 0) put(READ_GAP, monoMs - lastRead);
        lastRead = monoMs;
        if (t0[0] >= 0 && t2[0] < 0) { t2[0] = monoMs; put(T0_T2_SPEED, monoMs - t0[0]); }
        if (t0[1] >= 0 && t2[1] < 0) { t2[1] = monoMs; put(T0_T2_SLOW, monoMs - t0[1]); }
    }

    /** T3: publicação no BoardModel (mono SYSTEM). */
    public synchronized void onBoard(long monoMs) {
        if (!enabled()) return;
        for (int ch = 0; ch < 2; ch++) {
            if (t0[ch] < 0 || t2[ch] < 0) continue;
            put(ch == 0 ? T0_T3_SPEED : T0_T3_SLOW, monoMs - t0[ch]);
            if (ch == 0) put(T2_T3, monoMs - t2[0]);
            t0[ch] = -1;
            t2[ch] = -1;
        }
    }

    /** {n, mediana, p90, max} em ms. */
    synchronized long[] stats(int seg) {
        int n = Math.min(count[seg], CAP);
        if (n == 0) return new long[]{0, 0, 0, 0};
        long[] a = Arrays.copyOf(ring[seg], n);
        Arrays.sort(a);
        return new long[]{n, a[(n - 1) / 2], a[Math.min(n - 1, (int) Math.ceil(0.9 * n) - 1)], a[n - 1]};
    }

    synchronized String summary(long wallMs, long elapsedMs) {
        StringBuilder sb = new StringBuilder(320);
        sb.append("sum civil=").append(wallMs).append(" elapsed=").append(elapsedMs).append(" cb=").append(callbacks)
                .append(" speed_renew=").append(renewals).append(" overrun=").append(overrun);
        for (int i = 0; i < NAMES.length; i++) {
            long[] s = stats(i);
            sb.append(' ').append(NAMES[i]).append("=n").append(s[0]).append('/').append(s[1]).append('/').append(s[2])
                    .append('/').append(s[3]);
        }
        sb.append(" fmt=n/med/p90/max_ms");
        return sb.toString();
    }

    synchronized boolean anyRecorded() {
        for (int c : count) if (c > 0) return true;
        return callbacks > 0 || renewals > 0;
    }

    synchronized int total(int seg) { return count[seg]; }
}
