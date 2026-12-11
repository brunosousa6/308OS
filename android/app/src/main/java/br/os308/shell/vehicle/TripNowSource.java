package br.os308.shell.vehicle;

import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.TimeZone;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import br.os308.shell.core.KeyValueStore;

/**
 * Ponto único para montar {@link TripNowUiModel} com os MESMOS insumos da Home: {@link TripStats#current} (viagem aberta + livro de
 * calibração) e {@link EcoWeekly#evaluate} contra a referência semanal {@link DailyEconomy#build} (mundo real x simulado separados), com
 * a histerese {@link EcoWeekly.Display}. A referência é lida do banco FORA da thread de chamada e refeita só quando muda a versão do
 * histórico, o dia, o livro de calibração ou o mundo; {@link #model} nunca toca o banco. Uma instância por tela (a histerese é por tela).
 * Sem Android (o {@link Executor} é injetável para teste).
 */
public final class TripNowSource {
    private final Executor bg;
    private final EcoWeekly.Display display = new EcoWeekly.Display();
    private final AtomicBoolean busy = new AtomicBoolean();
    private volatile DailyEconomy.WeekRef baseline;
    private long baseVer = Long.MIN_VALUE;
    private int baseDay = -1, baseLedgerVer = -1;
    private boolean baseWorld;
    private int ledgerVer = -1;
    private List<CalibrationLedger.Entry> ledger = Collections.emptyList();
    private volatile TripStats.Current last;

    private static volatile Executor shared;

    public TripNowSource(Executor bg) { this.bg = bg; }

    /** Executor de uma thread (daemon) compartilhado por todas as telas. */
    public static TripNowSource withSharedExecutor() {
        synchronized (TripNowSource.class) {
            if (shared == null) shared = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "trip-now-baseline");
                t.setDaemon(true);
                return t;
            });
        }
        return new TripNowSource(shared);
    }

    /**
     * @param open viagem aberta ({@code MyTripService.get().recorder().current()}); null = sem viagem
     * @param dataAgeMs idade da leitura de velocidade (-1 = sem leitura: dado vencido, nunca "agora")
     * @param prefs livro de calibração (pode ser null em teste) @param repo histórico fechado (null = sem referência)
     * @param range autonomia (opcional) @param simulated mesmo valor usado pela Home (VehicleSnapshot.simulated)
     */
    public TripNowUiModel model(MyTrip open, long dataAgeMs, KeyValueStore prefs, TripRepository repo, RangePresenter range, boolean simulated,
                                long nowMs) {
        if (prefs != null) {
            int v = CalibrationLedger.version(prefs);
            if (v != ledgerVer) { ledger = CalibrationLedger.entries(prefs); ledgerVer = v; }
        }
        TripStats.Current c = TripStats.current(open, dataAgeMs, ledger);
        last = c;
        refreshBaseline(repo, simulated, nowMs);
        EcoWeekly.Result eco = display.update(EcoWeekly.evaluate(c, baseline, simulated));
        return TripNowPresenter.of(c, eco, range, simulated);
    }

    /** Última viagem calculada por {@link #model} (null antes da primeira chamada). */
    public TripStats.Current lastCurrent() { return last; }

    private void refreshBaseline(TripRepository repo, boolean simulatedWorld, long nowMs) {
        if (repo == null || busy.get()) return;
        DailyEconomy.WeekRef b = baseline;
        boolean worldChanged = b != null ? b.simulated != simulatedWorld : baseVer != Long.MIN_VALUE && baseWorld != simulatedWorld;
        if (worldChanged) { display.reset(); baseVer = Long.MIN_VALUE; }
        final long ver = repo.version();
        Calendar cal = Calendar.getInstance();
        final int day = cal.get(Calendar.YEAR) * 400 + cal.get(Calendar.DAY_OF_YEAR);
        if (ver == baseVer && day == baseDay && ledgerVer == baseLedgerVer) return;
        if (!busy.compareAndSet(false, true)) return;
        final int lv = ledgerVer;
        final List<CalibrationLedger.Entry> led = ledger;
        bg.execute(() -> {
            DailyEconomy.WeekRef r;
            try {
                r = DailyEconomy.build(repo.listClosed(), nowMs, TimeZone.getDefault(), led, EcoPolicy.DEFAULT, simulatedWorld).weekRef;
            } catch (RuntimeException e) {
                r = null;   // histórico ilegível: sem referência (SEM_HISTORICO), nunca número inventado
            }
            baseline = r;
            baseWorld = simulatedWorld;
            baseVer = ver;
            baseDay = day;
            baseLedgerVer = lv;
            busy.set(false);
        });
    }
}
