package br.os308.shell.projection;

import android.view.Surface;

import br.os308.shell.media.MediaCommand;
import br.os308.shell.media.MediaCommandRouter;
import br.os308.shell.widget.AaMediaUi;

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
    /**
     * Leitura de chamada UNKNOWN (chave ausente/falha) durante uma suspensão por chamada: mantém a suspensão por este tempo e solta
     * se nenhum estado válido chegar. Nunca fica presa (o teto de 10 min do OBD não vale aqui; ACTIVE não precisa de teto porque
     * o estado só muda com leitura válida).
     */
    public static final long UNKNOWN_GRACE_MS = 5000;
    /**
     * UNKNOWN depois de chamada CONFIRMADA por leitura nova (ou reentrega recente): mantém a suspensão por este teto (o mesmo
     * teto de UNKNOWN do CallGuard do OBD) em vez de soltar em {@link #UNKNOWN_GRACE_MS}; não fica presa se a leitura quebrar.
     */
    public static final long UNKNOWN_CONFIRMED_HOLD_MS = br.os308.shell.vehicle.CallGuard.UNKNOWN_CEILING_MS;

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
        /** 0.6.0: estratégia da sessão sem Surface (EngineState.SURFACELESS_*); o :aa a guarda para o próximo handshake. */
        default void setSurfaceless(int strategy) { }
        /**
         * ROM 1.0.0 (T04): evento de volante tipado (oneway). Padrão = comportamento antigo (sendKey); só o motor real o entrega
         * tipado. Os números seguem WheelEventContract (nunca reordenar).
         */
        default void sendWheelEvent(int keyCode, int keyType, long monoMs, int source, int role, int provenance, int phase, String eventId) {
            sendKey(keyCode);
        }
    }

    /** Constantes do contrato do volante (espelham br.os308.aaengine.WheelEventContract; evita carregar Kotlin no Shell). */
    static final int WHEEL_SRC_NWD_BROADCAST = 0, WHEEL_ROLE_AA = 0, WHEEL_PROV_FIELD = 0, WHEEL_PHASE_UNKNOWN = 0, WHEEL_KEYTYPE_STEERING = 2;

    /** Chave {@code wheel_typed_bridge} (padrão TRUE desde UD-08s): teclas do VOLANTE ao AA vão pelo evento tipado em vez de sendKey
     * (nunca os dois). Motor sem suporte cai no padrão de {@link Engine#sendWheelEvent}, que é sendKey. */
    private volatile boolean wheelTypedBridge = true;
    private final java.util.concurrent.atomic.AtomicLong wheelSeq = new java.util.concurrent.atomic.AtomicLong();

    public void setWheelTypedBridge(boolean on) { wheelTypedBridge = on; }
    public boolean wheelTypedBridge() { return wheelTypedBridge; }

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
    /**
     * Suspensão por chamada que o Shell QUER (retida: sobrevive à morte/religação do :aa, que zera a própria máscara). Política do AA,
     * SEM o assentamento de 10 s do OBD (CallGuard.SETTLE_MS): ao fim da chamada o áudio/vídeo volta já.
     */
    private boolean callSuspended;
    /** Há uma carência de UNKNOWN em curso (a suspensão por chamada será solta se nenhuma leitura válida chegar). */
    private boolean unknownPending;
    /** A suspensão atual por chamada vem de leitura nova/recente (não de reentrega velha). */
    private boolean callConfirmed;
    /**
     * C19: última leitura do CallStateHub entregue aqui (TIPO da chamada para o cartão: RINGING/DIALING/ACTIVE) e se veio
     * de leitura nova/recente. A suspensão de cima continua booleana (o :aa só precisa saber "há chamada"); o cartão
     * precisa do tipo e da confirmação. Retida como a suspensão: sobrevive à morte/religação do :aa (o hub reentrega).
     */
    private volatile br.os308.shell.vehicle.CallState btCall = br.os308.shell.vehicle.CallState.IDLE;
    private volatile boolean btCallFresh;
    private final Runnable unknownRelease = new Runnable() { @Override public void run() { releaseUnknown(); } };
    private int suspendMask;
    /** Último valor de chamada enviado ao :aa por esta ligação (-1 = nada/ignorado): renovações do hub não geram RPC. */
    private int sentCall = -1;
    private volatile String navAction = "", navRoad = "";
    private volatile int navDistance = -1;
    /** Orientação tipada (v7) e a sessão do AA a que pertence: nenhum evento de uma sessão aparece na seguinte. */
    private volatile br.os308.shell.navigation.NavigationSnapshot navSnapshot = br.os308.shell.navigation.NavigationSnapshot.NONE;
    /** C20: viagem e faixas da manobra corrente (onNavigationTrip), amarradas à manobra/sessão em que chegaram. */
    private volatile br.os308.shell.navigation.NavigationSnapshot.Trip navTrip = br.os308.shell.navigation.NavigationSnapshot.Trip.NONE;
    private volatile long navSession;
    /** Estratégia sem Surface a enviar ao :aa (0 = legado: o handshake espera a Surface). Definida pelo modo de apresentação. */
    private volatile int surfaceless;
    private boolean sessionWasConnected;   // a sessão atual chegou a CONNECTED (guardado por this)
    private volatile String mediaTitle = "", mediaArtist = "";
    private volatile int mediaDuration = -1, mediaPosition = -1, mediaState;
    /** Capa da faixa atual (chave + caminho da miniatura do :aa); só vale se a chave é a da faixa de {@link #mediaTitle}. */
    private final AaArtState art = new AaArtState();
    private final java.util.concurrent.CopyOnWriteArrayList<Runnable> infoListeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    public EmbeddedAaProjection(Engine engine) { this(engine, new SystemTiming()); }

    public EmbeddedAaProjection(Engine engine, Timing timing) {
        super(State.UNAVAILABLE, "");
        this.engine = engine;
        this.timing = timing;
        registerRouter();   // o cartão do AA já existe antes da seleção; sem sessão o sink recusa (nunca redireciona)
        refresh();
    }

    @Override public String id() { return ID; }
    @Override public String label() { return "Motor embutido"; }
    @Override public boolean simulated() { return false; }

    public Engine engine() { return engine; }

    public void setEvents(Events e) { events = e; }

    /**
     * Modo de apresentação (0.6.0): estratégia sem Surface (EngineState.SURFACELESS_*). Vale já se o Binder está ligado; senão sai
     * em onBound()/connect(), SEMPRE antes do connectUsb (o :aa pode ter morrido e sido recriado).
     */
    public void setSurfaceless(int strategy) {
        surfaceless = strategy;
        if (engine.bound()) engine.setSurfaceless(strategy);
    }
    public int surfaceless() { return surfaceless; }

    /**
     * A sessão acabou (queda, replug, Desconectar, morte do :aa): a próxima nasce no modo escolhido. Roda aqui, na máquina de estados
     * do backend (main, viva com a Activity pausada), porque o :aa reconecta sozinho com backoff e precisa da estratégia certa antes
     * disso: com a estratégia de tela cheia ele esperaria uma Surface que ninguém entrega (sem áudio).
     */
    private void resyncPresentation(boolean engineAlive) {
        // ponto ÚNICO de reset: só quando uma sessão que chegou a CONNECTED termina (ERROR/IDLE transitórios da conexão não resetam)
        if (!sessionWasConnected) return;
        sessionWasConnected = false;
        AaModeController c = AaModeController.get();
        c.onSessionEnded();
        surfaceless = c.engineStrategy();
        if (engineAlive && engine.bound()) engine.setSurfaceless(surfaceless);
    }

    /** Mídia, navegação ou suspensão mudou. Pode vir com o lock deste objeto e fora da main: o ouvinte só agenda a repintura. */
    public void addInfoListener(Runnable r) { infoListeners.addIfAbsent(r); }
    public void removeInfoListener(Runnable r) { infoListeners.remove(r); }
    private void notifyInfo() { for (Runnable r : infoListeners) r.run(); }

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
            engine.setSurfaceless(surfaceless);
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
        resyncPresentation(true);
        set(State.DISCONNECTED, "Sessão encerrada pelo Shell. O motor continua ligado até trocar de projeção.");
    }

    @Override public synchronized void onSelected() { selected = true; registerRouter(); refresh(); }

    @Override
    public synchronized void onDeselected() {
        selected = false;
        unregisterRouter();
        desired = false;
        resumeWanted = false;
        timing.cancel(resumeTask);
        wantReconnectBind = false;
        awaitingSurface = false;
        art.clear();
        engine.unbind();   // sem cliente o serviço morre e libera a memória do :aa
    }

    // ---- chamadas da costura Binder (thread principal) ---------------------------------------------------------------------

    /** Binder ligado e callback registrado. */
    public synchronized void onBound() {
        sentCall = -1;
        reaffirmSuspend();   // ré/chamada em curso (iniciadas antes da conexão ou durante o :aa morto): o :aa novo nasce sem a máscara
        if (!wantReconnectBind) return;
        wantReconnectBind = false;
        if (desired) {
            long now = timing.now();
            if (AaUpdateHold.isHeld(now)) blockedByHold(now);   // a retenção começou durante a ligação do Binder
            else { releasePendingEngineHold(); engine.setSurfaceless(surfaceless); engine.connectUsb(); }
        }
        engine.setSurfaceless(surfaceless);   // também sem connectUsb pendente (religação do Binder com sessão já pedida)
    }

    public synchronized void onEngineState(int st, String reason) {
        if (st != ST_RUNNING) {   // sessão caiu/reiniciou: nenhuma capa nem manobra sobrevive (o card relê no próximo refresh)
            art.clear();
            navSession++;
            clearNav();
        }
        try {
            applyEngineState(st, reason);
        } finally {
            reaffirmSuspend();   // o fim de sessão no :aa zera a máscara (onEnded): reafirma ré E chamada ao (re)conectar
        }
    }

    private void applyEngineState(int st, String reason) {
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
                sessionWasConnected = true;
                set(State.CONNECTED, "Android Auto em execução no motor embutido.");
                break;
            case ST_ERROR:
                awaitingSurface = false;
                resyncPresentation(true);
                set(State.FAILED, r.isEmpty() ? "Falha no motor Android Auto." : r);
                break;
            default:   // IDLE
                awaitingSurface = false;
                if (AaUpdateHold.isHeld(timing.now()) && (cur == State.CONNECTED || cur == State.CONNECTING)) {
                    desired = false;   // sessão encerrada pela preparação: o motor não tenta de novo enquanto a retenção vale
                    set(State.DISCONNECTED, AaUpdateHold.message(AaUpdateHold.remainingMs(timing.now())));
                } else if (cur == State.CONNECTED) { desired = false; resyncPresentation(true); set(State.DISCONNECTED, r.isEmpty() ? "Sessão terminou." : r); }
                else if (desired) set(State.CONNECTING, r.isEmpty() ? "Aguardando o telefone (USB)..." : r + " (tentando de novo)");
                else if (cur == State.CONNECTING) set(State.DISCONNECTED, r.isEmpty() ? "Sessão terminou." : r);
        }
    }

    /**
     * Máscara real do :aa (callback; também ao registrar e em onEnded). O Shell é a autoridade das razões: se o :aa perdeu uma razão
     * desejada (fim de sessão, religação no mesmo Binder) ela é reafirmada; se guarda uma que o Shell já soltou, é solta. Só age na
     * divergência, nunca por tique: sem RPC contínuo.
     */
    public synchronized void onEngineSuspended(int mask) {
        suspendMask = mask;
        int want = desiredMask();
        if (want == mask || !engine.bound()) return;
        sentCall = -1;
        syncReason(SUSPEND_REVERSE, mask, want);
        syncReason(SUSPEND_CALL, mask, want);
    }

    private int desiredMask() { return (reverse ? SUSPEND_REVERSE : 0) | (callSuspended ? SUSPEND_CALL : 0); }

    private void syncReason(int bit, int have, int want) {
        if ((have & bit) == (want & bit)) return;
        boolean on = (want & bit) != 0;
        if (bit == SUSPEND_REVERSE) engine.suspendForReverse(on);
        else { engine.suspendForCall(on); sentCall = on ? 1 : 0; }
    }

    /** Reafirma TODAS as razões ativas (ré e chamada) a um :aa que acabou de ligar/reconectar. Idempotente no :aa. */
    private void reaffirmSuspend() {
        if (!engine.bound()) return;
        if (reverse) engine.suspendForReverse(true);
        if (callSuspended) { engine.suspendForCall(true); sentCall = 1; }
    }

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
        notifyInfo();
    }

    public void onEngineNavigationEnded() { clearNav(); notifyInfo(); }

    /** Manobra tipada (callback v7): fonte única da navegação na Home. O onNavigation legado só sai com as notificações do motor ligadas (padrão: não). */
    public void onEngineNavigationRich(String action, int distanceMeters, String road, int maneuverCode, int navStatus, int roundaboutExit) {
        if (!engine.bound()) return;   // callback tardio de um :aa que já morreu
        br.os308.shell.navigation.NavigationSnapshot.Status st = br.os308.shell.navigation.NavigationSnapshot.statusOfCode(navStatus);
        if (st == br.os308.shell.navigation.NavigationSnapshot.Status.ENDED) {
            clearNav();
            notifyInfo();
            return;
        }
        br.os308.shell.navigation.NavigationSnapshot prev = navSnapshot;
        navSnapshot = new br.os308.shell.navigation.NavigationSnapshot(br.os308.shell.navigation.NavigationSnapshot.Source.ANDROID_AUTO, st,
                br.os308.shell.navigation.NavigationSnapshot.Maneuver.ofCode(maneuverCode), distanceMeters, action, road, roundaboutExit,
                timing.now(), navSession, false);
        // C20: manobra trocada derruba NA HORA a viagem/faixas da manobra anterior; o evento do mesmo snapshot chega logo
        // depois (mesma fila Binder) e reabastece com os dados da manobra nova.
        if (!navSnapshot.maneuverKey().equals(prev.maneuverKey()))
            navTrip = br.os308.shell.navigation.NavigationSnapshot.Trip.NONE;
        notifyInfo();
    }

    /**
     * C20: viagem (chegada/distância total) e faixas da manobra corrente (callback onNavigationTrip, chega logo após o
     * onNavigationRich do mesmo snapshot, na mesma ordem). O evento é carimbado com a manobra corrente e a sessão viva; a
     * política só exibe o que bater — manobra trocada ou sessão caída nunca mostra faixa/chegada antiga. Thread principal.
     */
    public void onEngineNavigationTrip(String etaText, int totalDistanceMeters, int[] lanes) {
        if (!engine.bound()) return;   // callback tardio de um :aa que já morreu
        br.os308.shell.navigation.NavigationSnapshot s = navSnapshot;
        if (s == br.os308.shell.navigation.NavigationSnapshot.NONE) return;   // sem manobra corrente: nada a amarrar
        navTrip = new br.os308.shell.navigation.NavigationSnapshot.Trip(etaText, totalDistanceMeters, lanes,
                s.maneuverKey(), timing.now(), navSession);
        notifyInfo();
    }

    private void clearNav() {
        navAction = ""; navRoad = ""; navDistance = -1;
        navSnapshot = br.os308.shell.navigation.NavigationSnapshot.NONE;
        navTrip = br.os308.shell.navigation.NavigationSnapshot.Trip.NONE;   // C20: nenhuma viagem/faixa sobrevive à limpeza
    }

    /** O que a Home mostra da navegação AGORA (sessão viva, sem ré/chamada, evento recente). Nunca null. */
    public br.os308.shell.navigation.NavigationUiPolicy.Model navigationUi() {
        return br.os308.shell.navigation.NavigationUiPolicy.render(navSnapshot, navTrip, timing.now(), navSession, sessionLive(), isSuspended());
    }

    /** Agora tocando no telefone (callback v5). Sem capa; posição ~1 Hz. durationSec/positionSec = -1 quando desconhecidos. */
    public void onEngineMedia(String title, String artist, int durationSec, int positionSec, int state) {
        if (!engine.bound()) return;   // callback tardio de um :aa que já morreu
        mediaTitle = title == null ? "" : title;
        mediaArtist = artist == null ? "" : artist;
        mediaDuration = durationSec;
        mediaPosition = positionSec;
        mediaState = state;
        art.onMedia(mediaTitle, mediaArtist, durationSec);   // faixa nova (qualquer campo da chave): capa antiga cai na hora
        notifyInfo();
    }

    /**
     * Capa da faixa (callback v6): só o caminho da miniatura, gravada pelo :aa. Aceita só se a chave é a da faixa atual; capa de uma
     * faixa que já passou é descartada. Chega depois do onMedia da mesma faixa (mesma fila Binder oneway).
     */
    public void onEngineAlbumArt(String trackKey, String path) {
        if (!engine.bound()) return;   // callback tardio de um :aa que já morreu
        if (art.onArt(trackKey, path)) notifyInfo();
    }

    /** O que o mini-player do cartão da Home desenha agora (derivado do estado real; nunca simulado). */
    public AaMediaUi mediaUi() {
        State s = state();
        AaMediaUi.State ui;
        if (s == State.CONNECTING) ui = AaMediaUi.State.CONNECTING;
        else if (s != State.CONNECTED) ui = AaMediaUi.State.DISCONNECTED;
        else if (mediaState == 1) ui = AaMediaUi.State.PLAYING;
        else if (mediaTitle.isEmpty()) ui = AaMediaUi.State.NO_MEDIA;
        else ui = AaMediaUi.State.PAUSED;   // título conhecido sem "tocando" confirmado: não afirma reprodução
        boolean withTrack = ui == AaMediaUi.State.PLAYING || ui == AaMediaUi.State.PAUSED;
        if (!withTrack) return ui == AaMediaUi.State.CONNECTING ? AaMediaUi.CONNECTING : ui == AaMediaUi.State.NO_MEDIA ? AaMediaUi.NO_MEDIA : AaMediaUi.DISCONNECTED;
        return new AaMediaUi(ui, mediaTitle, mediaArtist, mediaDuration, mediaPosition, art.key(), art.path(), false);
    }

    public String mediaTitle() { return mediaTitle; }
    public String mediaArtist() { return mediaArtist; }
    public int mediaDuration() { return mediaDuration; }
    public int mediaPosition() { return mediaPosition; }
    /** EngineState.MEDIA_*: 1 = tocando, 2 = pausado, 0 = desconhecido. */
    public int mediaState() { return mediaState; }
    /** Sessão de pé? (cartão da Home: só mostra mídia/navegação conectado). */
    public boolean sessionLive() { return state() == State.CONNECTED; }

    private void clearInfo() {
        mediaTitle = ""; mediaArtist = ""; mediaDuration = -1; mediaPosition = -1; mediaState = 0;
        art.clear();
        navSession++;
        clearNav();
    }

    /** O :aa morreu (Binder morto/serviço desconectado): volta à Home sem crash; o Binder é religado em connect(). */
    public void onEngineDied() {
        boolean wasLive;
        synchronized (this) {
            wasLive = state() == State.CONNECTING || state() == State.CONNECTED;
            desired = false;
            wantReconnectBind = false;
            awaitingSurface = false;
            suspendMask = 0;
            sentCall = -1;
            clearInfo();
            if (wasLive) resyncPresentation(false);   // o :aa morreu: onBound() reenvia a estratégia antes do connectUsb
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
        notifyInfo();   // a Home esconde/devolve a orientação na hora, não na próxima reavaliação
    }

    /** Compatibilidade: chamada ativa/inativa conhecida. Equivale a {@link #onCallState} com ACTIVE/IDLE. */
    public void onCall(boolean active) { onCallState(active ? br.os308.shell.vehicle.CallState.ACTIVE : br.os308.shell.vehicle.CallState.IDLE); }

    /**
     * Estado de chamada do carro (CallStateHub, entregue na thread principal). RETÉM o estado: se o :aa ainda não está ligado, é
     * reenviado em onBound()/onEngineState(). IDLE solta já; chamada suspende; UNKNOWN mantém a suspensão atual só por
     * {@link #UNKNOWN_GRACE_MS} (e não suspende se não havia). Independe do OBD e da preferência de pausa do OBD.
     */
    public void onCallState(br.os308.shell.vehicle.CallState s) { onCallState(s, true); }

    /**
     * @param confirmed o estado veio de leitura nova (ou reentrega recente). Chamada confirmada + UNKNOWN: a suspensão se mantém até
     * {@link #UNKNOWN_CONFIRMED_HOLD_MS} (áudio do AA não pode vazar por cima de uma chamada real por um UNKNOWN de 5 s);
     * chamada vinda de reentrega VELHA (não confirmada) segue com a carência curta {@link #UNKNOWN_GRACE_MS}.
     */
    public synchronized void onCallState(br.os308.shell.vehicle.CallState s, boolean confirmed) {
        if (s == null) s = br.os308.shell.vehicle.CallState.UNKNOWN;
        boolean callUiChanged = s != btCall || confirmed != btCallFresh;   // C19: o cartão de chamada relê a fusão
        btCall = s;
        btCallFresh = confirmed;
        if (s.isCall()) {
            cancelUnknown();
            callSuspended = true;
            callConfirmed = confirmed;
        } else if (s == br.os308.shell.vehicle.CallState.IDLE) {
            cancelUnknown();
            callSuspended = false;
            callConfirmed = false;
        } else if (callSuspended && !unknownPending) {   // UNKNOWN com suspensão ativa: carência, depois solta
            unknownPending = true;
            timing.postDelayed(unknownRelease, callConfirmed ? UNKNOWN_CONFIRMED_HOLD_MS : UNKNOWN_GRACE_MS);
        }
        boolean notified = sendCall();
        // C19: o cartão relê a fusão mesmo sem sessão/RPC; sem aviso duplo quando o sendCall() já notificou.
        if (callUiChanged && !notified) notifyInfo();
    }

    private synchronized void releaseUnknown() {
        if (!unknownPending) return;
        unknownPending = false;
        callSuspended = false;
        callConfirmed = false;
        sendCall();
    }

    private void cancelUnknown() {
        if (unknownPending) { unknownPending = false; timing.cancel(unknownRelease); }
    }

    /** Só sai RPC quando o valor desejado muda: reentregas/renovações do hub com o mesmo estado não tocam o Binder. */
    private boolean sendCall() {
        if (!engine.bound()) return false;
        int v = callSuspended ? 1 : 0;
        if (sentCall == v) return false;
        sentCall = v;
        engine.suspendForCall(callSuspended);
        notifyInfo();
        return true;
    }

    /** A suspensão por chamada desejada pelo Shell (teste/diagnóstico). */
    public synchronized boolean callSuspended() { return callSuspended; }

    /**
     * C19: o que o cartão de chamada da Home desenha AGORA — fusão do PhoneStatus do AA (snapshot que o chamador entrega:
     * o {@code AndroidAaEngine} o lê da memória do C18) com o estado Bluetooth retido aqui ({@code btCall}) e a ré. Puro
     * (delega ao {@link br.os308.shell.widget.CallCardModel#merge}), nunca null. O cartão só existe com este backend.
     *
     * @param aaEnabled {@code EngineState.PHONE_STATUS_ENABLED} (C18): desligada => só o estado Bluetooth que já existe.
     */
    public br.os308.shell.widget.CallCardModel.Ui callUi(boolean aaEnabled, int aaState, int aaSeconds,
            String aaName, String aaNumber, String aaPhotoPath) {
        return br.os308.shell.widget.CallCardModel.merge(reverse, aaEnabled, aaState, aaSeconds, aaName, aaNumber,
                aaPhotoPath, btCall, btCallFresh);
    }

    /**
     * A projeção deve estar escondida (ré ativa, chamada conhecida ou o motor informou suspensão). A INTENÇÃO local (ré/chamada
     * conhecidas) bloqueia toque/tecla/raise já, sem esperar o ACK/callback do :aa.
     */
    public synchronized boolean isSuspended() { return reverse || callSuspended || suspendMask != 0; }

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

    /**
     * Tecla de mídia (anterior/tocar-pausar/próxima) do cartão da Home: vale minimizado, sem Surface. Entra no roteador único com
     * origem CARD_AA e destino AA EXPLÍCITO: nunca é convertida em comando de outra fonte (nem se o AA estiver suspenso/desligado).
     */
    public void sendMediaKey(int code) {
        MediaCommand.Action a = actionOf(code);
        if (a == null) { sendKey(code); return; }   // tecla do AA que não é de mídia: segue direto
        MediaCommandRouter.shared().dispatch(MediaCommand.aaCard(a));
    }

    private static MediaCommand.Action actionOf(int code) {
        switch (code) {
            case android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: return MediaCommand.Action.PLAY_PAUSE;
            case android.view.KeyEvent.KEYCODE_MEDIA_PLAY: return MediaCommand.Action.PLAY;
            case android.view.KeyEvent.KEYCODE_MEDIA_PAUSE: return MediaCommand.Action.PAUSE;
            case android.view.KeyEvent.KEYCODE_MEDIA_NEXT: return MediaCommand.Action.NEXT;
            case android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS: return MediaCommand.Action.PREVIOUS;
            default: return null;
        }
    }

    private static int codeOf(MediaCommand.Action a) {
        switch (a) {
            case PLAY: return android.view.KeyEvent.KEYCODE_MEDIA_PLAY;
            case PAUSE: return android.view.KeyEvent.KEYCODE_MEDIA_PAUSE;
            case NEXT: return android.view.KeyEvent.KEYCODE_MEDIA_NEXT;
            case PREVIOUS: return android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS;
            default: return android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
        }
    }

    /** Sink AA do roteador: só aceita com sessão em pé e visível/ativa (não suspensa); nunca redireciona. */
    private final MediaCommandRouter.Sink aaSink = new MediaCommandRouter.Sink() {
        @Override public boolean deliver(MediaCommand c) {
            if (state() != State.CONNECTED || isSuspended()) return false;
            int code = codeOf(c.action);
            if (wheelTypedBridge && c.origin == MediaCommand.Origin.STEERING) {
                // substitui (não duplica) o envio antigo; a rota (inclusive a regra vc53 de A2DP) já foi decidida pelo roteador.
                // O fluxo NWD não tem fase: UNKNOWN. Proveniência FIELD = tecla real do receiver da central.
                // UD-08s: identidade única por gesto (eventId + monoMs > 0) => o motor decide por identidade, não pela janela de 600 ms.
                engine.sendWheelEvent(code, WHEEL_KEYTYPE_STEERING, Math.max(1L, timing.now()), WHEEL_SRC_NWD_BROADCAST, WHEEL_ROLE_AA,
                        WHEEL_PROV_FIELD, WHEEL_PHASE_UNKNOWN, "w" + wheelSeq.incrementAndGet());
                return true;
            }
            engine.sendKey(code);
            return true;
        }
    };

    /** AA "tocando" para a política de fonte ativa: sessão de pé, não suspensa e o telefone reporta MEDIA_PLAYING (1). */
    private final java.util.function.BooleanSupplier aaPlayingProbe = new java.util.function.BooleanSupplier() {
        @Override public boolean getAsBoolean() { return state() == State.CONNECTED && !isSuspended() && mediaState == 1; }
    };

    /** AA com mídia carregada e parada (MEDIA_PAUSED = 2): play/pausa do volante retoma. */
    private final java.util.function.BooleanSupplier aaPausedProbe = new java.util.function.BooleanSupplier() {
        @Override public boolean getAsBoolean() { return state() == State.CONNECTED && !isSuspended() && mediaState == 2; }
    };

    private void registerRouter() {
        MediaCommandRouter r = MediaCommandRouter.shared();
        r.setSink(MediaCommand.Target.AA, aaSink);
        r.setAaPlayingProbe(aaPlayingProbe);
        r.setAaPausedProbe(aaPausedProbe);
    }

    private void unregisterRouter() {
        MediaCommandRouter r = MediaCommandRouter.shared();
        r.clearSink(MediaCommand.Target.AA, aaSink);
        r.clearAaPlayingProbe(aaPlayingProbe);
        r.clearAaPausedProbe(aaPausedProbe);
    }

    public void setNightMode(String mode) { if (engine.bound()) engine.setNightMode(mode); }

    /** Estado do Binder para a tela. */
    public boolean selected() { return selected; }
}
