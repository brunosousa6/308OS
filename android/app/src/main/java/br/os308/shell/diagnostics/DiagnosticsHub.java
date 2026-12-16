package br.os308.shell.diagnostics;

/**
 * Dono único do blackbox em memória (ring + gravador de incidentes + barramento assíncrono). Criado por quem tem o ciclo de vida
 * ({@code MainActivity.onCreate}, idempotente) e encerrado só quando a Activity termina de vez. Os demais pontos usam
 * {@link #peek()}: sem hub (testes JVM, processo sem Activity) todos os publicadores viram no-op, sem thread nem alocação.
 * RAM limitada: ring de {@link #RING_BYTES}; nada vai a disco nem à rede aqui.
 */
public final class DiagnosticsHub {
    public static final int RING_BYTES = 1024 * 1024;
    public static final long RING_MAX_AGE_MS = 5 * 60 * 1000L;
    public static final long BEFORE_MS = 30_000L, AFTER_MS = 10_000L;

    private static DiagnosticsHub instance;

    private final BlackBoxRing ring;
    private final IncidentRecorder recorder;
    private final BlackBoxBus bus;

    DiagnosticsHub(boolean startWorker) {
        final BlackBoxRing.Clock clock = new BlackBoxRing.Clock() {
            @Override public long monoMs() { return System.nanoTime() / 1000000L; }
        };
        ring = new BlackBoxRing(RING_BYTES, RING_MAX_AGE_MS, clock);
        recorder = new IncidentRecorder(ring, BEFORE_MS, AFTER_MS, null);
        bus = new BlackBoxBus(ring, recorder, clock, new BlackBoxBus.WallClock() {
            @Override public long wallMs() { return System.currentTimeMillis(); }
        }, BlackBoxBus.DEFAULT_CAPACITY, startWorker);
    }

    /** Cria se ainda não existe (idempotente). */
    public static synchronized DiagnosticsHub create() {
        if (instance == null) instance = new DiagnosticsHub(true);
        return instance;
    }

    /** O hub vivo ou null (publicadores devem tratar null como "desligado"). */
    public static synchronized DiagnosticsHub peek() { return instance; }

    /** Encerra o worker e descarta o hub; um {@link #create()} posterior cria outro. */
    public static synchronized void shutdown() {
        if (instance == null) return;
        // flush só depois que o worker morreu (sem corrida ring/recorder); se não morreu em 200 ms, não drena na thread do chamador
        if (instance.bus.stopAndJoin(200)) { try { instance.bus.flush(); } catch (RuntimeException ignored) { } }
        instance = null;
        refs = 0;
    }

    private static int refs;

    /** Dono de ciclo de vida (Activity): cada onCreate adquire; onDestroy libera e só encerra com o último dono saindo e isFinishing. */
    public static synchronized DiagnosticsHub acquire() { refs++; return create(); }

    public static synchronized void release(boolean finishing) {
        if (refs > 0) refs--;
        if (refs == 0 && finishing) shutdown();
    }

    public BlackBoxBus bus() { return bus; }
    public BlackBoxRing ring() { return ring; }
    public IncidentRecorder recorder() { return recorder; }

    // atalhos null-safe (publicadores não conhecem o hub)
    public static void publish(String source, String type, String payload) {
        DiagnosticsHub h = peek();
        if (h != null) h.bus.publish(source, type, payload);
    }

    public static void trigger(IncidentTrigger t, String source, String payload) {
        DiagnosticsHub h = peek();
        if (h != null) h.bus.trigger(t, source, payload);
    }

    public static void setReversing(boolean reversing) {
        DiagnosticsHub h = peek();
        if (h != null) h.bus.setReversing(reversing);
    }
}
