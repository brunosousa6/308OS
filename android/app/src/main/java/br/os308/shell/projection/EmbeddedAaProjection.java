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
        /** Libera a retenção de atualização do :aa (idempotente, rápido). Só tem efeito com o Binder vivo. */
        void releaseUpdateHold();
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

    /** Relógio e agendador injetáveis (a retomada da autoconexão depende do TTL da retenção; sem isto não seria testável na JVM). */
    public interface Timing {
        long now();
        /** Executa [r] na thread principal depois de [delayMs]. */
        void postDelayed(Runnable r, long delayMs);
        void cancel(Runnable r);
    }

    /** Produção: SystemClock.elapsedRealtime + Handler da main (criado só ao agendar). */
    static final class SystemTiming implements Timing {
        private android.os.Handler h;
        @Override public long now() { return android.os.SystemClock.elapsedRealtime(); }
        private synchronized android.os.Handler h() {
            if (h == null) h = new android.os.Handler(android.os.Looper.getMainLooper());
            return h;
        }
        @Override public void postDelayed(Runnable r, long delayMs) { h().postDelayed(r, delayMs); }
        @Override public void cancel(Runnable r) { h().removeCallbacks(r); }
    }

    private final Engine engine;
    private final Timing timing;
    private volatile Events events;
    /**
     * Retenção de atualização: autoconexão que o usuário/Shell QUERIA e ficou parada pela retenção. Regra: vale se, ao começar a
     * retenção, havia sessão ou conexão desejada (desired), ou se um connect() foi barrado pela retenção. Limpa por Desconectar,
     * troca de projeção e pela retomada.
     */
    private boolean resumeWanted;
    /** Falta liberar a retenção do :aa (processo à parte) antes do próximo connectUsb. */
    private boolean releaseEngineHold;
    private final Runnable resumeTask = new Runnable() { @Override public void run() { resumeTick(); } };
    private boolean selected, desired, awaitingSurface, wantReconnectBind;
    private boolean reverse;
    private int suspendMask;
    private volatile String navAction = "", navRoad = "";
    private volatile int navDistance = -1;

    public EmbeddedAaProjection(Engine engine) { this(engine, new SystemTiming()); }

    public EmbeddedAaProjection(Engine engine, Timing timing) {
        super(State.UNAVAILABLE, "");
        this.engine = engine;
        this.timing = timing;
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

    /** Autoconexão/reconexão automática: respeita a retenção de atualização (fica parada, com estado visível, e retoma sozinha). */
    @Override
    public synchronized void connect() {
        if (!refresh()) return;
        // preparação para atualização (PrepareUpdateReceiver): nada reabre o USB nem o :aa até a retomada (ou o TTL)
        long now = timing.now();
        if (AaUpdateHold.isHeld(now)) { blockedByHold(now); return; }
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
            if (!wantReconnectBind) releasePendingEngineHold();   // ligação ainda em curso: a liberação sai em onBound()
            engine.connectUsb();
        }
        if (s != State.CONNECTING) set(State.CONNECTING, "Ligando ao motor Android Auto (:aa)...");
    }

    /**
     * Clique EXPLÍCITO do usuário em Conectar: libera a retenção (a do Shell e, antes do connectUsb, a do :aa, que é outro
     * processo e pode ter sobrevivido ao Shell) e conecta. Só a tela Auto chama isto; a autoconexão usa {@link #connect()}.
     */
    public synchronized void connectByUser() {
        if (!refresh()) return;
        if (AaUpdateHold.isHeld(timing.now())) android.util.Log.i(AaImmersive.TAG, "Conectar manual: libera a retenção de atualização");
        AaUpdateHold.release();
        resumeWanted = false;
        timing.cancel(resumeTask);
        releaseEngineHold = true;
        connect();
    }

    /** connect() barrado pela retenção: estado visível, nada de bind/USB, retomada agendada para o fim do TTL. */
    private void blockedByHold(long now) {
        State s = state();
        if (s == State.CONNECTED) return;   // sessão ainda de pé: o encerramento (se houver) chega pelo estado do motor
        long rem = AaUpdateHold.remainingMs(now);
        resumeWanted = true;
        desired = false;
        wantReconnectBind = false;
        awaitingSurface = false;
        set(s == State.IDLE ? State.IDLE : State.DISCONNECTED, AaUpdateHold.message(rem));
        scheduleResume(rem);
        android.util.Log.i(AaImmersive.TAG, "connect() retido: preparação para atualização ativa, retoma em " + (rem / 1000L) + " s");
    }

    private void releasePendingEngineHold() {
        if (!releaseEngineHold) return;
        releaseEngineHold = false;
        engine.releaseUpdateHold();
    }

    private void scheduleResume(long delayMs) {
        timing.cancel(resumeTask);
        timing.postDelayed(resumeTask, Math.max(delayMs, 0L));
    }

    /**
     * PrepareUpdateReceiver, DEPOIS de AaUpdateHold.hold e ANTES de encerrar a sessão (o encerramento zera desired): guarda se a
     * autoconexão estava desejada e agenda a retomada para o fim do TTL. Pode vir de qualquer thread.
     */
    public synchronized void onUpdateHoldStarted() {
        long now = timing.now();
        State s = state();
        if (desired || s == State.CONNECTING || s == State.CONNECTED) resumeWanted = true;
        desired = false;
        wantReconnectBind = false;
        awaitingSurface = false;
        if (resumeWanted) scheduleResume(AaUpdateHold.remainingMs(now));
    }

    /** PrepareUpdateReceiver (CANCEL_UPDATE), depois de soltar a retenção do Shell: retoma a autoconexão desejada, na main. */
    public synchronized void onUpdateHoldReleased() {
        releaseEngineHold = true;   // a liberação do :aa pelo Binder pode ter ficado "unconfirmed": repete antes do próximo connectUsb
        timing.cancel(resumeTask);
        timing.postDelayed(resumeTask, 0L);
    }

    /** Tique da retomada (main): fim do TTL ou CANCEL. Retenção prorrogada (novo PREPARE) reagenda; sem desejo pendente, nada. */
    private synchronized void resumeTick() {
        long now = timing.now();
        if (AaUpdateHold.isHeld(now)) { scheduleResume(AaUpdateHold.remainingMs(now)); return; }
        releaseEngineHold = true;   // a retenção do :aa expira junto, mas some só pelo relógio dela: libera de forma explícita
        if (!resumeWanted) return;
        resumeWanted = false;
        if (!selected) return;
        android.util.Log.i(AaImmersive.TAG, "retenção de atualização encerrada: retomando a autoconexão");
        connect();
    }

    @Override
    public synchronized void disconnect() {
        resumeWanted = false;   // Desconectar do usuário cancela a retomada automática
        timing.cancel(resumeTask);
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
        resumeWanted = false;
        timing.cancel(resumeTask);
        wantReconnectBind = false;
        awaitingSurface = false;
        engine.unbind();   // sem cliente o serviço morre e libera a memória do :aa
    }

    // ---- chamadas da costura Binder (thread principal) ---------------------------------------------------------------------

    /** Binder ligado e callback registrado. */
    public synchronized void onBound() {
        if (!wantReconnectBind) return;
        wantReconnectBind = false;
        if (desired) {
            long now = timing.now();
            if (AaUpdateHold.isHeld(now)) blockedByHold(now);   // a retenção começou durante a ligação do Binder
            else { releasePendingEngineHold(); engine.connectUsb(); }
        }
        if (reverse) engine.suspendForReverse(true);   // ré já ativa antes de ligar
    }

    public synchronized void onEngineState(int st, String reason) {
        // Callback tardio: já na fila da main quando o :aa morreu (onEngineDied -> unbind). Sem Binder (nem ligação em curso)
        // o motor não tem sessão: aplicar RUNNING deixaria CONNECTED sem engine. O AndroidAaEngine.post() já filtra por
        // `live`; aqui fica a mesma garantia na máquina de estados (defesa em profundidade).
        if (!engine.bound()) return;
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
                if (AaUpdateHold.isHeld(timing.now()) && (cur == State.CONNECTED || cur == State.CONNECTING)) {
                    desired = false;   // sessão encerrada pela preparação: o motor não tenta de novo enquanto a retenção vale
                    set(State.DISCONNECTED, AaUpdateHold.message(AaUpdateHold.remainingMs(timing.now())));
                } else if (cur == State.CONNECTED) { desired = false; set(State.DISCONNECTED, r.isEmpty() ? "Sessão terminou." : r); }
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
