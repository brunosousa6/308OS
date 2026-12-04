package br.os308.shell.projection;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.os.Build;

/**
 * Costura real do {@link OpenHeadunitProjection}: PackageManager para detectar o app, broadcast EXPLÍCITO ao
 * AutomationReceiver do OHU para comandar e um receiver de runtime (contexto da aplicação) para o SESSION_STATE.
 * Nenhuma permissão nova: o receiver do OHU é exportado sem permissão e o SESSION_STATE é implícito e sem guarda.
 */
public final class AndroidOpenHeadunitControl implements OpenHeadunitProjection.Control {
    private final Context ctx;
    private BroadcastReceiver stateReceiver;

    public AndroidOpenHeadunitControl(Context c) { this.ctx = c.getApplicationContext(); }

    @Override
    public OpenHeadunitProjection.Presence presence() {
        PackageManager pm = ctx.getPackageManager();
        try {
            pm.getPackageInfo(OpenHeadunitProjection.PACKAGE, 0);
        } catch (PackageManager.NameNotFoundException e) {
            return OpenHeadunitProjection.Presence.ABSENT;
        }
        try {
            ActivityInfo ri = pm.getReceiverInfo(new ComponentName(OpenHeadunitProjection.PACKAGE, OpenHeadunitProjection.RECEIVER_CLASS), 0);
            return ri.exported && ri.enabled ? OpenHeadunitProjection.Presence.READY : OpenHeadunitProjection.Presence.NO_AUTOMATION;
        } catch (PackageManager.NameNotFoundException e) {
            return OpenHeadunitProjection.Presence.NO_AUTOMATION;
        }
    }

    private static Intent command(String action, String[] extras) {
        Intent i = new Intent(action)
                .setComponent(new ComponentName(OpenHeadunitProjection.PACKAGE, OpenHeadunitProjection.RECEIVER_CLASS))
                .addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);   // OHU parado à força ainda precisa receber o comando
        for (int k = 0; k + 1 < extras.length; k += 2) i.putExtra(extras[k], extras[k + 1]);
        return i;
    }

    @Override
    public boolean send(String action, String... extras) {
        try {
            ctx.sendBroadcast(command(action, extras));
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override
    public void query(OpenHeadunitProjection.QueryCallback cb) {
        BroadcastReceiver result = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) { cb.onReply(getResultData()); }
        };
        try {
            ctx.sendOrderedBroadcast(command(OpenHeadunitProjection.ACTION_QUERY_STATE, new String[0]), null, result, null,
                    Activity.RESULT_OK, null, null);
        } catch (RuntimeException e) {
            cb.onReply(null);
        }
    }

    // API < 33 não tem flag de exportação (o ramo plano só roda lá); com >= 33 usa RECEIVER_EXPORTED: o SESSION_STATE vem de outro app.
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    @Override
    public synchronized void listen(OpenHeadunitProjection.SessionSink sink) {
        if (stateReceiver != null) {
            try { ctx.unregisterReceiver(stateReceiver); } catch (IllegalArgumentException ignored) { /* já removido */ }
            stateReceiver = null;
        }
        if (sink == null) return;
        stateReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                // extras do SessionStateIntent (HeadUnitIntent.kt:311-323): state, transport, reason, uptime_ms
                sink.onSession(i.getStringExtra("state"), i.getStringExtra("transport"), i.getStringExtra("reason"),
                        i.getLongExtra("uptime_ms", 0L));
            }
        };
        IntentFilter f = new IntentFilter(OpenHeadunitProjection.SESSION_STATE_ACTION);
        if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(stateReceiver, f, Context.RECEIVER_EXPORTED);
        else ctx.registerReceiver(stateReceiver, f);
    }
}
