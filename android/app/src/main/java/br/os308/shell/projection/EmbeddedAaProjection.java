package br.os308.shell.projection;

import android.view.Surface;

/**
 * Backend do motor Android Auto INCORPORADO (ADR-016, Etapa B): o motor (:aaengine, AGPL-3.0) roda no processo ":aa" e este
 * backend o comanda por Binder. Só escolhido explicitamente pelo usuário (nunca por selectBest): ainda sem validação no carro.
 * Sem dependência de android.* além do tipo Surface: a costura com o Binder é {@link Engine} (testável em JVM).
 *
 * <p>Estados: UNAVAILABLE (serviço :aa ausente do APK) · IDLE · CONNECTING (inclui "aguardando telefone/permissão") ·
 * CONNECTED (motor RUNNING) · DISCONNECTED · FAILED. Morte do :aa: DISCONNECTED + {@link Events#goHome()}; o Binder só é
 * religado sob demanda, em connect().
 */
public final class EmbeddedAaProjection extends BaseProjection {
    public static final String ID = "embedded";

    // Espelham br.os308.aaengine.EngineState (inlinadas pelo compilador no AndroidAaEngine; o teste confere o espelho)
    static final int ST_IDLE = 0, ST_CONNECTING = 1, ST_RUNNING = 2, ST_ERROR = 3;
    static final int SUSPEND_REVERSE = 1, SUSPEND_CALL = 2;

    /** Costura com o Binder do serviço :aa. Chamadas nunca lançam: falha de Binder vira onEngineDied(). */
    public interface Engine {
        /** O serviço :aa existe neste APK. */
        boolean present();
        /** Liga ao serviço (assíncrono: onBound() ou onEngineDied() virão depois). false = o sistema recusou. */
        boolean bind(EmbeddedAaProjection target);
        void unbind();
        boolean bound();
        void connectUsb();
        void disconnect();
        void suspendForReverse(boolean on);
        void suspendForCall(boolean on);
        void setNightMode(String mode);
        void sendKey(int code);
        void attachSurface(Surface s, int width, int height, int dpi);
        /** SÍNCRONO (dentro de surfaceDestroyed). */
        void detachSurface();
        void sendTouches(int action, int actionIndex, int[] ids, float[] xs, float[] ys, int count);
    }

    /** Pedidos do motor ao Shell, sempre na thread principal. */
    public interface Events {
        /** O telefone pediu a projeção (ou o handshake aguarda a Surface): mostrar a tela do Android Auto. */
        void raiseProjection();
        /** Voltar à Home (usuário saiu do AA, ou o :aa morreu). */
        void goHome();
    }

    private final Engine engine;
    private volatile Events events;
    private boolean selected, desired, awaitingSurface, wantReconnectBind;
    private boolean reverse;
    private int suspendMask;
    private volatile String navAction = "", navRoad = "";
    private volatile int navDistance = -1;

    public EmbeddedAaProjection(Engine engine) {
        super(State.UNAVAILABLE, "");
        this.engine = engine;
        refresh();
    }

    @Override public String id() { return ID; }
    @Override public String label() { return "Motor embutido"; }
    @Override public boolean simulated() { return false; }

    public Engine engine() { return engine; }

    public void setEvents(Events e) { events = e; }

    public synchronized boolean refresh() {
        if (!engine.present()) {
            set(State.UNAVAILABLE, "Motor Android Auto embutido ausente deste APK.");
            return false;
        }
        if (state() == State.UNAVAILABLE) {
            set(State.IDLE, "Motor embutido pronto. Só USB.");
        }
        return true;
    }

    @Override
    public synchronized void connect() {
        if (!refresh()) return;
        // preparação para atualização (PrepareUpdateReceiver): nada reabre o USB nem o :aa até a retomada (ou o TTL)
        if (AaUpdateHold.isHeld(android.os.SystemClock.elapsedRealtime())) {
            android.util.Log.i(AaImmersive.TAG, "connect() ignorado: preparação para atualização ativa");
            return;
        }
        desired = true;
        State s = state();
        if (s == State.CONNECTED) return;
        if (!engine.bound()) {
            if (!engine.bind(this)) {
                desired = false;
                set(State.FAILED, "O sistema recusou ligar ao serviço do motor (:aa).");
                return;
            }
            wantReconnectBind = true;   // connectUsb() sai em onBound()
        } else {
            engine.connectUsb();
        }
        if (s != State.CONNECTING) set(State.CONNECTING, "Ligando ao motor Android Auto (:aa)...");
    }

    @Override
    public synchronized void disconnect() {
        State s = state();
        if (s != State.CONNECTING && s != State.CONNECTED) return;
        desired = false;
        wantReconnectBind = false;
        awaitingSurface = false;
        if (engine.bound()) engine.disconnect();
        set(State.DISCONNECTED, "Sessão encerrada pelo Shell. O motor continua ligado até trocar de projeção.");
    }

    @Override public synchronized void onSelected() { selected = true; refresh(); }

    @Override
    public synchronized void onDeselected() {
        selected = false;
        desired = false;
        wantReconnectBind = false;
        awaitingSurface = false;
        engine.unbind();   // sem cliente o serviço morre e libera a memória do :aa
    }

    // ---- chamadas da costura Binder (thread principal) ---------------------------------------------------------------------

    /** Binder ligado e callback registrado. */
    public synchronized void onBound() {
        if (!wantReconnectBind) return;
        wantReconnectBind = false;
        if (desired) engine.connectUsb();
        if (reverse) engine.suspendForReverse(true);   // ré já ativa antes de ligar
    }

    public synchronized void onEngineState(int st, String reason) {
        String r = reason == null ? "" : reason;
        State cur = state();
        switch (st) {
            case ST_CONNECTING:
                set(State.CONNECTING, r.isEmpty() ? "Conectando ao telefone (USB)..." : r);
                break;
            case ST_RUNNING:
                set(State.CONNECTED, "Android Auto em execução no motor embutido.");
                break;
            case ST_ERROR:
                awaitingSurface = false;
                set(State.FAILED, r.isEmpty() ? "Falha no motor Android Auto." : r);
                break;
            default:   // IDLE
                awaitingSurface = false;
                if (cur == State.CONNECTED) { desired = false; set(State.DISCONNECTED, r.isEmpty() ? "Sessão terminou." : r); }
                else if (desired) set(State.CONNECTING, r.isEmpty() ? "Aguardando o telefone (USB)..." : r + " (tentando de novo)");
                else if (cur == State.CONNECTING) set(State.DISCONNECTED, r.isEmpty() ? "Sessão terminou." : r);
        }
    }

    public synchronized void onEngineSuspended(int mask) { suspendMask = mask; }

    public void onEngineProjectionRequested() {
        boolean raise;
        synchronized (this) {
            if (state() != State.CONNECTING && state() != State.CONNECTED) return;
            awaitingSurface = state() == State.CONNECTING;
            raise = !isSuspended();
        }
        Events e = events;
        if (raise && e != null) e.raiseProjection();
    }

    public void onEngineHome(int target) {
        synchronized (this) { desired = false; wantReconnectBind = false; awaitingSurface = false; }
        Events e = events;
        if (e != null) e.goHome();
    }

    public void onEngineNavigation(String action, int distanceMeters, String road) {
        navAction = action == null ? "" : action;
        navDistance = distanceMeters;
        navRoad = road == null ? "" : road;
    }

    public void onEngineNavigationEnded() { navAction = ""; navRoad = ""; navDistance = -1; }

    /** O :aa morreu (Binder morto/serviço desconectado): volta à Home sem crash; o Binder é religado em connect(). */
    public void onEngineDied() {
        boolean wasLive;
        synchronized (this) {
            wasLive = state() == State.CONNECTING || state() == State.CONNECTED;
            desired = false;
            wantReconnectBind = false;
            awaitingSurface = false;
            suspendMask = 0;
            engine.unbind();
            if (wasLive) set(State.DISCONNECTED, "O motor Android Auto (:aa) encerrou. Toque em Conectar para religar.");
        }
        Events e = events;
        if (wasLive && e != null) e.goHome();   // fora de sessão não há o que esconder: a tela segue como está
    }

    // ---- ré / chamada ------------------------------------------------------------------------------------------------------

    /** Sinal de ré ATIVO confirmado (nunca inferido de dado ausente/desconhecido). Só pausa/esconde; não derruba a sessão. */
    public synchronized void onReverse(boolean active) {
        if (reverse == active) return;
        reverse = active;
        if (engine.bound()) engine.suspendForReverse(active);
    }

    /** Chamada ativa: o app ainda não tem sinal de chamada do carro; este ponto fica pronto para quando houver. */
    public synchronized void onCall(boolean active) {
        if (engine.bound()) engine.suspendForCall(active);
    }

    /** A projeção deve estar escondida (ré ativa, ou o motor informou suspensão). */
    public synchronized boolean isSuspended() { return reverse || suspendMask != 0; }

    /** A SurfaceView deve existir: sessão rodando, ou handshake concluído esperando a Surface do Shell. */
    public synchronized boolean wantsSurface() {
        return state() == State.CONNECTED || (state() == State.CONNECTING && awaitingSurface);
    }

    public String navAction() { return navAction; }
    public int navDistance() { return navDistance; }
    public String navRoad() { return navRoad; }

    /** Toque na SurfaceView, em pixels da Surface; descartado se não há sessão visível. */
    public void sendTouches(int action, int actionIndex, int[] ids, float[] xs, float[] ys, int count) {
        if (state() == State.CONNECTED && !isSuspended()) engine.sendTouches(action, actionIndex, ids, xs, ys, count);
    }

    public void sendKey(int code) { if (state() == State.CONNECTED && !isSuspended()) engine.sendKey(code); }

    public void setNightMode(String mode) { if (engine.bound()) engine.setNightMode(mode); }

    /** Estado do Binder para a tela. */
    public boolean selected() { return selected; }
}
