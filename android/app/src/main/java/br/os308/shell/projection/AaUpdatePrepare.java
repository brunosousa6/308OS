package br.os308.shell.projection;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.app.ActivityManager;
import android.os.IBinder;
import android.os.RemoteException;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import br.os308.aaengine.IAaEngine;

/**
 * Lado do Shell da preparação para atualização do motor Android Auto (308 OS). BLOQUEANTE: chamar só de thread de fundo
 * (o {@link br.os308.shell.PrepareUpdateReceiver} usa goAsync + thread própria). Liga ao :aa SEM BIND_AUTO_CREATE: se o processo
 * do motor não está rodando, não o cria só para desligá-lo; se o motor já está de pé, pede {@code prepareForUpdate} e desliga.
 */
public final class AaUpdatePrepare {
    /** Quanto esperar o onServiceConnected de um :aa já rodando (o bind sem AUTO_CREATE nunca conecta a um serviço parado). */
    static final long BIND_WAIT_MS = 1500L;

    private AaUpdatePrepare() { }

    /**
     * @param hold true = preparar (retém a autoconexão e encerra a sessão); false = cancelar a retenção
     * @return linha "aa=..." (ver {@link IAaEngine#prepareForUpdate}); nunca lança
     */
    public static String run(Context ctx, boolean hold, long timeoutMs) {
        final Context app = ctx.getApplicationContext();   // o Context de um BroadcastReceiver não pode ligar serviços
        final CountDownLatch up = new CountDownLatch(1);
        final AtomicReference<IAaEngine> ref = new AtomicReference<>();
        final ServiceConnection conn = new ServiceConnection() {
            @Override public void onServiceConnected(ComponentName n, IBinder b) { ref.set(IAaEngine.Stub.asInterface(b)); up.countDown(); }
            @Override public void onServiceDisconnected(ComponentName n) { }
        };
        boolean bound = false;
        try {
            Intent i = new Intent().setComponent(new ComponentName(app.getPackageName(), AndroidAaEngine.SERVICE_CLASS));
            bound = app.bindService(i, conn, 0);   // flags 0: sem BIND_AUTO_CREATE
            if (!bound || !up.await(BIND_WAIT_MS, TimeUnit.MILLISECONDS) || ref.get() == null) {
                return bindFailed(hold, aaProcessRunning(app));
            }
            return ref.get().prepareForUpdate(hold, timeoutMs);
        } catch (RemoteException | RuntimeException e) {
            return "aa=error;detail=" + e.getClass().getSimpleName();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "aa=error;detail=interrupted";
        } finally {
            try { app.unbindService(conn); } catch (RuntimeException ignored) { }
        }
    }

    /** Existe processo do motor (nome terminando em ":aa") entre os processos rodando do app? Falha de consulta = true (não afirma menos que o seguro). */
    static boolean aaProcessRunning(Context app) {
        try {
            ActivityManager am = (ActivityManager) app.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return true;
            List<ActivityManager.RunningAppProcessInfo> l = am.getRunningAppProcesses();
            if (l == null) return true;
            String[] names = new String[l.size()];
            for (int i = 0; i < names.length; i++) names[i] = l.get(i).processName;
            return hasAaProcess(names);
        } catch (RuntimeException e) {
            return true;
        }
    }

    /** Puro: algum nome de processo termina em ":aa". */
    public static boolean hasAaProcess(String[] processNames) {
        if (processNames == null) return false;
        for (String n : processNames) if (n != null && n.endsWith(":aa")) return true;
        return false;
    }

    /**
     * O bind ao :aa não conectou no prazo. Com o processo inexistente nada a liberar ({@link #notRunning}); com o processo vivo
     * o motor pode estar com USB/áudio abertos e a retenção do :aa NÃO foi tocada: nada é afirmado como liberado (unconfirmed).
     */
    public static String bindFailed(boolean hold, boolean aaProcessAlive) {
        if (!aaProcessAlive) return notRunning(hold);
        return hold ? "aa=unconfirmed;hold=shell;session=unknown;usb=unconfirmed;audio=unconfirmed"
                : "aa=unconfirmed;hold=off;engine_hold=unconfirmed";
    }

    /** Sem processo :aa: não há sessão, USB nem áudio do motor a liberar (a retenção do Shell, {@link AaUpdateHold}, já vale). */
    public static String notRunning(boolean hold) {
        return hold ? "aa=not-running;hold=shell;session=none;usb=released;audio=released" : "aa=not-running;hold=off";
    }

    /** Junta as linhas de AA e OBD num único resultado de `am broadcast` (puro). */
    public static String merge(String aa, String obd) {
        return (aa == null ? "aa=unknown" : aa) + ";" + (obd == null ? "obd=unknown" : obd);
    }
}
