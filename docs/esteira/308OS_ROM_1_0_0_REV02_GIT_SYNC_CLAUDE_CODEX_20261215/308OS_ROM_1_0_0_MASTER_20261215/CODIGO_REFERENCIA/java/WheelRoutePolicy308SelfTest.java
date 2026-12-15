public final class WheelRoutePolicy308SelfTest {
    private static int tests;
    private static void ok(boolean b, String m) { tests++; if (!b) throw new AssertionError(m); }
    private static WheelRoutePolicy308.State state(WheelRoutePolicy308.Source source, boolean oem) {
        return new WheelRoutePolicy308.State(source, false, false, true, false, oem, true);
    }
    public static void main(String[] ignored) {
        using();
        System.out.println("WheelRoutePolicy308: PASS " + tests + " assertions");
    }
    private static void using() {
        WheelRoutePolicy308.GestureGate g = new WheelRoutePolicy308.GestureGate();
        ok(g.accept(WheelRoutePolicy308.Action.NEXT, "NWD", null, 1000), "first event");
        ok(g.accept(WheelRoutePolicy308.Action.NEXT, "NWD", null, 1180), "two genuine presses 180ms apart");
        ok(!g.accept(WheelRoutePolicy308.Action.NEXT, "ANDROID_KEY", null, 1230), "cross path echo");
        ok(g.accept(WheelRoutePolicy308.Action.NEXT, "NWD", "physical-2", 1310), "new physical ID");
        ok(!g.accept(WheelRoutePolicy308.Action.NEXT, "NWD", "physical-2", 1318), "same physical ID");
        ok(g.suppressed() == 2, "suppression count");
        ok(g.accept(WheelRoutePolicy308.Action.NEXT, "NWD", "physical-3", 100), "new clock epoch");
        ok(!g.accept(WheelRoutePolicy308.Action.NEXT, "NWD", "physical-3", 105), "epoch identity");
        ok(g.accept(WheelRoutePolicy308.Action.NEXT, "NWD", null, 185), "two presses within 100ms same origin");
        ok(WheelRoutePolicy308.decide(WheelRoutePolicy308.Action.NEXT,
           state(WheelRoutePolicy308.Source.FM,false)).owner == WheelRoutePolicy308.Owner.NWD,"FM stays NWD");
        ok(WheelRoutePolicy308.decide(WheelRoutePolicy308.Action.NEXT,
           state(WheelRoutePolicy308.Source.BT_NATIVE,false)).owner == WheelRoutePolicy308.Owner.NWD,"BT stays NWD");
        ok(WheelRoutePolicy308.decide(WheelRoutePolicy308.Action.NEXT,
           state(WheelRoutePolicy308.Source.AA,false)).owner == WheelRoutePolicy308.Owner.ANDROID_AUTO,"AA once");
        ok(WheelRoutePolicy308.decide(WheelRoutePolicy308.Action.NEXT,
           state(WheelRoutePolicy308.Source.AA,true)).owner == WheelRoutePolicy308.Owner.NWD,"prevent double AVRCP");
        ok(WheelRoutePolicy308.decide(WheelRoutePolicy308.Action.MUTE,
           state(WheelRoutePolicy308.Source.AA,false)).owner == WheelRoutePolicy308.Owner.NWD,"mute NWD");
        ok(WheelRoutePolicy308.decide(WheelRoutePolicy308.Action.NEXT,
           new WheelRoutePolicy308.State(WheelRoutePolicy308.Source.AA,true,false,true,false,false,false))
            .owner == WheelRoutePolicy308.Owner.NONE,"call blocks media");
        ok(WheelRoutePolicy308.decide(WheelRoutePolicy308.Action.NEXT,
           new WheelRoutePolicy308.State(WheelRoutePolicy308.Source.AA,false,true,true,false,false,false))
            .owner == WheelRoutePolicy308.Owner.NONE,"reverse blocks media");
        ok(WheelRoutePolicy308.decide(WheelRoutePolicy308.Action.NEXT,
           state(WheelRoutePolicy308.Source.UNKNOWN,false)).owner == WheelRoutePolicy308.Owner.NONE,"unknown source");
        ok(WheelRoutePolicy308.decide(WheelRoutePolicy308.Action.PLAY_PAUSE,
           state(WheelRoutePolicy308.Source.LOCAL,false)).owner == WheelRoutePolicy308.Owner.LOCAL_MEDIA,"local session");
    }
}
