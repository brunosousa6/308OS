package br.os308.shell.projection;

/**
 * Backend SIMULADO e determinístico (nenhum receptor, nenhum telefone, nenhum USB): só exercita a máquina de estados
 * da UI. connect() → CONNECTING → (após connectDelayMs, via tick) CONNECTED, ou FAILED se failFirst na 1ª tentativa.
 * simulateDrop() → DISCONNECTED; connect() de novo = retorno. A UI mostra a faixa SIMULADO.
 */
public final class SimulatedProjection extends BaseProjection {
    public static final String ID = "simulated";
    private final long connectDelayMs;
    private boolean failNext;
    private long connectAt = -1;
    private int attempts;

    public SimulatedProjection(long connectDelayMs, boolean failFirstAttempt) {
        super(State.IDLE, "SIMULADO — nenhuma projeção real; toque em Conectar.");
        this.connectDelayMs = connectDelayMs;
        this.failNext = failFirstAttempt;
    }

    public SimulatedProjection() { this(2000, false); }

    @Override public String id() { return ID; }
    @Override public String label() { return "Simulado"; }
    @Override public boolean simulated() { return true; }

    @Override
    public synchronized void connect() {
        State s = state();
        if (s == State.CONNECTING || s == State.CONNECTED) return;
        attempts++;
        connectAt = -1;
        set(State.CONNECTING, "SIMULADO — conectando (tentativa " + attempts + ")...");
    }

    @Override
    public synchronized void tick(long nowMs) {
        if (state() != State.CONNECTING) return;
        if (connectAt < 0) connectAt = nowMs + connectDelayMs;     // o relógio começa no 1º tick após connect()
        if (nowMs < connectAt) return;
        connectAt = -1;
        if (failNext) {
            failNext = false;
            set(State.FAILED, "SIMULADO — falha simulada ao conectar. Toque em Conectar para tentar de novo.");
        } else {
            set(State.CONNECTED, "SIMULADO — conectado (sem vídeo: é só um estado de teste).");
        }
    }

    /** Simula queda do telefone/cabo. */
    public synchronized void simulateDrop() {
        if (state() == State.CONNECTED || state() == State.CONNECTING) set(State.DISCONNECTED, "SIMULADO — conexão perdida.");
    }

    @Override
    public synchronized void disconnect() {
        if (state() == State.CONNECTED || state() == State.CONNECTING) set(State.DISCONNECTED, "SIMULADO — desconectado pelo usuário.");
    }
}
