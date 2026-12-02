package br.os308.shell.vehicle;

/** Últimos quadros de viagem da NWD. Valores BRUTOS (unidade a conferir com o painel); vencem em {@link #TTL_MS}. */
public final class NwdTripStore {
    public static final long TTL_MS = 60_000;
    private static final NwdTripStore I = new NwdTripStore();
    private final NwdTripFrame[] last = new NwdTripFrame[3];
    private final long[] at = new long[3];
    private int count;

    public static NwdTripStore get() { return I; }

    public synchronized void put(NwdTripFrame f, long nowMs) {
        if (f == null) return;
        int i = f.type - NwdTripFrame.INSTANT;
        last[i] = f;
        at[i] = nowMs;
        count++;
    }

    public synchronized int count() { return count; }

    private NwdTripFrame fresh(int type, long now) {
        int i = type - NwdTripFrame.INSTANT;
        return last[i] != null && now - at[i] >= 0 && now - at[i] <= TTL_MS ? last[i] : null;
    }

    /** Resumo para a tela Viagem; null sem quadro atual. */
    public synchronized String summary(long now) {
        NwdTripFrame f = fresh(NwdTripFrame.INSTANT, now), a = fresh(NwdTripFrame.TRIP_A, now), b = fresh(NwdTripFrame.TRIP_B, now);
        if (f == null && a == null && b == null) return null;
        StringBuilder s = new StringBuilder("NWD (bruto):");
        if (f != null) s.append(" inst ").append(n(f.oil, 1)).append(" · auton ").append(n(f.second, 0));
        if (a != null) s.append(" · A ").append(n(a.oil, 1)).append('/').append(n(a.third, 0));
        if (b != null) s.append(" · B ").append(n(b.oil, 1)).append('/').append(n(b.third, 0));
        return s.toString();
    }

    private static String n(Float v, int dec) { return v == null ? "—" : BoardModel.formatDec(v, dec); }
}
