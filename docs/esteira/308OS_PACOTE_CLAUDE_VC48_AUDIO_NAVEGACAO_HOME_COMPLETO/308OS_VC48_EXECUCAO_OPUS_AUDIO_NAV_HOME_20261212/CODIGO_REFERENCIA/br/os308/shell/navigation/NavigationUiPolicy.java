package br.os308.shell.navigation;

/**
 * REFERENCE ONLY: pure-Java model for a light navigation arrow above the car.
 * No GPS, radar, Waze audio interception, or Android UI dependencies.
 * Maneuver must come from verified typed AA navigation events, NOT string parsing.
 */
public final class NavigationUiPolicy {
    public enum Source { ANDROID_AUTO, NATIVE_LOCAL, NONE }
    public enum Status { ROUTE_ACTIVE, ROUTE_ENDED, SESSION_LOST, UNKNOWN }
    public enum Maneuver {
        STRAIGHT, LEFT, RIGHT, SLIGHT_LEFT, SLIGHT_RIGHT, ROUNDABOUT,
        UTURN, EXIT_LEFT, EXIT_RIGHT, UNKNOWN
    }
    public enum Visibility { HIDDEN, GUIDANCE, ACTIVE_WITHOUT_TURN }
    public static final long MAX_NAV_AGE_MS = 60_000L;
    public static final class Snapshot {
        public final Source source;
        public final Status status;
        public final Maneuver maneuver;
        public final int distanceMeters;
        public final String road;
        public final long receivedElapsedMs;
        public final long sessionGeneration;
        public final boolean simulated;
        public Snapshot(Source source, Status status, Maneuver maneuver, int distanceMeters,
                        String road, long receivedElapsedMs, long sessionGeneration, boolean simulated) {
            this.source = source == null ? Source.NONE : source;
            this.status = status == null ? Status.UNKNOWN : status;
            this.maneuver = maneuver == null ? Maneuver.UNKNOWN : maneuver;
            this.distanceMeters = distanceMeters;
            this.road = road == null ? "" : road;
            this.receivedElapsedMs = receivedElapsedMs;
            this.sessionGeneration = sessionGeneration;
            this.simulated = simulated;
        }
    }
    public static final class UiState {
        public final Visibility visibility;
        public final Maneuver arrow;
        public final String distanceText;
        public final String roadText;
        public final boolean simulated;
        // Radar events have no verified source in the AA callback. Do not synthesize them.
        public final boolean hasVerifiedRadarEvent;
        private UiState(Visibility vis, Maneuver arrow, String dist, String road, boolean sim) {
            this.visibility = vis; this.arrow = arrow; this.distanceText = dist;
            this.roadText = road; this.simulated = sim; this.hasVerifiedRadarEvent = false;
        }
        public boolean showArrow() { return visibility == Visibility.GUIDANCE && arrow != Maneuver.UNKNOWN; }
    }
    private NavigationUiPolicy() { }
    private static UiState hidden() { return new UiState(Visibility.HIDDEN, Maneuver.UNKNOWN, "", "", false); }

    /**
     * caller must pass the generation of the LIVE bound AA process; prevents stale callback reuse.
     * A route could be active with UNKNOWN maneuver, which is not permission to guess a direction.
     */
    public static UiState render(Snapshot s, long nowElapsedMs, long currentGeneration,
                                 boolean sessionLive, boolean reverseActive, boolean callActive) {
        if (s == null || !sessionLive || reverseActive || callActive) return hidden();
        if (s.sessionGeneration != currentGeneration || s.status != Status.ROUTE_ACTIVE) return hidden();
        long age = nowElapsedMs - s.receivedElapsedMs;
        if (age < 0 || age > MAX_NAV_AGE_MS) return hidden();
        String dist = s.distanceMeters < 0 || s.distanceMeters > 100_000 ? "" : meters(s.distanceMeters);
        String road = s.road;
        if (road.length() > 90) road = road.substring(0, 87) + "...";
        if (s.maneuver == Maneuver.UNKNOWN)
            return new UiState(Visibility.ACTIVE_WITHOUT_TURN, Maneuver.UNKNOWN, dist, road, s.simulated);
        return new UiState(Visibility.GUIDANCE, s.maneuver, dist, road, s.simulated);
    }
    private static String meters(int value) {
        if (value == 0) return "agora";
        if (value < 1_000) return value + " m";
        int tenth = (value + 50) / 100;
        return (tenth / 10) + "," + (tenth % 10) + " km";
    }
}
