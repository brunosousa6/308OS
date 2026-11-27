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

import br.os308.shell.core.Prefs;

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

    private final ElmTransport transport;
    private final ElmSession session;
    private final Object lock = new Object();
    private final AtomicBoolean polling = new AtomicBoolean(false);
    private ExecutorService executor;
    private boolean ready;
    private volatile VehicleSnapshot last;
    private volatile ObdInfo lastInfo;

    /** Sem adaptador configurado: UNAVAILABLE, nenhuma E/S. */
    public Obd2VehicleProvider() { this(null); }

    public Obd2VehicleProvider(ElmTransport transport) { this(transport, 2000, 2); }

    public Obd2VehicleProvider(ElmTransport transport, long timeoutMs, int retries) {
        this.transport = transport;
        this.session = transport == null ? null : new ElmSession(transport, timeoutMs, retries, 5000);
    }

    /**
     * Cria o provedor com TCP SOMENTE se a preferência explícita estiver ligada e houver host; caso contrário
     * devolve o provedor sem transporte. Não conecta (a conexão só ocorre na primeira coleta, em thread de fundo).
     */
    public static Obd2VehicleProvider fromConfig(boolean tcpEnabled, String host, int port) {
        if (!tcpEnabled || host == null || host.trim().isEmpty()) return new Obd2VehicleProvider();
        int p = port >= 1 && port <= 65535 ? port : TcpTransport.DEFAULT_PORT;
        return new Obd2VehicleProvider(new TcpTransport(host.trim(), p));
    }

    /** Chaves: obd_tcp_enabled (padrão false), obd_tcp_host, obd_tcp_port. Sem UI nesta fase. */
    public static Obd2VehicleProvider fromPrefs(Prefs prefs) {
        return fromConfig(prefs.getBool("obd_tcp_enabled", false), prefs.getString("obd_tcp_host", ""),
                prefs.getInt("obd_tcp_port", TcpTransport.DEFAULT_PORT));
    }

    @Override public String id() { return "obd2"; }

    @Override public String description() {
        if (transport == null) return "OBD-II (ELM327) — sem adaptador configurado";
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

    public void close() {
        ExecutorService ex;
        synchronized (this) { ex = executor; executor = null; }
        if (ex != null) ex.shutdownNow();
        if (transport != null) transport.close(); // sem lock: aborta leitura bloqueada
        synchronized (lock) { ready = false; }
    }

    private void ensureReady() {
        if (ready) return;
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
            try {
                ensureReady();
                for (int pid : ObdGuard.POLL_PIDS) {
                    String key = ObdGuard.cmdFor(pid);
                    ElmSession.Reply reply;
                    try {
                        reply = session.send(key);
                    } catch (ObdException.Timeout ex) {
                        failed.put(key, "TIMEOUT");
                        status = "no_response";
                        detail = ex.getMessage();
                        ready = false; // reinicializa no próximo ciclo
                        break;
                    }
                    Obd2Decoder.Value v = ElmSession.decodeReply(reply);
                    if (v != null) {
                        values.put(v.signal, v.value);
                        okPids.add(key);
                        continue;
                    }
                    failed.put(key, reply.status);
                    if (reply.status.equals("UNABLE TO CONNECT")) {
                        status = "no_ecu";
                        break; // barramento sem ECU: não insistir
                    }
                }
            } catch (ObdException.Timeout ex) { // init sem resposta
                status = "no_response";
                detail = ex.getMessage();
                ready = false;
            } catch (ObdException.Transport ex) {
                status = "transport_error";
                detail = ex.getMessage();
                ready = false;
                transport.close();
            }
            if (status.equals("ok") && !failed.isEmpty()) status = values.isEmpty() ? "no_data" : "partial";

            VehicleSnapshot s = new VehicleSnapshot();
            s.timestampMs = nowMs;
            s.simulated = transport.isSimulated();
            s.source = s.simulated ? SOURCE_REPLAY : SOURCE_REAL;
            apply(s, values);
            Alerts.evaluate(s);
            Collections.sort(okPids);
            lastInfo = new ObdInfo(transport.describe(), status, detail, session.adapterId(), okPids, failed,
                    new ArrayList<>(session.initWarnings()));
            last = s;
            return s;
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
    }
}
