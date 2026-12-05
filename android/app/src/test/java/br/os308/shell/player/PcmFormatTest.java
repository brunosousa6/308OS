package br.os308.shell.player;

import static org.junit.Assert.*;

import org.junit.Test;

public class PcmFormatTest {
    @Test public void supportsMonoStereo16bitInRange() {
        assertNull(new PcmFormat(44100, 2, PcmFormat.ENC_16BIT).unsupportedReason());
        assertNull(new PcmFormat(8000, 1, PcmFormat.ENC_16BIT).unsupportedReason());
        assertNull(new PcmFormat(192000, 2, PcmFormat.ENC_16BIT).unsupportedReason());
    }

    @Test public void rejectsWhatTheDspCannotProcess() {
        assertTrue(new PcmFormat(48000, 6, PcmFormat.ENC_16BIT).unsupportedReason().contains("6 canais"));
        assertTrue(new PcmFormat(48000, 0, PcmFormat.ENC_16BIT).unsupportedReason().contains("0 canais"));
        assertTrue(new PcmFormat(48000, 2, PcmFormat.ENC_FLOAT).unsupportedReason().contains("float"));
        assertNotNull(new PcmFormat(48000, 2, PcmFormat.ENC_8BIT).unsupportedReason());
        assertNotNull(new PcmFormat(7999, 2, PcmFormat.ENC_16BIT).unsupportedReason());
        assertNotNull(new PcmFormat(0, 2, PcmFormat.ENC_16BIT).unsupportedReason());
        assertNotNull(new PcmFormat(384000, 2, PcmFormat.ENC_16BIT).unsupportedReason());
    }

    @Test public void channelMaskMatchesAudioFormat() {
        assertEquals(android.media.AudioFormat.CHANNEL_OUT_MONO, new PcmFormat(44100, 1, 2).channelMask());
        assertEquals(android.media.AudioFormat.CHANNEL_OUT_STEREO, new PcmFormat(44100, 2, 2).channelMask());
        assertEquals(android.media.AudioFormat.ENCODING_PCM_16BIT, PcmFormat.ENC_16BIT);
        assertEquals(android.media.AudioFormat.ENCODING_PCM_FLOAT, PcmFormat.ENC_FLOAT);
    }

    @Test public void trackBufferIsAtLeastTwiceMinAndAtLeast200msAndAligned() {
        PcmFormat f = new PcmFormat(44100, 2, 2);
        int block = f.blockFrames() * f.frameBytes();
        for (int min : new int[] {0, 3528, 8192, 100000, 300000}) {
            int b = f.trackBufferBytes(min);
            assertTrue("min=" + min, b >= 2 * min);
            assertTrue(b >= 44100 * 200 / 1000 * 4);
            assertEquals(0, b % block);
        }
        // minimo grande domina os 200 ms
        assertTrue(f.trackBufferBytes(300000) >= 600000);
    }

    @Test public void blockAndPrefill() {
        assertEquals(1024, new PcmFormat(48000, 2, 2).blockFrames());
        assertEquals(2048, new PcmFormat(96000, 2, 2).blockFrames());
        assertEquals(2048, PcmFormat.prefillFrames(4096));
        assertEquals(1, PcmFormat.prefillFrames(0));
    }

    @Test public void skipFramesToReachSeekTarget() {
        assertEquals(0, PcmFormat.skipFrames(1000000, 1000000, 48000));
        assertEquals(0, PcmFormat.skipFrames(900000, 1000000, 48000));
        assertEquals(24000, PcmFormat.skipFrames(1500000, 1000000, 48000));
    }

    @Test public void clockFollowsHeadAndSurvivesWrapAndFlushJump() {
        PlaybackClock c = new PlaybackClock();
        c.freeze(5000);
        assertEquals(5000, c.positionMs(123456));            // congelado
        c.rebase(2000, 1000, 48000);
        assertEquals(2000, c.positionMs(1000));
        assertEquals(3000, c.positionMs(1000 + 48000));
        assertEquals(2000, c.positionMs(0));                 // cabeça zerou (flush assíncrono): não anda para trás
        c.rebase(0, 0xFFFFFF00L, 48000);                     // volta de 32 bits
        assertEquals(1000, c.positionMs(0xFFFFFF00L + 48000 - 0x100000000L));
    }
}
