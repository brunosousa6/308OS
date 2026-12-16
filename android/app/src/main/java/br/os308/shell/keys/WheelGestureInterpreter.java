package br.os308.shell.keys;

import br.os308.shell.keys.WheelEvent.LogicalKey;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * Agrupa eventos normalizados por tecla. O broadcast NWD é interpretado pela cadência das
 * entregas. LONG e MULTI aguardam homologação física (WH-22).
 */
public final class WheelGestureInterpreter {
    public static final long GROUP_WINDOW_MS = 450;
    private static final long MAX_HOLD_GAP_SPREAD_MS = 60;
    private static final long MAX_HOLD_AVERAGE_MS = 220;

    public enum Type { SHORT, DOUBLE, MULTI, LONG, NATIVE_PASSTHROUGH }

    public static final class Gesture {
        public final Type type;
        public final WheelEvent firstEvent;
        public final long lastEventMs;
        public final int eventCount;

        private Gesture(Type type, WheelEvent firstEvent, long lastEventMs, int eventCount) {
            this.type = type;
            this.firstEvent = firstEvent;
            this.lastEventMs = lastEventMs;
            this.eventCount = eventCount;
        }
    }

    private static final class Group {
        final WheelEvent first;
        long lastMs;
        long minGapMs = Long.MAX_VALUE;
        long maxGapMs;
        int count = 1;

        Group(WheelEvent first) {
            this.first = first;
            lastMs = first.tMs;
        }

        void add(long eventMs, long gapMs) {
            minGapMs = Math.min(minGapMs, gapMs);
            maxGapMs = Math.max(maxGapMs, gapMs);
            lastMs = eventMs;
            count++;
        }

        Gesture finish() {
            Type type;
            if (count == 1) type = Type.SHORT;
            else if (count == 2) type = Type.DOUBLE;
            else if (count >= WheelGesturePolicy.HOLD_RUN_MIN
                    && maxGapMs <= WheelGesturePolicy.HOLD_CADENCE_MS
                    && maxGapMs - minGapMs <= MAX_HOLD_GAP_SPREAD_MS
                    && lastMs - first.tMs <= MAX_HOLD_AVERAGE_MS * (count - 1)) {
                type = Type.LONG;
            } else {
                type = Type.MULTI;
            }
            return new Gesture(type, first, lastMs, count);
        }
    }

    private final LongSupplier clock;
    private final EnumMap<LogicalKey, Group> pending = new EnumMap<>(LogicalKey.class);

    /** O relógio monotônico deve usar a mesma base de tempo dos eventos. */
    public WheelGestureInterpreter(LongSupplier clock) {
        this.clock = Objects.requireNonNull(clock);
    }

    /** Devolve os grupos vencidos na chegada e, quando aplicável, o passthrough imediato. */
    public synchronized List<Gesture> onEvent(WheelEvent event) {
        List<Gesture> ready = flush(event.tMs);
        if (isNativeKey(event.logicalKey)) {
            ready.add(new Gesture(Type.NATIVE_PASSTHROUGH, event, event.tMs, 1));
        } else if (event.phase != WheelEvent.Phase.UP) {
            Group group = pending.get(event.logicalKey);
            if (group == null) {
                pending.put(event.logicalKey, new Group(event));
            } else {
                long gapMs = event.tMs - group.lastMs;
                if (gapMs > WheelGesturePolicy.DUP_MS) group.add(event.tMs, gapMs);
            }
        }
        return ready;
    }

    /** Fecha os grupos com 450 ms de silêncio desde o último evento aceito. */
    public synchronized List<Gesture> flush(long nowMs) {
        List<Gesture> ready = new ArrayList<>();
        Iterator<Group> groups = pending.values().iterator();
        while (groups.hasNext()) {
            Group group = groups.next();
            if (nowMs - group.lastMs >= GROUP_WINDOW_MS) {
                ready.add(group.finish());
                groups.remove();
            }
        }
        ready.sort((left, right) -> Long.compare(left.lastEventMs, right.lastEventMs));
        return ready;
    }

    public List<Gesture> flush() {
        return flush(clock.getAsLong());
    }

    static boolean isNativeKey(LogicalKey key) {
        return key.kind == WheelGesturePolicy.Kind.VOLUME || key.kind == WheelGesturePolicy.Kind.CALL;
    }
}
