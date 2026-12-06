package br.os308.shell.vehicle;

import android.content.Context;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.HandlerThread;
import android.provider.Settings;

/**
 * Cola Android do {@link CallGuard}: um ContentObserver em {@code Settings.System key_bt_state} (a NWD grava com
 * {@code putInt}, então a notificação é CONFIRMADA por código) mais POLLING de fallback, ambos na MESMA HandlerThread (nunca na
 * principal; serializa as leituras). Cada leitura é carimbada ANTES de ler, com o relógio monotônico do processo
 * ({@link MonoClock#SYSTEM}, o mesmo do provedor OBD). Instância única por processo; {@link #start} é idempotente.
 * Sem teste JVM (Android puro): a política testada está em {@link CallGuard}.
 */
public final class CallMonitor {
    /** Polling de fallback (o observer dá a latência baixa; isto cobre notificação perdida). */
    public static final long POLL_MS = 2000;
    /** Sem provedor OBD Bluetooth ativo ou com a chave desligada: só confere a necessidade (nenhuma leitura de Settings). */
    public static final long IDLE_POLL_MS = 5000;
    private static CallMonitor instance;
    private static volatile Needed needed = new Needed() {
        @Override public boolean needed() { return true; }
    };

    /** O monitor só precisa ler quando há provedor OBD Bluetooth ativo E a chave "Pausar OBD durante chamadas" está ligada. */
    public interface Needed { boolean needed(); }

    private final SettingsCallState reader;
    private final CallGuard guard;
    private final Context app;
    private final MonoClock clock = MonoClock.SYSTEM;
    private HandlerThread thread;
    private Handler handler;
    private ContentObserver observer;

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            boolean n = pollNow();
            Handler h = handler;
            if (h != null) h.postDelayed(this, n ? POLL_MS : IDLE_POLL_MS);
        }
    };

    private CallMonitor(Context ctx, CallGuard guard) {
        this.app = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        this.reader = new SettingsCallState(app);
        this.guard = guard;
    }

    /** Liga o observer + polling uma única vez por processo. */
    public static synchronized CallMonitor start(Context ctx, Needed n) {
        if (n != null) needed = n;
        if (instance == null) {
            instance = new CallMonitor(ctx, CallGuard.shared());
            instance.begin();
        }
        return instance;
    }

    private void begin() {
        thread = new HandlerThread("obd-call-monitor");
        thread.start();
        handler = new Handler(thread.getLooper());
        observer = new ContentObserver(handler) {
            @Override public void onChange(boolean selfChange) { pollNow(); }
        };
        handler.post(new Runnable() {   // registro também fora da thread principal
            @Override public void run() {
                try {
                    app.getContentResolver().registerContentObserver(Settings.System.getUriFor(SettingsCallState.KEY), false, observer);
                } catch (RuntimeException ignored) { /* só o polling */ }
                poll.run();
            }
        });
    }

    /** @return false se não era necessário (nada foi lido). */
    private boolean pollNow() {
        try {
            if (!needed.needed()) return false;
            long at = clock.nowMs();   // carimbo antes da leitura
            guard.onState(reader.callState(), at);
            guard.renotify();          // chave religada no meio da chamada: o provedor (deduplicado por episódio) solta o socket
            return true;
        } catch (RuntimeException ignored) { /* a próxima leitura corrige */ }
        return true;
    }
}
