package br.os308.shell.tests;

import br.os308.shell.media.NativeAudioBootPolicy;
import br.os308.shell.navigation.NavigationUiPolicy;

/** Smoke for REFERENCE CODE, not substitute for Android/JUnit tests. */
public final class PolicySmokeTest {
    private static int checks;
    private static void ok(boolean condition, String why) {
        checks++;
        if (!condition) throw new AssertionError(why);
    }
    private static NativeAudioBootPolicy.Input audio(boolean enabled, boolean confirmed,
                                                      long elapsed, int stable, Boolean reverse,
                                                      Boolean call, boolean alreadyAttempted, boolean owner) {
        return new NativeAudioBootPolicy.Input(enabled, true, confirmed, true, true,
                alreadyAttempted, false, owner, elapsed, 1, 1, reverse, call, true, stable);
    }
    private static void audioTests() {
        ok(!NativeAudioBootPolicy.evaluate(audio(false, true, 30_000, 3, false, false, false, true)).maySend(), "off");
        ok(!NativeAudioBootPolicy.evaluate(audio(true, false, 30_000, 3, false, false, false, true)).maySend(), "not confirmed");
        ok(!NativeAudioBootPolicy.evaluate(audio(true, true, 4_000, 3, false, false, false, true)).maySend(), "too early");
        ok(!NativeAudioBootPolicy.evaluate(audio(true, true, 30_000, 2, false, false, false, true)).maySend(), "not stable");
        ok(!NativeAudioBootPolicy.evaluate(audio(true, true, 30_000, 3, null, false, false, true)).maySend(), "reverse unknown");
        ok(!NativeAudioBootPolicy.evaluate(audio(true, true, 30_000, 3, true, false, false, true)).maySend(), "reverse active");
        ok(!NativeAudioBootPolicy.evaluate(audio(true, true, 30_000, 3, false, null, false, true)).maySend(), "call unknown");
        ok(!NativeAudioBootPolicy.evaluate(audio(true, true, 30_000, 3, false, true, false, true)).maySend(), "call active");
        ok(!NativeAudioBootPolicy.evaluate(audio(true, true, 30_000, 3, false, false, true, true)).maySend(), "already");
        ok(!NativeAudioBootPolicy.evaluate(audio(true, true, 30_000, 3, false, false, false, false)).maySend(), "not owner");
        ok(NativeAudioBootPolicy.evaluate(audio(true, true, 30_000, 3, false, false, false, true)).maySend(), "ready");
    }
    private static NavigationUiPolicy.Snapshot nav(NavigationUiPolicy.Maneuver m, long at, long generation) {
        return new NavigationUiPolicy.Snapshot(NavigationUiPolicy.Source.ANDROID_AUTO,
                NavigationUiPolicy.Status.ROUTE_ACTIVE, m, 320, "Rua Exemplo", at, generation, false);
    }
    private static void navigationTests() {
        NavigationUiPolicy.UiState left = NavigationUiPolicy.render(nav(NavigationUiPolicy.Maneuver.LEFT, 1_000, 8),
                2_000, 8, true, false, false);
        ok(left.showArrow() && left.arrow == NavigationUiPolicy.Maneuver.LEFT, "left");
        ok("320 m".equals(left.distanceText), "distance");
        ok(!left.hasVerifiedRadarEvent, "no radar data");
        ok(!NavigationUiPolicy.render(nav(NavigationUiPolicy.Maneuver.RIGHT, 1_000, 7), 2_000, 8, true, false, false).showArrow(), "old bind");
        ok(!NavigationUiPolicy.render(nav(NavigationUiPolicy.Maneuver.RIGHT, 1_000, 8), 80_000, 8, true, false, false).showArrow(), "stale");
        ok(!NavigationUiPolicy.render(nav(NavigationUiPolicy.Maneuver.RIGHT, 1_000, 8), 2_000, 8, false, false, false).showArrow(), "no session");
        ok(!NavigationUiPolicy.render(nav(NavigationUiPolicy.Maneuver.RIGHT, 1_000, 8), 2_000, 8, true, true, false).showArrow(), "reverse");
        ok(!NavigationUiPolicy.render(nav(NavigationUiPolicy.Maneuver.RIGHT, 1_000, 8), 2_000, 8, true, false, true).showArrow(), "call");
        ok(!NavigationUiPolicy.render(nav(NavigationUiPolicy.Maneuver.UNKNOWN, 1_000, 8), 2_000, 8, true, false, false).showArrow(), "unknown");
        ok(NavigationUiPolicy.render(nav(NavigationUiPolicy.Maneuver.UNKNOWN, 1_000, 8), 2_000, 8, true, false, false).visibility ==
                NavigationUiPolicy.Visibility.ACTIVE_WITHOUT_TURN, "unknown text state");
    }
    public static void main(String[] args) {
        audioTests();
        navigationTests();
        System.out.println("REF POLICY SMOKE: " + checks + " checks passed; no Android/hardware tested");
    }
}
