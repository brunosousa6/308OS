package br.os308.shell.vehicle;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

public final class TripAResetCoordinator {
    public enum State {
        PREPARED, SENT, AWAITING_READBACK, CONFIRMED, FAILED, AMBIGUOUS, PENDING_NO_TRANSPORT
    }

    public static final class Context {
        public final Double speedKmh;
        public final boolean reverse, inCall, accFresh, real;
        public final double tripBKm, tripAKm;

        public Context(Double speedKmh, boolean reverse, boolean inCall, boolean accFresh,
                       double tripBKm, double tripAKm, boolean real) {
            this.speedKmh = speedKmh;
            this.reverse = reverse;
            this.inCall = inCall;
            this.accFresh = accFresh;
            this.tripBKm = tripBKm;
            this.tripAKm = tripAKm;
            this.real = real;
        }
    }

    public static final class Attempt {
        public final State state;
        public final Context before;

        public Attempt(State state, Context before) {
            this.state = state;
            this.before = before;
        }
    }

    /** Coordenadores que compartilham o store sincronizam as transicoes na mesma instancia. */
    public interface Store {
        Attempt get(String tripId);
        void put(String tripId, Attempt attempt);
    }

    public static final class InMemoryStore implements Store {
        private final Map<String, Attempt> attempts = new HashMap<>();

        @Override public synchronized Attempt get(String tripId) {
            return attempts.get(tripId);
        }

        @Override public synchronized void put(String tripId, Attempt attempt) {
            attempts.put(tripId, attempt);
        }
    }

    /** Transporte dedicado, injetado pelo chamador. False indica rejeicao do envio. */
    public interface Transport {
        boolean sendTripAReset();
    }

    private final Store store;
    private final Transport transport;
    private volatile boolean autoZeroEnabled;

    public TripAResetCoordinator() {
        this(new InMemoryStore(), null);
    }

    public TripAResetCoordinator(Store store, Transport transport) {
        this.store = Objects.requireNonNull(store);
        this.transport = transport;
    }

    public boolean isAutoZeroEnabled() {
        return autoZeroEnabled;
    }

    public void setAutoZeroEnabled(boolean enabled) {
        autoZeroEnabled = enabled;
    }

    /** Retorna null se a solicitacao for negada. O toggle serve ao chamador para iniciar o fluxo automatico. */
    public State request(String tripId, Context ctx) {
        if (tripId == null || tripId.trim().isEmpty() || ctx == null || ctx.speedKmh == null
                || ctx.speedKmh != 0 || ctx.reverse || ctx.inCall || !ctx.accFresh || !ctx.real) {
            return null;
        }
        synchronized (store) {
            if (store.get(tripId) != null) return null;
            if (transport == null) return record(tripId, ctx, State.PENDING_NO_TRANSPORT);
            record(tripId, ctx, State.PREPARED);
        }

        State sendResult;
        try {
            sendResult = transport.sendTripAReset() ? State.SENT : State.FAILED;
        } catch (RuntimeException uncertainSend) {
            sendResult = State.AMBIGUOUS;
        }
        synchronized (store) {
            record(tripId, ctx, sendResult);
            return sendResult == State.SENT
                    ? record(tripId, ctx, State.AWAITING_READBACK) : sendResult;
        }
    }

    public State confirm(String tripId, double novo0x34Km, double tripBDepois, boolean fresco) {
        synchronized (store) {
            Attempt attempt = store.get(tripId);
            if (attempt == null) return null;
            if (attempt.state != State.AWAITING_READBACK || !fresco) return attempt.state;
            double tripBAntes = attempt.before.tripBKm;
            if (tripBDepois < tripBAntes) return record(tripId, attempt.before, State.FAILED);
            if (tripBAntes >= 0 && !Double.isInfinite(tripBAntes) && tripBDepois == tripBAntes
                    && novo0x34Km >= 0 && novo0x34Km <= 1) {
                return record(tripId, attempt.before, State.CONFIRMED);
            }
            return record(tripId, attempt.before, State.AMBIGUOUS);
        }
    }

    private State record(String tripId, Context before, State state) {
        store.put(tripId, new Attempt(state, before));
        return state;
    }
}
