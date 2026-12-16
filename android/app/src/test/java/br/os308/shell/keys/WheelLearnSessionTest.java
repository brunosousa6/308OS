package br.os308.shell.keys;

import br.os308.shell.keys.WheelEvent.LogicalKey;
import br.os308.shell.keys.WheelLearnSession.State;
import br.os308.shell.media.MediaCommand;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class WheelLearnSessionTest {

    private static final class FakeClock implements WheelLearnSession.Clock {
        long now = 1_000L;
        @Override public long nowMs() { return now; }
        void advance(long deltaMs) { now += deltaMs; }
    }

    @Test
    public void happyPathLearnsButtonsAndCommitsMap() {
        FakeClock clock = new FakeClock();
        WheelLearnSession session = new WheelLearnSession(
                Arrays.asList(LogicalKey.NEXT, LogicalKey.PREVIOUS, LogicalKey.PLAY_PAUSE), clock);

        assertEquals(State.WAIT_FIRST_PRESS, session.state());
        assertEquals(LogicalKey.NEXT, session.currentButton());

        // NEXT: primeira captura + confirmação idêntica
        assertEquals(State.WAIT_CONFIRM_PRESS, session.onNwdEvent(5, SteeringKeyMap.TYPE_STEERING));
        assertEquals(State.CONFIRMED, session.onNwdEvent(5, SteeringKeyMap.TYPE_STEERING));
        assertEquals(State.WAIT_FIRST_PRESS, session.next());

        // PREVIOUS: captura divergente reinicia e depois confirma
        assertEquals(LogicalKey.PREVIOUS, session.currentButton());
        assertEquals(State.WAIT_CONFIRM_PRESS, session.onNwdEvent(6, SteeringKeyMap.TYPE_STEERING));
        assertEquals(State.WAIT_FIRST_PRESS, session.onNwdEvent(99, SteeringKeyMap.TYPE_STEERING));
        assertTrue(session.lastCaptureMismatched());
        assertEquals(State.WAIT_CONFIRM_PRESS, session.onNwdEvent(6, SteeringKeyMap.TYPE_STEERING));
        assertEquals(State.CONFIRMED, session.onNwdEvent(6, SteeringKeyMap.TYPE_STEERING));
        assertEquals(State.WAIT_FIRST_PRESS, session.next());

        // PLAY_PAUSE: confirma e faz commit
        assertEquals(LogicalKey.PLAY_PAUSE, session.currentButton());
        assertEquals(State.WAIT_CONFIRM_PRESS, session.onNwdEvent(7, SteeringKeyMap.TYPE_STEERING));
        assertEquals(State.CONFIRMED, session.onNwdEvent(7, SteeringKeyMap.TYPE_STEERING));
        assertEquals(State.COMPLETED, session.next());

        WheelLearnSession.CommitResult result = session.commit();
        assertEquals(3, result.aliases.size());
        assertEquals(5, result.aliases.get(LogicalKey.NEXT).rawCode);
        assertEquals(6, result.aliases.get(LogicalKey.PREVIOUS).rawCode);
        assertEquals(7, result.aliases.get(LogicalKey.PLAY_PAUSE).rawCode);

        assertNotNull(result.steeringKeyMap.lookup(5, SteeringKeyMap.TYPE_STEERING));
        assertEquals(MediaCommand.Action.NEXT, result.steeringKeyMap.lookup(5, SteeringKeyMap.TYPE_STEERING).click);
        assertEquals(MediaCommand.Action.PREVIOUS, result.steeringKeyMap.lookup(6, SteeringKeyMap.TYPE_STEERING).click);
        assertEquals(MediaCommand.Action.PLAY_PAUSE, result.steeringKeyMap.lookup(7, SteeringKeyMap.TYPE_STEERING).click);
    }

    @Test
    public void timeoutAfterTenSecondsAllowsSkip() {
        FakeClock clock = new FakeClock();
        WheelLearnSession session = new WheelLearnSession(
                Arrays.asList(LogicalKey.NEXT, LogicalKey.PREVIOUS), clock);

        clock.advance(9_999L);
        assertEquals(State.WAIT_FIRST_PRESS, session.checkTimeout());

        clock.advance(1L);
        assertEquals(State.TIMEOUT, session.checkTimeout());

        // Pula NEXT após timeout e aprende PREVIOUS
        assertEquals(State.WAIT_FIRST_PRESS, session.skip());
        assertEquals(LogicalKey.PREVIOUS, session.currentButton());
        assertEquals(State.WAIT_CONFIRM_PRESS, session.onNwdEvent(6, SteeringKeyMap.TYPE_STEERING));
        assertEquals(State.CONFIRMED, session.onNwdEvent(6, SteeringKeyMap.TYPE_STEERING));

        WheelLearnSession.CommitResult result = session.commit();
        assertEquals(1, result.aliases.size());
        assertNull(result.aliases.get(LogicalKey.NEXT));
        assertEquals(6, result.aliases.get(LogicalKey.PREVIOUS).rawCode);
        assertNull(result.steeringKeyMap.lookup(5, SteeringKeyMap.TYPE_STEERING));
    }

    @Test
    public void conflictWhenRawCodeAlreadyUsedByAnotherButton() {
        FakeClock clock = new FakeClock();
        WheelLearnSession session = new WheelLearnSession(
                Arrays.asList(LogicalKey.NEXT, LogicalKey.PREVIOUS), clock);

        session.onNwdEvent(5, SteeringKeyMap.TYPE_STEERING);
        session.onNwdEvent(5, SteeringKeyMap.TYPE_STEERING);
        session.next();

        // Pressiona 5 novamente para PREVIOUS -> conflito com NEXT
        assertEquals(State.CONFLICT, session.onNwdEvent(5, SteeringKeyMap.TYPE_STEERING));
        assertEquals(LogicalKey.NEXT, session.conflictOwner());
        assertEquals(Integer.valueOf(5), session.conflictRawCode());

        // retry() permite capturar o código correto (6)
        assertEquals(State.WAIT_FIRST_PRESS, session.retry());
        assertEquals(State.WAIT_CONFIRM_PRESS, session.onNwdEvent(6, SteeringKeyMap.TYPE_STEERING));
        assertEquals(State.CONFIRMED, session.onNwdEvent(6, SteeringKeyMap.TYPE_STEERING));
        WheelLearnSession.CommitResult result = session.commit();
        assertEquals(2, result.aliases.size());
    }

    @Test
    public void cancelDiscardsProgressAndBlocksCommit() {
        FakeClock clock = new FakeClock();
        WheelLearnSession session = new WheelLearnSession(
                Arrays.asList(LogicalKey.NEXT, LogicalKey.PREVIOUS), clock);

        session.onNwdEvent(5, SteeringKeyMap.TYPE_STEERING);
        session.onNwdEvent(5, SteeringKeyMap.TYPE_STEERING);
        session.next();

        session.cancel();
        assertEquals(State.CANCELLED, session.state());
        assertTrue(session.learnedSnapshot().isEmpty());
        assertNull(session.currentButton());

        try {
            session.commit();
            fail("Esperava IllegalStateException após cancel()");
        } catch (IllegalStateException expected) {
            // esperado
        }
    }
}
