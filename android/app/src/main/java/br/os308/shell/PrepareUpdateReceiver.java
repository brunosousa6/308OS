package br.os308.shell;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.util.Log;

import br.os308.shell.projection.AaImmersive;
import br.os308.shell.projection.AaUpdateHold;
import br.os308.shell.projection.AaUpdatePrepare;
import br.os308.shell.projection.EmbeddedAaProjection;
import br.os308.shell.projection.ProjectionHub;

/**
 * Preparação explícita para atualizar o APK (308 OS), SEM depender de onDestroy (a atualização mata os processos sem passar por
 * ele). Comandos do PC (runbook), ANTES de {@code pm install -r}:
 * <pre>
 *   am broadcast -n br.os308.shell/.PrepareUpdateReceiver -a br.os308.shell.action.PREPARE_UPDATE
 *   am broadcast -n br.os308.shell/.PrepareUpdateReceiver -a br.os308.shell.action.PREPARE_UPDATE --el timeout_ms 5000
 *   am broadcast -n br.os308.shell/.PrepareUpdateReceiver -a br.os308.shell.action.CANCEL_UPDATE      (retoma, se não atualizar)
 * </pre>
 * O resultado aparece no {@code data=} do am broadcast e no logcat (tags 308os.aa e 308os.obd), por exemplo
 * {@code aa=prepared;hold=on;session=ended;was_active=true;state=Disconnected/IDLE;usb=released;audio=released;ms=410;obd=released}.
 * Em {@code aa=timeout} USB/áudio NÃO estão confirmados.
 *
 * <p>Passos, todos limitados no tempo: (1) suspende a autoconexão no Shell ({@link AaUpdateHold}, expira em 10 min) e no :aa;
 * (2) encerra a sessão do AA com ByeByeRequest e espera o teardown do motor (USB e áudio liberados); (3) libera o adaptador OBD pelo
 * MESMO caminho do {@link ObdReleaseReceiver} (não duplicado); (4) devolve o estado confirmado.
 *
 * <p>Segurança: componente NÃO exportado (manifesto) e sem intent-filter: só o próprio app e uid root/system o alcançam (o ADB desta
 * central é root); apps de terceiros não. Nenhuma permissão nova.
 */
public final class PrepareUpdateReceiver extends BroadcastReceiver {
    public static final String ACTION_PREPARE = "br.os308.shell.action.PREPARE_UPDATE";
    public static final String ACTION_CANCEL = "br.os308.shell.action.CANCEL_UPDATE";
    public static final String EXTRA_TIMEOUT_MS = "timeout_ms";

    /** Teto da espera pela liberação do OBD (a liberação bloqueia); o total do comando fica abaixo de ~8 s. */
    static final long OBD_WAIT_MS = 3500L;
    /** P2-10: limite do backup do banco de viagens no PREPARE (o PC deve esperar >= 15 s pela linha). */
    static final long TRIP_BACKUP_WAIT_MS = 4000L;
    /** Orçamento único do comando (broadcast de fundo: o sistema tolera ~60 s); o AA recebe no máximo isto menos OBD e backup. */
    static final long TOTAL_BUDGET_MS = 20000L;
    static final long AA_MAX_MS = TOTAL_BUDGET_MS - OBD_WAIT_MS - TRIP_BACKUP_WAIT_MS;

    /** Timeout do AA pedido pelo PC, limitado ao orçamento único (0/negativo = padrão do AA). */
    static long aaTimeout(long requested) { return requested <= 0 ? requested : Math.min(requested, AA_MAX_MS); }

    @Override
    public void onReceive(Context context, Intent intent) {
        final String action = intent == null ? null : intent.getAction();
        final boolean prepare = ACTION_PREPARE.equals(action);
        if (!prepare && !ACTION_CANCEL.equals(action)) return;
        final long timeout = intent.getLongExtra(EXTRA_TIMEOUT_MS, 0L);
        final Context app = context.getApplicationContext();
        final PendingResult pending = goAsync();
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                String result;
                try { result = execute(app, prepare, timeout); }
                catch (RuntimeException e) { result = "prepare=error;detail=" + e.getClass().getSimpleName(); }
                Log.i(AaImmersive.TAG, "PrepareUpdateReceiver " + (prepare ? "PREPARE" : "CANCEL") + ": " + result);
                try { pending.setResultData(result); } finally { pending.finish(); }
            }
        }, "prepare-update");
        t.setDaemon(true);
        t.start();
    }

    /** AA e OBD em paralelo (cada um com seu limite); devolve a linha única. */
    static String execute(final Context app, final boolean prepare, final long timeoutMs) {
        try { br.os308.shell.vehicle.MyTripService.markPlannedRestart(app, prepare); }   // Minha viagem retoma no processo novo
        catch (RuntimeException e) { Log.w(AaImmersive.TAG, "marca de reinício da viagem: " + e); }
        // O-08: fase 1 da trava de dono entre processos: OBD e gravador de viagem param JÁ e o processo não retoma a trava sozinho;
        // a trava só é devolvida (fase 2) depois do socket fechado e do backup, para o processo novo assumir limpo.
        br.os308.shell.vehicle.ObdOwnership owner = br.os308.shell.vehicle.ObdOwnership.get();
        owner.attachContext(app);
        String ownerTok = null;
        if (prepare) owner.suspend();
        else ownerTok = ownerResumeToken(owner.resume());
        if (prepare) {
            AaUpdateHold.hold(SystemClock.elapsedRealtime());
            // antes do encerramento (que zera o desejo de conexão): guarda a autoconexão desejada e agenda a retomada do TTL
            EmbeddedAaProjection e = embedded();
            if (e != null) e.onUpdateHoldStarted();
        } else {
            AaUpdateHold.release();
        }
        final String[] obd = new String[1];
        Thread o = new Thread(new Runnable() {
            @Override public void run() { obd[0] = ObdReleaseReceiver.applyObd(prepare); }
        }, "prepare-update-obd");
        o.setDaemon(true);
        o.start();
        final String aa = AaUpdatePrepare.run(app, prepare, aaTimeout(timeoutMs));
        try { o.join(OBD_WAIT_MS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        String obdLine = obd[0];
        if (obdLine == null) obdLine = prepare ? "obd=timeout(liberando)" : "obd=timeout(retomando)";
        if (!prepare) {
            // CANCEL: só depois de AaUpdatePrepare.run (que tenta soltar a retenção do :aa); o connect() roda na main
            EmbeddedAaProjection e = embedded();
            if (e != null) e.onUpdateHoldReleased();
        }
        String line = AaUpdatePrepare.merge(aa, obdLine);
        if (prepare) {
            owner.releaseHandle();   // fase 2 (socket já fechado por applyObd; se deu timeout o socket pode ainda estar fechando)
            ownerTok = obdLine.contains("timeout") ? "owner=released(obd_timeout)" : "owner=released";
        }
        line = line + ";" + ownerTok;
        if (prepare) {
            // P2-10: backup consistente do banco de viagens pelo próprio app (sem cp/sqlite3/VACUUM INTO no API 25); só no PREPARE
            String trip;
            try { trip = br.os308.shell.vehicle.MyTripService.backupForUpdate(app, TRIP_BACKUP_WAIT_MS); }
            catch (RuntimeException e) { trip = "trip_backup=failed;trip_err=" + e.getClass().getSimpleName(); }
            line = line + ";" + trip;
        }
        return line;
    }

    /** Linha do PC para o CANCEL: reassumiu a trava / outra instância a tem / mecanismo indisponível. */
    static String ownerResumeToken(br.os308.shell.vehicle.ObdOwnership.State st) {
        switch (st) {
            case OWNER: return "owner=reacquired";
            case UNAVAILABLE: return "owner=blocked(lock_unavailable)";
            case LEGACY_PROCESS: return "owner=blocked(legacy_process)";
            default: return "owner=busy";
        }
    }

    private static EmbeddedAaProjection embedded() {
        ProjectionHub hub = ProjectionHub.peek();
        return hub == null ? null : hub.embedded();
    }
}
