package br.os308.shell.keys;

/** Evento normalizado de uma tecla, com origem de entrega e origem do contrato. */
public final class WheelEvent {
    public enum Source { NWD_BROADCAST, ANDROID_KEYEVENT, AA_ENGINE }
    public enum Provenance { FIELD, SYNTHETIC, REPLAY, UNKNOWN }
    public enum Role { AA, FM, BT_NATIVE, LOCAL, CALL, UNKNOWN }
    public enum Phase { UNKNOWN, DOWN, UP, LONG }

    public enum LogicalKey {
        NEXT(WheelGesturePolicy.Kind.TRACK), PREVIOUS(WheelGesturePolicy.Kind.TRACK),
        PLAY_PAUSE(WheelGesturePolicy.Kind.TRACK), PLAY(WheelGesturePolicy.Kind.TRACK),
        PAUSE(WheelGesturePolicy.Kind.TRACK),
        CALL(WheelGesturePolicy.Kind.CALL), ENDCALL(WheelGesturePolicy.Kind.CALL),
        VOLUME_UP(WheelGesturePolicy.Kind.VOLUME), VOLUME_DOWN(WheelGesturePolicy.Kind.VOLUME),
        MUTE(WheelGesturePolicy.Kind.VOLUME);

        public final WheelGesturePolicy.Kind kind;

        LogicalKey(WheelGesturePolicy.Kind kind) {
            this.kind = kind;
        }
    }

    public final Source source;
    public final int rawCode;
    public final LogicalKey logicalKey;
    public final WheelGesturePolicy.Kind kind;
    public final long tMs;
    public final long seq;
    public final String routeId;
    public final String eventId;
    public final WheelGesturePolicy.Source schemaSource;
    public final Integer keyType;
    public final Provenance provenance;
    public final Role role;
    public final Phase phase;

    WheelEvent(Source source, int rawCode, LogicalKey key, long tMs, long seq, String eventId,
               WheelGesturePolicy.Source schemaSource, Integer keyType, Provenance provenance,
               Role role, Phase phase) {
        this.source = source;
        this.rawCode = rawCode;
        this.logicalKey = key;
        this.kind = key.kind;
        this.tMs = tMs;
        this.seq = seq;
        this.routeId = source.name();
        this.eventId = eventId;
        this.schemaSource = schemaSource;
        this.keyType = keyType;
        this.provenance = provenance;
        this.role = role;
        this.phase = schemaSource == WheelGesturePolicy.Source.NWD_BROADCAST ? Phase.UNKNOWN : phase;
    }

    /** Projeção para wheel_event.schema.json. O eventId é gerado pelo normalizador. */
    public String toJson() {
        return "{\"schema\":1,\"eventId\":\"" + eventId + "\",\"monoMs\":" + tMs
                + ",\"source\":\"" + schemaSource.name() + "\",\"keyCode\":" + rawCode
                + ",\"keyType\":" + keyType + ",\"provenance\":\"" + provenance.name()
                + "\",\"role\":\"" + role.name() + "\",\"phase\":\"" + phase.name() + "\"}";
    }
}
