/**
 * 308OS v1.0 — pure routing policy. Standalone Java 8 reference; not yet wired to Android.
 * A physical steering press must have exactly one final owner.
 */
public final class WheelRoutePolicy308 {
    public enum Source { AA, FM, BT_NATIVE, LOCAL, UNKNOWN }
    public enum Action { NEXT, PREVIOUS, PLAY_PAUSE, VOL_UP, VOL_DOWN, MUTE, PHONE, VOICE, MODE, OTHER }
    public enum Owner { ANDROID_AUTO, NWD, LOCAL_MEDIA, NONE }

    public static final class State {
        public final Source source;
        public final boolean inCall, reversing, aaConnected, aaSuspended;
        public final boolean nwdAlreadyHandlesAaMedia, localSessionReady;
        public State(Source source, boolean inCall, boolean reversing, boolean aaConnected,
                     boolean aaSuspended, boolean nwdAlreadyHandlesAaMedia, boolean localSessionReady) {
            this.source = source == null ? Source.UNKNOWN : source;
            this.inCall = inCall;
            this.reversing = reversing;
            this.aaConnected = aaConnected;
            this.aaSuspended = aaSuspended;
            this.nwdAlreadyHandlesAaMedia = nwdAlreadyHandlesAaMedia;
            this.localSessionReady = localSessionReady;
        }
    }

    public static final class Decision {
        public final Owner owner;
        public final String reason;
        public Decision(Owner owner, String reason) { this.owner = owner; this.reason = reason; }
    }

    private WheelRoutePolicy308() { }

    public static Decision decide(Action a, State s) {
        if (a == null || s == null) return new Decision(Owner.NONE, "missing_context");
        switch (a) {
            case VOL_UP: case VOL_DOWN: case MUTE: case PHONE:
                return new Decision(Owner.NWD, "oem_controls_volume_or_phone");
            case OTHER:
                return new Decision(Owner.NONE, "unmapped");
            default: break;
        }
        if (s.reversing) return new Decision(Owner.NONE, "reverse_priority");
        if (s.inCall) return new Decision(Owner.NONE, "phone_call_priority");
        if (a == Action.MODE) return new Decision(Owner.NWD, "source_change_owned_by_oem_until_proven");
        if (a == Action.VOICE) {
            return s.source == Source.AA && s.aaConnected && !s.aaSuspended
                    ? new Decision(Owner.ANDROID_AUTO, "aa_assistant")
                    : new Decision(Owner.NWD, "oem_voice_default");
        }
        switch (s.source) {
            case FM: case BT_NATIVE:
                return new Decision(Owner.NWD, "native_media_owner");
            case AA:
                if (!s.aaConnected || s.aaSuspended) return new Decision(Owner.NONE, "aa_unavailable");
                if (s.nwdAlreadyHandlesAaMedia) return new Decision(Owner.NWD, "avoid_double_avrcp");
                return new Decision(Owner.ANDROID_AUTO, "aa_owned_once");
            case LOCAL:
                return s.localSessionReady ? new Decision(Owner.LOCAL_MEDIA, "local_session_owner")
                        : new Decision(Owner.NONE, "local_session_absent");
            default:
                return new Decision(Owner.NONE, "source_unknown");
        }
    }

    /**
     * Fallback duplicate correlator. Events from the SAME source with no shared physical identity
     * are considered separate clicks, even if the user presses twice in 150/200ms.
     * A repeated explicit identity or a cross-source echo within 90ms is rejected.
     */
    public static final class GestureGate {
        private Action prevAction;
        private String prevOrigin, prevPhysicalId;
        private long prevMs = Long.MIN_VALUE;
        private int suppressed;
        public synchronized boolean accept(Action action, String origin, String physicalId, long monoMs) {
            if (action == null || origin == null || origin.isEmpty() || monoMs < 0) return false;
            if (prevMs != Long.MIN_VALUE && monoMs < prevMs) {
                reset(); // new monotonic epoch; do not compare two boots
            }
            boolean same = action == prevAction;
            boolean idMatch = physicalId != null && !physicalId.isEmpty()
                    && physicalId.equals(prevPhysicalId) && same;
            boolean crossSourceEcho = same && prevOrigin != null && !prevOrigin.equals(origin)
                    && prevMs != Long.MIN_VALUE && monoMs - prevMs <= 90;
            if (idMatch || crossSourceEcho) { suppressed++; return false; }
            prevAction = action;
            prevOrigin = origin;
            prevPhysicalId = physicalId;
            prevMs = monoMs;
            return true;
        }
        public synchronized int suppressed() { return suppressed; }
        public synchronized void reset() {
            prevAction = null; prevOrigin = null; prevPhysicalId = null; prevMs = Long.MIN_VALUE;
        }
    }
}
