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
        this.adapter = new KeyEventAdapter(log, SteeringKeyMap.production(), new KeyEventAdapter.Forward() {
            @Override public MediaCommandRouter.Result send(br.os308.shell.media.MediaCommand c) {
                return MediaCommandRouter.shared().dispatch(c);
            }
        }, new KeyEventAdapter.Observer() {
            @Override public void onWheel(long nowMs, Integer code, Integer type, KeyEventLog.Record.Phase phase, String fwd) {
                br.os308.shell.diagnostics.DiagnosticsHub.publish("wheel", "WHEEL_NWD", wheelPayload(code, type, phase, fwd));   // no-op sem hub
            }
        });
    }

    /** Idempotente. Supressão: a central é API 25 (sem RECEIVER_* flags); em API >= 33 o ramo exportado explícito é usado. */
    @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag")
    public static synchronized void start(Context ctx, SourceLabel source) {
        if (instance != null) return;
        KeyEventReceiver r = new KeyEventReceiver(source);
        try {
            Context app = ctx.getApplicationContext();
            Handler h = new Handler(Looper.getMainLooper());
            // broadcast de outro app (NWD): exportado; mesmo padrão de NwdMediaMonitor (API 25 usa a assinatura antiga)
            if (android.os.Build.VERSION.SDK_INT >= 33) app.registerReceiver(r, new IntentFilter(ACTION), null, h, Context.RECEIVER_EXPORTED);
            else app.registerReceiver(r, new IntentFilter(ACTION), null, h);
            instance = r;
        } catch (RuntimeException e) {
            Log.w(TAG, "receiver de teclas não registrado: " + e.getClass().getSimpleName());
        }
    }

    /** Payload do blackbox: fonte NWD_BROADCAST, fase sempre UNKNOWN (contrato do volante, regra 1); phaseGuess é só inferência local. */
    static String wheelPayload(Integer code, Integer type, KeyEventLog.Record.Phase phase, String fwd) {
        return "src=NWD_BROADCAST code=" + code + " type=" + type + " phase=UNKNOWN guess=" + phase + " route=" + fwd;
    }

    public static synchronized KeyEventLog log() { return instance == null ? null : instance.log; }

    /** Leitura dos extras (Bundle no app; falso nos testes: Bundle é final). Pode lançar ao desempacotar Parcelable desconhecido. */
    interface Extras {
        Object get(String key);
        Iterable<String> keys();
    }

    /** Resultado da leitura defensiva dos extras. */
    static final class Parsed {
        Object code, type;
        String summary = "";
    }

    /**
     * Lê código, tipo e resumo dos extras SEM nunca propagar exceção: um Bundle com Parcelable de classe desconhecida lança
     * BadParcelableException (RuntimeException) em get/keySet, e isto roda na thread principal. Falha = campos nulos e o resumo
     * só com o nome da classe da exceção (o conteúdo dos extras não vai para o log).
     */
    static Parsed parse(Extras ex) {
        Parsed p = new Parsed();
        if (ex == null) return p;
        try {
            p.code = ex.get(EXTRA_VALUE);
            p.type = ex.get(EXTRA_TYPE);
            p.summary = summary(ex);
        } catch (RuntimeException e) {
            p.code = null;
            p.type = null;
            p.summary = "extras ilegíveis: " + e.getClass().getSimpleName();
        }
        return p;
    }

    @Override public void onReceive(Context context, Intent intent) {
        try {
            if (intent == null || !ACTION.equals(intent.getAction())) return;
            final Bundle b = intent.getExtras();   // pode lançar com Parcelable desconhecido
            Parsed p = parse(b == null ? null : new Extras() {
                @Override public Object get(String key) { return b.get(key); }
                @Override public Iterable<String> keys() { return b.keySet(); }
            });
            long dropped = log.rateDropped();
            KeyEventLog.Record r = adapter.onEvent(SystemClock.elapsedRealtime(), intent.getAction(), p.code, p.type, p.summary,
                    source == null ? "" : source.label());
            if (log.rateDropped() == dropped) Log.i(TAG, r.toString());   // logcat com o mesmo teto do anel
        } catch (RuntimeException e) {
            Log.w(TAG, "tecla ignorada: " + e.getClass().getSimpleName());   // observador passivo nunca derruba a thread principal
        }
    }

    private static String summary(Extras ex) {
        if (ex == null) return "";
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (String k : ex.keys()) {
            if (n++ >= MAX_EXTRAS) { b.append(";..."); break; }
            Object v = ex.get(k);
            if (b.length() > 0) b.append(';');
            b.append(k).append('=').append(v == null ? "null" : v.getClass().getSimpleName() + ":" + v);
            if (b.length() > 160) { b.setLength(160); break; }
        }
        return b.toString();
    }
}
