package br.os308.shell.keys;

import br.os308.shell.keys.WheelEvent.LogicalKey;
import br.os308.shell.keys.WheelEvent.Role;
import br.os308.shell.keys.WheelGestureInterpreter.Gesture;
import br.os308.shell.keys.WheelGestureInterpreter.Type;
import br.os308.shell.media.MediaCommand;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.function.LongSupplier;

/** Decide o único destino de cada gesto. O chamador executa somente as ações da decisão. */
public final class WheelRouteCoordinator {
    public static final int HISTORY_LIMIT = 64;

    public enum Destination { NATIVE_PASSTHROUGH, AA, LOCAL, NONE }

    public interface WheelActionResolver {
        /** Devolve o ID da ação, ou null para um gesto sem vínculo. */
        String resolve(LogicalKey key, Gesture g, Role role);
    }

    public interface Listener {
        void onDecision(Decision decision);
    }

    public static final class Decision {
        public final WheelEvent.Source origem;
        public final LogicalKey logicalKey;
        public final Gesture gesto;
        public final Destination destino;
        public final long latenciaMs;
        public final String motivoDescarte;
        public final String actionId;
        public final int actionCount;

        private Decision(Gesture gesto, Destination destino, long latenciaMs,
                         String motivoDescarte, String actionId) {
            this.origem = gesto.firstEvent.source;
            this.logicalKey = gesto.firstEvent.logicalKey;
            this.gesto = gesto;
            this.destino = destino;
            this.latenciaMs = latenciaMs;
            this.motivoDescarte = motivoDescarte;
            this.actionId = actionId;
            this.actionCount = actionId == null ? 0 : gesto.type == Type.DOUBLE ? 2 : 1;
        }
    }

    private static final WheelActionResolver DEFAULT_RESOLVER = (key, gesture, role) -> {
        if (gesture.type != Type.SHORT && gesture.type != Type.DOUBLE) return null;
        switch (key) {
            case NEXT: return MediaCommand.Action.NEXT.name();
            case PREVIOUS: return MediaCommand.Action.PREVIOUS.name();
            case PLAY_PAUSE: return MediaCommand.Action.PLAY_PAUSE.name();
            case PLAY: return MediaCommand.Action.PLAY.name();
            case PAUSE: return MediaCommand.Action.PAUSE.name();
            default: return null;
        }
    };

    private final LongSupplier clock;
    private final WheelActionResolver resolver;
    private final Listener listener;
    private final Deque<Decision> history = new ArrayDeque<>(HISTORY_LIMIT);

    public WheelRouteCoordinator(LongSupplier clock, Listener listener) {
        this(clock, DEFAULT_RESOLVER, listener);
    }

    public WheelRouteCoordinator(LongSupplier clock, WheelActionResolver resolver, Listener listener) {
        this.clock = Objects.requireNonNull(clock);
        this.resolver = Objects.requireNonNull(resolver);
        this.listener = listener;
    }

    /**
     * Recebe o estado no momento do roteamento. Passthrough deixa a entrega com o nativo,
     * sem gerar ação do Shell. A latência usa o primeiro evento e a mesma base do relógio.
     */
    public synchronized Decision route(Gesture gesture, Role role, boolean inCall,
                                       boolean reversing, boolean nativeA2dpConnected) {
        Decision decision = decide(gesture, role, inCall, reversing, nativeA2dpConnected);
        if (history.size() == HISTORY_LIMIT) history.removeFirst();
        history.addLast(decision);
        if (listener != null) {
            try {
                listener.onDecision(decision);
            } catch (RuntimeException ignored) {
                // Uma falha do diagnóstico preserva a decisão de roteamento.
            }
        }
        return decision;
    }

    /** Cópia das decisões, da mais antiga à mais recente. */
    public synchronized List<Decision> recentDecisions() {
        return new ArrayList<>(history);
    }

    private Decision decide(Gesture gesture, Role role, boolean inCall,
                            boolean reversing, boolean nativeA2dpConnected) {
        LogicalKey key = gesture.firstEvent.logicalKey;
        long latencyMs = Math.max(0L, clock.getAsLong() - gesture.firstEvent.tMs);
        if (WheelGestureInterpreter.isNativeKey(key)) {
            return new Decision(gesture, Destination.NATIVE_PASSTHROUGH, latencyMs, null, null);
        }
        if (inCall || role == Role.CALL) return passthrough(gesture, latencyMs, "CALL_PRIORITY");
        if (reversing) return passthrough(gesture, latencyMs, "REVERSE_PRIORITY");
        if (role == Role.FM || role == Role.BT_NATIVE) {
            return passthrough(gesture, latencyMs, "NATIVE_MEDIA_OWNER");
        }
        if (role != Role.AA && role != Role.LOCAL) {
            return new Decision(gesture, Destination.NONE, latencyMs, "UNKNOWN_ROLE", null);
        }
        // vc53: o A2DP nativo envia AVRCP para avanço e retorno mesmo só conectado.
        if (role == Role.AA && nativeA2dpConnected && (key == LogicalKey.NEXT || key == LogicalKey.PREVIOUS)) {
            return passthrough(gesture, latencyMs, "NATIVE_A2DP_TRACK_OWNER");
        }
        String action = resolver.resolve(key, gesture, role);
        if (action == null || action.isEmpty() || "NONE".equals(action)) {
            return new Decision(gesture, Destination.NONE, latencyMs, "NO_BINDING", null);
        }
        Destination destination = role == Role.AA ? Destination.AA : Destination.LOCAL;
        return new Decision(gesture, destination, latencyMs, null, action);
    }

    private static Decision passthrough(Gesture gesture, long latencyMs, String reason) {
        return new Decision(gesture, Destination.NATIVE_PASSTHROUGH, latencyMs, reason, null);
    }
}
