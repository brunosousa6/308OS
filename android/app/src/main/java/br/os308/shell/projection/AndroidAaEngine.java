package br.os308.shell.projection;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.RemoteException;
import android.view.Surface;

import br.os308.audiodsp.DspConfig;
import br.os308.shell.audio.DspSettings;
import br.os308.shell.media.CallStateHub;
import br.os308.shell.vehicle.CallMonitor;

import br.os308.aaengine.EngineState;
import br.os308.aaengine.IAaEngine;
import br.os308.aaengine.IAaEngineCallback;

/**
 * Costura real do {@link EmbeddedAaProjection}: bindService explícito ao serviço do motor (processo :aa) e ponte do callback para
 * a thread principal. Só importa as classes AIDL e EngineState (constantes inlinadas): nenhuma classe Kotlin/AndroidX carrega no
 * processo do Shell. Toda chamada Binder é protegida; DeadObject/morte vira onEngineDied().
 */
public final class AndroidAaEngine implements EmbeddedAaProjection.Engine {
    static final String SERVICE_CLASS = "br.os308.aaengine.AaEngineService";

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private IAaEngine svc;                         // só na thread principal (e leitura volátil abaixo)
    private volatile IAaEngine live;
    private boolean binding;
    private EmbeddedAaProjection target;

    public AndroidAaEngine(Context c) { this.ctx = c.getApplicationContext(); }

    /** Reenvia a config do Audio DSP ao motor a cada alteração (Audio Studio, troca de perfil). Só enquanto vinculado. */
    private final DspSettings.Listener dspListener = this::sendDsp;

    /**
     * JSON enviado ao :aa. Config ainda intocada (igual a {@link DspConfig#defaults()}, que liga o limitador em -1 dBFS) vai
     * como BYPASS: nenhuma mudança audível no áudio do AA até o usuário configurar de fato.
     */
    static String dspPayload(DspConfig cfg) {
        DspConfig c = cfg == null ? DspConfig.defaults() : cfg;
        String json = c.toJson();
        if (json.equals(DspConfig.defaults().toJson())) return c.toBuilder().setBypass(true).build().toJson();
        return json;
    }

    private void sendDsp(DspConfig cfg) {
        final String json = dspPayload(cfg);
        rpc(s -> s.setDspConfig(json));   // oneway: não bloqueia a thread chamadora
    }

    /**
     * Estado de chamada do carro (CallStateHub), entregue na thread principal e na ordem de onBound(). O ouvinte fica inscrito
     * enquanto este motor está ligado ao :aa; ao religar, o addListener já entrega o estado atual (chamada iniciada antes da conexão).
     */
    private final CallStateHub.Listener callListener = snap -> main.post(() -> {
        EmbeddedAaProjection t = target;
        if (t != null) t.onCallState(snap.state, snap.fresh());
    });

    private Intent intent() { return new Intent().setComponent(new ComponentName(ctx.getPackageName(), SERVICE_CLASS)); }

    @Override public boolean present() { return ctx.getPackageManager().resolveService(intent(), 0) != null; }

    @Override public boolean bound() { return live != null || binding; }

    @Override
    public boolean bind(EmbeddedAaProjection t) {
        target = t;
        DspSettings.get(ctx).addListener(dspListener);
        CallMonitor.start(ctx);                         // observação de chamada independente do OBD (idempotente)
        CallStateHub.shared().addListener(callListener);
        if (bound()) return true;
        try {
            binding = ctx.bindService(intent(), conn, Context.BIND_AUTO_CREATE);
        } catch (RuntimeException e) {
            binding = false;
        }
        return binding;
    }

    @Override
    public void unbind() {
        DspSettings.get(ctx).removeListener(dspListener);
        CallStateHub.shared().removeListener(callListener);
        IAaEngine s = svc;
        svc = null;
        live = null;
        br.os308.shell.audio.AaDspTelemetry.set(null);
        if (s != null) {
            try { s.unregisterCallback(cb); } catch (RemoteException | RuntimeException ignored) { }
            try { s.asBinder().unlinkToDeath(death, 0); } catch (RuntimeException ignored) { }
        }
        if (binding) {
            binding = false;
            try { ctx.unbindService(conn); } catch (RuntimeException ignored) { }
        }
    }

    private final IBinder.DeathRecipient death = () -> main.post(this::died);

    private void died() {
        br.os308.shell.audio.AaDspTelemetry.set(null);
        if (!binding && svc == null) return;   // já tratado (morte reportada por dois caminhos)
        EmbeddedAaProjection t = target;
        if (t != null) t.onEngineDied();   // o backend chama unbind() (limpa conexão) e volta à Home
    }

    private final ServiceConnection conn = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName n, IBinder b) {
            IAaEngine s = IAaEngine.Stub.asInterface(b);
            try {
                if (s.protocolVersion() != EngineState.PROTOCOL_VERSION) throw new RemoteException();
                b.linkToDeath(death, 0);
                s.registerCallback(cb);
            } catch (RemoteException | RuntimeException e) {
                died();
                return;
            }
            svc = s;
            live = s;
            sendDsp(DspSettings.get(ctx).config());   // estado inicial do DSP de mídia a cada (re)conexão
            br.os308.shell.audio.AaDspTelemetry.set(telemetry);   // Audio Studio: pico/clipping da mídia do AA
            EmbeddedAaProjection t = target;
            if (t != null) t.onBound();
        }

        @Override public void onServiceDisconnected(ComponentName n) { died(); }

        @Override public void onBindingDied(ComponentName n) { died(); }
    };

    private final IAaEngineCallback.Stub cb = new IAaEngineCallback.Stub() {
        @Override public void onState(int state, String reason) { post(t -> t.onEngineState(state, reason)); }
        @Override public void onSuspended(int mask) { post(t -> t.onEngineSuspended(mask)); }
        @Override public void onProjectionRequested() { post(EmbeddedAaProjection::onEngineProjectionRequested); }
        @Override public void onHomeRequested(int tgt) { post(t -> t.onEngineHome(tgt)); }
        @Override public void onNavigation(String a, int d, String r) { post(t -> t.onEngineNavigation(a, d, r)); }
        @Override public void onNavigationEnded() { post(EmbeddedAaProjection::onEngineNavigationEnded); }
        @Override public void onMedia(String title, String artist, int dur, int pos, int st) { post(t -> t.onEngineMedia(title, artist, dur, pos, st)); }
    };

    private interface Call { void run(EmbeddedAaProjection t); }

    private void post(Call c) {
        main.post(() -> { EmbeddedAaProjection t = target; if (t != null && live != null) c.run(t); });
    }

    /** Telemetria do DSP de mídia para o Audio Studio (chamada ≤ 4 Hz com a tela visível; null se o motor não responder). */
    private final br.os308.shell.audio.AaDspTelemetry.Provider telemetry = new br.os308.shell.audio.AaDspTelemetry.Provider() {
        @Override public String dspStatsJson() {
            IAaEngine s = live;
            if (s == null) return null;
            try { return s.getDspStats(); } catch (RemoteException | RuntimeException e) { return null; }
        }
        @Override public void resetDspStats() { rpc(IAaEngine::resetDspStats); }
    };

    private interface Rpc { void run(IAaEngine s) throws RemoteException; }

    private void rpc(Rpc r) {
        IAaEngine s = live;
        if (s == null) return;
        try {
            r.run(s);
        } catch (RemoteException | RuntimeException e) {
            main.post(this::died);   // DeadObject etc.; nunca derruba o chamador
        }
    }

    @Override public void connectUsb() { rpc(IAaEngine::connectUsb); }
    /** prepareForUpdate(false) é o ramo rápido do :aa (só solta a retenção); sem AIDL novo. */
    @Override public void releaseUpdateHold() { rpc(s -> s.prepareForUpdate(false, 0L)); }
    @Override public void disconnect() { rpc(IAaEngine::disconnect); }
    @Override public void suspendForReverse(boolean on) { rpc(s -> s.suspendForReverse(on)); }
    @Override public void suspendForCall(boolean on) { rpc(s -> s.suspendForCall(on)); }
    @Override public void setNightMode(String m) { rpc(s -> s.setNightMode(m)); }
    @Override public void sendKey(int code) { rpc(s -> s.sendKey(code)); }
    @Override public void attachSurface(Surface sf, int w, int h, int dpi) { rpc(s -> s.attachSurface(sf, w, h, dpi)); }
    @Override public void detachSurface() { rpc(IAaEngine::detachSurface); }
    @Override public void setSurfaceless(int strategy) { rpc(s -> s.setSurfaceless(strategy)); }

    @Override
    public void sendTouches(int action, int actionIndex, int[] ids, float[] xs, float[] ys, int count) {
        // o parcel copia os arrays na chamada: os vetores da view podem ser reutilizados; recorta só se count < length
        if (count == ids.length) { rpc(s -> s.sendTouches(action, actionIndex, ids, xs, ys)); return; }
        int[] i2 = java.util.Arrays.copyOf(ids, count);
        float[] x2 = java.util.Arrays.copyOf(xs, count), y2 = java.util.Arrays.copyOf(ys, count);
        rpc(s -> s.sendTouches(action, actionIndex, i2, x2, y2));
    }
}
