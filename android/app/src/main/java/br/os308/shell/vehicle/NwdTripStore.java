package br.os308.shell.vehicle;

/**
 * Últimos quadros de viagem da NWD (Raise 0x33/0x34/0x35). Valores BRUTOS (unidade do consumo a conferir com o painel);
 * valem como "atuais" por {@link #TTL_MS}. Cada quadro guarda o instante de chegada e se veio de fonte simulada (emulador:
 * regra 3, simulado nunca é real). {@link #get()} é o repositório do app; os testes criam instâncias próprias.
 */
public final class NwdTripStore {
    public static final long TTL_MS = 60_000;
    private static final NwdTripStore I = new NwdTripStore();

    /** Quadro + instante de chegada + marca de simulado. */
    public static final class Stamped {
        public final NwdTripFrame frame;
        public final long atMs;
        public final boolean simulated;

        Stamped(NwdTripFrame frame, long atMs, boolean simulated) {
            this.frame = frame;
            this.atMs = atMs;
            this.simulated = simulated;
        }
    }

    private final Stamped[] last = new Stamped[3];
    private int count;

    public static NwdTripStore get() { return I; }

    public synchronized void put(NwdTripFrame f, long nowMs) { put(f, nowMs, false); }

    /** {@code simulated}: o quadro veio de fonte simulada (emulador); nunca vira dado real. */
    public synchronized void put(NwdTripFrame f, long nowMs, boolean simulated) {
        if (f == null) return;
        last[f.type - NwdTripFrame.INSTANT] = new Stamped(f, nowMs, simulated);
        count++;
    }

    public synchronized int count() { return count; }

    /** Último quadro do tipo (0x33/0x34/0x35) SEM prazo de validade; quem usa decide o que é atual/vencido. null = nunca chegou. */
    public synchronized Stamped latest(int type) {
        int i = type - NwdTripFrame.INSTANT;
        return i < 0 || i >= last.length ? null : last[i];
    }

    /** Esquece tudo (troca de fonte/teste). */
    public synchronized void clear() {
        java.util.Arrays.fill(last, null);
        count = 0;
    }

    private NwdTripFrame fresh(int type, long now) {
        Stamped s = latest(type);
        return s != null && now - s.atMs >= 0 && now - s.atMs <= TTL_MS ? s.frame : null;
    }

    /** Resumo bruto para a tela Viagem; null sem quadro atual. */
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
