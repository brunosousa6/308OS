package br.os308.shell.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Curvas da folha ECO: começam vazias, terminam completas e a brisa volta exatamente ao repouso. */
public class EcoLeafMotionTest {
    @Test public void crescimentoVaiDoVazioAoCompletoSemRecuar() {
        assertEquals(0f, EcoLeafMotion.trace(0f) + EcoLeafMotion.rise(0f) + EcoLeafMotion.veins(0f), 0f);
        assertEquals(3f, EcoLeafMotion.trace(1f) + EcoLeafMotion.rise(1f) + EcoLeafMotion.veins(1f), 1e-6f);
        assertEquals(1f, EcoLeafMotion.leaving(0f), 0f);
        assertEquals(0f, EcoLeafMotion.leaving(1f), 0f);
        for (int i = 1; i <= 100; i++) {
            float a = (i - 1) / 100f, b = i / 100f;
            assertTrue(EcoLeafMotion.trace(b) >= EcoLeafMotion.trace(a));
            assertTrue(EcoLeafMotion.rise(b) >= EcoLeafMotion.rise(a));
            assertTrue(EcoLeafMotion.veins(b) >= EcoLeafMotion.veins(a));
        }
    }

    @Test public void brisaComecaETerminaParadaEFicaNaAmplitude() {
        assertEquals(0f, EcoLeafMotion.sway(0f), 0f);
        assertEquals(0f, EcoLeafMotion.sway(1f), 0f);
        float max = 0f;
        for (int i = 0; i <= 200; i++) max = Math.max(max, Math.abs(EcoLeafMotion.sway(i / 200f)));
        assertTrue("balanço visível: " + max, max > 2f);
        assertTrue(max <= EcoLeafMotion.SWAY_DEG);
        assertTrue("descanso longo entre brisas", EcoLeafMotion.BREEZE_EVERY_MS >= 4 * EcoLeafMotion.BREEZE_MS);
    }
}
