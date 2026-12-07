package br.os308.shell.lab;

import java.util.function.LongSupplier;

/**
 * PoC A6b (SOMENTE TESTE; sem classe em src/main, sem Binder/transact/UART). Lógica do trio de consulta TripInfo (0x33/0x34/0x35).
 * Única operação que gera tráfego: {@link #requestTrio(Ctx)}, que reserva 3 vagas do orçamento global de uma vez. Relógio injetado.
 */
public final class TripQueryController {
    public enum State { IDLE, AWAITING, BACKOFF, DISABLED }
    public enum Tri { TRUE, FALSE, UNKNOWN }
    public enum Result { ACCEPTED, REFUSED_BUDGET, REFUSED_BUSY, REFUSED_BACKOFF, REFUSED_DISABLED, REFUSED_UNKNOWN_CONTEXT,
        REFUSED_CALL_OR_REVERSE, REFUSED_ACC_OFF, REFUSED_NO_READER, REFUSED_SIMULATED, REFUSED_FLAG_OFF, TRANSPORT_FAILED }
    public enum FrameResult { IGNORED, ASSOCIATED, AMBIGUOUS, COMPLETE }

    /** Instantâneo do contexto do veículo. */
    public static final class Ctx {
        public final Tri acc, call, reverse;
        public final boolean readerActive, simulated, buildFlagOn;

        public Ctx(Tri acc, Tri call, Tri reverse, boolean readerActive, boolean simulated, boolean buildFlagOn) {
            this.acc = acc; this.call = call; this.reverse = reverse;
            this.readerActive = readerActive; this.simulated = simulated; this.buildFlagOn = buildFlagOn;
        }
    }

    public interface Transport { boolean enqueue(byte[] frame); }

    public static final long WINDOW_MS = 1_000;
    public static final int MAX_FAILURES = 3;

    private final Transport transport;
    private final LongSupplier monoMs;
    private final TripQueryBudget budget;
    private State state = State.IDLE;
    private long windowStart, backoffUntil;
    private int failures, ambiguous;
    private boolean got33, got35;

    public TripQueryController(Transport transport, LongSupplier monoMs, TripQueryBudget budget) {
        this.transport = transport; this.monoMs = monoMs; this.budget = budget;
    }

    static long backoffMsFor(int consecutiveFailures) {
        return consecutiveFailures <= 1 ? 10_000 : consecutiveFailures == 2 ? 30_000 : 60_000;
    }

    public synchronized State state() { tick(); return state; }
    public synchronized int failures() { return failures; }
    public synchronized int ambiguousCount() { return ambiguous; }

    public synchronized void userReenable() {
        if (state == State.DISABLED) { state = State.IDLE; failures = 0; }
    }

    /** Avalia timeout da janela e fim de backoff (sem agendador: chamado pelas operações e por quem consulta o estado). */
    private void tick() {
        long now = monoMs.getAsLong();
        if (state == State.AWAITING && (now < windowStart || now - windowStart >= WINDOW_MS)) fail(now);
        if (state == State.BACKOFF && now >= backoffUntil) state = State.IDLE;
    }

    private void fail(long now) {
        failures++;
        got33 = got35 = false;
        if (failures >= MAX_FAILURES) { state = State.DISABLED; return; }
        state = State.BACKOFF;
        backoffUntil = now + backoffMsFor(failures);
    }

    public synchronized Result requestTrio(Ctx c) {
        tick();
        if (c == null || !c.buildFlagOn) return Result.REFUSED_FLAG_OFF;
        if (c.simulated) return Result.REFUSED_SIMULATED;
        if (state == State.DISABLED) return Result.REFUSED_DISABLED;
        if (c.acc == Tri.UNKNOWN || c.call == Tri.UNKNOWN || c.reverse == Tri.UNKNOWN) return Result.REFUSED_UNKNOWN_CONTEXT;
        if (c.call == Tri.TRUE || c.reverse == Tri.TRUE) return Result.REFUSED_CALL_OR_REVERSE;
        if (c.acc == Tri.FALSE) return Result.REFUSED_ACC_OFF;
        if (!c.readerActive) return Result.REFUSED_NO_READER;
        if (state == State.AWAITING) return Result.REFUSED_BUSY;
        if (state == State.BACKOFF) return Result.REFUSED_BACKOFF;
        long now = monoMs.getAsLong();
        if (!budget.tryReserve(now, TripQueryKind.values().length)) return Result.REFUSED_BUDGET;
        got33 = got35 = false;
        for (TripQueryKind k : TripQueryKind.values()) {
            if (!transport.enqueue(TripFrameCodec.entry(k))) { fail(now); return Result.TRANSPORT_FAILED; }
        }
        state = State.AWAITING;
        windowStart = now;
        return Result.ACCEPTED;
    }

    /** Quadro recebido (do leitor). 0x34 dentro da janela é AMBIGUO: registrado, nunca confirma. */
    public synchronized FrameResult onFrame(TripQueryKind kind, boolean checksumOk) {
        tick();
        if (state != State.AWAITING || kind == null || !checksumOk) return FrameResult.IGNORED;
        if (kind == TripQueryKind.TRIP_A) { ambiguous++; return FrameResult.AMBIGUOUS; }
        if (kind == TripQueryKind.TRIP_INSTANT) got33 = true; else got35 = true;
        if (got33 && got35) { state = State.IDLE; failures = 0; got33 = got35 = false; return FrameResult.COMPLETE; }
        return FrameResult.ASSOCIATED;
    }
}
