package br.os308.shell.vehicle;

import android.content.Context;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.HandlerThread;
import android.provider.Settings;

import br.os308.shell.media.CallStateHub;

/**
 * MEDIA-01: a OBSERVAÇÃO do estado de chamada é independente do OBD: toda leitura é publicada no {@link CallStateHub} (consumido pelo
 * AA embutido), mesmo sem provedor OBD e com "Pausar OBD durante chamadas" desligado. A alimentação do {@link CallGuard} (política
 * do OBD, com o assentamento de 10 s) continua condicionada a {@link Needed}, como antes.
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
    /** Padrão: o OBD NÃO precisa (a política do OBD só é alimentada depois que o VehicleApi registra o seu {@link Needed}). */
    private static volatile Needed needed = new Needed() {
        @Override public boolean needed() { return false; }
    };

    /** O monitor só precisa ler quando há provedor OBD Bluetooth ativo E a chave "Pausar OBD durante chamadas" está ligada. */
    public interface Needed { boolean needed(); }

    private final SettingsCallState reader;
    private final CallGuard guard;
    private final CallStateHub hub;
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

    private CallMonitor(Context ctx, CallGuard guard, CallStateHub hub) {
        this.app = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        this.reader = new SettingsCallState(app);
        this.guard = guard;
        this.hub = hub;
    }

    /** Liga o observer + polling uma única vez por processo. {@code n} (OBD) só governa a alimentação do {@link CallGuard}. */
    public static synchronized CallMonitor start(Context ctx, Needed n) {
        if (n != null) needed = n;
        if (instance == null) {
            instance = new CallMonitor(ctx, CallGuard.shared(), CallStateHub.shared());
            instance.begin();
        }
        return instance;
    }

    /** Consumidor que não é o OBD (AA embutido): garante a observação sem tocar na política do OBD. Idempotente. */
    public static CallMonitor start(Context ctx) { return start(ctx, null); }

    private void begin() {
        thread = new HandlerThread("obd-call-monitor");
        thread.start();
        handler = new Handler(thread.getLooper());
        hub.setRefresher(new Runnable() {   // ouvinte novo (bind/rebind do AA): lê já, na thread do monitor
            @Override public void run() {
                Handler h = handler;
                if (h != null) h.post(new Runnable() { @Override public void run() { pollNow(); } });
            }
        });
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

    /** @return false se ninguém precisa do polling rápido (nem o OBD nem ouvinte do hub). */
    private boolean pollNow() {
        try {
            boolean obd = needed.needed();
            if (!obd && !hub.hasListeners()) return false;   // sem consumidor: nada é lido (o observer ainda chama aqui e relê)
            long at = clock.nowMs();   // carimbo antes da leitura
            publish(hub, guard, obd, reader.callState(), at);
            return true;
        } catch (RuntimeException ignored) { /* a próxima leitura corrige */ }
        return true;
    }

    /**
     * Distribui UMA leitura: o hub (AA/consumidores gerais) recebe SEMPRE, independente do OBD e da preferência de pausa; o
     * {@link CallGuard} do OBD só quando {@code obdNeeded} (comportamento anterior, inclusive o renotify). Puro: testável em JVM.
     */
    public static void publish(CallStateHub hub, CallGuard guard, boolean obdNeeded, CallState st, long atMs) {
        if (hub != null) hub.update(st, atMs);
        if (obdNeeded && guard != null) {
            guard.onState(st, atMs);
            guard.renotify();      // chave religada no meio da chamada: o provedor (deduplicado por episódio) solta o socket
        }
    }
}
