package br.os308.shell.keys;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import br.os308.shell.media.MediaCommandRouter;

/**
 * Observador PASSIVO das teclas publicadas pela NWD (MEDIA-01). Receiver dinâmico (nenhuma permissão nova, manifesto intocado), só
 * lê; nunca aborta o broadcast nem envia nada à central. Alimenta o {@link KeyEventAdapter}, cujo mapa de produção está desligado:
 * por ora só registra (logcat limitado + anel {@link KeyEventLog}). Sem mapeamento validado nenhum comando é encaminhado.
 * Não verificado: se a NWD entrega esta ação a um receiver dinâmico de app de terceiros (o registro só vale com o processo vivo).
 */
public final class KeyEventReceiver extends BroadcastReceiver {
    static final String TAG = "308os.keys";
    public static final String ACTION = "com.nwd.action.ACTION_KEY_VALUE";
    public static final String EXTRA_VALUE = "extra_key_value";
    public static final String EXTRA_TYPE = "extra_key_type";
    private static final int MAX_EXTRAS = 8;

    /** Fonte ativa em texto, fornecida pelo MediaHub (só diagnóstico). */
    public interface SourceLabel { String label(); }

    private static KeyEventReceiver instance;

    private final KeyEventLog log = new KeyEventLog();
    private final KeyEventAdapter adapter;
    private final SourceLabel source;

    private KeyEventReceiver(SourceLabel source) {
        this.source = source;
        this.adapter = new KeyEventAdapter(log, SteeringKeyMap.disabled(), new KeyEventAdapter.Forward() {
            @Override public MediaCommandRouter.Result send(br.os308.shell.media.MediaCommand c) {
                return MediaCommandRouter.shared().dispatch(c);
            }
        });
    }

    /** Idempotente. */
    public static synchronized void start(Context ctx, SourceLabel source) {
        if (instance != null) return;
        KeyEventReceiver r = new KeyEventReceiver(source);
        try {
            ctx.getApplicationContext().registerReceiver(r, new IntentFilter(ACTION), null, new Handler(Looper.getMainLooper()));
            instance = r;
        } catch (RuntimeException e) {
            Log.w(TAG, "receiver de teclas não registrado: " + e.getClass().getSimpleName());
        }
    }

    public static synchronized KeyEventLog log() { return instance == null ? null : instance.log; }

    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION.equals(intent.getAction())) return;
        Bundle ex = intent.getExtras();
        Object code = ex == null ? null : ex.get(EXTRA_VALUE);
        Object type = ex == null ? null : ex.get(EXTRA_TYPE);
        long dropped = log.rateDropped();
        KeyEventLog.Record r = adapter.onEvent(SystemClock.elapsedRealtime(), intent.getAction(), code, type, summary(ex),
                source == null ? "" : source.label());
        if (log.rateDropped() == dropped) Log.i(TAG, r.toString());   // logcat com o mesmo teto do anel
    }

    private static String summary(Bundle ex) {
        if (ex == null) return "";
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (String k : ex.keySet()) {
            if (n++ >= MAX_EXTRAS) { b.append(";..."); break; }
            Object v = ex.get(k);
            if (b.length() > 0) b.append(';');
            b.append(k).append('=').append(v == null ? "null" : v.getClass().getSimpleName() + ":" + v);
            if (b.length() > 160) { b.setLength(160); break; }
        }
        return b.toString();
    }
}
