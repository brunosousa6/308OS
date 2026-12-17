package br.os308.shell.audio;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;

public class NwdMasterVolumeSinkTest {
    { NwdMasterVolumeSink.resetForTest(); } // antes do campo sink: o estado do processo é estático
    private int level = 20;
    private final List<Integer> sent = new ArrayList<>();
    private final NwdMasterVolumeSink sink = new NwdMasterVolumeSink(() -> level, next -> {
        sent.add(next);
        level = next;
    });

    private void advance(long now) {
        sink.observe(now, false);
        sink.advance(now, true, true);
    }

    @Test public void rampUsesTwoSecondsInBothDirectionsAndCapsAtSix() {
        sink.observe(0, false);
        sink.applyOffset(99);
        sink.advance(0, true, true);
        advance(1999);
        for (long now = 2000; now <= 14000; now += 2000) advance(now);
        assertEquals(Arrays.asList(21, 22, 23, 24, 25, 26), sent);

        sink.applyOffset(-2);
        advance(14999);
        for (long now = 15000; now <= 27000; now += 2000) advance(now);
        assertEquals(Arrays.asList(21, 22, 23, 24, 25, 26, 25, 24, 23, 22, 21, 20), sent);
    }

    @Test public void neverExceedsForty() {
        level = 39;
        sink.observe(0, false);
        sink.applyOffset(6);
        advance(0);
        advance(2000);
        assertEquals(Arrays.asList(40), sent);
    }

    @Test public void manualAtSaturationMakesCurrentLevelTheNewReference() {
        level = 39;
        sink.observe(0, false);
        sink.applyOffset(6);
        advance(0);
        sink.observe(1000, true);
        sink.applyOffset(0);
        advance(3000);
        assertEquals(Arrays.asList(40), sent);
    }

    @Test public void readbackOfExternalChangeBecomesTheNewReference() {
        sink.observe(0, false);
        sink.applyOffset(2);
        advance(0);
        advance(1000);
        level = 12;
        advance(2000);
        sink.applyOffset(1);
        advance(3999);
        advance(4000);
        assertEquals(Arrays.asList(21, 13), sent);
    }

    @Test public void waitsForReadbackAndRetriesFromObservedLevel() {
        NwdMasterVolumeSink asynchronous = new NwdMasterVolumeSink(() -> level, sent::add);
        asynchronous.observe(0, false);
        asynchronous.applyOffset(2);
        asynchronous.advance(0, true, true);
        asynchronous.observe(1000, false);
        asynchronous.advance(1000, true, true);
        asynchronous.observe(2000, false);
        asynchronous.advance(2000, true, true);
        level = 21;
        asynchronous.observe(4000, false);
        asynchronous.advance(4000, true, true);
        assertEquals(Arrays.asList(21, 21, 22), sent);
    }

    @Test public void offProtectedRouteAndMissingReadingDoNotSend() {
        sink.observe(0, false);
        sink.applyOffset(3);
        sink.advance(0, false, true);
        sink.advance(2000, true, false);
        level = -1;
        advance(4000);
        assertEquals(0, sent.size());
    }
}
