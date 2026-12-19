package br.os308.shell.vehicle.command;

import android.content.Context;

import br.os308.shell.vehicle.CanProfile;
import br.os308.shell.vehicle.NwdTripLog;
import br.os308.shell.vehicle.NwdTripStore;

/**
 * Observador de RX sobre o caminho JÁ existente: NwdTripLog (logcat da NWD, canapp_debug=1 + READ_LOGS) -> NwdTripStore. Só LÊ:
 * nunca chama put, nunca abre logcat, UART nem ttyS4 e não instala FrameTap (a vaga única do FrameTap pertence à observação Raise já instalada).
 * Os carimbos têm a base do store, a mesma de {@link #nowMs()}.
 */
public final class NwdStoreRxObserver implements RxObserver {
    private final NwdTripStore store;
    private final Context ctx;
    private final CanProfile profile;

    /** @param profile perfil CAN lido (somente leitura) para o valor LITERAL de canapp_debug; null = "não lido". */
    public NwdStoreRxObserver(NwdTripStore store, Context ctx, CanProfile profile) {
        this.store = store;
        this.ctx = ctx;
        this.profile = profile;
    }

    /** Observador sobre o store compartilhado do processo (só leitura); único ponto do pacote command que nomeia o store. */
    public static NwdStoreRxObserver ofSharedStore(Context ctx, CanProfile profile) {
        return new NwdStoreRxObserver(NwdTripStore.get(), ctx, profile);
    }

    @Override public long nowMs() { return store.nowMs(); }

    @Override public Arrival latest(RaiseTripQuery q) {
        NwdTripStore.Stamped s = store.latest(q.type());
        return s == null ? null : new Arrival(s.frame.hex, s.atMs, s.readMs, s.simulated, s.restored);
    }

    @Override public Health health() {
        long now = store.nowMs(), best = -1;
        for (RaiseTripQuery q : RaiseTripQuery.trio()) {
            NwdTripStore.Stamped s = store.latest(q.type());
            if (s == null || s.simulated || s.restored) continue;
            long age = Math.max(0, now - s.readMs);
            if (best < 0 || age < best) best = age;
        }
        Tri granted = ctx == null ? Tri.UNKNOWN : Tri.of(NwdTripLog.granted(ctx));
        return new Health(Tri.of(NwdTripLog.running()), Tri.of(NwdTripLog.logcatAlive()), granted,
                profile == null ? null : profile.logKeyValue(), best);
    }
}
