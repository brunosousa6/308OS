package br.os308.shell.vehicle;

import android.content.Context;
import android.content.pm.PackageManager;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;

import br.os308.shell.core.KeyValueStore;

/**
 * Lê do logcat SÓ a tag CAN da NWD: os quadros do computador de bordo original (Raise, formato FD, ver {@link NwdTripFrame}).
 * Somente leitura: não envia nada à caixa CAN nem muda configuração. Liga por padrão quando READ_LOGS está concedida (pm grant)
 * e o log da NWD está ligado (canapp_debug=1). Thread própria; se o logcat morrer, reinicia com recuo (1 s até 30 s).
 */
public final class NwdTripLog {
    public static final String KEY = "nwd_trip_log";
    private static Loop loop;
    private static Thread thread;

    private NwdTripLog() {}

    public static boolean granted(Context c) {
        return c.checkPermission("android.permission.READ_LOGS", android.os.Process.myPid(), android.os.Process.myUid()) == PackageManager.PERMISSION_GRANTED;
    }

    /** O usuário quer a leitura: escolha explícita, senão ligada quando a permissão existe. */
    public static boolean wanted(Context c, KeyValueStore prefs) { return prefs.getBool(KEY, granted(c)); }

    public static synchronized boolean running() { return loop != null; }

    public static synchronized void apply(Context c, boolean on) {
        if (!on || !granted(c)) {
            stopLocked();
            return;
        }
        if (loop != null) return;
        loop = new Loop(new LogcatSource(), NwdTripStore.get(), br.os308.shell.core.Emulator.is());
        thread = new Thread(loop, "nwd-trip-log");
        thread.setDaemon(true);
        thread.start();
    }

    private static void stopLocked() {
        if (loop != null) loop.stop();
        loop = null;
        thread = null;
    }

    /** Fonte de linhas (o logcat); abstraída para teste. */
    interface Source {
        InputStream open() throws IOException;

        /** Encerra o que {@link #open()} abriu; seguro chamar a qualquer momento e mais de uma vez. */
        void close();
    }

    static final class LogcatSource implements Source {
        private Process p;

        @Override public synchronized InputStream open() throws IOException {
            p = new ProcessBuilder("logcat", "-v", "brief", "-T", "1", "-s", "CAN:V").redirectErrorStream(true).start();
            return p.getInputStream();
        }

        @Override public synchronized void close() {
            if (p != null) p.destroy();
            p = null;
        }
    }

    /** Laço de leitura com reinício e recuo exponencial. */
    static final class Loop implements Runnable {
        private final Source src;
        private final NwdTripStore store;
        private final boolean simulated;
        private final long minBackoffMs, maxBackoffMs;
        private final Object lock = new Object();
        private volatile boolean stop;
        private volatile int starts;

        Loop(Source src, NwdTripStore store, boolean simulated) { this(src, store, simulated, 1000, 30_000); }

        Loop(Source src, NwdTripStore store, boolean simulated, long minBackoffMs, long maxBackoffMs) {
            this.src = src;
            this.store = store;
            this.simulated = simulated;
            this.minBackoffMs = minBackoffMs;
            this.maxBackoffMs = maxBackoffMs;
        }

        int starts() { return starts; }

        void stop() {
            stop = true;
            src.close();
            synchronized (lock) { lock.notifyAll(); }
        }

        @Override public void run() {
            long back = minBackoffMs;
            while (!stop) {
                long t0 = System.currentTimeMillis();
                try {
                    InputStream in = src.open();
                    starts++;
                    if (stop) break;
                    try (BufferedReader r = new BufferedReader(new InputStreamReader(in))) {
                        String l;
                        while (!stop && (l = r.readLine()) != null) {
                            NwdTripFrame f = NwdTripFrame.fromLog(l);
                            // emulador: o "logcat da NWD" só pode vir do simulador (regra 3) => quadro marcado simulado
                            if (f != null) store.put(f, System.currentTimeMillis(), simulated);
                        }
                    }
                } catch (IOException | RuntimeException ignored) {
                    // processo encerrado/falhou: reinicia abaixo
                } finally {
                    src.close();
                }
                if (stop) break;
                if (System.currentTimeMillis() - t0 > 60_000) back = minBackoffMs;   // rodou bem: recomeça o recuo
                synchronized (lock) {
                    long until = System.currentTimeMillis() + back;
                    long left;
                    while (!stop && (left = until - System.currentTimeMillis()) > 0) {
                        try {
                            lock.wait(left);
                        } catch (InterruptedException e) {
                            stop = true;
                        }
                    }
                }
                back = Math.min(back * 2, maxBackoffMs);
            }
        }
    }
}
