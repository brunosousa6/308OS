package br.os308.shell.audio;

import static org.junit.Assert.*;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class OwnAudioSessionTest {
    @Before @After public void reset() { OwnAudioSession.resetForTest(); }

    @Test public void startsWithoutSessionAndEqIsUnavailable() {
        assertEquals(AudioPolicy.NO_SESSION, OwnAudioSession.id());
        assertEquals(AudioPolicy.EqMode.NO_OWN_SESSION, AudioPolicy.eqMode(OwnAudioSession.id(), false));
    }

    @Test public void invalidIdsNeverBecomeASession() {
        assertEquals(AudioPolicy.NO_SESSION, OwnAudioSession.adopt(-1));   // AudioManager.ERROR
        assertEquals(AudioPolicy.NO_SESSION, OwnAudioSession.adopt(0));    // 0 = global: nunca
        assertEquals(AudioPolicy.EqMode.NO_OWN_SESSION, AudioPolicy.eqMode(OwnAudioSession.id(), false));
    }

    @Test public void validIdIsStableAndGivesOwnSessionMode() {
        assertEquals(1234, OwnAudioSession.adopt(1234));
        assertEquals(1234, OwnAudioSession.adopt(9999));                   // estável: o 1º válido vale
        assertEquals(1234, OwnAudioSession.id());
        AudioPolicy.EqMode m = AudioPolicy.eqMode(OwnAudioSession.id(), false);
        assertEquals(AudioPolicy.EqMode.OWN_SESSION, m);
        assertEquals(1234, AudioPolicy.targetSession(m, OwnAudioSession.id()));
        assertTrue(AudioPolicy.eqAvailable(m));
    }
}
