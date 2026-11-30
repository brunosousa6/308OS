package br.os308.nwdsim;

import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;

/**
 * Base dos serviços simulados: trava de emulador no onCreate/onBind, Binder cru (onTransact manual, sem AIDL), registro de
 * QUEM chamou e de qualquer transação fora da lista que o Shell deveria usar (VIOLAÇÃO). Os serviços ficam rodando por
 * startService (o Shell faz bind com flags 0 e nunca cria o serviço da NWD).
 */
public abstract class SimServiceBase extends Service {
    private boolean blocked;
    private final Binder stub = new Binder() {
        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (code == IBinder.INTERFACE_TRANSACTION) {
                reply.writeString(descriptor());
                return true;
            }
            String who = caller();
            try {
                data.enforceInterface(descriptor());
            } catch (SecurityException e) {
                SimLog.post(SimServiceBase.this, SimLog.VIOL, tag(), "tx " + code + " com descritor errado, de " + who);
                throw e;
            }
            boolean handled = handle(code, data, reply, who);
            if (!handled) {
                SimLog.post(SimServiceBase.this, SimLog.VIOL, tag(), "tx " + code + " FORA DA LISTA do Shell, de " + who);
                if ((flags & FLAG_ONEWAY) == 0) reply.writeException(new UnsupportedOperationException("tx " + code));
            }
            return true;
        }
    };

    /** Rótulo curto do simulador nos logs ("can", "bt", "setting", "radio"). */
    protected abstract String tag();

    /** Descritor do Binder (mesmo texto que o Shell escreve no token). */
    protected abstract String descriptor();

    /**
     * Trata uma transação. Devolve false se o código não está na lista do Shell. Responder com reply.writeNoException() etc.
     * Chamado em thread de Binder: nada pesado.
     */
    protected abstract boolean handle(int code, Parcel data, Parcel reply, String caller) throws RemoteException;

    /** Depois da trava: registrar receivers, threads etc. */
    protected void onReady() {}

    protected void onShutdown() {}

    /** Comando por startService explícito (ACTION_CONTROL ou ACTION_HUB). */
    protected void onControl(Intent i) {}

    protected final boolean isBlocked() { return blocked; }

    private String caller() {
        int uid = Binder.getCallingUid();
        String[] p = getPackageManager().getPackagesForUid(uid);
        return (p == null || p.length == 0 ? "uid " + uid : p[0]) + "(" + uid + ")";
    }

    @Override public void onCreate() {
        super.onCreate();
        if (SimGuard.blocked(this)) {      // 1ª coisa: nada é registrado se for a central
            blocked = true;
            stopSelf();
            return;
        }
        onReady();
    }

    @Override public IBinder onBind(Intent intent) {
        return blocked ? null : stub;
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (blocked) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null) onControl(intent);
        return START_STICKY;
    }

    @Override public void onDestroy() {
        if (!blocked) onShutdown();
        super.onDestroy();
    }
}
