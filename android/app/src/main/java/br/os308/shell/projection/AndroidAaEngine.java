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
    /** Geração do vínculo (P2-12): callback/morte de um vínculo anterior, já na fila da main, não toca o vínculo atual. */
    private final AaBindingGeneration gen = new AaBindingGeneration();
    private IAaEngineCallback.Stub activeCb;
    private IBinder.DeathRecipient activeDeath;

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
        // C18: invalida a geração ANTES de limpar o snapshot — um onPhoneStatus que já estava na fila da main (vindo de um
        // callback do AA) não grava PII depois desta limpeza; o que correu antes dela é sobrescrito pelo NONE logo abaixo.
        gen.end();
        PhoneStatus.store(EngineState.PHONE_CALL_NONE, 0, null, null, null);   // C18: sem vínculo, nenhum estado de chamada sobra em memória
        IAaEngine s = svc;
        svc = null;
        live = null;
        br.os308.shell.audio.AaDspTelemetry.set(null);
        if (s != null) {
            IAaEngineCallback.Stub c = activeCb;
            IBinder.DeathRecipient d = activeDeath;
            if (c != null) { try { s.unregisterCallback(c); } catch (RemoteException | RuntimeException ignored) { } }
            if (d != null) { try { s.asBinder().unlinkToDeath(d, 0); } catch (RuntimeException ignored) { } }
        }
        activeCb = null;
        activeDeath = null;
        if (binding) {
            binding = false;
            try { ctx.unbindService(conn); } catch (RuntimeException ignored) { }
        }
    }

    /** Morte de um vínculo específico: carimbada com a geração; a de um vínculo antigo é ignorada. */
    private void died(int g) {
        if (!gen.accepts(g)) return;
        died();
    }

    private void died() {
        br.os308.shell.audio.AaDspTelemetry.set(null);
        if (!binding && svc == null) return;   // já tratado (morte reportada por dois caminhos)
        EmbeddedAaProjection t = target;
        if (t != null) t.onEngineDied();   // o backend chama unbind() (limpa conexão) e volta à Home
    }

    private final ServiceConnection conn = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName n, IBinder b) {
            IAaEngine s = IAaEngine.Stub.asInterface(b);
            final int g = gen.begin();
            IBinder.DeathRecipient d = () -> main.post(() -> died(g));
            IAaEngineCallback.Stub c = newCallback(g);
            try {
                if (s.protocolVersion() != EngineState.PROTOCOL_VERSION) throw new RemoteException();
                b.linkToDeath(d, 0);
                activeDeath = d;
                s.registerCallback(c);
                activeCb = c;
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

    private IAaEngineCallback.Stub newCallback(final int g) {
        return new IAaEngineCallback.Stub() {
            @Override public void onState(int state, String reason) { post(g, t -> t.onEngineState(state, reason)); }
            @Override public void onSuspended(int mask) { post(g, t -> t.onEngineSuspended(mask)); }
            @Override public void onProjectionRequested() { post(g, EmbeddedAaProjection::onEngineProjectionRequested); }
            @Override public void onHomeRequested(int tgt) { post(g, t -> t.onEngineHome(tgt)); }
            @Override public void onNavigation(String a, int d, String r) { post(g, t -> t.onEngineNavigation(a, d, r)); }
            @Override public void onNavigationEnded() { post(g, EmbeddedAaProjection::onEngineNavigationEnded); }
            @Override public void onMedia(String title, String artist, int dur, int pos, int st) { post(g, t -> t.onEngineMedia(title, artist, dur, pos, st)); }
            /** v6: miniatura da capa (só o caminho; o :aa grava em cacheDir/aa_art). Amarrada à chave da faixa no EmbeddedAaProjection. */
            @Override public void onAlbumArt(String trackKey, String path) { post(g, t -> t.onEngineAlbumArt(trackKey, path)); }
            /** T04 (AIDL por acréscimo): resultado do evento de volante tipado; só vai ao blackbox (no-op sem hub), não muda estado. */
            @Override public void onWheelEventResult(String eventId, int decision, String reason) {
                br.os308.shell.diagnostics.DiagnosticsHub.publish("wheel", "WHEEL_AA_RESULT", "id=" + eventId + " decision=" + decision + " reason=" + reason);
            }
            /** v7: manobra tipada. O log leva só manobra/estado na mudança (nunca rua nem destino). */
            private int navLogged = -1;
            @Override public void onNavigationRich(String a, int d, String r, int m, int status, int exit) {
                int key = status * 100 + m;
                if (key != navLogged) { navLogged = key; android.util.Log.i("308os.nav", "status=" + status + " maneuver=" + m + " distance=" + d); }
                post(g, t -> t.onEngineNavigationRich(a, d, r, m, status, exit));
            }
            /**
             * v8 (C18): chamada pelo canal PhoneStatus do AA. O store sai da thread Binder e vai pela main, com a geração
             * validada DENTRO da tarefa: o unbind() (também na main) invalida a geração antes de limpar o snapshot, então
             * um callback atrasado de um vínculo morto nunca deixa PII velha depois da limpeza. Só memória — nome, número
             * e foto nunca vão para log, caixa-preta ou exportação; o CallStateHub segue sendo a fonte de estado do carro.
             */
            @Override public void onPhoneStatus(int state, int seconds, String name, String number, String photoPath) {
                main.post(() -> { if (gen.accepts(g)) PhoneStatus.store(state, seconds, name, number, photoPath); });
            }
            /**
             * v8 (C20): viagem (chegada/distância total) e faixas da manobra corrente. Chega logo após o onNavigationRich do
             * mesmo snapshot (mesma fila Binder/main): o EmbeddedAaProjection amarra as faixas à manobra que acabou de
             * chegar. Sem log: muda a ~1 Hz e não há nada de valor nele (números de viagem, nenhum dado pessoal).
             */
            @Override public void onNavigationTrip(String etaText, int totalDistanceMeters, int[] lanes) {
                post(g, t -> t.onEngineNavigationTrip(etaText, totalDistanceMeters, lanes));
            }
        };
    }

    /**
     * Snapshot do último PhoneStatus do AA (C18), para o futuro C19 consumir quando houver UI. Só em memória: nome, número
     * e foto nunca vão para log, caixa-preta ou exportação. Independente do CallStateHub. state = EngineState.PHONE_STATE_*
     * (PHONE_CALL_NONE = -1: nenhuma chamada — valor inicial e pós-unbind).
     */
    public static final class PhoneStatus {
        public final int state;
        public final int seconds;
        public final String name;
        public final String number;
        /** Foto gravada pelo :aa em cacheDir/aa_phone (cache privado, nome = hash); "" = sem foto. NUNCA bytes pelo Binder. */
        public final String photoPath;

        private static volatile PhoneStatus last = new PhoneStatus(EngineState.PHONE_CALL_NONE, 0, null, null, null);

        /** Último estado conhecido (nunca null). */
        public static PhoneStatus last() { return last; }

        private static void store(int state, int seconds, String name, String number, String photoPath) {
            last = new PhoneStatus(state, seconds, name, number, photoPath);
        }

        private PhoneStatus(int state, int seconds, String name, String number, String photoPath) {
            this.state = state;
            this.seconds = Math.max(0, seconds);
            this.name = safe(name);
            this.number = safe(number);
            this.photoPath = safe(photoPath);
        }

        private static String safe(String s) { return s == null ? "" : s; }
    }

    private interface Call { void run(EmbeddedAaProjection t); }

    /** Só entrega se o vínculo que gerou o callback (geração {@code g}) ainda é o vivo: callback de A não altera B. */
    private void post(int g, Call c) {
        main.post(() -> { EmbeddedAaProjection t = target; if (t != null && live != null && gen.accepts(g)) c.run(t); });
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
        final int g = gen.current();
        try {
            r.run(s);
        } catch (RemoteException | RuntimeException e) {
            main.post(() -> died(g));   // DeadObject etc.; nunca derruba o chamador (nem o vínculo seguinte ao que falhou)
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
    /** oneway (AIDL só por acréscimo); RemoteException/RuntimeException tratadas em rpc(). */
    @Override public void sendWheelEvent(int keyCode, int keyType, long monoMs, int source, int role, int provenance, int phase, String eventId) {
        rpc(s -> s.sendWheelEvent(keyCode, keyType, monoMs, source, role, provenance, phase, eventId));
    }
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
