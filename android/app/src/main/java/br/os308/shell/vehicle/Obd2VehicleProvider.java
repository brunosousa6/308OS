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
 * {@link #read} nunca bloqueia: devolve o último snapshot e dispara a coleta em thread de fundo.
 * Estado de verificação: fórmulas e guarda confirmadas; qualquer comportamento em hardware NÃO VERIFICADO.
 */
public final class Obd2VehicleProvider implements VehicleProvider {
    public static final String SOURCE_REAL = "obd2_elm327";
    public static final String SOURCE_REPLAY = "obd2_elm327_replay";

    /** Detalhes da última coleta (equivalente ao bloco "obd" do snapshot Python). */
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

    private final ElmTransport transport;
    private final String unavailableReason;
    private final ElmSession session;
    private final Object lock = new Object();
    private final AtomicBoolean polling = new AtomicBoolean(false);
    private ExecutorService executor;
    private boolean ready;
    private volatile VehicleSnapshot last;
    private volatile ObdInfo lastInfo;
    /** Extras (só adaptador real): PIDs suportados descobertos, plano de rodízio, últimos valores e DTC. */
    private boolean discoveryDone;
    private final ObdPollPlan plan = new ObdPollPlan(null);
    private java.util.Set<Integer> lastMuted = java.util.Collections.emptySet();
    private final Map<String, Float> extra = new LinkedHashMap<>();
    private final Map<String, Long> extraAt = new LinkedHashMap<>();
    /**
     * Validade de um extra (PID do rodízio lento é lido a cada N ciclos, então é maior que {@link #HOLD_MS}); acima disso
     * o valor some em vez de voltar em todo snapshot com timestamp novo.
     */
    public static final long EXTRA_HOLD_MS = 30_000;
    private List<String> dtcCodes;
    private long lastDtcMs = Long.MIN_VALUE / 2;
    static final long DTC_EVERY_MS = 60_000;
    /** Diagnóstico ampliado (experimental, chave desligada por padrão); null = recurso ausente (comportamento original). */
    private ExtendedDiag ext;
    public void attachExtendedDiag(ExtendedDiag e) { ext = e; }

    /** Sem adaptador configurado: UNAVAILABLE, nenhuma E/S. */
    public Obd2VehicleProvider() { this(null); }

    public Obd2VehicleProvider(ElmTransport transport) { this(transport, 2000, 2); }

    public Obd2VehicleProvider(ElmTransport transport, long timeoutMs, int retries) {
        this(transport, timeoutMs, retries, null);
    }

    private Obd2VehicleProvider(ElmTransport transport, long timeoutMs, int retries, String reason) {
        this.transport = transport;
        this.unavailableReason = reason;
        this.session = transport == null ? null : new ElmSession(transport, timeoutMs, retries, 5000);
        if (session != null && !transport.isSimulated()) {
            session.setTracer(new ElmSession.Tracer() {
                @Override public void trace(String cmd, String st, long ms, String raw) {
                    android.util.Log.d(RAW_TAG, cmd + " " + st + " " + ms + "ms '" + raw + "'");
                }
            });
        }
    }

    /**
     * Em campo (2026-12-01) a ECU alterna DATA/NO DATA no mesmo PID entre ciclos, e a tela piscava "—". Um valor lido
     * há até HOLD_MS continua valendo; mais velho que isso some (nunca congela um valor antigo).
     */
    public static final long HOLD_MS = 10_000;
    private final Map<String, Float> coreLast = new LinkedHashMap<>();
    private final Map<String, Long> coreAt = new LinkedHashMap<>();

    /** Remove extras vencidos (ou "do futuro" se o relógio voltou) e limpa tudo numa reconexão/queda do enlace. */
    private void expireExtra(long nowMs) {
        java.util.Iterator<Map.Entry<String, Long>> it = extraAt.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Long> e = it.next();
            long age = nowMs - e.getValue();
            if (age < 0 || age > EXTRA_HOLD_MS) { extra.remove(e.getKey()); it.remove(); }
        }
    }

    private void clearExtras() { extra.clear(); extraAt.clear(); }

    private void holdRecent(Map<String, Float> values, long nowMs, Map<String, Long> staleAt) {
        for (Map.Entry<String, Float> e : values.entrySet()) {
            coreLast.put(e.getKey(), e.getValue());
            coreAt.put(e.getKey(), nowMs);
        }
        for (Map.Entry<String, Float> e : coreLast.entrySet()) {
            String k = e.getKey();
            if (values.containsKey(k)) continue;
            Long at = coreAt.get(k);
            if (at != null && nowMs - at >= 0 && nowMs - at <= HOLD_MS) {
                values.put(k, e.getValue());
                if (nowMs - at > BoardModel.SNAPSHOT_MAX_AGE_MS) staleAt.put(k, at);   // segurado: não é leitura atual
            }
        }
    }

    public static final String RAW_TAG = "308os.obdraw";
    /**
     * Ciclos seguidos com timeout antes de reinicializar o ELM (ATZ). Em campo (2026-12-01), reinicializar a cada
     * timeout coincidia com a queda do link SPP ~4 s depois; um PID lento isolado não justifica reset.
     */
    public static final int TIMEOUT_CYCLES_BEFORE_REINIT = 3;
    private int timeoutCycles;

    /**
     * Campo 2026-12-04 (ELM327 clone, PSA): após cada init o adaptador responde 2-3 PIDs e depois só NO DATA. Se já
     * houve dado nesta conexão e N ciclos completos seguidos vierem sem nenhum valor, refaz o init do adaptador
     * (ATZ..ATSP0) SEM fechar o socket, com backoff 0/2/5/10 s entre reinits sem dado, e lê ATDPN (só do adaptador).
     */
    public static final int NO_DATA_CYCLES_BEFORE_REINIT = 2;
    static final long[] REINIT_BACKOFF_MS = {0, 2000, 5000, 10000};
    private boolean hadData;
    private int noDataCycles, reinitStreak, reinitCount;
    private long nextReinitAtMs;

    public int reinitCount() { return reinitCount; }

    private void reinitAdapter(long nowMs) {
        noDataCycles = 0;
        reinitCount++;
        long wait = REINIT_BACKOFF_MS[Math.min(reinitStreak, REINIT_BACKOFF_MS.length - 1)];
        reinitStreak++;
        nextReinitAtMs = nowMs + REINIT_BACKOFF_MS[Math.min(reinitStreak, REINIT_BACKOFF_MS.length - 1)];
        android.util.Log.w(LOG_TAG, "reinit do adaptador #" + reinitCount + " (sem dado ha " + NO_DATA_CYCLES_BEFORE_REINIT
                + " ciclos; espera " + wait + " ms)");
        session.init();
        ElmSession.Reply r = session.send("ATDPN");
        android.util.Log.i(LOG_TAG, "ATDPN apos reinit #" + reinitCount + ": " + r.status + " " + r.lines);
    }

    /** Conta um ciclo com timeout; só pede reinicialização (ready=false) depois de N seguidos. */
    private void onTimeoutCycle() {
        if (++timeoutCycles >= TIMEOUT_CYCLES_BEFORE_REINIT) {
            timeoutCycles = 0;
            ready = false;
        }
    }

    /** Sem transporte, com o motivo exibido na descrição (ex.: nenhum adaptador Bluetooth escolhido). Nenhuma E/S. */
    public static Obd2VehicleProvider unavailable(String reason) {
        return new Obd2VehicleProvider(null, 2000, 2, reason);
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

    /** Não bloqueia: dispara coleta em thread de fundo (se não houver uma em curso) e devolve o último snapshot. */
    @Override public VehicleSnapshot read(final long nowMs) {
        if (transport == null) return null;
        if (released) return last;               // liberado (antes de reinstalar): não reconecta até resume()
        if (polling.compareAndSet(false, true)) {
            try {
                executor().execute(new Runnable() {
                    @Override public void run() {
                        try {
                            VehicleSnapshot done = snapshot(nowMs);
                            // Carimbo = FIM da coleta (o ciclo leva ~5 s; com o carimbo do disparo o snapshot nascia "velho"
                            // para a regra de validade e o OBD nunca entrava na fusão com a CAN). Só adaptador real.
                            if (done != null && !transport.isSimulated()) done.timestampMs = Math.max(nowMs, System.currentTimeMillis());
                        } finally { polling.set(false); }
                    }
                });
            } catch (RuntimeException ex) { // executor encerrado (close)
                polling.set(false);
            }
        }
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

    public void close() {
        ExecutorService ex;
        synchronized (this) { ex = executor; executor = null; }
        if (ex != null) ex.shutdownNow();
        if (transport != null) transport.close(); // sem lock: aborta leitura bloqueada
        synchronized (lock) { ready = false; }
    }

    private void ensureReady() {
        if (ready) return;
        hadData = false; noDataCycles = 0; reinitStreak = 0; nextReinitAtMs = 0;
        discoveryDone = false;                 // nova conexão: redescobre os PIDs suportados
        clearExtras();                         // extras da conexão anterior não valem na nova
        if (ext != null) ext.newConnection();
        transport.open();
        session.init();
        ready = true;
    }

    /**
     * Coleta síncrona (BLOQUEIA: nunca chamar na UI thread). Nunca lança por falha de transporte: o motivo vai em
     * {@link #lastInfo()}. Campos não lidos ficam null / gear "?" (não verificado). Sem transporte devolve null.
     */
    public VehicleSnapshot snapshot(long nowMs) {
        if (transport == null) return null;
        synchronized (lock) {
            Map<String, Float> values = new LinkedHashMap<>();
            List<String> okPids = new ArrayList<>();
            Map<String, String> failed = new LinkedHashMap<>();
            String status = "ok", detail = null;
            java.util.Set<Integer> answered = new java.util.HashSet<>(), missed = new java.util.HashSet<>();
            Map<String, Long> staleAt = new LinkedHashMap<>();
            try {
                ensureReady();
                int timeoutsInRow = 0;
                for (int pid : plan.coreForCycle()) {
                    String key = ObdGuard.cmdFor(pid);
                    ElmSession.Reply reply;
                    try {
                        reply = session.send(key);
                    } catch (ObdException.Timeout ex) {
                        failed.put(key, "TIMEOUT");
                        missed.add(pid);
                        detail = ex.getMessage();
                        // Um PID lento isolado não derruba o ciclo (campo 2026-12-01: 0104, o 1º do ciclo, deu TIMEOUT
                        // 84 vezes e abortava a leitura de todos os outros). Dois seguidos = link/ECU sem resposta.
                        if (++timeoutsInRow < 2) continue;
                        status = "no_response";
                        onTimeoutCycle(); // reinicializa só depois de N ciclos seguidos
                        break;
                    }
                    timeoutsInRow = 0;
                    Obd2Decoder.Value v = ElmSession.decodeReply(reply);
                    if (v != null) {
                        values.put(v.signal, v.value);
                        okPids.add(key);
                        answered.add(pid);
                        continue;
                    }
                    failed.put(key, reply.status);
                    missed.add(pid);
                    if (reply.status.equals("UNABLE TO CONNECT")) {
                        status = "no_ecu";
                        break; // barramento sem ECU: não insistir
                    }
                }
                plan.recordCore(answered, missed);
                java.util.Set<Integer> muted = plan.muted();
                if (!muted.equals(lastMuted)) {
                    lastMuted = muted;
                    android.util.Log.i(LOG_TAG, "PIDs básicos fora da consulta (nunca responderam; novo teste a cada "
                            + ObdPollPlan.REPROBE_CYCLES + " ciclos): " + muted);
                }
            } catch (ObdException.Timeout ex) { // init sem resposta
                status = "no_response";
                detail = ex.getMessage();
                ready = false;
            } catch (ObdException.Transport ex) {
                status = "transport_error";
                detail = ex.getMessage();
                ready = false;
                clearExtras();
                transport.close();
            }
            if (!values.isEmpty()) { timeoutCycles = 0; hadData = true; noDataCycles = 0; reinitStreak = 0; }
            if (status.equals("ok") && !failed.isEmpty()) status = values.isEmpty() ? "no_data" : "partial";
            // campo 2026-12-04: também sem dado algum nesta conexão (o adaptador às vezes nem chega a responder); backoff até 10 s
            // sem dado prévio, só NO DATA explícito (timeouts seguem a regra própria, TIMEOUT_CYCLES_BEFORE_REINIT)
            if (values.isEmpty() && ready && !transport.isSimulated()
                    && (status.equals("no_data") || (hadData && status.equals("no_response")))) {
                if (++noDataCycles >= NO_DATA_CYCLES_BEFORE_REINIT && nowMs >= nextReinitAtMs) {
                    try {
                        reinitAdapter(nowMs);
                    } catch (ObdException.Timeout ex) {
                        detail = ex.getMessage();
                    } catch (ObdException.Transport ex) {
                        status = "transport_error";
                        detail = ex.getMessage();
                        ready = false;
                        clearExtras();
                        transport.close();
                    }
                }
            }
            holdRecent(values, nowMs, staleAt);
            expireExtra(nowMs);
            if (!transport.isSimulated() && (status.equals("ok") || status.equals("partial"))) {
                try {
                    pollExtras(nowMs);
                } catch (ObdException.Timeout ex) {
                    onTimeoutCycle();                    // extras nunca derrubam o status do conjunto básico
                } catch (ObdException.Blocked ex) {      // defesa em profundidade: a guarda recusou; nunca derruba o polling
                    transport.setExtendedDiag(false);
                    ExtendedDiag.clearLatest();
                } catch (ObdException.Transport ex) {
                    status = "transport_error";
                    detail = ex.getMessage();
                    ready = false;
                    clearExtras();
                    transport.close();
                }
            }
            for (Map.Entry<String, Float> e : extra.entrySet()) {
                values.put(e.getKey(), e.getValue());
                Long at = extraAt.get(e.getKey());
                if (at != null && nowMs - at > BoardModel.SNAPSHOT_MAX_AGE_MS) staleAt.put(e.getKey(), at);
            }

            VehicleSnapshot s = new VehicleSnapshot();
            s.timestampMs = nowMs;
            s.simulated = transport.isSimulated();
            s.source = s.simulated ? SOURCE_REPLAY : SOURCE_REAL;
            apply(s, values);
            for (Map.Entry<String, Long> e : staleAt.entrySet()) {   // valores segurados: não "ao vivo" (HOLD_MS > 3 s)
                s.stale.add(e.getKey());
                s.readAtMs.put(e.getKey(), e.getValue());
            }
            if (dtcCodes != null) s.dtcCodes = new ArrayList<>(dtcCodes);
            Alerts.evaluate(s);
            Collections.sort(okPids);
            lastInfo = new ObdInfo(transport.describe(), status, detail, session.adapterId(), okPids, failed,
                    new ArrayList<>(session.initWarnings()));
            logTransition(status, detail);
            last = s;
            return s;
        }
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

    public static final String LOG_TAG = "308os.obd";

    /**
     * Só adaptador real: descobre os PIDs suportados (uma vez por conexão), lê os extras do ciclo e, se o status do
     * monitor indicar códigos, lê o modo 03 a cada {@link #DTC_EVERY_MS}. Tudo pela {@link ObdGuard} (somente leitura).
     */
    private void pollExtras(long nowMs) {
        if (!discoveryDone) {
            discoveryDone = true;
            java.util.Set<Integer> sup = new java.util.LinkedHashSet<>();
            for (int base : Obd2Decoder.SUPPORT_PIDS) {
                ElmSession.Reply r = session.send(ObdGuard.cmdFor(base));
                if (!"DATA".equals(r.status)) break;
                StringBuilder all = new StringBuilder();
                for (String ln : r.lines) all.append(' ').append(ln);
                java.util.Set<Integer> got = Obd2Decoder.supported(base, all.toString());
                sup.addAll(got);
                if (!got.contains(base + 0x20)) break;    // sem o próximo bloco
            }
            plan.setSupported(sup);                       // vazio = desconhecido; mantém o aprendizado de silêncio
        }
        for (int pid : plan.extrasForCycle()) {
            ElmSession.Reply r = session.send(ObdGuard.cmdFor(pid));
            Obd2Decoder.Value v = ElmSession.decodeReply(r);
            if (v != null) { extra.put(v.signal, v.value); extraAt.put(v.signal, nowMs); }
        }
        Float mon = extra.get("monitor_status");
        boolean hasCodes = mon != null && Obd2Decoder.dtcCount(mon.intValue()) > 0;
        if (mon != null && !hasCodes) dtcCodes = new ArrayList<>();
        if (hasCodes && nowMs - lastDtcMs >= DTC_EVERY_MS) {
            lastDtcMs = nowMs;
            ElmSession.Reply r = session.send(ObdGuard.READ_DTC);
            dtcCodes = Obd2Decoder.parseDtcs(r.lines);
            if (ext != null) ext.recordStored(dtcCodes, nowMs, transport.isSimulated());   // histórico: só com a chave ligada
        }
        if (ext != null) {
            boolean on = ext.enabled();
            transport.setExtendedDiag(on);          // a guarda só aceita 09/07/0A/ATDPN com a chave ligada
            if (on) ext.poll(session, nowMs, transport.isSimulated(), true, ExtendedDiag.MAX_CMDS_PER_STEP);
            else ExtendedDiag.clearLatest();
        }
    }

    private static void apply(VehicleSnapshot s, Map<String, Float> v) {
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
