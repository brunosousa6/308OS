package br.os308.shell.audio;

import static org.junit.Assert.*;

import org.junit.Test;

public class EqSceneTest {
    @Test public void scenesStayInRangeForAnyMax() {
        for (int max : new int[] {1, 6, 14, 100}) for (int s = 0; s < EqScene.NAMES.length; s++) for (int c = 0; c < 4; c++) {
            int v = EqScene.raw(s, c, max);
            assertTrue(v >= 0 && v <= max);
        }
        for (int s = 0; s < EqScene.NAMES.length; s++) for (int c = 0; c < 4; c++) assertTrue(EqScene.raw(s, c, 14) <= 12);
    }

    @Test public void flatIsCenterAndLoudnessIsBinary() {
        for (int c = 0; c < 4; c++) assertEquals(7, EqScene.raw(0, c, 14));
        for (int s = 0; s < EqScene.NAMES.length; s++) assertTrue(EqScene.raw(s, 4, 1) == 0 || EqScene.raw(s, 4, 1) == 1);
        assertEquals("+3", EqScene.offset(10, 14));
        assertEquals("-7", EqScene.offset(0, 14));
    }

    @Test public void queueKeepsNewestValuePerType() {
        EqQueue q = new EqQueue();
        q.put(2, 5); q.put(0, 1); q.put(2, 9);
        assertArrayEquals(new int[] {0, 1}, q.poll());
        assertArrayEquals(new int[] {2, 9}, q.poll());
        assertNull(q.poll());
        q.put(1, 1); q.clear();
        assertTrue(q.isEmpty());
    }
}
