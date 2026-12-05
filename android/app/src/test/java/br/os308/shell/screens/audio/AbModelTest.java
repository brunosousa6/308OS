package br.os308.shell.screens.audio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.audiodsp.DspConfig;
import br.os308.audiodsp.DspPresets;

public class AbModelTest {
    @Test public void toggleFlipsOnlyBypass() {
        DspConfig c = DspPresets.get(DspPresets.ROCK);
        DspConfig a = AbModel.toggle(c);
        assertTrue(a.bypass());
        assertFalse(c.bypass());
        for (int i = 0; i < DspConfig.GRAPHIC_BANDS; i++) assertEquals(c.graphicDb(i), a.graphicDb(i), 0);
        assertEquals(c.name(), a.name());
        assertEquals(c.limiterOn(), a.limiterOn());
        assertEquals(c.autoPreamp(), a.autoPreamp());
        
        assertFalse(AbModel.toggle(a).bypass());
    }

    @Test public void buttonText() {
        assertEquals("DSP LIGADO (B)", AbModel.buttonText(false));
        assertEquals("DSP DESLIGADO (A)", AbModel.buttonText(true));
    }

    @Test public void autoPreampMakesLevelDifferWhenBandsBoost() {
        DspConfig rock = DspPresets.get(DspPresets.ROCK);   // +4 dB nos graves -> pré-amp automática negativa
        double g = AbModel.totalGainDb(rock);
        assertTrue("ganho total " + g, g < -3.0 && g > -6.0);
        String n = AbModel.levelNote(false, g);
        assertTrue(n, n.contains("-"));
        assertTrue(n.contains("pré-amp automática"));
        assertTrue(AbModel.levelNote(true, g).startsWith("A/B: ao ligar o DSP o nível muda"));
    }

    @Test public void flatConfigKeepsLevel() {
        double g = AbModel.totalGainDb(DspConfig.defaults());
        assertEquals(0.0, g, 1e-6);
        assertEquals("A/B: nível parecido nos dois estados", AbModel.levelNote(false, g));
    }

    @Test public void approximationFollowsTheCurvePeak() {
        DspConfig c = DspConfig.defaults().toBuilder().setPreampDb(-2).build();
        double[] flat = new double[96];
        assertEquals(-2.0, AbModel.approxTotalGainDb(c, flat), 1e-9);
        double[] boost = new double[96];
        boost[10] = 5;
        assertEquals(-7.0, AbModel.approxTotalGainDb(c, boost), 1e-9);
        assertEquals(-2.0, AbModel.approxTotalGainDb(c.toBuilder().setAutoPreamp(false).build(), boost), 1e-9);
    }
}
