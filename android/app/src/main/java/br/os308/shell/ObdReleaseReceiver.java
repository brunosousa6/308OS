package br.os308.shell;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.VehicleApi;

/**
 * Libera/retoma o adaptador OBD-II por comando do PC, ANTES de reinstalar o APK (runbook):
 * <pre>
 *   am broadcast -n br.os308.shell/.ObdReleaseReceiver -a br.os308.shell.action.OBD_RELEASE
 *   am broadcast -n br.os308.shell/.ObdReleaseReceiver -a br.os308.shell.action.OBD_RESUME
 * </pre>
 * Não exportado: só o próprio app e uid root/system o alcançam (o ADB desta central é root). Não cria a VehicleApi:
 * com o processo frio não há socket a fechar e nada é ligado.
 */
public final class ObdReleaseReceiver extends BroadcastReceiver {
    public static final String ACTION_RELEASE = "br.os308.shell.action.OBD_RELEASE";
    /** Lê os códigos do ABS assim que o carro estiver parado (ADR-029; só leitura). */
    public static final String ACTION_ABS_READ = "br.os308.shell.action.ABS_READ";
    public static final String ACTION_RESUME = "br.os308.shell.action.OBD_RESUME";

    /**
     * Corpo compartilhado com o {@link PrepareUpdateReceiver} (um só caminho de liberação do OBD). BLOQUEIA ao liberar: chamar
     * em fundo. Devolve "obd=released" / "obd=resumed" / "obd=not-started" (VehicleApi ainda não criada: nenhum socket aberto).
     */
    static String applyObd(boolean release) {
        final VehicleApi api = VehicleApi.peek();
        if (api == null) {
            Log.i(Obd2VehicleProvider.LOG_TAG, "liberação ignorada: VehicleApi não iniciada (sem socket aberto)");
            return "obd=not-started";
        }
        api.setObdReleased(release);
        return release ? "obd=released" : "obd=resumed";
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        final String action = intent == null ? null : intent.getAction();
        if (ACTION_ABS_READ.equals(action)) {
            br.os308.shell.vehicle.AbsProbe.request(android.os.SystemClock.elapsedRealtime());
            setResultData("abs=pedido");
            return;
        }
        final boolean release = ACTION_RELEASE.equals(action);
        if (!release && !ACTION_RESUME.equals(action)) return;
        final br.os308.shell.vehicle.ObdOwnership owner = br.os308.shell.vehicle.ObdOwnership.get();
        owner.attachContext(context);
        if (release) owner.suspend();   // O-08: para OBD/viagem já; a trava só é devolvida depois de liberar o socket
        else owner.resume();
        if (VehicleApi.peek() == null) {
            applyObd(release);   // só registra: nada a fazer, nenhuma thread
            if (release) owner.releaseHandle();
            return;
        }
        final PendingResult pending = goAsync();
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String r = applyObd(release);
                    if (release) owner.releaseHandle();   // socket já fechado: o processo novo pode assumir
                    pending.setResultData(r);
                } finally { pending.finish(); }
            }
        }, "obd-release");
        t.setDaemon(true);
        t.start();
    }
}
