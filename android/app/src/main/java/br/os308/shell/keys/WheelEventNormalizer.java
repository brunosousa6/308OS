package br.os308.shell.keys;

import android.view.KeyEvent;

import java.util.EnumMap;
import java.util.Objects;
import java.util.UUID;

import br.os308.shell.keys.WheelEvent.LogicalKey;
import br.os308.shell.keys.WheelEvent.Phase;
import br.os308.shell.keys.WheelEvent.Provenance;
import br.os308.shell.keys.WheelEvent.Role;
import br.os308.shell.keys.WheelEvent.Source;

/** Normaliza entregas com horário monotônico na mesma base de tempo. */
public final class WheelEventNormalizer {
    public enum DropReason { DUP_CROSS_ROUTE, UNMAPPED_KEY }

    public static final class Result {
        public final WheelEvent event;
        public final DropReason dropReason;

        private Result(WheelEvent event, DropReason dropReason) {
            this.event = event;
            this.dropReason = dropReason;
        }
    }

    private final SteeringKeyMap steeringMap;
    private final String sessionId = UUID.randomUUID().toString();
    private final EnumMap<LogicalKey, WheelEvent> lastByKey = new EnumMap<>(LogicalKey.class);
    private final long[] drops = new long[DropReason.values().length];
    private long seq;

    public WheelEventNormalizer(SteeringKeyMap steeringMap) {
        this.steeringMap = Objects.requireNonNull(steeringMap);
    }

    public Result fromNwd(int rawCode, Integer keyType, long tMs, Provenance provenance, Role role) {
        SteeringKeyMap.Mapping mapping = steeringMap.lookup(rawCode, keyType);
        LogicalKey key = mapping == null ? null : LogicalKey.valueOf(mapping.click.name());
        return normalize(Source.NWD_BROADCAST, WheelGesturePolicy.Source.NWD_BROADCAST,
                rawCode, keyType, key, tMs, provenance, role, Phase.UNKNOWN);
    }

    public Result fromAndroid(int keyCode, long tMs, Provenance provenance, Role role, Phase phase) {
        return normalize(Source.ANDROID_KEYEVENT, WheelGesturePolicy.Source.ANDROID_KEYEVENT,
                keyCode, null, androidKey(keyCode), tMs, provenance, role, phase);
    }

    /** O evento tipado do motor usa códigos Android e informa a origem de captura. */
    public Result fromAa(int keyCode, Integer keyType, long tMs, WheelGesturePolicy.Source captureSource,
                         Provenance provenance, Phase phase) {
        return normalize(Source.AA_ENGINE, captureSource, keyCode, keyType, androidKey(keyCode),
                tMs, provenance, Role.AA, phase);
    }

    public synchronized long droppedCount(DropReason reason) {
        return drops[reason.ordinal()];
    }

    private synchronized Result normalize(Source source, WheelGesturePolicy.Source captureSource,
                                          int rawCode, Integer keyType, LogicalKey key, long tMs,
                                          Provenance provenance, Role role, Phase phase) {
        Objects.requireNonNull(captureSource);
        Objects.requireNonNull(provenance);
        Objects.requireNonNull(role);
        Objects.requireNonNull(phase);
        if (tMs < 0) throw new IllegalArgumentException("Horário monotônico negativo");
        if (captureSource == WheelGesturePolicy.Source.SIMULATED && provenance == Provenance.FIELD) {
            throw new IllegalArgumentException("Origem simulada com proveniência de campo");
        }
        if (key == null) return drop(DropReason.UNMAPPED_KEY);

        WheelEvent previous = lastByKey.get(key);
        if (previous != null && previous.source != source
                && tMs >= previous.tMs && tMs - previous.tMs <= WheelGesturePolicy.DUP_MS) {
            return drop(DropReason.DUP_CROSS_ROUTE);
        }
        long eventSeq = ++seq;
        WheelEvent event = new WheelEvent(source, rawCode, key, tMs, eventSeq,
                sessionId + "-" + eventSeq, captureSource, keyType, provenance, role, phase);
        lastByKey.put(key, event);
        return new Result(event, null);
    }

    private Result drop(DropReason reason) {
        drops[reason.ordinal()]++;
        return new Result(null, reason);
    }

    private static LogicalKey androidKey(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_MEDIA_NEXT: return LogicalKey.NEXT;
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS: return LogicalKey.PREVIOUS;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: return LogicalKey.PLAY_PAUSE;
            case KeyEvent.KEYCODE_MEDIA_PLAY: return LogicalKey.PLAY;
            case KeyEvent.KEYCODE_MEDIA_PAUSE: return LogicalKey.PAUSE;
            case KeyEvent.KEYCODE_CALL: return LogicalKey.CALL;
            case KeyEvent.KEYCODE_ENDCALL: return LogicalKey.ENDCALL;
            case KeyEvent.KEYCODE_VOLUME_UP: return LogicalKey.VOLUME_UP;
            case KeyEvent.KEYCODE_VOLUME_DOWN: return LogicalKey.VOLUME_DOWN;
            case KeyEvent.KEYCODE_MUTE:
            case KeyEvent.KEYCODE_VOLUME_MUTE: return LogicalKey.MUTE;
            default: return null;
        }
    }
}
