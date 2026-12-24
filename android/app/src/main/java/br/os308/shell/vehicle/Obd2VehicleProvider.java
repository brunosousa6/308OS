package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicBoolean;

import br.os308.shell.core.KeyValueStore;

/**
 * Provedor OBD-II (ELM327), SOMENTE LEITURA (ADR-004), paridade com toolkit/obd_elm.py (ElmObdProvider).
 * Sem transporte (construtor padrão) fica UNAVAILABLE. Com {@link ReplayTransport} o snapshot sai com simulated=true.
 *
 * <p>Modelo (2026-12-05, campo 2026-12-04): cada resposta VÁLIDA é carimbada no {@link SignalBank} (relógio monotônico
 * injetável) no instante em que chega e publicada na hora (coalescida a no máximo 4 Hz); um PID novo nunca renova o carimbo
 * de outro. Os PIDs são consultados por NÍVEIS ({@link ObdScheduler}) numa thread própria, em passadas contínuas, com
 * reconexão automática e backoff quando o socket cai. {@link #read} nunca bloqueia: monta o snapshot a partir do banco de
 * sinais com o relógio de agora, então um sinal sem resposta nova envelhece (LIVE, STALE, UNAVAILABLE) mesmo se a coleta
 * travar. Estado de verificação: fórmulas e guarda confirmadas; comportamento em hardware medido em campo, ajuste fino
 * NÃO VERIFICADO.
 */
public final class Obd2VehicleProvider implements VehicleProvider {
    public static final String SOURCE_REAL = "obd2_elm327";
    public static final String SOURCE_REPLAY = "obd2_elm327_replay";

    /** Detalhes da última passada (equivalente ao bloco "obd" do snapshot Python). */
    public static final class ObdInfo {
        public final String transport, status, detail, adapter;
        public final List<String> pidsOk, initWarnings;
        public final Map<String, String> pidsFailed;
        /** Estado fino do enlace (campo à parte: {@link #status} mantém as strings de sempre). */
        public final ObdLinkState linkState;
        /** Causa tipada da falha/espera atual (UNKNOWN = sem falha). */
        public final ObdCause cause;
        /** O ADAPTADOR respondeu de forma verificável (prompt + identificação/OK). Não implica ECU respondendo. */
        public final boolean adapterSynced;
        /** A ECU respondeu DATA recentemente (janela {@link ObdScheduler#ALIVE_WINDOW_MS}). */
        public final boolean ecuResponding;

        ObdInfo(String transport, String status, String detail, String adapter, List<String> pidsOk,
                Map<String, String> pidsFailed, List<String> initWarnings) {
            this(transport, status, detail, adapter, pidsOk, pidsFailed, initWarnings, ObdLinkState.STANDBY, ObdCause.UNKNOWN,
                    false, false);
        }

        ObdInfo(String transport, String status, String detail, String adapter, List<String> pidsOk,
                Map<String, String> pidsFailed, List<String> initWarnings, ObdLinkState linkState, ObdCause cause,
                boolean adapterSynced, boolean ecuResponding) {
            this.transport = transport;
            this.status = status;
            this.detail = detail;
            this.adapter = adapter;
            this.pidsOk = pidsOk;
            this.pidsFailed = pidsFailed;
            this.initWarnings = initWarnings;
            this.linkState = linkState;
            this.cause = cause;
            this.adapterSynced = adapterSynced;
            this.ecuResponding = ecuResponding;
        }
    }

    /** Chaves de prefs: tipo de transporte ("tcp" padrão | "bt") e endereço do adaptador Bluetooth já pareado. */
    public static final String KEY_TRANSPORT = "obd_transport";
    public static final String KEY_BT_ADDR = "obd_bt_addr";
    /** Ajustes "Pausar OBD durante chamadas" (padrão ligado): libera o SPP enquanto houver chamada HFP. */
    public static final String KEY_PAUSE_ON_CALL = "obd_pause_on_call";
    public static final String TRANSPORT_TCP = "tcp";
    public static final String TRANSPORT_BT = "bt";

    public static final String RAW_TAG = "308os.obdraw";
    public static final String LOG_TAG = "308os.obd";
    static final long DTC_EVERY_MS = 60_000, DTC_RETRY_MS = 10_000;
    /** Descoberta de PIDs suportados (0100/0120/...): prazo total; estourado, o resto é reavaliado depois (sem repetir já). */
    static final long DISCOVERY_DEADLINE_MS = 4_000;
    /** SEARCHING... acima disto = busca de protocolo de verdade (abaixo é só o cabeçalho que o ELM imprime antes do dado). */
    static final long SEARCH_LONG_MS = 1_500;
    static final long DISCOVERY_RETRY_MS = 5_000;
    /** Menor intervalo entre duas publicações para a UI (4 Hz). */
    public static final long PUBLISH_MIN_MS = 250;

    /**
     * Reinit do ELM (ATZ..ATSP0, sem fechar o socket) só por falha REAL: {@link #NO_DATA_PASSES_BEFORE_REINIT} passadas
     * seguidas sem NENHUM DATA em PID nenhum, ou {@link #TIMEOUT_PASSES_BEFORE_REINIT} passadas seguidas com timeout.
     * NO DATA intermitente (campo 2026-12-04: ~25% mesmo nos PIDs que respondem) NÃO conta: uma passada com um DATA zera.
     * Campo: 13 reinits em 10 min com a regra antiga (2 ciclos). Agora há um cooldown de {@link #REINIT_COOLDOWN_MS}
     * entre reinits; o backoff anterior ({@link #REINIT_BACKOFF_MS}) fica como piso.
     */
    public static final int NO_DATA_PASSES_BEFORE_REINIT = 3;
    public static final int TIMEOUT_PASSES_BEFORE_REINIT = 3;
    public static final long REINIT_COOLDOWN_MS = 60_000;
    /**
     * Campo 2026-12-06 (ELM BT, 308 EC5): a ECU para de responder por blocos de 1–2 min (NO DATA rápido, ~270 ms, não é
     * prazo) e só o reinit (ATZ + busca) devolve os dados. Se o reinit ANTERIOR trouxe dados de volta, o próximo pode vir
     * após este cooldown curto; reinit infrutífero mantém os 60 s. O orçamento ({@link #RECOVERY_BUDGET}) segue limitando.
     */
    public static final long REINIT_FAST_COOLDOWN_MS = 15_000;

    /** Cooldown do próximo reinit: curto só se houve dado depois do reinit anterior. */
    public static long reinitCooldownMs(long lastReinitAt, long lastDataAt) {
        boolean fruitful = lastReinitAt != SignalBank.NEVER && lastDataAt != SignalBank.NEVER && lastDataAt > lastReinitAt;
        return fruitful ? REINIT_FAST_COOLDOWN_MS : REINIT_COOLDOWN_MS;
    }
    /**
     * Campo 2026-12-07 (KWP "A5", carro rodando): depois do reinit a 1ª busca dá UNABLE TO CONNECT (5,5 s) e a seguinte
     * volta (5/5), mas o recuo de "carro mudo" a adiava ~9 s. Com DATA há até {@link #NO_ECU_RECENT_DATA_MS}, a ECU estava
     * viva: reprova em {@link #NO_ECU_FAST_RETRY_MS}. Sem DATA recente vale o recuo exponencial (1→10 s).
     */
    public static final long NO_ECU_FAST_RETRY_MS = 2000, NO_ECU_RECENT_DATA_MS = 60_000;

    /** Espera após uma passada no_ecu. */
    public static long noEcuWaitMs(int quietPasses, long nowMs, long lastDataAt) {
        long backoff = Math.min(1000L << Math.min(Math.max(quietPasses - 1, 0), 4), 10_000L);
        boolean recent = lastDataAt != SignalBank.NEVER && nowMs >= lastDataAt && nowMs - lastDataAt <= NO_ECU_RECENT_DATA_MS;
        return recent ? Math.min(backoff, NO_ECU_FAST_RETRY_MS) : backoff;
    }
    static final long[] REINIT_BACKOFF_MS = {0, 2000, 5000, 10000};
    /** Espera entre tentativas de reconectar o socket (índice = falhas seguidas; o último vale daí em diante). */
    static final long[] RECONNECT_BACKOFF_MS = {1000, 2000, 5000, 10000, 30000};

    private final ElmTransport transport;
    private final String unavailableReason;
    private final ElmSession session;
    private final boolean replay;
    private final MonoClock clock;
    private final SignalBank bank = new SignalBank();
    private final ObdScheduler scheduler;
    private final Object lock = new Object();
    private final AtomicBoolean polling = new AtomicBoolean(false);
    private final AtomicBoolean looping = new AtomicBoolean(false);
    private ExecutorService executor;
    private volatile boolean ready;       // lido fora do lock (pollLoop, estado)
    private volatile VehicleSnapshot last;
    private volatile ObdInfo lastInfo;
    private volatile List<String> dtcCodes;
    private final java.util.concurrent.atomic.AtomicLong seq = new java.util.concurrent.atomic.AtomicLong();
    private volatile Runnable updateListener;
    private long lastPublishAt = SignalBank.NEVER;
    private boolean dirty;
    private volatile long passWall;

    // descoberta de PIDs suportados, DTC e diagnóstico ampliado (só adaptador real)
    private boolean discoveryDone;
    private long discoveryRetryAt = SignalBank.NEVER;
    private long lastDtcAt = SignalBank.NEVER;
    private java.util.Set<Integer> lastMuted = java.util.Collections.emptySet();
    /** Diagnóstico ampliado (experimental, chave desligada por padrão); null = recurso ausente (comportamento original). */
    private ExtendedDiag ext;

    // reinit / reconexão
    private boolean softRetested;   // um reteste curto (010C) por sequência de NO DATA, antes do reinit completo
    /** Janela em que um DATA recente (motor girando) justifica o reteste curto antes do reinit (campo 12-06). */
    static final long SOFT_RETEST_WINDOW_MS = 60_000;
    private int noDataPasses, timeoutPasses, reinitStreak, reinitCount, connFailures;
    private long nextReinitAt = SignalBank.NEVER, lastInitAt = SignalBank.NEVER;
    /** Instante do último dado; lido por outras threads (ARM32: long não volátil pode rasgar). */
    private volatile long lastDataAt = SignalBank.NEVER;
    private long lastReinitAt = SignalBank.NEVER;
    /** Detector de reinício da pilha BT (opcional; null = backoff normal). */
    private volatile br.os308.shell.connections.BtStackRestartDetector restartDetector;
    private final long[] restartLastDataAt = {SignalBank.NEVER};
    public void setRestartDetector(br.os308.shell.connections.BtStackRestartDetector d) { restartDetector = d; }
    public br.os308.shell.connections.BtStackRestartDetector restartDetector() { return restartDetector; }

    private void installRestartDetector() {
        if (!(transport instanceof BluetoothTransport) || replay) return;
        restartDetector = new br.os308.shell.connections.BtStackRestartDetector(
                br.os308.shell.connections.BtStackRestartDetector.androidEnv(
                        android.bluetooth.BluetoothAdapter.getDefaultAdapter(), restartLastDataAt),
                br.os308.shell.connections.BtStackRestartDetector.hubSink());
    }

    private static boolean restartHold(br.os308.shell.vehicle.ObdCause why) {
        return why == ObdCause.PEER_CLOSED || why == ObdCause.CONNECT_TIMEOUT || why == ObdCause.SLOT_STUCK;
    }

    // porta do SPP da GOC (campo 2026-12-05) e diagnóstico de vaga presa
    /** Após N escritas iniciais seguidas esgotando o prazo, a vaga SPP da central é dada como presa. */
    public static final int STUCK_SLOT_AFTER = 2;
    public static final long STUCK_SLOT_BACKOFF_MS = 30_000;
    public static final String STUCK_SLOT_DETAIL =
            "vaga SPP da central presa — desligue e ligue o Bluetooth da central ou faça um ciclo de ignição";
    /**
     * "Broken pipe" = a GOC fechou o nosso socket (queda do SPP ou reinício do gocsdk_xr829). Campo 2026-12-05 14:41: o
     * daemon caiu (SIGSEGV) e só ficou pronto 8 s depois; reconectar antes (sppAppInst == NULL) prendeu a vaga SPP até o
     * ciclo de ignição. Vira um PRAZO monotônico em {@link ObdLink} (não um flag consumido uma vez): sobrevive a
     * transições de estado e à recriação do provedor.
     */
    public static final long GOC_RESTART_GRACE_MS = 15_000;
    /**
     * Espera depois de fechar o socket por decisão própria (reabertura), só em Bluetooth: a GOC leva 15-20 s para devolver a
     * vaga SPP, então escalona 15 s, 30 s e 60 s (a partir da 3ª, 60 s) e zera quando uma passada volta a ter DADO.
     */
    public static final long[] REOPEN_SETTLE_STEPS_MS = {15_000, 30_000, 60_000};
    public static final long REOPEN_SETTLE_MS = REOPEN_SETTLE_STEPS_MS[0];
    /** ATZ isolado: só depois de a drenagem do '>' falhar por este tempo (dentro do orçamento de recuperação). */
    public static final long DESYNC_ATZ_AFTER_MS = 5_000;
    /** Espaçamento da espera do laço em BLOCKED/espera: 5-10 s (não gira a cada 1 s). */
    static final long HOLD_POLL_MIN_MS = 5_000, HOLD_POLL_MAX_MS = 10_000;
    /** Recuperação limitada: no máximo {@link #RECOVERY_BUDGET} reinit/reaberturas por {@link #RECOVERY_WINDOW_MS}. */
    public static final int RECOVERY_BUDGET = 6;
    public static final long RECOVERY_WINDOW_MS = 600_000;
    private final ObdLink link = new ObdLink();
    private int reopenStreak;
    private long desyncSince = SignalBank.NEVER;
    /** Há socket aberto por este provedor (aberto e ainda não fechado por ele) / quando foi o último fechamento. */
    private volatile boolean sockOpen;
    private volatile long lastSockClose = SignalBank.NEVER;
    private final long[] recoveryAt = new long[RECOVERY_BUDGET];
    private int recoveryCount;
    private volatile McuStateSource mcuSource;
    private volatile int stuckStreak;
    private boolean firstWritePending;
    private int quietPasses;
    private long lastPassMs;
    private final ObdPidMetrics metrics = new ObdPidMetrics();
    /** Respostas REAIS dos bitmaps 0100/0120/0140 desta conexão (só evidência para {@link PidCapability}; nenhum comando novo). */
    final PidCapability.Bitmaps bitmaps = new PidCapability.Bitmaps();

    /** Fonte do estado de chamada (HFP). A mitigação age com {@link #setSuspendOnCall(boolean)} ligada (padrão: LIGADA; sem fonte, nada muda). */
    public interface CallStateSource {
        /** Compatibilidade: há chamada? (RINGING/DIALING/ACTIVE). */
        boolean inCall();

        /** Estado fino (a política UNKNOWN/IDLE é do {@link CallGuard}). Padrão: deriva de {@link #inCall()}. */
        default CallState callState() { return inCall() ? CallState.ACTIVE : CallState.IDLE; }

        /** A pausa em chamada está habilitada (chave de Ajustes)? Lida também pelo cancelamento assíncrono. */
        default boolean enabled() { return true; }
    }

    private volatile CallStateSource callSource;
    private volatile boolean suspendOnCall = true;
    /** Assentamento depois do fim da chamada: a GOC leva alguns segundos para devolver a vaga SPP/HFP (campo 2026-12-06). */
    public static final long CALL_SETTLE_MS = CallGuard.SETTLE_MS;
    private boolean callActive, callAbort;   // só na thread de coleta (sob o lock do snapshot)
    /**
     * Época de cancelamento por chamada: o observer/polling (outra thread) a incrementa ANTES de fechar o socket. A passada
     * compara com a época capturada no início: se mudou, a falha de E/S é consequência do NOSSO fechamento e não cobra nenhuma
     * penalidade (nem reopenStreak, nem hold de PEER_CLOSED, nem onConnFailure).
     */
    private final java.util.concurrent.atomic.AtomicLong callEpoch = new java.util.concurrent.atomic.AtomicLong();
    private long passEpoch;   // só na thread de coleta
    /** Política de chamada: o singleton do processo em produção ({@link CallGuard#shared()}); um próprio por padrão (testes). */
    private volatile CallGuard guard;   // criado no construtor com o relógio do provedor
    private final CallGuard.Listener callListener = new CallGuard.Listener() {
        @Override public void onCallStart() { cancelForCall(); }

        @Override public void onCallEnd() { /* o prazo de reabertura vem do guarda a cada passada (CallGuard.settleRemainingMs) */ }
    };

    public void setCallStateSource(CallStateSource s) { callSource = s; }

    /** Troca a política de chamada (produção: {@link CallGuard#shared()}, que sobrevive à recriação do provedor). */
    public void setCallGuard(CallGuard g) {
        CallGuard old = guard;
        if (g == null || g == old) return;
        old.removeListener(callListener);
        guard = g;
        g.addListener(callListener);
    }

    /** Fecha e deixa de ouvir chamadas (provedor substituído por reloadObd; diferente de {@link #close()}, que permite reuso). */
    public void retire() {
        guard.removeListener(callListener);
        close();
    }

    /** A pausa em chamada vale para este provedor agora? */
    private boolean callEnabled() {
        CallStateSource c = callSource;
        if (!suspendOnCall || c == null || replay) return false;
        try { return c.enabled(); } catch (RuntimeException ex) { return true; }
    }

    /** Executa o fechamento do socket (pode bloquear na GOC): thread curta dedicada em produção; direto nos testes. */
    public interface CancelExecutor { void execute(Runnable r); }

    /** Produção ({@code VehicleApi}): thread curta dedicada, para o close() bloqueante da GOC não parar observer/polling. */
    public static final CancelExecutor ASYNC_CANCEL = new CancelExecutor() {
        @Override public void execute(Runnable r) {
            Thread t = new Thread(r, "obd-call-cancel");
            t.setDaemon(true);
            t.start();
        }
    };

    /** Padrão: inline (determinístico nos testes). A produção liga {@link #ASYNC_CANCEL}. */
    private volatile CancelExecutor cancelExec = new CancelExecutor() {
        @Override public void execute(Runnable r) { r.run(); }
    };

    public void setCancelExecutor(CancelExecutor e) { if (e != null) cancelExec = e; }

    private final Object abortLock = new Object();
    private final java.util.concurrent.ConcurrentLinkedQueue<java.io.Closeable> pendingSocks = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private final AtomicBoolean closerRunning = new AtomicBoolean(false), closeRequested = new AtomicBoolean(false);
    private volatile int cancelledEpisode = -1;
    private volatile long lastCancelMs;   // duração do último fechamento por chamada (diagnóstico)

    public long lastCancelMs() { return lastCancelMs; }

    /**
     * Chamada começou (thread do observer/polling, NUNCA a de coleta; não pega o lock da passada, que segura a E/S). Parte RÁPIDA,
     * inline: época++, ready=false e aborto PEGAJOSO no transporte (nenhum connect/escrita novo nasce, nem o que ainda está no
     * preflight sem Flight). Parte que pode BLOQUEAR (BluetoothSocket.close() na GOC) roda numa thread curta dedicada, com
     * single-flight, para não parar o observer/polling. Deduplicado por episódio: religar a chave no meio da chamada reaplica.
     */
    private void cancelForCall() {
        if (transport == null || !callEnabled()) return;
        int ep = guard.episodes();
        synchronized (abortLock) {
            if (ep == cancelledEpisode) return;
            cancelledEpisode = ep;
            callEpoch.incrementAndGet();
            ready = false;
            if (transport instanceof BluetoothTransport) {
                java.io.Closeable c = ((BluetoothTransport) transport).armAbortForCall();
                if (c != null) pendingSocks.add(c);
            }
        }
        closeRequested.set(true);
        if (closerRunning.compareAndSet(false, true)) {
            cancelExec.execute(new Runnable() {
                @Override public void run() { closerLoop(); }
            });
        }
    }

    private void closerLoop() {
        while (true) {
            closeRequested.set(false);
            long t0 = System.nanoTime();
            java.io.Closeable c;
            while ((c = pendingSocks.poll()) != null) TimedConnect.quietClose(c);
            closeTransport();
            lastCancelMs = (System.nanoTime() - t0) / 1_000_000L;
            android.util.Log.i(LOG_TAG, "chamada detectada: socket SPP fechado (" + lastCancelMs + " ms)");
            closerRunning.set(false);
            if (!closeRequested.get() && pendingSocks.isEmpty()) return;
            if (!closerRunning.compareAndSet(false, true)) return;   // outro fechador já assumiu
        }
    }

    /** O nosso fechamento por chamada derrubou a E/S desta passada (não é falha de enlace)? */
    private boolean cancelledByCall() { return callSeenInPass || callEpoch.get() != passEpoch; }

    /** O guarda já mostrava chamada quando a passada ia abrir o socket (a época ainda não mudou): mesma regra, sem penalidade. */
    private boolean callSeenInPass;

    private static String callCancelDetail() { return "chamada ativa: socket SPP fechado (E/S interrompida sem penalidade)"; }

    /** Consequência de um cancelamento por chamada na thread de coleta: nada de penalidade; o socket já está fechado. */
    private void callCancelled() {
        callAbort = true;
        ready = false;
        closeTransport();
        link.to(ObdLinkState.CALL_ACTIVE, ObdCause.CALL_ACTIVE, clock.nowMs());
    }

    /** Espera do laço de coleta (injetável: os testes avançam o relógio falso em vez de dormir). */
    public interface Sleeper { void sleep(long ms) throws InterruptedException; }

    private volatile Sleeper sleeper = new Sleeper() {
        @Override public void sleep(long ms) throws InterruptedException { Thread.sleep(ms); }
    };

    public void setSleeper(Sleeper s) { sleeper = s == null ? new Sleeper() {
        @Override public void sleep(long ms) throws InterruptedException { Thread.sleep(ms); }
    } : s; }

    /**
     * Mitigação HFP (padrão LIGADA; chave "Pausar OBD durante chamadas"): com chamada ativa o socket SPP é LIBERADO (fechado
     * de forma limpa, sem escrever no ELM) e só reabre {@link #CALL_SETTLE_MS} depois do fim da chamada. Nunca toca a chamada.
     */
    public void setSuspendOnCall(boolean on) {
        suspendOnCall = on;
        // Desligada no meio da chamada, a coleta pode reconectar (o usuário pediu): o cancelamento deste episódio deixa de valer.
        // Sem zerar, religar a chave no MESMO episódio seria deduplicado em cancelForCall e o socket novo ficaria aberto.
        if (!on) synchronized (abortLock) { cancelledEpisode = -1; }
        if (on && guard.paused(clock.nowMs())) cancelForCall();   // religada no meio da chamada: solta o socket já
    }

    /**
     * Liga a porta do SPP da GOC (só adaptador Bluetooth real; ignorada em replay). Sem fonte (padrão) nada é bloqueado.
     * A leitura roda na thread de coleta, a cada passada.
     */
    public void setMcuStateSource(McuStateSource s) { mcuSource = s; }

    /** Vaga SPP dada como presa (≥ {@link #STUCK_SLOT_AFTER} primeiras escritas seguidas sem prazo)? */
    public boolean sppSlotStuck() { return stuckStreak >= STUCK_SLOT_AFTER; }

    /** Estado fino do enlace (STANDBY ... BLOCKED). */
    public ObdLinkState linkState() { return link.state(); }

    public ObdLink link() { return link; }

    public ObdPidMetrics metrics() { return metrics; }

    /** Qualidade do PID na janela recente (relógio monotônico do provedor); só lê métricas, nenhuma consulta à ECU. */
    public ObdPidMetrics.Recent pidRecent(String command, long windowMs) {
        return metrics.recent(command, clock.nowMs(), windowMs);
    }

    /** Soma das janelas recentes de todos os PIDs de sinal do modo 01 já consultados (0100/0120... ficam fora). */
    public ObdPidMetrics.Recent signalRecent(long windowMs) {
        long now = clock.nowMs();
        ObdPidMetrics.Recent sum = metrics.recent("", now, windowMs);   // vazio: sem amostras
        for (ObdPidMetrics.Row r : metrics.rows(now)) {
            if (ObdEngineView.isSignalCmd(r.cmd)) sum = sum.plus(metrics.recent(r.cmd, now, windowMs));
        }
        return sum;
    }

    /** Transporte simulado/replay: nenhum dado deste provedor é da ECU real (a UI marca SIMULADO). */
    public boolean isReplay() { return replay; }

    /** Capacidade por PID (bitmap real + evidência de consulta); só lê estado já coletado. */
    public java.util.List<PidCapability> capabilities() {
        long now = clock.nowMs();
        return PidCapability.build(bitmaps, metrics.rows(now), scheduler, now);
    }

    /** Espera (ms) antes da próxima passada, conforme o status da última. */
    public long nextWaitMs(String st) {
        long wait = 50;                   // passada sem E/S (resposta instantânea): não girar a CPU
        long now = clock.nowMs();
        boolean reconnecting = "transport_error".equals(st) || ("no_response".equals(st) && !ready);
        if (restartDetector != null) restartDetector.poll();   // mantém a geração do PID também durante a conexão saudável
        if (reconnecting) {
            wait = RECONNECT_BACKOFF_MS[Math.min(Math.max(connFailures - 1, 0), RECONNECT_BACKOFF_MS.length - 1)];
            if (sppSlotStuck()) wait = Math.max(wait, STUCK_SLOT_BACKOFF_MS);
            wait = Math.max(wait, link.holdRemaining(now));   // graça pós-Broken pipe etc.: prazo, não flag
        }
        else if ("no_ecu".equals(st)) wait = noEcuWaitMs(quietPasses, now, lastDataAt);   // carro mudo: espaça (DATA recente: rápido)
        else if ("no_response".equals(st)) wait = 500;
        else if ("standby".equals(st) || "waiting_goc".equals(st) || "call_active".equals(st) || "other_instance".equals(st)) wait = 1000;

        long fast = -1;
        if (restartDetector != null && (reconnecting || "waiting_goc".equals(st))) {
            long rem = link.holdRemaining(now);
            boolean canReconnect = link.state() != ObdLinkState.BLOCKED && (rem <= 0 || restartHold(link.holdCause()));
            if (canReconnect) fast = restartDetector.nextBackoffMs();
            if (fast >= 0) wait = fast;   // único dono: este laço; BtAutoReconnect continua fora do OBD
        }
        if (!replay && !ready && fast < 0) {   // BLOCKED / espera obrigatória: espaça a espera (5-10 s)
            long rem = link.holdRemaining(now);
            if (link.state() == ObdLinkState.BLOCKED) wait = Math.min(Math.max(rem, HOLD_POLL_MIN_MS), HOLD_POLL_MAX_MS);
            else if (rem > 0) wait = Math.max(wait, Math.min(rem, HOLD_POLL_MIN_MS));
        }
        return wait;
    }

    /** Ciclo de ACC / reinício da GOC percebido: nova geração, vaga presa devolvida. Só na thread de coleta. */
    private void onAccCycle() {
        stuckStreak = 0;
        link.clearHold(ObdCause.SLOT_STUCK);
        bumpGenerations();
    }

    private void bumpGenerations() {
        link.newGeneration();
        if (transport instanceof BluetoothTransport) ((BluetoothTransport) transport).newGeneration();
    }

    private ObdInfo info(String status, String detail, List<String> ok, Map<String, String> failed, ObdCause cause) {
        long now = clock.nowMs();
        return new ObdInfo(transport.describe(), status, detail, session.adapterId(), ok, failed,
                new ArrayList<>(session.initWarnings()), link.state(), cause == null ? ObdCause.UNKNOWN : cause,
                ready && session.adapterVerified(), ecuAlive(now));
    }

    private boolean recoveryAllowed(long now) {
        int live = 0;
        for (int i = 0; i < recoveryCount; i++) if (now - recoveryAt[i] < RECOVERY_WINDOW_MS) live++;
        return live < RECOVERY_BUDGET;
    }

    private void recoveryUsed(long now) {
        int live = 0;
        for (int i = 0; i < recoveryCount; i++) if (now - recoveryAt[i] < RECOVERY_WINDOW_MS) recoveryAt[live++] = recoveryAt[i];
        recoveryCount = live;
        if (recoveryCount < RECOVERY_BUDGET) recoveryAt[recoveryCount++] = now;
    }

    /** Fecha o socket por decisão própria (reabrir): em Bluetooth, com espera antes de reconectar. */
    private void closeForReopen() {
        ready = false;
        closeTransport();
        if (transport instanceof BluetoothTransport) {
            long settle = REOPEN_SETTLE_STEPS_MS[Math.min(reopenStreak, REOPEN_SETTLE_STEPS_MS.length - 1)];
            reopenStreak++;
            link.holdConnectUntil(clock.nowMs() + settle, ObdCause.SETTLING);
        }
    }

    /** Fecha o transporte registrando que havia socket aberto (herança na recriação do provedor). */
    private void closeTransport() {
        if (sockOpen) {
            sockOpen = false;
            lastSockClose = clock.nowMs();
        }
        transport.close();
    }

    /**
     * Antes de qualquer connect: central em espera (mcu_state != 1) fecha o transporte; graça após acordar não abre socket.
     * Chamado com o lock de {@link #snapshot}. true = bloqueado (lastInfo já atualizado).
     */
    private boolean gateBlocked() {
        McuStateSource src = mcuSource;
        if (src == null || replay) return false;
        GocSppGate gate = link.gate();
        long now = clock.nowMs();
        long genBefore = gate.generation();
        Integer st;
        try { st = src.mcuState(); } catch (RuntimeException ex) { st = null; }
        gate.onMcuState(st, now, src.uptimeMs());
        if (gate.generation() != genBefore) onAccCycle();   // ciclo de ACC: a GOC reiniciou, a vaga foi devolvida
        if (gate.canConnect(now)) return false;
        stuckStreak = 0;
        boolean standby = gate.mustClose();
        if (ready || standby) {            // central em espera/acordando: devolve o socket para a GOC reiniciar limpa
            ready = false;
            closeTransport();
        }
        ObdCause why = standby ? ObdCause.STANDBY : ObdCause.WAITING_GOC;
        link.to(standby ? ObdLinkState.STANDBY : ObdLinkState.WAITING_GOC, why, now);
        lastInfo = info(standby ? "standby" : "waiting_goc", gate.reason(), new ArrayList<String>(),
                new LinkedHashMap<String, String>(), why);
        logTransition(standby ? "standby" : "waiting_goc", gate.reasonKey());
        publish(true);
        return true;
    }

    /**
     * Prazo de espera em {@link ObdLink} (graça pós-Broken pipe, vaga presa, assentamento pós-fechamento): nenhum connect
     * antes dele, mesmo num provedor recriado. true = bloqueado. Só a GOC reiniciando (PEER_CLOSED) muda o que a UI vê.
     */
    private boolean holdBlocked() {
        if (replay || ready) return false;
        long now = clock.nowMs();
        boolean pendingAlive = transport instanceof BluetoothTransport && ((BluetoothTransport) transport).isBlocked();
        link.observePending(pendingAlive, now, GOC_RESTART_GRACE_MS);   // pendente cancelada que volta tarde: espera de 15 s
        if (link.blockedNow(pendingAlive, now)) {
            // operação de socket abandonada: nada de connect nem fallback até a pendente voltar e passar a quarentena
            // (nova geração de ACC/GOC encurta a quarentena). Estado publicado só na MUDANÇA (a espera é longa).
            long q = link.quarantineMs();
            String why = pendingAlive ? "operacao Bluetooth abandonada ainda pendente (BLOCKED)"
                    : "operacao Bluetooth abandonada voltou; quarentena de " + q / 1000 + " s antes de reconectar (BLOCKED)";
            boolean changed = link.to(ObdLinkState.BLOCKED, ObdCause.PENDING_BLOCKED, now);
            lastInfo = info("transport_error", why, new ArrayList<String>(), new LinkedHashMap<String, String>(),
                    ObdCause.PENDING_BLOCKED);
            if (changed || !why.equals(blockedKey)) {
                blockedKey = why;
                logTransition("transport_error", why);
                publish(true);
            }
            return true;
        }
        blockedKey = null;
        long rem = link.holdRemaining(now);
        if (rem <= 0) {
            holdKey = null;
            return false;
        }
        ObdCause why = link.holdCause();
        if (restartDetector != null && restartDetector.isRecovering() && restartHold(why)) {
            // PID novo confirma outra geração da GOC: a espera da geração morta não pode anular o backoff curto.
            // BLOCKED já foi tratado acima; SETTLING de chamada/reabertura e gates de MCU/propriedade continuam intactos.
            link.clearHold(why);
            stuckStreak = 0;
            bumpGenerations();
            holdKey = null;
            return false;
        }
        boolean changed = link.to(why == ObdCause.PEER_CLOSED ? ObdLinkState.WAITING_GOC : ObdLinkState.RECOVERING, why, now);
        if (why == ObdCause.PEER_CLOSED) {
            String d = "a central fechou o socket SPP; aguardando a GOC reiniciar (" + (rem + 999) / 1000 + "s)";
            lastInfo = info("waiting_goc", d, new ArrayList<String>(), new LinkedHashMap<String, String>(), why);
            if (changed || !"waiting_goc".equals(holdKey)) {   // a contagem regressiva não republica a cada passada
                logTransition("waiting_goc", "a central fechou o socket SPP; aguardando a GOC reiniciar");
                publish(true);
            }
            holdKey = "waiting_goc";
        } else {
            holdKey = null;
        }
        return true;
    }

    private String blockedKey, holdKey;

    /** Dono único entre processos (O-08); null = sem trava (testes e provedor sem transporte real). Só altera a decisão de abrir socket. */
    private volatile ObdOwnership ownership;
    private String ownerKey;

    public void attachOwnership(ObdOwnership o) { ownership = o; }

    /**
     * Sem a trava de dono ({@link ObdOwnership}) NENHUM socket é aberto (SPP/TCP): outro processo, ou outro flavor, tem o adaptador
     * (campo 2026-12-08: processo órfão disputou o ELM327). Fecha o socket que este provedor tenha aberto e não publica dado.
     * Chamado com o lock de {@link #snapshot}. true = bloqueado.
     */
    private boolean ownerBlocked() {
        ObdOwnership o = ownership;
        if (o == null || replay) return false;
        ObdOwnership.State st = o.state();
        if (st == ObdOwnership.State.OWNER) {
            ownerKey = null;
            return false;
        }
        ObdCause why0 = st == ObdOwnership.State.UNAVAILABLE ? ObdCause.OWNER_LOCK_UNAVAILABLE
                : st == ObdOwnership.State.LEGACY_PROCESS ? ObdCause.LEGACY_PROCESS : ObdCause.OTHER_INSTANCE;
        long now = clock.nowMs();
        if (ready || sockOpen) {
            ready = false;
            closeTransport();
        }
        String why = o.reason();
        boolean changed = link.to(ObdLinkState.OTHER_INSTANCE, why0, now);
        lastInfo = info("other_instance", why, new ArrayList<String>(), new LinkedHashMap<String, String>(), why0);
        if (changed || !why.equals(ownerKey)) {
            ownerKey = why;
            logTransition("other_instance", why);
            publish(true);
        }
        return true;
    }

    /** Chamada em curso e mitigação ligada? Lê a fonte (leitura barata); falha da fonte = sem chamada. */
    private boolean callNow() {
        CallStateSource c = callSource;
        if (!callEnabled()) return false;
        CallGuard g = guard;
        long at = clock.nowMs();   // carimbo ANTES da leitura: a leitura é pelo menos tão nova quanto o carimbo
        CallState st;
        try { st = c.callState(); } catch (RuntimeException ex) { st = CallState.UNKNOWN; }
        g.onState(st, at);
        return g.paused(clock.nowMs());
    }

    /**
     * Mitigação HFP (campo 2026-12-06: SPP aberto + HFP ativo derrubou o gocsdk_xr829 4 vezes): chamada ativa = o socket é
     * liberado (fechado sem escrever no ELM) e nada abre; fim da chamada = reabertura só após {@link #CALL_SETTLE_MS}
     * (prazo em {@link ObdLink}, somado aos existentes). Chamado com o lock de {@link #snapshot}. true = bloqueado.
     */
    private boolean callBlocked() {
        boolean in = callNow();
        long now = clock.nowMs();
        if (!in) {
            // o prazo vem do guarda (instante do IDLE confirmado, mesmo detectado por outra thread ou antes de o provedor existir)
            long rem = callEnabled() ? guard.settleRemainingMs(now) : 0;
            if (rem > 0) link.holdConnectUntil(now + rem, ObdCause.SETTLING);
            if (!callActive) return false;
            callActive = false;
            android.util.Log.i(LOG_TAG, "chamada encerrada: reabrindo em " + (rem + 999) / 1000 + " s");
            lastInfo = info("waiting_goc", "chamada encerrada: reabrindo em " + (rem + 999) / 1000 + " s",
                    new ArrayList<String>(), new LinkedHashMap<String, String>(), ObdCause.SETTLING);
            publish(true);
            return false;   // holdBlocked() segura o connect pelo prazo
        }
        if (!callActive) {
            callActive = true;
            android.util.Log.i(LOG_TAG, "chamada ativa: OBD liberado");
        }
        if (ready || sockOpen) {   // devolve a vaga SPP à GOC sem nenhuma escrita
            ready = false;
            closeTransport();
        }
        link.to(ObdLinkState.CALL_ACTIVE, ObdCause.CALL_ACTIVE, now);
        lastInfo = info("call_active", "chamada ativa: OBD liberado (socket SPP fechado)", new ArrayList<String>(),
                new LinkedHashMap<String, String>(), ObdCause.CALL_ACTIVE);
        logTransition("call_active", "chamada ativa");
        publish(true);
        return true;
    }

    /** Espera em fatias de 1 s quando a porta está ligada; acorda cedo se o ciclo de ACC mudar o estado da central. */
    private void sleepWatching(long ms) throws InterruptedException {
        McuStateSource src = mcuSource;
        if (src == null || ms <= 1000) { sleeper.sleep(ms); return; }
        GocSppGate gate = link.gate();
        long gen = gate.generation();
        long end = clock.nowMs() + ms;
        while (true) {
            long rem = end - clock.nowMs();
            if (rem <= 0) return;
            sleeper.sleep(Math.min(1000, rem));
            Integer st;
            try { st = src.mcuState(); } catch (RuntimeException ex) { st = null; }
            gate.onMcuState(st, clock.nowMs(), src.uptimeMs());
            if (gate.generation() != gen) { onAccCycle(); return; }
        }
    }

    public void attachExtendedDiag(ExtendedDiag e) { ext = e; }

    // ------------------------------------------------------------------ protocolo OBD (0.5.8)
    /** Memória do protocolo confirmado deste adaptador (null = recurso desligado: nada é lido nem gravado). */
    private volatile ObdProtocolMemory protoMem;
    private boolean protoChecked;       // já confirmou (ou desistiu) nesta CONEXÃO: no máximo uma confirmação por conexão
    private int protoTries;
    private boolean fixedActive;        // esta conexão iniciou com ATSPn (experimental)
    private boolean fixedGotData;       // protocolo fixo já teve DATA nesta conexão
    private boolean fixedBusFailure;    // UNABLE TO CONNECT / BUS INIT nesta passada (vale a qualquer momento)
    private int protoConfirmations;     // diagnóstico/testes: confirmações gravadas por este provedor
    private static final int PROTO_MAX_TRIES = 3;

    /** Liga a memória de protocolo (só adaptador real; ignorada em replay). */
    public void attachProtocolMemory(ObdProtocolMemory m) { protoMem = m; }

    /** Esta conexão está usando protocolo fixo (experimental)? */
    public boolean fixedProtoActive() { return fixedActive; }

    public int protocolConfirmations() { return protoConfirmations; }

    /** Memória do protocolo confirmado (SÓ LEITURA para a UI; null = recurso desligado/sem adaptador real). */
    public ObdProtocolMemory protocolMemory() { return protoMem; }

    /** Protocolo a usar no init desta conexão: fixo SÓ com a chave ligada e confiança suficiente; senão null (ATSP0). */
    private String chooseFixedProto() {
        ObdProtocolMemory m = protoMem;
        fixedActive = false;
        transport.setFixedProto(false);
        if (m == null || replay || !m.fixedEnabled()) return null;
        String fp = m.fixedCandidate();
        if (fp == null) return null;
        fixedActive = true;
        fixedGotData = false;
        transport.setFixedProto(true);
        android.util.Log.i(LOG_TAG, "protocolo fixo EXPERIMENTAL: ATSP" + fp + " (" + m.count() + " confirmacoes)");
        return fp;
    }

    /** Volta ao automático: zera a confiança e manda só ATSP0 (sem ATZ). */
    private void fallbackToAuto(String why) {
        ObdProtocolMemory m = protoMem;
        if (m != null) m.reset();
        fixedActive = false;
        protoChecked = false;
        protoTries = 0;
        requestLog.recovery("fallback_auto");
        android.util.Log.w(LOG_TAG, "protocolo fixo falhou (" + why + "): voltando ao automatico (ATSP0), confianca zerada");
        try {
            session.send("ATSP0");
        } catch (ObdException.Timeout ex) {
            android.util.Log.w(LOG_TAG, "ATSP0 de fallback sem resposta");
        } finally {
            transport.setFixedProto(false);
        }
    }

    private long absParkedSince;   // primeiro 010D = 0 seguido, sem CAN acima de zero depois dele

    /** Leitura do ABS pedida pelo usuário (ADR-029). true = rodou e fechou o socket: a reconexão refaz o init completo (volta ao KWP). */
    private boolean absProbe() {
        long now = android.os.SystemClock.elapsedRealtime();
        if (!AbsProbe.pending(now)) { absParkedSince = 0; return false; }
        Obd2Decoder.Value v = ElmSession.decodeReply(session.send("010D"));
        if (v == null || v.value != 0f) { absParkedSince = 0; return false; }
        if (absParkedSince == 0 || canMovingAt() >= absParkedSince) absParkedSince = now;
        final long since = absParkedSince;
        if (!AbsProbe.mayStart(since, canMovingAt(), android.os.SystemClock.elapsedRealtime())) return false;
        absParkedSince = 0;
        try {
            for (String l : AbsProbe.run(session, transport, () -> canMovingAt() < since && !cancelledByCall() && !callNow()))
                android.util.Log.i(LOG_TAG, "abs " + l);
        } finally {
            closeForReopen();
        }
        return true;
    }

    private static long canMovingAt() { return RaiseSpeedHub.get().arbiter().movingAt(); }

    private final ObdFastTiming fastTiming = new ObdFastTiming();
    private boolean timingRestorePending;   // volta ao tempo normal ainda não confirmada pelo adaptador

    /** Troca o tempo de espera do adaptador; sem OK, segue como estava. */
    private void setAdapterTiming(boolean fast) {
        String cmd = fast ? ObdFastTiming.FAST_CMD : ObdFastTiming.NORMAL_CMD;
        try {
            ElmSession.Reply r = session.send(cmd);
            if (fast && "OK".equals(r.status)) fastTiming.started();
            if (!fast && "OK".equals(r.status)) timingRestorePending = false;
            android.util.Log.i(LOG_TAG, "tempo do adaptador: " + cmd + " " + r.status + (fast ? "" : " (falhas com a espera curta)"));
        } catch (ObdException.Timeout ex) {
            android.util.Log.w(LOG_TAG, "tempo do adaptador: " + cmd + " sem resposta");
        }
    }

    /** Depois do 1º DATA da conexão: ATDPN uma vez (até {@link #PROTO_MAX_TRIES} se vier "A0"/lixo) e grava a confirmação. */
    private void identifyProtocol() {
        ObdProtocolMemory m = protoMem;
        if (m == null || replay || protoChecked) return;
        String id = null;
        try {
            ElmSession.Reply r = session.send("ATDPN");
            id = ObdProtocol.identify(r);
            android.util.Log.i(LOG_TAG, "ATDPN apos o 1o DATA: " + r.status + " " + r.lines + (id == null ? " (nao identificado)" : ""));
        } catch (ObdException.Timeout ex) {
            android.util.Log.w(LOG_TAG, "ATDPN apos o 1o DATA sem resposta");
        }
        if (id != null) {
            protoChecked = true;
            connProtoId = id;
            protoConfirmations++;
            m.confirm(id);
            if (transport.isFastTiming() && fastTiming.mayStart()) setAdapterTiming(true);
        } else if (++protoTries >= PROTO_MAX_TRIES) {
            protoChecked = true;   // desiste nesta conexão (sem confirmar nada)
        }
    }

    /**
     * Costura de TESTE (mesmo pacote): decodifica um Reply(DATA). Hoje {@link ElmSession#decodeReply} é consistente com
     * {@code parseReply} e nunca rejeita um DATA dos PIDs da lista fechada; a costura permite exercitar o ramo DECODER_ERROR
     * com uma resposta SINTÉTICA. Produção nunca troca o padrão.
     */
    interface ReplyDecoder { Obd2Decoder.Value decode(ElmSession.Reply r); }

    volatile ReplyDecoder replyDecoder = new ReplyDecoder() {
        @Override public Obd2Decoder.Value decode(ElmSession.Reply r) { return ElmSession.decodeReply(r); }
    };

    /** Sem adaptador configurado: UNAVAILABLE, nenhuma E/S. */
    public Obd2VehicleProvider() { this(null); }

    public Obd2VehicleProvider(ElmTransport transport) { this(transport, 2000, 2); }

    public Obd2VehicleProvider(ElmTransport transport, long timeoutMs, int retries) {
        this(transport, timeoutMs, retries, null, MonoClock.SYSTEM);
    }

    /** Relógio monotônico injetável (testes com relógio falso). */
    public Obd2VehicleProvider(ElmTransport transport, long timeoutMs, int retries, MonoClock clock) {
        this(transport, timeoutMs, retries, null, clock);
    }

    private Obd2VehicleProvider(ElmTransport transport, long timeoutMs, int retries, String reason, MonoClock clock) {
        this.transport = transport;
        this.unavailableReason = reason;
        this.clock = clock == null ? MonoClock.SYSTEM : clock;
        this.replay = transport != null && transport.isSimulated();
        this.guard = new CallGuard(this.clock);
        this.guard.addListener(callListener);
        this.scheduler = new ObdScheduler(replay);
        this.session = transport == null ? null : new ElmSession(transport, timeoutMs, retries, 5000);   // prazos de E/S em tempo real (a leitura bloqueia de verdade)
        if (session != null && transport.isSimulated()) session.setStrictPrompt(false);   // replay: sem fluxo de bytes real
        if (session != null) {
            final boolean real = !transport.isSimulated();
            session.setTracer(new ElmSession.Tracer() {
                @Override public void trace(String cmd, String st, long ms, String raw) {
                    long end = Obd2VehicleProvider.this.clock.nowMs();
                    requestLog.add(cmd, end - ms, end, raw, st, connProtoId);
                    if (real) android.util.Log.d(RAW_TAG, cmd + " " + st + " " + ms + "ms '"
                            + (ObdRequestLog.isMode09(cmd) ? ObdRequestLog.mask(cmd, raw) : raw) + "'");   // modo 09 (calibração/ECU) não vai ao logcat
                }
            });
        }
    }

    /** Registro por requisição (anel de {@link ObdRequestLog#CAP}); só memória. */
    private final ObdRequestLog requestLog = new ObdRequestLog();
    /** ATDPN lido depois de um DATA NESTA conexão (null = ainda não confirmado). Só observação; não fixa nada. */
    private volatile String connProtoId;

    public ObdRequestLog requestLog() { return requestLog; }

    // ------------------------------------------------------------------ P2-06: identidade da sessão/conexão e perfil experimental
    /** Identidade desta instância do provedor (reloadObd cria outra: a chave de uma conexão é (session, conn)). Não é dado pessoal. */
    private final String sessionId = Long.toHexString(System.nanoTime() ^ (System.currentTimeMillis() << 20)).replaceAll("[^0-9a-f]", "");
    private volatile int connSeq, connReinit;
    private Boolean loggedCovered;

    public String sessionId() { return sessionId; }

    public int connectionId() { return connSeq; }

    public int reinitSeq() { return connReinit; }

    /** Fonte de velocidade (C1) para o perfil experimental; null = nenhuma. Não muda o comportamento com o perfil BASELINE. */
    public void setSpeedSource(ObdSpeedSource src) { scheduler.setSpeedSource(src); }

    /** Perfil experimental de carga mínima (padrão {@code BASELINE} = 0.7.0). Ignorado em replay. */
    public void setProfile(ObdScheduler.Profile p) { scheduler.setProfile(p); }

    /** Registra no logcat (captura de campo) cada transição de cobertura da velocidade; só em adaptador real. */
    private void noteSpeedCoverage() {
        Boolean c = scheduler.speedCovered();
        if (c == null || c.equals(loggedCovered)) return;
        loggedCovered = c;
        java.util.List<ObdScheduler.SpeedEdge> es = scheduler.speedEdges();
        if (es.isEmpty()) return;
        ObdScheduler.SpeedEdge e = es.get(es.size() - 1);
        android.util.Log.i(LOG_TAG, "obd_speed conn=" + connSeq + " covered=" + (e.covered ? 1 : 0) + " reason=" + e.reason
                + " age_ms=" + e.ageMs);
    }

    /**
     * Exportação limitada (P2-06) do anel de requisições + camadas + transições da velocidade, com identificadores
     * mascarados. NÃO é histórico completo: o anel guarda {@link ObdRequestLog#CAP} comandos (a janela longa vem do logcat
     * 308os.obdraw/308os.obd, que traz os mesmos marcadores de conexão). Sem E/S; o chamador grava o arquivo.
     */
    public String exportJson(String apk, String commit, long epochNowMs) {
        return ObdExport.toJson(new ObdExport.Meta(apk, commit, scheduler.profile().id, sessionId,
                replay ? "replay" : "desconhecida", replay, transport == null ? "none" : transport.kind(),
                null, connSeq, connReinit, epochNowMs, clock.nowMs()),
                requestLog.snapshot(), requestLog.total(), requestLog.dropped(), requestLog.cleared(), layers(),
                scheduler.speedEdges(), scheduler.speedEdgesDropped());
    }

    /**
     * Camadas separadas (transporte / ELM / protocolo / PID válido / sinal atual com idade). "Conectado" não é "ao vivo":
     * {@link ObdLayers#live} só vale com DATA dentro de {@link ObdScheduler#ALIVE_WINDOW_MS}.
     */
    public ObdLayers layers() {
        long now = clock.nowMs();
        ObdLinkState ls = link.state();
        boolean open = ls == ObdLinkState.VERIFYING_ELM || ls == ObdLinkState.CONNECTED;
        boolean elm = ls == ObdLinkState.CONNECTED && session != null && session.adapterVerified();
        long age = lastDataAt == SignalBank.NEVER ? -1 : Math.max(0, now - lastDataAt);
        int valid = 0;
        for (ObdPidMetrics.Row r : metrics.rows(now))
            if (r.ageMs >= 0 && r.ageMs <= ObdScheduler.ALIVE_WINDOW_MS) valid++;
        return new ObdLayers(open, elm, connProtoId, valid, age);
    }

    /** Sem transporte, com o motivo exibido na descrição (ex.: nenhum adaptador Bluetooth escolhido). Nenhuma E/S. */
    public static Obd2VehicleProvider unavailable(String reason) {
        return new Obd2VehicleProvider(null, 2000, 2, reason, MonoClock.SYSTEM);
    }

    public String unavailableReason() { return unavailableReason; }

    /**
     * Cria o provedor com TCP SOMENTE se a preferência explícita estiver ligada e houver host; caso contrário
     * devolve o provedor sem transporte. Não conecta (a conexão só ocorre na primeira coleta, em thread de fundo).
     */
    public static Obd2VehicleProvider fromConfig(boolean tcpEnabled, String host, int port) {
        if (!tcpEnabled || host == null || host.trim().isEmpty()) return new Obd2VehicleProvider();
        int p = port >= 1 && port <= 65535 ? port : TcpTransport.DEFAULT_PORT;
        return new Obd2VehicleProvider(new TcpTransport(host.trim(), p));
    }

    /**
     * Fábrica por tipo de transporte. "bt": usa o adaptador JÁ PAREADO de btAddr (sem endereço/ inválido => UNAVAILABLE
     * com motivo); qualquer outro valor segue a regra do TCP. Não conecta nada (a conexão ocorre na 1ª coleta, em
     * thread de fundo).
     */
    public static Obd2VehicleProvider fromConfig(String kind, String btAddr, boolean tcpEnabled, String host, int port) {
        if (TRANSPORT_BT.equals(kind)) {
            if (btAddr == null || btAddr.trim().isEmpty())
                return unavailable("Bluetooth: nenhum adaptador escolhido (Ajustes)");
            if (!BluetoothTransport.isValidAddress(btAddr.trim()))
                return unavailable("Bluetooth: endereço do adaptador inválido (escolha de novo em Ajustes)");
            Obd2VehicleProvider p = new Obd2VehicleProvider(new BluetoothTransport(btAddr.trim()));
            p.installRestartDetector();
            return p;
        }
        return fromConfig(tcpEnabled, host, port);
    }

    /** Experimental (R3): ATAT1 no lugar de ATAT0 no init. Desligada por padrão; comportamento em clone no 308: NÃO VERIFICADO. */
    public static final String KEY_ADAPTIVE_TIMING_TRIAL = "obd_adaptive_timing_trial";

    /** Espera curta do adaptador ({@link ObdFastTiming}). Ligada só no APK TESTE até validar em mais viagens. */
    public static final String KEY_FAST_TIMING = "obd_fast_timing";

    /** Chaves: obd_transport (tcp|bt), obd_bt_addr, obd_tcp_enabled (padrão false), obd_tcp_host, obd_tcp_port. */
    public static Obd2VehicleProvider fromPrefs(KeyValueStore prefs) {
        Obd2VehicleProvider p = fromConfig(prefs.getString(KEY_TRANSPORT, TRANSPORT_TCP), prefs.getString(KEY_BT_ADDR, ""),
                prefs.getBool("obd_tcp_enabled", false), prefs.getString("obd_tcp_host", ""),
                prefs.getInt("obd_tcp_port", TcpTransport.DEFAULT_PORT));
        p.attachOwnership(ObdOwnership.get());   // dono único entre processos/flavors (O-08)
        if (p.transport != null)   // só marca a flag (sem E/S); vale no próximo init. Padrão false = ATAT0
            p.transport.setAdaptiveTimingTrial(prefs.getBool(KEY_ADAPTIVE_TIMING_TRIAL, false));
        if (p.transport instanceof BluetoothTransport)
            p.transport.setFastTiming(prefs.getBool(KEY_FAST_TIMING, br.os308.shell.core.Prefs.FACTORY_ON));
        p.attachExtendedDiag(new ExtendedDiag(prefs, prefs instanceof KeyValueStore.Writable ? (KeyValueStore.Writable) prefs : null));
        if (p.transport instanceof BluetoothTransport)   // protocolo confirmado por adaptador (só leitura do ATDPN; fixo = chave experimental)
            p.attachProtocolMemory(new ObdProtocolMemory(prefs, prefs instanceof KeyValueStore.Writable ? (KeyValueStore.Writable) prefs : null,
                    BluetoothTransport.maskAddress(prefs.getString(KEY_BT_ADDR, "").trim())));
        return p;
    }

    @Override public String id() { return "obd2"; }

    @Override public String description() {
        if (transport == null)
            return "OBD-II (ELM327) — " + (unavailableReason != null ? unavailableReason : "sem adaptador configurado");
        ObdInfo i = lastInfo;
        return "OBD-II (ELM327) — " + transport.describe() + (transport.isSimulated() ? " [SIMULADO]" : "")
                + (i == null ? "" : " — " + i.status);
    }

    @Override public Status status() { return transport == null ? Status.UNAVAILABLE : Status.AVAILABLE; }

    @Override public boolean isSimulated() { return transport != null && transport.isSimulated(); }

    public ElmTransport transport() { return transport; }

    public ObdInfo lastInfo() { return lastInfo; }

    public int reinitCount() { return reinitCount; }

    /** Banco de sinais (leitura por variável); para diagnóstico e testes. */
    public SignalBank signals() { return bank; }

    public ObdScheduler scheduler() { return scheduler; }

    /**
     * Chamado (na thread de coleta) a cada publicação, no máximo a cada {@link #PUBLISH_MIN_MS}. Deve só agendar
     * trabalho na UI, nunca bloquear.
     */
    public void setUpdateListener(Runnable r) { updateListener = r; }

    // ------------------------------------------------------------------ leitura (não bloqueia)

    /**
     * Não bloqueia. Adaptador real: garante a thread de passadas contínuas e devolve o snapshot montado AGORA a partir do
     * banco de sinais (null até a primeira passada terminar). Replay (simulado): uma passada por chamada, em fundo.
     */
    @Override public VehicleSnapshot read(final long nowMs) {
        if (transport == null) return null;
        if (released) return view(nowMs);        // liberado (antes de reinstalar): não reconecta até resume(); os sinais só envelhecem
        if (replay) {
            if (polling.compareAndSet(false, true)) {
                try {
                    executor().execute(new Runnable() {
                        @Override public void run() {
                            try { snapshot(nowMs); } finally { polling.set(false); }
                        }
                    });
                } catch (RuntimeException ex) { // executor encerrado (close)
                    polling.set(false);
                }
            }
            return last;
        }
        if (looping.compareAndSet(false, true)) {
            try {
                executor().execute(new Runnable() {
                    @Override public void run() { pollLoop(); }
                });
            } catch (RuntimeException ex) {
                looping.set(false);
            }
        }
        return view(nowMs);
    }

    /**
     * Snapshot montado AGORA a partir do banco de sinais (relógio monotônico de agora: sinal sem resposta nova envelhece),
     * sem iniciar nem tocar a coleta; null até a primeira passada terminar. {@code wallNowMs}: só para exibir.
     */
    public VehicleSnapshot view(long wallNowMs) {
        if (transport == null || last == null) return null;
        last = build(wallNowMs);
        return last;
    }

    private synchronized ExecutorService executor() {
        if (executor == null) {
            executor = Executors.newSingleThreadExecutor(new ThreadFactory() {
                @Override public Thread newThread(Runnable r) {
                    Thread t = new Thread(r, "obd2-poll");
                    t.setDaemon(true);
                    return t;
                }
            });
        }
        return executor;
    }

    private volatile boolean released;

    /**
     * Fecha o socket de forma limpa e NÃO reconecta até {@link #resume()} (ou o processo reiniciar). Para usar antes de
     * reinstalar o APK: em campo (2026-12-01) o processo morto na reinstalação deixou a vaga SPP da GOC presa
     * ("all clients are connected"). Hipótese (não verificada): o fechamento limpo devolve a vaga. Bloqueia: fundo.
     */
    public void release() {
        released = true;
        close();
        android.util.Log.i(LOG_TAG, transport == null ? "liberado (sem transporte)" : transport.describe() + " liberado");
    }

    public void resume() { released = false; }

    public boolean isReleased() { return released; }

    /**
     * Provedor recriado (reloadObd) herda a liberação do antigo: sem fechar nada (o novo ainda não abriu o socket) e sem
     * reocupar a vaga SPP enquanto o usuário está reinstalando. {@link #resume()} reativa.
     */
    public void inheritReleased(Obd2VehicleProvider from) {
        if (from == null) return;
        if (from.released) released = true;
        link.inheritFrom(from.link);   // prazos (graça pós-ACC/pós-Broken pipe), geração e porta da GOC sobrevivem à recriação
        // O antigo tinha socket aberto (ou uma operação de socket pendente) e vai fechá-lo agora: a GOC leva 15-20 s para
        // devolver a vaga SPP, então o novo provedor não conecta antes disso (campo 2026-12-05: reconectar na hora prendeu a vaga).
        boolean pendente = from.transport instanceof BluetoothTransport && ((BluetoothTransport) from.transport).isBlocked();
        long now = clock.nowMs();
        if (from.sockOpen || from.ready || pendente) link.holdConnectUntil(now + GOC_RESTART_GRACE_MS, ObdCause.SETTLING);
        else if (from.lastSockClose != SignalBank.NEVER && now - from.lastSockClose < GOC_RESTART_GRACE_MS)
            link.holdConnectUntil(from.lastSockClose + GOC_RESTART_GRACE_MS, ObdCause.SETTLING);
    }

    public void close() {
        ExecutorService ex;
        synchronized (this) { ex = executor; executor = null; }
        if (ex != null) ex.shutdownNow();
        if (transport != null) closeTransport(); // sem lock: aborta leitura bloqueada
        synchronized (lock) { ready = false; }
    }

    // ------------------------------------------------------------------ laço de passadas (thread obd2-poll)

    /** Passadas contínuas com reconexão e backoff; termina em close()/release(). Nunca roda na thread principal. */
    private void pollLoop() {
        try {
            while (!Thread.currentThread().isInterrupted() && !released) {
                String st;
                try {
                    snapshot(System.currentTimeMillis());
                    ObdInfo i = lastInfo;
                    st = i == null ? "" : i.status;
                } catch (RuntimeException ex) {   // defesa: nada derruba o laço
                    android.util.Log.w(LOG_TAG, "passada falhou: " + ex);
                    st = "transport_error";
                }
                long wait = nextWaitMs(st);
                try {
                    sleepWatching(wait);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        } finally {
            looping.set(false);
        }
    }

    private void ensureReady() {
        if (ready) return;
        resetConnectionState();
        session.resetLink();                // socket novo: parser limpo, adaptador ainda não verificado
        link.to(ObdLinkState.CONNECTING, ObdCause.UNKNOWN, clock.nowMs());
        firstWritePending = false;
        if (!replay && callEnabled()) {
            // confere e REARMA o transporte sob o mesmo lock do aborto: chamada que chega depois desta decisão arma o aborto de
            // novo (e o open() recusa); a que chegou antes é vista aqui (época/guarda)
            synchronized (abortLock) {
                if (cancelledByCall() || guard.paused(clock.nowMs())) {
                    callSeenInPass = true;
                    throw new ObdException.Transport("chamada ativa: connect cancelado", ObdCause.CANCELLED);
                }
                if (transport instanceof BluetoothTransport) ((BluetoothTransport) transport).rearmAfterCall();
            }
        } else if (transport instanceof BluetoothTransport) {
            ((BluetoothTransport) transport).rearmAfterCall();
        }
        transport.open();
        sockOpen = true;
        if (restartDetector != null) restartDetector.onConnected();   // SPP aceito: a janela de 3 s termina aqui, não depois do init/PIDs
        connSeq++;                                  // P2-06: uma conexão RFCOMM/TCP nova de verdade (ATZ/reinit NÃO sobem isto)
        connReinit = 0;
        requestLog.context(connSeq, 0);
        android.util.Log.i(LOG_TAG, "obd_conn id=" + connSeq + " session=" + sessionId + " profile=" + scheduler.profile().id
                + (replay ? " sim=1" : ""));
        if (!replay && cancelledByCall()) {   // chamada começou durante o connect: não segue para o ATZ
            closeTransport();
            throw new ObdException.Transport("chamada ativa: connect descartado", ObdCause.CANCELLED);
        }
        link.to(ObdLinkState.VERIFYING_ELM, ObdCause.UNKNOWN, clock.nowMs());
        firstWritePending = true;          // connect confirmado: a 1ª escrita (ATZ) revela vaga SPP presa na GOC
        session.init(false, chooseFixedProto());
        firstWritePending = false;
        // CONNECTED só com o adaptador confirmado (prompt + identificação ELM ou OK nos AT). connect() sem E/S não basta.
        if (!session.adapterVerified())
            throw new ObdException.Timeout("adaptador nao confirmado (sem identificacao ELM nem OK nos comandos AT)");
        stuckStreak = 0;
        link.connectVerified();            // a série de abandonos (quarentena 30/60/120 s...) recomeça
        lastInitAt = clock.nowMs();
        ready = true;
        link.to(ObdLinkState.CONNECTED, ObdCause.UNKNOWN, lastInitAt);
    }

    /**
     * Falha de transporte: classifica pela causa TIPADA da exceção (o texto vai só para o log/detalhe). Escrita inicial
     * sem prazo conta para vaga presa; PEER_CLOSED arma a graça de reinício da GOC como PRAZO.
     */
    private String onTransportFailure(ObdException.Transport ex) {
        String msg = ex.getMessage();
        ObdCause c = ex.obdCause();
        // Só IOException/EOF depois de socket aberto é queda; cancelamento e recusa do primeiro connect não são reinício.
        boolean ioLoss = c == ObdCause.EOF || c == ObdCause.PEER_CLOSED || ex.getCause() instanceof java.io.IOException;
        if (restartDetector != null && c != ObdCause.CANCELLED && ioLoss && (ready || sockOpen)) restartDetector.onTransportLost();
        long now = clock.nowMs();
        boolean firstWriteTimeout = firstWritePending && c == ObdCause.WRITE_TIMEOUT;
        firstWritePending = false;
        if (c == ObdCause.PEER_CLOSED || c == ObdCause.EOF) {   // EOF = a central fechou: mesma graça de reinício da GOC
            link.holdConnectUntil(now + GOC_RESTART_GRACE_MS, ObdCause.PEER_CLOSED);
            bumpGenerations();
            android.util.Log.w(LOG_TAG, "a central fechou o socket SPP; reconexao so apos " + GOC_RESTART_GRACE_MS / 1000 + " s");
        } else if (c == ObdCause.CONNECT_TIMEOUT) {
            // connect que estourou e foi fechado: a GOC ainda não devolveu a vaga; reconectar já a prenderia
            link.holdConnectUntil(now + GOC_RESTART_GRACE_MS, ObdCause.CONNECT_TIMEOUT);
        }
        if (c == ObdCause.CANCELLED) {                // interrupção (reloadObd/close): não penaliza nem arma espera
            link.to(ObdLinkState.RECOVERING, c, now);
            lastCause = c;
            return msg;
        }
        if (firstWriteTimeout) stuckStreak++;
        else if (c != ObdCause.CONNECT_TIMEOUT && c != ObdCause.PENDING_BLOCKED && (msg == null || !msg.contains("nao foi possivel conectar"))) stuckStreak = 0;
        if (c == ObdCause.SLOT_STUCK) stuckStreak = Math.max(stuckStreak, STUCK_SLOT_AFTER);   // a GOC disse: vaga presa
        boolean blocked = c == ObdCause.PENDING_BLOCKED || ex.isAbandoned();
        if (ex.isAbandoned()) link.abandoned();   // thread abandonada viva: BLOCKED até voltar + quarentena (30 s dobrando)
        link.to(blocked ? ObdLinkState.BLOCKED : ObdLinkState.RECOVERING, c, now);
        lastCause = c;
        if (sppSlotStuck()) {
            link.holdConnectUntil(now + STUCK_SLOT_BACKOFF_MS, ObdCause.SLOT_STUCK);
            android.util.Log.w(LOG_TAG, "vaga SPP presa (" + stuckStreak + " primeiras escritas seguidas sem prazo): " + msg);
            return STUCK_SLOT_DETAIL + " [" + msg + "]";
        }
        return msg;
    }

    private volatile ObdCause lastCause = ObdCause.UNKNOWN;

    private void resetConnectionState() {
        desyncSince = SignalBank.NEVER;
        noDataPasses = 0;
        timeoutPasses = 0;
        reinitStreak = 0;
        discoveryDone = false;
        bitmaps.clear();                      // a evidência de bitmap vale por conexão
        discoveryRetryAt = SignalBank.NEVER;
        protoChecked = false;
        protoTries = 0;
        connProtoId = null;
        fastTiming.newConnection();
        timingRestorePending = false;
        fixedBusFailure = false;
        if (ext != null) ext.newConnection();
    }

    /**
     * Reinit do ELM (ATZ..ATSP0) sem fechar o socket. Cooldown e orçamento são gravados ANTES de inicializar, mesmo que o
     * init falhe: um adaptador mudo não pode gerar ATZ em laço. Sem resposta (Timeout/adaptador não confirmado) o socket é
     * fechado de forma consistente e a próxima passada reconecta (ready=false).
     */
    private void reinitAdapter(long nowElapsed, boolean atzWhileDesync) {
        noDataPasses = 0;
        timeoutPasses = 0;
        reinitCount++;
        long wait = REINIT_BACKOFF_MS[Math.min(reinitStreak, REINIT_BACKOFF_MS.length - 1)];
        reinitStreak++;
        long cooldown = reinitCooldownMs(lastReinitAt, lastDataAt);
        lastReinitAt = clock.nowMs();
        nextReinitAt = clock.nowMs() + Math.max(cooldown, wait);   // cooldown conta do INÍCIO (antes do init)
        recoveryUsed(clock.nowMs());
        link.to(ObdLinkState.RECOVERING, ObdCause.ADAPTER_TIMEOUT, clock.nowMs());
        connProtoId = null;
        connReinit++;
        requestLog.context(connSeq, connReinit);
        requestLog.recovery(atzWhileDesync ? "reinit_desync_atz" : "reinit_adaptador");
        android.util.Log.w(LOG_TAG, "reinit do adaptador #" + reinitCount + " (falha real; proximo so apos "
                + cooldown / 1000 + " s)");
        if (fixedActive) {   // falha real em modo fixo: reinit sempre volta ao automático (ATSP0) e zera a confiança
            if (protoMem != null) protoMem.reset();
            fixedActive = false;
            transport.setFixedProto(false);
            android.util.Log.w(LOG_TAG, "reinit com protocolo fixo: voltando ao automatico, confianca zerada");
        }
        try {
            fastTiming.adapterReset();
            timingRestorePending = false;
            session.init(atzWhileDesync, null);
            desyncSince = SignalBank.NEVER;
            if (!session.adapterVerified())
                throw new ObdException.Timeout("adaptador nao confirmado apos reinit");
        } catch (ObdException.Timeout ex) {
            if (cancelledByCall()) {   // o nosso fechamento por chamada interrompeu o reinit: sem penalidade
                callCancelled();
                return;
            }
            android.util.Log.w(LOG_TAG, "reinit #" + reinitCount + " sem resposta: " + ex.getMessage());
            reinitFailed = ex.getMessage();
            closeForReopen();
            return;
        }
        lastInitAt = clock.nowMs();
        link.to(ObdLinkState.CONNECTED, ObdCause.UNKNOWN, lastInitAt);
        if (callNow()) { callAbort = true; return; }   // chamada começou durante o reinit: nenhuma escrita a mais
        // Sem ATDPN aqui: logo depois do reinit o ELM ainda devolve "A0" (campo 2026-12-06: 21/21); o protocolo só é lido depois do
        // 1º DATA da ECU (identifyProtocol, em afterPass). Uma nova identificação após reinit não conta como outra confirmação.
    }

    private String reinitFailed;

    /** O ELM gastou tempo em SEARCHING... (busca de protocolo): a passada termina, o polling normal recomeça na seguinte. */
    private boolean searchTookLong(ElmSession.Reply r) {
        return !replay && r.searched && r.latencyMs >= SEARCH_LONG_MS;
    }

    private boolean reinitAllowed(long nowElapsed) {
        return nextReinitAt == SignalBank.NEVER || nowElapsed >= nextReinitAt;
    }

    private final br.os308.shell.diagnostics.AgeEdge obdAgeEdge = new br.os308.shell.diagnostics.AgeEdge();   // gatilho OBD_AGE (blackbox)

    private boolean ecuAlive(long nowElapsed) {
        return lastDataAt != SignalBank.NEVER && nowElapsed - lastDataAt <= ObdScheduler.ALIVE_WINDOW_MS;
    }

    // ------------------------------------------------------------------ uma passada

    /**
     * Uma passada do agendador (BLOQUEIA: nunca chamar na UI thread). Cada resposta válida é carimbada e publicada ao
     * chegar. Nunca lança por falha de transporte: o motivo vai em {@link #lastInfo()}. Campos não lidos ficam null /
     * gear "?" (não verificado). {@code nowMs}: relógio de PAREDE, só para exibir/registrar. Sem transporte devolve null.
     */
    public VehicleSnapshot snapshot(long nowMs) {
        if (transport == null) return null;
        synchronized (lock) {
            passWall = nowMs;
            passEpoch = callEpoch.get();   // ANTES de qualquer decisão: chamada que começa depois muda a época
            callSeenInPass = false;
            if (ownerBlocked()) return last;   // antes de tudo: sem a trava de dono nenhum socket é aberto
            if (gateBlocked()) return last;
            if (callBlocked()) return last;
            if (holdBlocked()) return last;
            if (ready && !replay) link.to(ObdLinkState.CONNECTED, ObdCause.UNKNOWN, clock.nowMs());   // voltou de CALL_ACTIVE etc.
            List<String> okPids = new ArrayList<>();
            Map<String, String> failed = new LinkedHashMap<>();
            String status = "ok", detail = null;
            ObdCause cause = ObdCause.UNKNOWN;
            int dataCount = 0, attempts = 0;
            boolean absentNoData = false;   // NO DATA de PID fora do mapa do carro: não é falha, mas também não é dado
            callAbort = false;
            try {
                ensureReady();
                if (!replay) discoverIfNeeded();
                long passStart = clock.nowMs();
                int extrasDone = 0, timeoutsInRow = 0;
                for (int pid : scheduler.nextPass(passStart)) {
                    if (!replay && attempts > 0 && (cancelledByCall() || callNow())) { callAbort = true; break; }   // chamada começou no meio da passada
                    boolean fast = scheduler.isPriority(pid);   // baseline: = rápido; perfil experimental: + PID vencido por idade
                    if (!replay && pid == 0x0D) {   // P2-06: só no perfil experimental, e só com CAN real e válido (reavaliado a cada comando)
                        boolean skip = scheduler.skipForSpeed(pid, clock.nowMs());
                        noteSpeedCoverage();
                        if (skip) continue;       // não é tentativa nem falha: continua devido na próxima fronteira
                    }
                    // Deadline GLOBAL da passada, checado antes de CADA comando (inclusive os rápidos): nada novo é iniciado
                    // depois dele; o comando em curso nunca é interrompido (transação ELM ativa vai até o '>' ou o prazo dele).
                    if (!replay && attempts > 0 && clock.nowMs() - passStart >= ObdScheduler.PASS_DEADLINE_MS) break;
                    if (!replay && !fast && extrasDone >= 1 && clock.nowMs() - passStart >= ObdScheduler.PASS_BUDGET_MS)
                        break;                   // orçamento estourado: o resto continua devido e vai primeiro na próxima
                    if (!fast) extrasDone++;
                    String key = ObdGuard.cmdFor(pid);
                    String sig = Obd2Decoder.signalId(pid);
                    SignalBank.Level lv = scheduler.levelOf(pid);
                    scheduler.attempted(pid, clock.nowMs());
                    attempts++;
                    ElmSession.Reply reply;
                    long c0 = clock.nowMs();
                    try {
                        reply = session.send(key);
                    } catch (ObdException.Blocked ex) {
                        // A guarda recusou o comando: não é falha de enlace/ECU (nada foi enviado). Não vira "transport_error"
                        // nem conta para reinit/reconexão; só marca o sinal como indisponível e segue para o próximo PID.
                        detail = "comando recusado pela guarda: " + ex.getMessage();
                        android.util.Log.w(LOG_TAG, "PID " + key + " recusado pela guarda (" + ex.getMessage() + ")");
                        if (sig != null) bank.miss(sig, lv, clock.nowMs(), SignalBank.Q_UNSUPPORTED, SignalBank.Origin.OBD);
                        continue;
                    } catch (ObdException.Timeout ex) {
                        if (ex.isNothingSent()) {
                            // o adaptador ainda não devolveu o '>' da anterior: nada deste PID foi escrito, então ele não é
                            // penalizado (sem scheduler.onTimeout / bank.miss / métrica); só conta para "link sem resposta"
                            detail = ex.getMessage();
                            cause = ObdCause.ADAPTER_TIMEOUT;
                            if (desyncSince == SignalBank.NEVER) desyncSince = clock.nowMs();   // a drenagem do '>' falhou aqui
                            if (++timeoutsInRow < 2) continue;
                            status = "no_response";
                            break;
                        }
                        failed.put(key, "TIMEOUT");
                        if (fastTiming.onResult(key, false)) timingRestorePending = true;   // enviado após a próxima resposta (sessão sincronizada)
                        detail = ex.getMessage();
                        cause = ObdCause.ADAPTER_TIMEOUT;
                        metrics.record(key, ObdPidMetrics.Outcome.TIMEOUT, clock.nowMs() - c0, clock.nowMs());
                        scheduler.onTimeout(pid);
                        if (sig != null) bank.miss(sig, lv, clock.nowMs(), SignalBank.Q_TIMEOUT, SignalBank.Origin.OBD);
                        // Um PID lento isolado não derruba a passada (campo 2026-12-01). Dois seguidos = link/ECU sem resposta.
                        if (++timeoutsInRow < 2) continue;
                        status = "no_response";
                        break;
                    }
                    timeoutsInRow = 0;
                    desyncSince = SignalBank.NEVER;     // a sessão devolveu o '>' (sincronizada)
                    long tr = clock.nowMs();       // carimbo = instante da RESPOSTA, não do disparo da passada
                    Obd2Decoder.Value v = replyDecoder.decode(reply);
                    if (fastTiming.onResult(key, "DATA".equals(reply.status))) timingRestorePending = true;
                    if (timingRestorePending) setAdapterTiming(false);
                    if (v != null) {
                        metrics.record(key, ObdPidMetrics.Outcome.DATA, tr - c0, tr);
                        bank.valid(v.signal, v.value, lv, tr, SignalBank.Origin.OBD);
                        scheduler.onData(pid, tr);
                        lastDataAt = tr;
                        restartLastDataAt[0] = tr;
                        okPids.add(key);
                        dataCount++;
                        publish(false);
                        if (searchTookLong(reply)) break;   // busca de protocolo demorada: a passada acaba aqui (não empilha PIDs)
                        continue;
                    }
                    if ("DATA".equals(reply.status)) {
                        // A ECU/ELM entregou bytes, mas o decoder local não os validou: não é DATA útil nem NO DATA/"não suportado".
                        failed.put(key, "DECODER_ERROR");
                        metrics.record(key, ObdPidMetrics.Outcome.DECODER_ERROR, tr - c0, tr);
                        if (sig != null) bank.miss(sig, lv, tr, SignalBank.Q_ERROR, SignalBank.Origin.OBD);
                        scheduler.onDecoderError(pid);
                        continue;
                    }
                    // o que o carro não anuncia no mapa não é falha; segue nas métricas e no agendador
                    if ("NO DATA".equals(reply.status) && bitmaps.of(pid) == PidCapability.Bitmap.NOT_ADVERTISED) absentNoData = true;
                    else failed.put(key, reply.status);
                    if (fixedActive && ObdProtocol.isBusFailure(reply)) fixedBusFailure = true;
                    metrics.record(key, ObdPidMetrics.outcomeOf(reply.status), tr - c0, tr);
                    if (sig != null) bank.miss(sig, lv, tr, "NO DATA".equals(reply.status) ? SignalBank.Q_NO_DATA : SignalBank.Q_ERROR,
                            SignalBank.Origin.OBD);
                    scheduler.onNoData(pid, tr, ecuAlive(tr));
                    if (reply.status.equals("UNABLE TO CONNECT")) {
                        status = "no_ecu";
                        cause = ObdCause.ECU_UNABLE_TO_CONNECT;
                        break; // barramento sem ECU: não insistir
                    }
                    if (searchTookLong(reply)) break;           // busca de protocolo demorada: fim da passada
                }
                logMuted();
            } catch (ObdException.Timeout ex) { // init sem resposta ou adaptador não confirmado
                if (cancelledByCall()) {
                    status = "call_active";
                    detail = callCancelDetail();
                    cause = ObdCause.CALL_ACTIVE;
                    callCancelled();
                } else {
                    status = "no_response";
                    detail = ex.getMessage();
                    cause = session.adapterVerified() ? ObdCause.ADAPTER_TIMEOUT : ObdCause.ADAPTER_NOT_VERIFIED;
                    firstWritePending = false;
                    stuckStreak = 0;                 // a escrita passou: não é vaga presa
                    link.to(ObdLinkState.RECOVERING, cause, clock.nowMs());
                    closeForReopen();                // ready=false E socket fechado: consistente
                    onConnFailure();
                }
            } catch (ObdException.Transport ex) {
                if (cancelledByCall()) {
                    status = "call_active";
                    detail = callCancelDetail();
                    cause = ObdCause.CALL_ACTIVE;
                    callCancelled();
                } else {
                    status = "transport_error";
                    detail = onTransportFailure(ex);
                    cause = ex.obdCause();
                    ready = false;
                    closeTransport();
                    onConnFailure();
                }
            }
            if (dataCount > 0) connFailures = 0;
            if (restartDetector != null && dataCount > 0) restartDetector.onObdData();
            if (dataCount > 0) quietPasses = 0; else if (attempts > 0) quietPasses++;
            if (status.equals("ok") && (!failed.isEmpty() || (absentNoData && dataCount == 0)))
                status = dataCount == 0 ? "no_data" : "partial";   // sem dado nenhum nunca vira "ok"
            if (!replay && ready && !callAbort) {
                try {
                    if (dataCount > 0) reopenStreak = 0;       // houve DADO: a próxima reabertura volta a esperar 15 s
                    afterPass(status, dataCount, attempts);
                } catch (ObdException.Timeout ex) {
                    // extras/diagnóstico nunca derrubam o status do conjunto básico
                } catch (ObdException.Blocked ex) {      // defesa em profundidade: a guarda recusou; nunca derruba o polling
                    transport.setExtendedDiag(false);
                    ExtendedDiag.clearLatest();
                } catch (ObdException.Transport ex) {
                    if (cancelledByCall()) {
                        status = "call_active";
                        detail = callCancelDetail();
                        cause = ObdCause.CALL_ACTIVE;
                        callCancelled();
                    } else {
                        status = "transport_error";
                        detail = onTransportFailure(ex);
                        cause = ex.obdCause();
                        ready = false;
                        closeTransport();
                        onConnFailure();
                    }
                }
                if (!ready && reinitFailed != null && !callAbort) {     // reinit sem resposta: socket já fechado por reinitAdapter
                    status = "no_response";
                    detail = reinitFailed;
                    cause = ObdCause.ADAPTER_TIMEOUT;
                    reinitFailed = null;
                    connFailures++;
                } else if (!ready) {
                    cause = status.equals("no_response") ? ObdCause.ADAPTER_TIMEOUT : cause;
                }
            }
            if (ready && cause == ObdCause.UNKNOWN) {
                if (status.equals("no_data")) cause = ObdCause.ECU_NO_DATA;
                else if (status.equals("no_ecu")) cause = ObdCause.ECU_UNABLE_TO_CONNECT;
            }
            Collections.sort(okPids);
            lastPassMs = clock.nowMs();
            lastInfo = info(status, detail, okPids, failed, cause);
            logTransition(status, detail);
            publish(true);
            return last;
        }
    }

    /**
     * Reteste curto 010C (P2-06): UMA leitura (lista fechada da guarda). Segue o MESMO caminho das passadas: métrica, banco de
     * sinais e agendador (só 010C rejuvenesce; nenhum outro PID é renovado). {@code lastDataAt} só avança com DATA válido
     * (o reteste sem resposta não prova ECU viva). Devolve true se houve DATA.
     */
    private boolean softRetest010C() {
        final int pid = 0x0C;
        String key = ObdGuard.cmdFor(pid);
        String sig = Obd2Decoder.signalId(pid);
        SignalBank.Level lv = scheduler.levelOf(pid);
        requestLog.recovery("reteste_010C");
        long c0 = clock.nowMs();
        scheduler.attempted(pid, c0);
        ElmSession.Reply r;
        try {
            r = session.send(key);
        } catch (ObdException.Timeout ex) {
            if (!ex.isNothingSent()) {
                long t = clock.nowMs();
                metrics.record(key, ObdPidMetrics.Outcome.TIMEOUT, t - c0, t);
                scheduler.onTimeout(pid);
                if (sig != null) bank.miss(sig, lv, t, SignalBank.Q_TIMEOUT, SignalBank.Origin.OBD);
            }
            android.util.Log.w(LOG_TAG, "reteste curto 010C sem resposta");
            return false;
        }
        long tr = clock.nowMs();
        Obd2Decoder.Value v = replyDecoder.decode(r);
        if (v != null) {
            metrics.record(key, ObdPidMetrics.Outcome.DATA, tr - c0, tr);
            bank.valid(v.signal, v.value, lv, tr, SignalBank.Origin.OBD);
            scheduler.onData(pid, tr);
            lastDataAt = tr;
            restartLastDataAt[0] = tr;
            publish(false);
            return true;
        }
        if ("DATA".equals(r.status)) {   // bytes entregues mas rejeitados pelo decoder local: não é DATA útil nem NO DATA
            metrics.record(key, ObdPidMetrics.Outcome.DECODER_ERROR, tr - c0, tr);
            if (sig != null) bank.miss(sig, lv, tr, SignalBank.Q_ERROR, SignalBank.Origin.OBD);
            scheduler.onDecoderError(pid);
            return false;
        }
        metrics.record(key, ObdPidMetrics.outcomeOf(r.status), tr - c0, tr);
        if (sig != null) bank.miss(sig, lv, tr, "NO DATA".equals(r.status) ? SignalBank.Q_NO_DATA : SignalBank.Q_ERROR, SignalBank.Origin.OBD);
        scheduler.onNoData(pid, tr, ecuAlive(tr));
        return false;
    }

    /** Socket perdido/sem init: a próxima conexão tem direito a um reinit imediato (sem cooldown herdado). */
    private void onConnFailure() {
        connFailures++;
        nextReinitAt = SignalBank.NEVER;
    }

    /** Reinit/reabertura por falha real, DTC (modo 03) e diagnóstico ampliado. */
    private void afterPass(String status, int dataCount, int attempts) {
        long now = clock.nowMs();
        if (dataCount > 0) {
            noDataPasses = 0;
            timeoutPasses = 0;
            reinitStreak = 0;
            softRetested = false;
        } else if (attempts > 0) {
            // NO DATA em tudo ou UNABLE TO CONNECT: ECU/ELM mudo. Campo 2026-12-05: no_ecu não contava e o ELM ficou
            // 2,5 min em UNABLE TO CONNECT com o motor ligado; o primeiro ATZ trouxe os dados na hora.
            if (status.equals("no_data") || status.equals("no_ecu")) noDataPasses++;
            else if (status.equals("no_response")) timeoutPasses++;       // timeouts seguidos: link/ELM travado
        }
        if (noDataPasses >= NO_DATA_PASSES_BEFORE_REINIT && !softRetested && !replay && lastDataAt != SignalBank.NEVER
                && now - lastDataAt <= SOFT_RETEST_WINDOW_MS && status.equals("no_data")) {
            // Campo 12-06: ECU lenta (DATA em 400-700 ms) soltava rajadas de NO DATA no prazo; motor girando há pouco =
            // um reteste curto (010C, leitura, lista fechada) antes do ATZ+busca de protocolo. Uma vez por sequência.
            softRetested = true;
            if (cancelledByCall() || callNow()) {   // chamada ativa: nenhuma escrita a mais (mesma regra do laço da passada)
                softRetested = false;
            } else if (softRetest010C()) {
                android.util.Log.i(LOG_TAG, "reteste curto 010C respondeu: sem reinit");
                noDataPasses = 0;
                timeoutPasses = 0;
                softRetested = false;
                return;
            }
        }
        if (noDataPasses >= NO_DATA_PASSES_BEFORE_REINIT && reinitAllowed(now) && recoveryAllowed(now)) {
            reinitAdapter(now, false);                                           // sem fechar o socket (fecha só se o init falhar)
            if (!ready) return;
        } else if (timeoutPasses >= TIMEOUT_PASSES_BEFORE_REINIT && reinitAllowed(now) && recoveryAllowed(now)) {
            if (desyncSince != SignalBank.NEVER && now - desyncSince >= DESYNC_ATZ_AFTER_MS
                    && session.state() == ElmSession.State.DESYNCHRONIZED) {
                // sem '>' há >= 5 s: antes de fechar o socket (e esperar 15 s+), um ATZ isolado como 1º passo de um init
                // completo (ATZ + ATAT0 + ATSTC8...), dentro do orçamento/cooldown de recuperação
                reinitAdapter(now, true);
                if (!ready) return;
            } else {
                timeoutPasses = 0;
                nextReinitAt = now + REINIT_COOLDOWN_MS;                  // cooldown e orçamento ANTES da reabertura
                recoveryUsed(now);
                link.to(ObdLinkState.RECOVERING, ObdCause.ADAPTER_TIMEOUT, now);
                requestLog.recovery("fecha_socket_timeouts");
                closeForReopen();                                         // fecha o socket (consistente com ready=false) e reabre depois
                return;
            }
        }
        if (callAbort) return;   // chamada começou durante o reinit: sem DTC/diagnóstico (nenhuma escrita)
        if (fixedActive) {
            if (dataCount > 0) fixedGotData = true;
            // falha do protocolo fixo: UNABLE TO CONNECT/BUS INIT a qualquer momento; NO DATA só ANTES do 1º DATA da conexão
            // (metade das respostas de PID em campo é NO DATA legítimo: PID não suportado não invalida o protocolo)
            boolean bus = fixedBusFailure;
            if (bus || (!fixedGotData && dataCount == 0 && attempts > 0
                    && (status.equals("no_data") || status.equals("no_ecu")))) {
                fallbackToAuto(bus ? "UNABLE TO CONNECT/BUS INIT" : "sem DATA antes do 1o DATA");
            }
        }
        fixedBusFailure = false;
        if (dataCount > 0 && !protoChecked && !replay) identifyProtocol();
        if (dataCount > 0 && !replay && absProbe()) return;
        SignalBank.Sig mon = bank.get("monitor_status");
        boolean hasCodes = false;
        if (mon != null && mon.value != null && mon.state(now) != SignalBank.State.UNAVAILABLE) {
            hasCodes = Obd2Decoder.dtcCount(mon.value.intValue()) > 0;
            if (!hasCodes) dtcCodes = new ArrayList<>();
            else if (dtcCodes != null && dtcCodes.isEmpty()) dtcCodes = null;   // surgiu código: "nenhum" deixa de valer antes mesmo da lista
        }
        if (hasCodes && (lastDtcAt == SignalBank.NEVER || now - lastDtcAt >= DTC_EVERY_MS)) {
            lastDtcAt = now;
            ElmSession.Reply r = session.send(ObdGuard.READ_DTC);
            List<String> codes = Obd2Decoder.parseDtcs(r.lines);
            if (codes.isEmpty()) lastDtcAt = now - DTC_EVERY_MS + DTC_RETRY_MS;   // o carro anunciou códigos: sem resposta não é "nenhum"
            else dtcCodes = codes;
            if (ext != null && !codes.isEmpty()) ext.recordStored(codes, passWall, transport.isSimulated());   // histórico: só com a chave ligada
        }
        if (ext != null && dataCount > 0) {
            boolean on = ext.enabled();
            transport.setExtendedDiag(on);          // a guarda só aceita 09/07/0A/ATDPN com a chave ligada
            if (on) ext.poll(session, passWall, transport.isSimulated(), true, ExtendedDiag.MAX_CMDS_PER_STEP);
            else ExtendedDiag.clearLatest();
        }
    }

    /**
     * Descobre os PIDs suportados (0100/0120/0140...), pela {@link ObdGuard}. Uma vez por conexão; sem resposta
     * (ECU dormindo) tenta de novo no máximo a cada minuto.
     */
    private void discoverIfNeeded() {
        long now = clock.nowMs();
        if (discoveryDone || (discoveryRetryAt != SignalBank.NEVER && now < discoveryRetryAt)) return;
        java.util.Set<Integer> sup = new java.util.LinkedHashSet<>();
        try {
            for (int base : Obd2Decoder.SUPPORT_PIDS) {
                if (clock.nowMs() - now >= DISCOVERY_DEADLINE_MS) {   // deadline: o resto fica para a reavaliação controlada
                    discoveryRetryAt = clock.nowMs() + DISCOVERY_RETRY_MS;
                    return;
                }
                ElmSession.Reply r = session.send(ObdGuard.cmdFor(base));
                if (!"DATA".equals(r.status)) { bitmaps.put(base, null); break; }
                StringBuilder all = new StringBuilder();
                for (String ln : r.lines) all.append(' ').append(ln);
                bitmaps.put(base, all.toString());
                java.util.Set<Integer> got = Obd2Decoder.supported(base, all.toString());
                sup.addAll(got);
                if (!got.contains(base + 0x20)) break;    // sem o próximo bloco
            }
        } catch (ObdException.Timeout ex) {               // ECU lenta/dormindo: não derruba a passada, tenta de novo depois
            discoveryRetryAt = clock.nowMs() + 60_000;
            return;
        }
        scheduler.setSupported(sup);                  // vazio = desconhecido
        if (sup.isEmpty()) discoveryRetryAt = clock.nowMs() + 60_000; else discoveryDone = true;
    }

    private void logMuted() {
        java.util.Set<Integer> muted = scheduler.unsupported(clock.nowMs());
        if (!muted.equals(lastMuted)) {
            lastMuted = muted;
            android.util.Log.i(LOG_TAG, "PIDs 'não suportados nesta sessão' (sem resposta; reteste a cada "
                    + ObdScheduler.REPROBE_MS / 60000 + " min): " + muted);
        }
    }

    // ------------------------------------------------------------------ publicação

    /** Publica o snapshot atual (coalescido a no máximo {@link #PUBLISH_MIN_MS}); {@code force} ignora a coalescência. */
    private void publish(boolean force) {
        long n = clock.nowMs();
        if (!force && lastPublishAt != SignalBank.NEVER && n - lastPublishAt < PUBLISH_MIN_MS) { dirty = true; return; }
        if (force && !dirty && last != null && lastPublishAt != SignalBank.NEVER && n - lastPublishAt < PUBLISH_MIN_MS) return;   // nada novo desde a última
        last = build(passWall);
        lastPublishAt = n;
        dirty = false;
        Runnable l = updateListener;
        if (l != null && !replay) {          // replay: cada read() dispara uma passada; avisar a UI criaria laço
            try { l.run(); } catch (RuntimeException ex) { android.util.Log.w(LOG_TAG, "listener: " + ex); }
        }
    }

    /** Monta o snapshot a partir do banco de sinais com o relógio de AGORA (LIVE nos campos; STALE só em stale/heldView). */
    VehicleSnapshot build(long wallNowMs) {
        long now = clock.nowMs();
        long ld = lastDataAt;   // blackbox OBD_AGE: só a borda vivo -> morto (nunca a partir de "sem dados")
        boolean aged = ld != SignalBank.NEVER && now - ld > ObdScheduler.ALIVE_WINDOW_MS;
        if (obdAgeEdge.update(aged)) br.os308.shell.diagnostics.DiagnosticsHub.trigger(br.os308.shell.diagnostics.IncidentTrigger.OBD_AGE, "vehicle",
                "source=obd2 ageMs=" + (now - ld) + " windowMs=" + ObdScheduler.ALIVE_WINDOW_MS);
        VehicleSnapshot s = new VehicleSnapshot();
        s.timestampMs = wallNowMs;
        s.seq = seq.incrementAndGet();
        s.simulated = transport.isSimulated();
        s.source = s.simulated ? SOURCE_REPLAY : SOURCE_REAL;
        Map<String, Float> live = new LinkedHashMap<>(), held = new LinkedHashMap<>();
        for (SignalBank.Sig g : bank.all()) {
            SignalBank.State st = g.state(now);
            long age = g.ageMs(now);
            s.signals.put(g.id, new VehicleSnapshot.Signal(g.id, g.value, g.readAtElapsed, g.lastValidAtElapsed,
                    age == Long.MAX_VALUE ? -1 : age, g.level.limitMs, g.origin.name(), g.quality, st));
            if (st == SignalBank.State.LIVE) live.put(g.id, g.value);
            else if (st == SignalBank.State.STALE) {
                held.put(g.id, g.value);
                s.stale.add(g.id);
                s.readAtMs.put(g.id, wallNowMs - age);   // instante de PAREDE aproximado, só para exibir "vencido há N s"
            }
        }
        apply(s, live);
        if (!held.isEmpty()) {
            VehicleSnapshot h = new VehicleSnapshot();
            apply(h, held);
            s.heldView = h;
        }
        List<String> d = dtcCodes;
        SignalBank.Sig monitor = bank.get("monitor_status");   // sem o monitor ao vivo, código antigo não passa por atual
        if (d != null && monitor != null && monitor.state(now) == SignalBank.State.LIVE) s.dtcCodes = new ArrayList<>(d);
        Alerts.evaluate(s);
        return s;
    }

    private String loggedKey;

    /**
     * Uma linha no logcat (tag 308os.obd) só quando status/motivo mudam: em campo o motivo de falha só aparecia na tela
     * de Diagnóstico (2026-12-01). O detail já vem com o MAC mascarado pelo transporte.
     */
    private void logTransition(String status, String detail) {
        String key = status + "|" + detail;
        if (key.equals(loggedKey)) return;
        loggedKey = key;
        String msg = transport.describe() + " status=" + status + (detail == null ? "" : " detail=" + detail);
        if ("ok".equals(status) || "partial".equals(status)) android.util.Log.i(LOG_TAG, msg);
        else android.util.Log.w(LOG_TAG, msg);
    }

    static void apply(VehicleSnapshot s, Map<String, Float> v) {
        s.engineLoadPct = v.get("engine_load_pct");
        s.coolantTempC = v.get("coolant_temp_c");
        s.rpm = v.get("rpm");
        s.speedKmh = v.get("speed_kmh");
        s.intakeTempC = v.get("intake_temp_c");
        s.mafGs = v.get("maf_gs");
        s.throttlePct = v.get("throttle_pct");
        s.fuelLevelPct = v.get("fuel_level_pct");
        s.batteryV = v.get("battery_v");
        s.outsideTempC = v.get("outside_temp_c");
        s.mapKpa = v.get("map_kpa");
        s.timingAdvanceDeg = v.get("timing_advance_deg");
        s.fuelTrimShortPct = v.get("fuel_trim_short_pct");
        s.fuelTrimLongPct = v.get("fuel_trim_long_pct");
        s.engineRuntimeS = v.get("engine_runtime_s");
        s.milDistanceKm = v.get("mil_distance_km");
        s.clearDistanceKm = v.get("clear_distance_km");
        s.baroKpa = v.get("baro_kpa");
        s.ethanolPct = v.get("ethanol_pct");
        s.oilTempC = v.get("oil_temp_c");
        Float mon = v.get("monitor_status");
        if (mon != null) {
            s.milOn = Obd2Decoder.milOn(mon.intValue());
            s.dtcCount = Obd2Decoder.dtcCount(mon.intValue());
        }
    }
}
