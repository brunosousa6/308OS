package br.os308.shell.projection;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.RemoteException;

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
                return notRunning(hold);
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

    /** Sem processo :aa: não há sessão, USB nem áudio do motor a liberar (a retenção do Shell, {@link AaUpdateHold}, já vale). */
    public static String notRunning(boolean hold) {
        return hold ? "aa=not-running;hold=shell;session=none;usb=released;audio=released" : "aa=not-running;hold=off";
    }

    /** Junta as linhas de AA e OBD num único resultado de `am broadcast` (puro). */
    public static String merge(String aa, String obd) {
        return (aa == null ? "aa=unknown" : aa) + ";" + (obd == null ? "obd=unknown" : obd);
    }
}
