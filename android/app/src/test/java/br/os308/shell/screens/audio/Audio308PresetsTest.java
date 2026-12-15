package br.os308.shell.screens.audio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import br.os308.audiodsp.DspConfig;
import org.junit.Test;

/** Presets de fábrica: dentro das faixas, conservadores e sem elevar 20-50 Hz (sem subwoofer). */
public class Audio308PresetsTest {
    @Test public void fourPresetsInOrder() {
        assertEquals(4, Audio308Presets.NAMES.length);
        assertEquals("Meu Som", Audio308Presets.NAMES[0]);
        assertEquals("Equilibrado", Audio308Presets.NAMES[1]);
        assertEquals("Voz", Audio308Presets.NAMES[2]);
        assertEquals("Grave Presente", Audio308Presets.NAMES[3]);
        assertNull(Audio308Presets.get("Meu Som"));
        assertFalse(Audio308Presets.isFactory("Rock"));
    }

    @Test public void nativeBassLiftIsAtMostOneStep() {
        // o shelf analógico de graves não tem HPF em FM/BT: no máximo +1 passo (efeito não medido)
        for (String n : Audio308Presets.NAMES) {
            Audio308Presets.Preset p = Audio308Presets.get(n);
            if (p != null) assertTrue(n, p.bassSteps <= Audio308Presets.MAX_NATIVE_BASS_BOOST_STEPS);
        }
        assertEquals(1, Audio308Presets.get(Audio308Presets.GRAVE_PRESENTE).bassSteps);
    }

    @Test public void nativeValuesStayInsideTheRangeAndNearTheCenter() {
        for (int max : new int[] {14, 10, 7, 3}) {
            for (String n : Audio308Presets.NAMES) {
                Audio308Presets.Preset p = Audio308Presets.get(n);
                if (p == null) continue;
                assertTrue(n, Math.abs(p.bassSteps) <= Audio308Presets.MAX_FACTORY_STEPS);
                assertTrue(n, Math.abs(p.trebleSteps) <= Audio308Presets.MAX_FACTORY_STEPS);
                int bass = Audio308Presets.raw(p.bassSteps, max), treble = Audio308Presets.raw(p.trebleSteps, max);
                assertTrue(n + " " + max, bass >= 0 && bass <= max && treble >= 0 && treble <= max);
            }
        }
        assertEquals(7, Audio308Presets.raw(0, 14));
        assertEquals(9, Audio308Presets.raw(2, 14));
        assertEquals(0, Audio308Presets.raw(-99, 14));
        assertEquals(14, Audio308Presets.raw(99, 14));
    }

    @Test public void dspPresetsNeverRaiseSubBassAndKeepTheLimiter() {
        double[] f = {20, 25, 31, 40, 50};
        double[] out = new double[f.length];
        for (String n : Audio308Presets.NAMES) {
            Audio308Presets.Preset p = Audio308Presets.get(n);
            if (p == null) continue;
            assertTrue(n, p.graphicDb(0) <= 0 && p.graphicDb(1) <= 0);
            DspConfig c = Audio308Presets.dspFor(p, DspConfig.defaults());
            assertTrue(n, c.limiterOn());
            assertEquals(-1.0, c.ceilingDb(), 0.001);
            assertTrue(n, c.autoPreamp());
            assertEquals(0, c.parametricCount());
            assertTrue(n, c.bassBoostDb() <= 3.0);
            if (c.bassBoostDb() > 0) assertEquals(n, Audio308Presets.HPF_HZ, c.hpfHz(), 0.001);   // graves realçados sempre com HPF 90 Hz
            br.os308.shell.screens.audio.CurveCalc.shape(c, f, out);
            for (int i = 0; i < f.length; i++) assertTrue(n + " @" + f[i] + " Hz = " + out[i] + " dB", out[i] <= 0.01);
        }
    }

    @Test public void dspKeepsUserBypassAndNeverMutatesTheBase() {
        DspConfig base = DspConfig.defaults().toBuilder().setBypass(true).build();
        DspConfig c = Audio308Presets.dspFor(Audio308Presets.get(Audio308Presets.VOZ), base);
        assertTrue(c.bypass());
        assertNotNull(c.name());
        assertEquals(0.0, base.hpfHz(), 0.001);
    }
}
