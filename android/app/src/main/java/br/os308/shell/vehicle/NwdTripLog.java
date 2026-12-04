package br.os308.shell.vehicle;

import android.content.Context;
import android.content.pm.PackageManager;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

/**
 * Lê do logcat SÓ a tag CAN da NWD (quadros de viagem 2E33/34/35). Somente leitura: não envia nada à caixa CAN nem muda
 * configuração. Desligado por padrão; exige READ_LOGS concedida à mão (pm grant) e o log da NWD ligado (canapp_debug).
 * Formato e envio espontâneo NÃO verificados na central.
 */
public final class NwdTripLog {
    public static final String KEY = "nwd_trip_log";
    private static Process proc;

    private NwdTripLog() {}

    public static boolean granted(Context c) {
        return c.checkPermission("android.permission.READ_LOGS", android.os.Process.myPid(), android.os.Process.myUid()) == PackageManager.PERMISSION_GRANTED;
    }

    public static synchronized boolean running() { return proc != null; }

    public static synchronized void apply(Context c, boolean on) {
        if (!on || !granted(c)) {
            if (proc != null) proc.destroy();
            proc = null;
            return;
        }
        if (proc != null) return;
        final Process p;
        try {
            p = new ProcessBuilder("logcat", "-v", "brief", "-T", "1", "-s", "CAN:V").redirectErrorStream(true).start();
        } catch (IOException e) {
            return;
        }
        proc = p;
        Thread t = new Thread(() -> read(p), "nwd-trip-log");
        t.setDaemon(true);
        t.start();
    }

    private static void read(Process p) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
            String l;
            // emulador: o "logcat da NWD" só pode vir do simulador (regra 3) => quadro marcado simulado
            while ((l = r.readLine()) != null) {
                NwdTripFrame f = NwdTripFrame.fromLog(l);
                if (f != null) NwdTripStore.get().put(f, System.currentTimeMillis(), br.os308.shell.core.Emulator.is());
            }
        } catch (IOException ignored) {
            // processo encerrado
        }
        synchronized (NwdTripLog.class) { if (proc == p) proc = null; }
    }
}
