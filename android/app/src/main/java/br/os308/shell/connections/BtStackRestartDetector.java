package br.os308.shell.connections;

/**
 * Detecta reinício da pilha BT (gocsdk) vista pelo OBD e acelera a reconexão com backoff curto.
 * Java puro; o ambiente Android entra por {@link Env}. Sinais (docs/research/BT_HFP_RESTART_20261216.md):
 * (a) socket OBD caiu com o adaptador ON e o SPP voltou a aceitar em até {@link #QUICK_RETURN_MS};
 * (b) PID do processo gocsdk mudou (/proc, sem root; -1 = ilegível = sinal ignorado).
 * Dono único da reconexão: o laço do Obd2VehicleProvider; aqui só se sugere a espera. Thread de coleta + leitores (getters voláteis).
 */
public final class BtStackRestartDetector {
    public static final String EVENT = "BT_STACK_RESTART";
    public static final long QUICK_RETURN_MS = 3000;
    public static final long[] FAST_BACKOFF_MS = {500, 1000, 2000, 4000, 8000};

    public interface Env {
        long nowMs();
        boolean btOn();            // adaptador ligado
        boolean userDisabledBt();  // desligado pelo usuário/sistema de propósito
        int gocPid();              // PID do gocsdk ou -1 se ilegível
        long lastObdDataAgeMs();   // idade do último dado OBD, -1 se nunca
    }

    public interface Sink { void publish(String type, String payload); }

    private final Env env;
    private final Sink sink;
    private int knownPid = -1;
    private long lostAt = -1;
    private int pidAtLoss = -1;
    private boolean recovering;
    private int attempt;
    private String reason = "";
    private volatile long lastRecoveryMs = -1;
    private volatile long totalRecoveryMs;
    private volatile int recoveries;
    private volatile int detections;

    public BtStackRestartDetector(Env env, Sink sink) { this.env = env; this.sink = sink; }

    /** Chamado quando o transporte OBD cai (IOException). */
    public synchronized void onTransportLost() {
        long now = env.nowMs();
        if (!env.btOn() || env.userDisabledBt()) { resetForBtOff(); return; }   // BT desligado de propósito: nunca é reinício da pilha
        if (lostAt < 0) { lostAt = now; pidAtLoss = knownPidOrRead(); }
        checkPid();
    }

    /** Chamado antes de cada espera de reconexão (detecta troca de PID mesmo sem conexão). */
    public synchronized void poll() {
        if (!env.btOn() || env.userDisabledBt()) { resetForBtOff(); return; }
        checkPid();
    }

    /** Conexão SPP voltou a ser aceita. */
    public synchronized void onConnected() {
        if (!env.btOn() || env.userDisabledBt()) { resetForBtOff(); return; }
        if (lostAt < 0 || recovering) return;
        long dt = env.nowMs() - lostAt;
        if (!checkPid() && dt <= QUICK_RETURN_MS) detect("spp_voltou_em_" + dt + "ms");
    }

    /** Primeiro dado OBD útil após a queda: fecha a medição. */
    public synchronized void onObdData() {
        if (!env.btOn() || env.userDisabledBt()) { resetForBtOff(); return; }
        if (lostAt < 0) return;
        if (recovering) {
            long dt = env.nowMs() - lostAt;
            lastRecoveryMs = dt; totalRecoveryMs += dt; recoveries++;
        }
        reset();
    }

    /** Espera sugerida (ms) para a próxima tentativa, ou -1 se não há recuperação rápida em curso. */
    public synchronized long nextBackoffMs() {
        if (!recovering) return -1;
        long w = FAST_BACKOFF_MS[Math.min(attempt, FAST_BACKOFF_MS.length - 1)];
        attempt++;
        return w;
    }

    public synchronized boolean isRecovering() { return recovering; }
    public long lastRecoveryMs() { return lastRecoveryMs; }
    public long avgRecoveryMs() { return recoveries == 0 ? -1 : totalRecoveryMs / recoveries; }
    public int recoveryCount() { return recoveries; }
    public int detectionCount() { return detections; }

    private int knownPidOrRead() {
        int p = env.gocPid();
        if (knownPid <= 0 && p > 0) knownPid = p;   // preserva a geração anterior para comparar com o PID novo
        return knownPid;
    }

    private boolean checkPid() {
        int p = env.gocPid();
        if (p <= 0) return false;
        int base = pidAtLoss > 0 ? pidAtLoss : knownPid;
        if (base > 0 && p != base) {
            if (lostAt < 0) { lostAt = env.nowMs(); pidAtLoss = base; }
            knownPid = p;
            if (!recovering) { detect("pid_gocsdk_" + base + "->" + p); return true; }
            return false;
        }
        knownPid = p;
        return false;
    }

    private void detect(String why) {
        recovering = true; attempt = 0; reason = why; detections++;
        long age = env.lastObdDataAgeMs();
        sink.publish(EVENT, "{\"wall_ms\":" + System.currentTimeMillis() + ",\"motivo\":\"" + why
                + "\",\"sem_obd_ms\":" + (age >= 0 ? age : env.nowMs() - lostAt) + "}");
    }

    private void reset() { lostAt = -1; pidAtLoss = -1; recovering = false; attempt = 0; reason = ""; }
    private void resetForBtOff() { reset(); knownPid = -1; }   // ao religar, a geração atual vira a nova base sem evento retroativo

    // ---- adaptador Android fino ----

    /** Env real: BluetoothAdapter + /proc (cmdline legível por todos na API 25; falha = -1). */
    public static Env androidEnv(final android.bluetooth.BluetoothAdapter adapter, final long[] lastDataAtHolder) {
        return new Env() {
            @Override public long nowMs() { return android.os.SystemClock.elapsedRealtime(); }
            @Override public boolean btOn() {
                try { return adapter != null && adapter.isEnabled(); }
                catch (RuntimeException ignored) { return false; }   // sem sinal do adaptador: backoff normal, nunca derruba o laço OBD
            }
            @Override public boolean userDisabledBt() {
                try { return adapter != null && adapter.getState() == android.bluetooth.BluetoothAdapter.STATE_TURNING_OFF; }
                catch (RuntimeException ignored) { return false; }
            }
            @Override public int gocPid() { return scanGocPid(); }
            @Override public long lastObdDataAgeMs() { long t = lastDataAtHolder == null ? -1 : lastDataAtHolder[0]; return t < 0 ? -1 : nowMs() - t; }
        };
    }

    static int scanGocPid() {
        int best = -1;
        try {
            java.io.File[] dirs = new java.io.File("/proc").listFiles();
            if (dirs == null) return -1;
            for (java.io.File d : dirs) {
                String n = d.getName();
                if (n.isEmpty() || !Character.isDigit(n.charAt(0))) continue;
                java.io.File c = new java.io.File(d, "cmdline");
                if (!c.canRead()) continue;
                try (java.io.FileInputStream in = new java.io.FileInputStream(c)) {
                    byte[] b = new byte[64];
                    int k = in.read(b);
                    if (k > 0 && new String(b, 0, k, "ISO-8859-1").contains("gocsdk")) {
                        // pai (supervisor) e filho casam; o maior PID é estável e muda quando o filho renasce
                        best = Math.max(best, Integer.parseInt(n));
                    }
                } catch (java.io.IOException | NumberFormatException ignored) { }
            }
        } catch (RuntimeException ignored) { }
        return best;
    }

    /** Sink real: BlackBoxBus (fonte "obd"). */
    public static Sink busSink(final br.os308.shell.diagnostics.BlackBoxBus bus) {
        return new Sink() { @Override public void publish(String type, String payload) { if (bus != null) bus.publish("obd", type, payload); } };
    }

    /** Resolve o hub no momento do evento: o provedor pode ser criado antes do DiagnosticsHub. */
    public static Sink hubSink() {
        return new Sink() {
            @Override public void publish(String type, String payload) {
                br.os308.shell.diagnostics.DiagnosticsHub.publish("obd", type, payload);
            }
        };
    }
}
