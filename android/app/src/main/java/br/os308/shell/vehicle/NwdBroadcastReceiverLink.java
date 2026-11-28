package br.os308.shell.vehicle;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;

/**
 * Receiver dinâmico SOMENTE LEITURA dos broadcasts de estado da NWD (ré, iluminação, aviso de portas), registrado em
 * {@link #start} e desregistrado em {@link #stop} (ciclo de vida do provider; nada fica registrado com a fonte
 * desligada). Nunca envia broadcast. Sem permissões: broadcasts sem permissão + Settings.System é legível por apps.
 * Os extras são lidos de forma defensiva (um extra Parcelable de classe desconhecida não derruba o app) e entregues
 * BRUTOS ao {@link NwdBroadcastDecode}.
 *
 * Risco conhecido (NÃO verificado como exploração): qualquer app pode enviar estas ações; o dado é só informativo
 * (indicador de ré/faróis/aviso de porta), sem decisão de segurança nem escrita no carro.
 */
public final class NwdBroadcastReceiverLink implements NwdBroadcastLink {
    static final String TAG = "308os.nwdbcast";

    private final Context app;
    private final Object lock = new Object();
    private volatile State state = State.IDLE;
    private volatile String detail = "";
    private BroadcastReceiver receiver;
    private Sink sink;

    public NwdBroadcastReceiverLink(Context ctx) { this.app = ctx.getApplicationContext(); }

    @Override public State state() { return state; }

    @Override public String detail() { return detail; }

    @Override public void start(Sink s) {
        final BroadcastReceiver r;
        synchronized (lock) {
            if (state != State.IDLE) return;
            sink = s;
            r = new BroadcastReceiver() {
                @Override public void onReceive(Context context, Intent intent) { deliver(intent); }
            };
            receiver = r;
        }
        IntentFilter f = new IntentFilter();
        for (String a : NwdBroadcastDecode.ACTIONS) f.addAction(a);
        try {
            if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(r, f, Context.RECEIVER_EXPORTED);   // emissor é outro app (NWD)
            else app.registerReceiver(r, f);
        } catch (RuntimeException e) {
            synchronized (lock) { receiver = null; sink = null; state = State.FAILED; detail = "registro recusado: " + e.getClass().getSimpleName(); }
            Log.w(TAG, "registro falhou: " + e);
            return;
        }
        synchronized (lock) { state = State.ACTIVE; detail = "receiver registrado"; }
        seed(s);
    }

    /** Estado inicial (os broadcasts não são sticky); só leitura de Settings.System. */
    private void seed(Sink s) {
        long now = System.currentTimeMillis();
        String[] keys = {NwdBroadcastDecode.SETTING_BACKCAR, NwdBroadcastDecode.SETTING_NO_SOURCE, NwdBroadcastDecode.SETTING_DOOR_NOTICE};
        for (String k : keys) {
            int v = NwdBroadcastDecode.SETTING_MISSING;
            try {
                v = Settings.System.getInt(app.getContentResolver(), k, NwdBroadcastDecode.SETTING_MISSING);
            } catch (RuntimeException e) {
                Log.w(TAG, "leitura de " + k + ": " + e);
            }
            s.onSetting(k, v, now);
        }
    }

    @Override public void stop() {
        final BroadcastReceiver r;
        synchronized (lock) {
            r = receiver;
            receiver = null;
            sink = null;
            state = State.IDLE;
            detail = "encerrado";
        }
        if (r != null) {
            try { app.unregisterReceiver(r); } catch (RuntimeException ignored) { /* já solto */ }
        }
    }

    private void deliver(Intent intent) {
        Sink s;
        synchronized (lock) { s = sink; }
        if (s == null || intent == null) return;
        String action = intent.getAction();
        String key = NwdBroadcastDecode.extraKey(action);
        if (key == null) return;
        Object primary = extra(intent, key);
        Object checkFrom = NwdBroadcastDecode.ACTION_BACKCAR.equals(action) ? extra(intent, NwdBroadcastDecode.EXTRA_CHECK_FROM) : null;
        s.onBroadcast(action, primary, checkFrom, System.currentTimeMillis());
    }

    /** Valor bruto do extra; null se ausente ou se o Bundle não puder ser lido (ex.: Parcelable de classe da NWD). */
    private static Object extra(Intent intent, String key) {
        try {
            Bundle b = intent.getExtras();
            return b == null ? null : b.get(key);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
