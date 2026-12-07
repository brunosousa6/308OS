package br.os308.shell.lab;

import static br.os308.shell.lab.TripQueryController.FrameResult;
import static br.os308.shell.lab.TripQueryController.Result;
import static br.os308.shell.lab.TripQueryController.State;
import static br.os308.shell.lab.TripQueryController.Tri;
import static org.junit.Assert.*;

import br.os308.shell.vehicle.NwdTxGuard;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import org.junit.Test;

/** PoC A6b (P2_15 §7): lógica pura do trio de consulta TripInfo. Nada disto existe em src/main nem toca Binder/UART. */
public class TripQueryPocTest {
    private long now = 100_000;
    private final FakeTripTransport tx = new FakeTripTransport();
    private final TripQueryBudget budget = new TripQueryBudget();
    private final TripQueryController c = new TripQueryController(tx, () -> now, budget);
    private static final TripQueryController.Ctx OK = new TripQueryController.Ctx(Tri.TRUE, Tri.FALSE, Tri.FALSE, true, false, true);

    private static TripQueryController.Ctx ctx(Tri acc, Tri call, Tri rev, boolean reader, boolean sim, boolean flag) {
        return new TripQueryController.Ctx(acc, call, rev, reader, sim, flag);
    }

    private static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format("%02X", x));
        return s.toString();
    }

    @Test public void codecProducesFinalFiveByteFramesWithChecksum() {
        assertEquals("FD048F33C6", hex(TripFrameCodec.entry(TripQueryKind.TRIP_INSTANT)));
        assertEquals("FD048F34C7", hex(TripFrameCodec.entry(TripQueryKind.TRIP_A)));
        assertEquals("FD048F35C8", hex(TripFrameCodec.entry(TripQueryKind.TRIP_B)));
        assertTrue(TripFrameCodec.SELF_CHECK_OK);
        for (TripQueryKind k : TripQueryKind.values()) {
            byte[] f = TripFrameCodec.entry(k);
            assertEquals(5, f.length);
            assertEquals(k.ck, TripFrameCodec.checksum(f));
            assertArrayEquals(f, TripFrameCodec.nativeOverwrite(f));   // equivalência entrada <-> final
        }
    }

    @Test public void fourByteCounterexampleBecomesFD048F93() {
        byte[] four = {(byte) 0xFD, 0x04, (byte) 0x8F, 0x33};
        assertEquals("FD048F93", hex(TripFrameCodec.nativeOverwrite(four)));
    }

    @Test public void enumIsClosedAndHasNoFactoryFromFreeValues() {
        assertEquals(3, TripQueryKind.values().length);
        for (Method m : TripQueryKind.class.getDeclaredMethods())
            if (Modifier.isStatic(m.getModifiers()) && Modifier.isPublic(m.getModifiers()) && !m.getName().equals("values") && !m.getName().equals("valueOf"))
                fail("fábrica estática pública: " + m);
    }

    @Test public void acceptedSendsExactlyThreeFramesInOrder() {
        assertEquals(Result.ACCEPTED, c.requestTrio(OK));
        assertEquals(3, tx.frames.size());
        assertEquals("FD048F33C6", hex(tx.frames.get(0)));
        assertEquals("FD048F34C7", hex(tx.frames.get(1)));
        assertEquals("FD048F35C8", hex(tx.frames.get(2)));
    }

    @Test public void threeRequestsInARowReleaseOnlyOneTrio() {
        assertEquals(Result.ACCEPTED, c.requestTrio(OK));
        assertEquals(Result.REFUSED_BUSY, c.requestTrio(OK));
        assertEquals(Result.REFUSED_BUSY, c.requestTrio(OK));
        assertEquals(3, tx.frames.size());
    }

    @Test public void globalBudgetBlocksFourthFrameWithin10sAndIsAllOrNothing() {
        assertTrue(budget.tryReserve(0, 3));
        assertFalse(budget.tryReserve(9_999, 1));
        assertFalse(budget.tryReserve(5_000, 3));
        assertTrue(budget.tryReserve(10_000, 3));
        TripQueryBudget b2 = new TripQueryBudget();
        assertTrue(b2.tryReserve(0, 2));
        assertFalse("trio sem 3 vagas é recusado inteiro", b2.tryReserve(1, 3));
        assertTrue(b2.tryReserve(2, 1));
    }

    @Test public void budgetIsGlobalAcrossControllersAndNotRefundedOnFailure() {
        assertEquals(Result.ACCEPTED, c.requestTrio(OK));
        now += 1_000;                                   // timeout -> falha -> backoff 10 s
        assertEquals(State.BACKOFF, c.state());
        TripQueryController other = new TripQueryController(tx, () -> now, budget);
        assertEquals(Result.REFUSED_BUDGET, other.requestTrio(OK));
        assertEquals(3, tx.frames.size());
    }

    @Test public void timeoutAfterOneSecondIsFailureThenBackoff10then30AndDisabledOnThird() {
        assertEquals(Result.ACCEPTED, c.requestTrio(OK));
        now += 999;
        assertEquals(State.AWAITING, c.state());
        now += 1;
        assertEquals(State.BACKOFF, c.state());
        assertEquals(1, c.failures());
        assertEquals(Result.REFUSED_BACKOFF, c.requestTrio(OK));
        now += 9_000;                                   // 10 s desde a falha, falta 1 s
        assertEquals(Result.REFUSED_BACKOFF, c.requestTrio(OK));
        now += 1_000;
        assertEquals(Result.ACCEPTED, c.requestTrio(OK));   // orçamento já expirou (>10 s)
        now += 1_000;
        assertEquals(State.BACKOFF, c.state());
        assertEquals(2, c.failures());
        now += 29_999;
        assertEquals(Result.REFUSED_BACKOFF, c.requestTrio(OK));
        now += 1;
        assertEquals(Result.ACCEPTED, c.requestTrio(OK));
        now += 1_000;
        assertEquals(State.DISABLED, c.state());
        assertEquals(Result.REFUSED_DISABLED, c.requestTrio(OK));
        now += 600_000;
        assertEquals("só userReenable religa", Result.REFUSED_DISABLED, c.requestTrio(OK));
        c.userReenable();
        assertEquals(State.IDLE, c.state());
        assertEquals(Result.ACCEPTED, c.requestTrio(OK));
        assertEquals(10_000, TripQueryController.backoffMsFor(1));
        assertEquals(30_000, TripQueryController.backoffMsFor(2));
        assertEquals(60_000, TripQueryController.backoffMsFor(3));
    }

    @Test public void unknownContextIsRefusedWithoutEnqueue() {
        for (Tri[] t : new Tri[][]{{Tri.UNKNOWN, Tri.FALSE, Tri.FALSE}, {Tri.TRUE, Tri.UNKNOWN, Tri.FALSE}, {Tri.TRUE, Tri.FALSE, Tri.UNKNOWN}})
            assertEquals(Result.REFUSED_UNKNOWN_CONTEXT, c.requestTrio(ctx(t[0], t[1], t[2], true, false, true)));
        assertTrue(tx.frames.isEmpty());
    }

    @Test public void callReverseAccOffAndNoReaderAreRefused() {
        assertEquals(Result.REFUSED_CALL_OR_REVERSE, c.requestTrio(ctx(Tri.TRUE, Tri.TRUE, Tri.FALSE, true, false, true)));
        assertEquals(Result.REFUSED_CALL_OR_REVERSE, c.requestTrio(ctx(Tri.TRUE, Tri.FALSE, Tri.TRUE, true, false, true)));
        assertEquals(Result.REFUSED_ACC_OFF, c.requestTrio(ctx(Tri.FALSE, Tri.FALSE, Tri.FALSE, true, false, true)));
        assertEquals(Result.REFUSED_NO_READER, c.requestTrio(ctx(Tri.TRUE, Tri.FALSE, Tri.FALSE, false, false, true)));
        assertTrue(tx.frames.isEmpty());
    }

    @Test public void simulatedAndFlagOffNeverReachTransport() {
        assertEquals(Result.REFUSED_SIMULATED, c.requestTrio(ctx(Tri.TRUE, Tri.FALSE, Tri.FALSE, true, true, true)));
        assertEquals(Result.REFUSED_FLAG_OFF, c.requestTrio(ctx(Tri.TRUE, Tri.FALSE, Tri.FALSE, true, false, false)));
        assertEquals(Result.REFUSED_FLAG_OFF, c.requestTrio(null));
        assertTrue(tx.frames.isEmpty());
    }

    @Test public void transportFailureCountsAsFailureAndStopsSending() {
        tx.failEnqueue = true;
        assertEquals(Result.TRANSPORT_FAILED, c.requestTrio(OK));
        assertEquals(1, c.failures());
        assertEquals(State.BACKOFF, c.state());
    }

    @Test public void spontaneous34InsideWindowIsAmbiguousAndNeverCompletes() {
        c.requestTrio(OK);
        assertEquals(FrameResult.AMBIGUOUS, c.onFrame(TripQueryKind.TRIP_A, true));
        assertEquals(1, c.ambiguousCount());
        assertEquals(FrameResult.ASSOCIATED, c.onFrame(TripQueryKind.TRIP_INSTANT, true));
        assertEquals(State.AWAITING, c.state());
        assertEquals(FrameResult.AMBIGUOUS, c.onFrame(TripQueryKind.TRIP_A, true));
        now += 1_000;
        assertEquals(State.BACKOFF, c.state());
    }

    @Test public void success33And35InWindowResetsFailures() {
        c.requestTrio(OK);
        now += 1_000;
        c.state();                                       // falha 1
        now += 10_000;
        assertEquals(Result.ACCEPTED, c.requestTrio(OK));
        assertEquals(FrameResult.ASSOCIATED, c.onFrame(TripQueryKind.TRIP_B, true));
        assertEquals(FrameResult.COMPLETE, c.onFrame(TripQueryKind.TRIP_INSTANT, true));
        assertEquals(State.IDLE, c.state());
        assertEquals(0, c.failures());
    }

    @Test public void badChecksumOutOfWindowOrIdleDoNotClose() {
        assertEquals(FrameResult.IGNORED, c.onFrame(TripQueryKind.TRIP_INSTANT, true));       // sem pedido
        c.requestTrio(OK);
        assertEquals(FrameResult.IGNORED, c.onFrame(TripQueryKind.TRIP_INSTANT, false));
        assertEquals(FrameResult.IGNORED, c.onFrame(null, true));
        now += 1_000;
        assertEquals(FrameResult.IGNORED, c.onFrame(TripQueryKind.TRIP_B, true));             // fora da janela
        assertEquals(State.BACKOFF, c.state());
    }

    @Test public void noPublicApiAcceptsFreeByteArrayIntOrString() {
        for (Method m : TripQueryController.class.getDeclaredMethods()) {
            if (!Modifier.isPublic(m.getModifiers())) continue;
            for (Class<?> p : m.getParameterTypes())
                assertFalse(m.toString(), p == byte[].class || p == int.class || p == String.class || p == long.class || p == Object.class);
        }
        assertEquals(1, Arrays.stream(TripQueryController.class.getDeclaredMethods())
                .filter(m -> Modifier.isPublic(m.getModifiers()) && m.getName().equals("requestTrio")).count());
    }

    @Test public void nwdTxGuardStillRefusesTx5AndAllowlistIsUnchanged() {
        assertFalse(NwdTxGuard.isAllowed(5));
        assertArrayEquals(new int[]{11, 12, 17, 18, 27, 28}, NwdTxGuard.allowedCodes());
    }
}
