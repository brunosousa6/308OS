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

        ObdInfo(String transport, String status, String detail, String adapter, List<String> pidsOk,
                Map<String, String> pidsFailed, List<String> initWarnings) {
            this.transport = transport;
            this.status = status;
            this.detail = detail;
            this.adapter = adapter;
            this.pidsOk = pidsOk;
            this.pidsFailed = pidsFailed;
            this.initWarnings = initWarnings;
        }
    }

    /** Chaves de prefs: tipo de transporte ("tcp" padrão | "bt") e endereço do adaptador Bluetooth já pareado. */
    public static final String KEY_TRANSPORT = "obd_transport";
    public static final String KEY_BT_ADDR = "obd_bt_addr";
    public static final String TRANSPORT_TCP = "tcp";
    public static final String TRANSPORT_BT = "bt";

    public static final String RAW_TAG = "308os.obdraw";
    public static final String LOG_TAG = "308os.obd";
    static final long DTC_EVERY_MS = 60_000;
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
    private int noDataPasses, timeoutPasses, reinitStreak, reinitCount, connFailures;
    private long nextReinitAt = SignalBank.NEVER, lastDataAt = SignalBank.NEVER, lastInitAt = SignalBank.NEVER;

    // porta do SPP da GOC (campo 2026-12-05) e diagnóstico de vaga presa
    /** Após N escritas iniciais seguidas esgotando o prazo, a vaga SPP da central é dada como presa. */
    public static final int STUCK_SLOT_AFTER = 2;
    public static final long STUCK_SLOT_BACKOFF_MS = 30_000;
    public static final String STUCK_SLOT_DETAIL =
            "vaga SPP da central presa — desligue e ligue o Bluetooth da central ou faça um ciclo de ignição";
    private static final String WRITE_TIMEOUT_MARK = "tempo esgotado ao escrever";
    /**
     * "Broken pipe" = a GOC fechou o nosso socket (queda do SPP ou reinício do gocsdk_xr829). Campo 2026-12-05 14:41: o
     * daemon caiu (SIGSEGV) e só ficou pronto 8 s depois; reconectar antes (sppAppInst == NULL) prendeu a vaga SPP até o
     * ciclo de ignição. A próxima reconexão espera esta graça (uma vez).
     */
    public static final long GOC_RESTART_GRACE_MS = 15_000;
    private static final String PEER_CLOSED_MARK = "Broken pipe";
    private boolean peerClosed;
    private final GocSppGate gate = new GocSppGate();
    private volatile McuStateSource mcuSource;
    private volatile int stuckStreak;
    private boolean firstWritePending;

    /**
     * Liga a porta do SPP da GOC (só adaptador Bluetooth real; ignorada em replay). Sem fonte (padrão) nada é bloqueado.
     * A leitura roda na thread de coleta, a cada passada.
     */
    public void setMcuStateSource(McuStateSource s) { mcuSource = s; }

    /** Vaga SPP dada como presa (≥ {@link #STUCK_SLOT_AFTER} primeiras escritas seguidas sem prazo)? */
    public boolean sppSlotStuck() { return stuckStreak >= STUCK_SLOT_AFTER; }

    /** Espera (ms) antes da próxima passada, conforme o status da última. */
    public long nextWaitMs(String st) {
        long wait = 50;                   // passada sem E/S (resposta instantânea): não girar a CPU
        if ("transport_error".equals(st) || ("no_response".equals(st) && !ready)) {
            wait = RECONNECT_BACKOFF_MS[Math.min(Math.max(connFailures - 1, 0), RECONNECT_BACKOFF_MS.length - 1)];
            if (sppSlotStuck()) wait = Math.max(wait, STUCK_SLOT_BACKOFF_MS);
            if (peerClosed) {
                peerClosed = false;
                wait = Math.max(wait, GOC_RESTART_GRACE_MS);
            }
        }
        else if ("no_ecu".equals(st)) wait = 1000;
        else if ("no_response".equals(st)) wait = 500;
        else if ("standby".equals(st) || "waiting_goc".equals(st)) wait = 1000;
        return wait;
    }

    /**
     * Antes de qualquer connect: central em espera (mcu_state != 1) fecha o transporte; graça após acordar não abre socket.
     * Chamado com o lock de {@link #snapshot}. true = bloqueado (lastInfo já atualizado).
     */
    private boolean gateBlocked() {
        McuStateSource src = mcuSource;
        if (src == null || replay) return false;
        long now = clock.nowMs();
        long genBefore = gate.generation();
        Integer st;
        try { st = src.mcuState(); } catch (RuntimeException ex) { st = null; }
        gate.onMcuState(st, now, src.uptimeMs());
        if (gate.generation() != genBefore) stuckStreak = 0;   // ciclo de ACC: a GOC reiniciou, a vaga foi devolvida
        if (gate.canConnect(now)) return false;
        stuckStreak = 0;
        boolean standby = gate.mustClose();
        if (ready || standby) {            // central em espera/acordando: devolve o socket para a GOC reiniciar limpa
            ready = false;
            transport.close();
        }
        lastInfo = new ObdInfo(transport.describe(), standby ? "standby" : "waiting_goc", gate.reason(), session.adapterId(),
                new ArrayList<String>(), new LinkedHashMap<String, String>(), new ArrayList<>(session.initWarnings()));
        logTransition(standby ? "standby" : "waiting_goc", gate.reasonKey());
        publish(true);
        return true;
    }

    /** Espera em fatias de 1 s quando a porta está ligada; acorda cedo se o ciclo de ACC mudar o estado da central. */
    private void sleepWatching(long ms) throws InterruptedException {
        McuStateSource src = mcuSource;
        if (src == null || ms <= 1000) { Thread.sleep(ms); return; }
        long gen = gate.generation();
        long end = clock.nowMs() + ms;
        while (true) {
            long rem = end - clock.nowMs();
            if (rem <= 0) return;
            Thread.sleep(Math.min(1000, rem));
            Integer st;
            try { st = src.mcuState(); } catch (RuntimeException ex) { st = null; }
            gate.onMcuState(st, clock.nowMs(), src.uptimeMs());
            if (gate.generation() != gen) { stuckStreak = 0; return; }
        }
    }

    public void attachExtendedDiag(ExtendedDiag e) { ext = e; }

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
        this.scheduler = new ObdScheduler(replay);
        this.session = transport == null ? null : new ElmSession(transport, timeoutMs, retries, 5000);
        if (session != null && !transport.isSimulated()) {
            session.setTracer(new ElmSession.Tracer() {
                @Override public void trace(String cmd, String st, long ms, String raw) {
                    android.util.Log.d(RAW_TAG, cmd + " " + st + " " + ms + "ms '" + raw + "'");
                }
            });
        }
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
            return new Obd2VehicleProvider(new BluetoothTransport(btAddr.trim()));
        }
        return fromConfig(tcpEnabled, host, port);
    }

    /** Chaves: obd_transport (tcp|bt), obd_bt_addr, obd_tcp_enabled (padrão false), obd_tcp_host, obd_tcp_port. */
    public static Obd2VehicleProvider fromPrefs(KeyValueStore prefs) {
        Obd2VehicleProvider p = fromConfig(prefs.getString(KEY_TRANSPORT, TRANSPORT_TCP), prefs.getString(KEY_BT_ADDR, ""),
                prefs.getBool("obd_tcp_enabled", false), prefs.getString("obd_tcp_host", ""),
                prefs.getInt("obd_tcp_port", TcpTransport.DEFAULT_PORT));
        p.attachExtendedDiag(new ExtendedDiag(prefs, prefs instanceof KeyValueStore.Writable ? (KeyValueStore.Writable) prefs : null));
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
    public void inheritReleased(Obd2VehicleProvider from) { if (from != null && from.released) released = true; }

    public void close() {
        ExecutorService ex;
        synchronized (this) { ex = executor; executor = null; }
        if (ex != null) ex.shutdownNow();
        if (transport != null) transport.close(); // sem lock: aborta leitura bloqueada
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
        firstWritePending = false;
        transport.open();
        firstWritePending = true;          // connect confirmado: a 1ª escrita (ATZ) revela vaga SPP presa na GOC
        session.init();
        firstWritePending = false;
        stuckStreak = 0;
        lastInitAt = clock.nowMs();
        ready = true;
    }

    /** Falha de transporte logo após um connect "bem-sucedido": prazo da 1ª escrita esgotado conta para vaga presa. */
    private String onTransportFailure(String msg) {
        boolean firstWriteTimeout = firstWritePending && msg != null && msg.contains(WRITE_TIMEOUT_MARK);
        firstWritePending = false;
        if (msg != null && msg.contains(PEER_CLOSED_MARK)) {
            peerClosed = true;
            android.util.Log.w(LOG_TAG, "a central fechou o socket SPP; reconexao so apos " + GOC_RESTART_GRACE_MS / 1000 + " s");
        }
        if (firstWriteTimeout) stuckStreak++;
        else if (msg == null || !msg.contains("nao foi possivel conectar")) stuckStreak = 0;
        if (sppSlotStuck()) {
            android.util.Log.w(LOG_TAG, "vaga SPP presa (" + stuckStreak + " primeiras escritas seguidas sem prazo): " + msg);
            return STUCK_SLOT_DETAIL + " [" + msg + "]";
        }
        return msg;
    }

    private void resetConnectionState() {
        noDataPasses = 0;
        timeoutPasses = 0;
        reinitStreak = 0;
        discoveryDone = false;
        discoveryRetryAt = SignalBank.NEVER;
        if (ext != null) ext.newConnection();
    }

    private void reinitAdapter(long nowElapsed) {
        noDataPasses = 0;
        timeoutPasses = 0;
        reinitCount++;
        long wait = REINIT_BACKOFF_MS[Math.min(reinitStreak, REINIT_BACKOFF_MS.length - 1)];
        reinitStreak++;
        android.util.Log.w(LOG_TAG, "reinit do adaptador #" + reinitCount + " (falha real; proximo so apos "
                + REINIT_COOLDOWN_MS / 1000 + " s)");
        session.init();
        lastInitAt = clock.nowMs();
        nextReinitAt = lastInitAt + Math.max(REINIT_COOLDOWN_MS, wait);   // cooldown conta do FIM do init
        ElmSession.Reply r = session.send("ATDPN");
        android.util.Log.i(LOG_TAG, "ATDPN apos reinit #" + reinitCount + ": " + r.status + " " + r.lines);
    }

    private boolean reinitAllowed(long nowElapsed) {
        return nextReinitAt == SignalBank.NEVER || nowElapsed >= nextReinitAt;
    }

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
            if (gateBlocked()) return last;
            List<String> okPids = new ArrayList<>();
            Map<String, String> failed = new LinkedHashMap<>();
            String status = "ok", detail = null;
            int dataCount = 0, attempts = 0;
            try {
                ensureReady();
                if (!replay) discoverIfNeeded();
                long passStart = clock.nowMs();
                int extrasDone = 0, timeoutsInRow = 0;
                for (int pid : scheduler.nextPass(passStart)) {
                    boolean fast = scheduler.isFast(pid);
                    if (!replay && !fast && extrasDone >= 1 && clock.nowMs() - passStart >= ObdScheduler.PASS_BUDGET_MS)
                        break;                   // orçamento estourado: o resto continua devido e vai primeiro na próxima
                    if (!fast) extrasDone++;
                    String key = ObdGuard.cmdFor(pid);
                    String sig = Obd2Decoder.signalId(pid);
                    SignalBank.Level lv = scheduler.levelOf(pid);
                    scheduler.attempted(pid);
                    attempts++;
                    ElmSession.Reply reply;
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
                        failed.put(key, "TIMEOUT");
                        detail = ex.getMessage();
                        scheduler.onTimeout(pid);
                        if (sig != null) bank.miss(sig, lv, clock.nowMs(), SignalBank.Q_TIMEOUT, SignalBank.Origin.OBD);
                        // Um PID lento isolado não derruba a passada (campo 2026-12-01). Dois seguidos = link/ECU sem resposta.
                        if (++timeoutsInRow < 2) continue;
                        status = "no_response";
                        break;
                    }
                    timeoutsInRow = 0;
                    long tr = clock.nowMs();       // carimbo = instante da RESPOSTA, não do disparo da passada
                    Obd2Decoder.Value v = ElmSession.decodeReply(reply);
                    if (v != null) {
                        bank.valid(v.signal, v.value, lv, tr, SignalBank.Origin.OBD);
                        scheduler.onData(pid, tr);
                        lastDataAt = tr;
                        okPids.add(key);
                        dataCount++;
                        publish(false);
                        continue;
                    }
                    failed.put(key, reply.status);
                    if (sig != null) bank.miss(sig, lv, tr, "NO DATA".equals(reply.status) ? SignalBank.Q_NO_DATA : SignalBank.Q_ERROR,
                            SignalBank.Origin.OBD);
                    scheduler.onNoData(pid, tr, ecuAlive(tr));
                    if (reply.status.equals("UNABLE TO CONNECT")) {
                        status = "no_ecu";
                        break; // barramento sem ECU: não insistir
                    }
                }
                logMuted();
            } catch (ObdException.Timeout ex) { // init sem resposta
                status = "no_response";
                detail = ex.getMessage();
                ready = false;
                firstWritePending = false;
                stuckStreak = 0;                 // a escrita passou: não é vaga presa
                onConnFailure();
            } catch (ObdException.Transport ex) {
                status = "transport_error";
                detail = onTransportFailure(ex.getMessage());
                ready = false;
                transport.close();
                onConnFailure();
            }
            if (dataCount > 0) connFailures = 0;
            if (status.equals("ok") && !failed.isEmpty()) status = dataCount == 0 ? "no_data" : "partial";
            if (!replay && ready) {
                try {
                    afterPass(status, dataCount, attempts);
                } catch (ObdException.Timeout ex) {
                    // extras/diagnóstico nunca derrubam o status do conjunto básico
                } catch (ObdException.Blocked ex) {      // defesa em profundidade: a guarda recusou; nunca derruba o polling
                    transport.setExtendedDiag(false);
                    ExtendedDiag.clearLatest();
                } catch (ObdException.Transport ex) {
                    status = "transport_error";
                    detail = onTransportFailure(ex.getMessage());
                    ready = false;
                    transport.close();
                    onConnFailure();
                }
            }
            Collections.sort(okPids);
            lastInfo = new ObdInfo(transport.describe(), status, detail, session.adapterId(), okPids, failed,
                    new ArrayList<>(session.initWarnings()));
            logTransition(status, detail);
            publish(true);
            return last;
        }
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
        } else if (attempts > 0) {
            // NO DATA em tudo ou UNABLE TO CONNECT: ECU/ELM mudo. Campo 2026-12-05: no_ecu não contava e o ELM ficou
            // 2,5 min em UNABLE TO CONNECT com o motor ligado; o primeiro ATZ trouxe os dados na hora.
            if (status.equals("no_data") || status.equals("no_ecu")) noDataPasses++;
            else if (status.equals("no_response")) timeoutPasses++;       // timeouts seguidos: link/ELM travado
        }
        if (noDataPasses >= NO_DATA_PASSES_BEFORE_REINIT && reinitAllowed(now)) {
            reinitAdapter(now);                                           // sem fechar o socket
        } else if (timeoutPasses >= TIMEOUT_PASSES_BEFORE_REINIT && reinitAllowed(now)) {
            timeoutPasses = 0;
            nextReinitAt = now + REINIT_COOLDOWN_MS;
            ready = false;                                                // reabre e reinicializa na próxima passada
            return;
        }
        SignalBank.Sig mon = bank.get("monitor_status");
        boolean hasCodes = false;
        if (mon != null && mon.value != null && mon.state(now) != SignalBank.State.UNAVAILABLE) {
            hasCodes = Obd2Decoder.dtcCount(mon.value.intValue()) > 0;
            if (!hasCodes) dtcCodes = new ArrayList<>();
        }
        if (hasCodes && (lastDtcAt == SignalBank.NEVER || now - lastDtcAt >= DTC_EVERY_MS)) {
            lastDtcAt = now;
            ElmSession.Reply r = session.send(ObdGuard.READ_DTC);
            List<String> codes = Obd2Decoder.parseDtcs(r.lines);
            dtcCodes = codes;
            if (ext != null) ext.recordStored(codes, passWall, transport.isSimulated());   // histórico: só com a chave ligada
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
                ElmSession.Reply r = session.send(ObdGuard.cmdFor(base));
                if (!"DATA".equals(r.status)) break;
                StringBuilder all = new StringBuilder();
                for (String ln : r.lines) all.append(' ').append(ln);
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
        if (d != null) s.dtcCodes = new ArrayList<>(d);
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
