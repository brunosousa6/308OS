public final class BlackBoxRing308SelfTest {
    private static int tests;
    private static void ok(boolean b, String why) { tests++; if (!b) throw new AssertionError(why); }
    public static void main(String[] ignored) {
        BlackBoxRing308 r = new BlackBoxRing308(300, 1000);
        ok(r.add(1, "{\"type\":\"BOOT\"}"), "first");
        ok(r.add(1000, "{\"type\":\"BT\"}"), "later");
        ok(r.size()==2, "within 1s");
        ok(r.add(1002, "{\"type\":\"CALL\"}"), "third");
        ok(r.size()==2, "age evicted old");
        for (int j=0;j<50;j++) r.add(1100+j, "{\"kind\":\"ping\",\"seq\":"+j+"}");
        ok(r.bytesUsed()<=300, "bytes bounded");
        ok(r.evicted()>0, "evictions counted");
        ok(!r.add(3000, "line\nnot valid"), "refuse newline JSONL injection");
        ok(r.dropped()==1, "rejected count");
        ok(r.add(10, "{\"type\":\"NEW_EPOCH\"}"), "clock reset accepted");
        ok(r.size()==1, "no mixed time epochs");
        ok(!r.add(-1, "{}"), "negative clock refused");
        ok(r.snapshot().get(0).jsonl.contains("NEW_EPOCH"), "snapshot immutable copy");
        System.out.println("BlackBoxRing308: PASS "+tests+" assertions");
    }
}
