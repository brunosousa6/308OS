package br.os308.shell.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Degrau do arco do velocímetro (puro): sem leitura = -1, passo de 2 km/h, satura em 180. */
public class SpeedArcViewTest {
    @Test public void semLeituraEhMenosUm() {
        assertEquals(-1, SpeedArcView.stepOf(null));
        assertEquals(-1, SpeedArcView.stepOf(Float.NaN));
        assertEquals(-1, SpeedArcView.stepOf(-3f));
    }

    @Test public void passoDe2KmhESaturacao() {
        assertEquals(0, SpeedArcView.stepOf(0f));
        assertEquals(0, SpeedArcView.stepOf(1.9f));
        assertEquals(22, SpeedArcView.stepOf(44f));
        assertEquals(22, SpeedArcView.stepOf(45.9f));   // mesmo degrau: nenhum redesenho a cada km/h
        assertEquals(90, SpeedArcView.stepOf(180f));
        assertEquals(90, SpeedArcView.stepOf(260f));
    }

    @Test public void fracaoDoArcoESemLeituraEhZero() {
        assertEquals(0f, SpeedArcView.fractionOf(-1), 0f);
        assertEquals(0f, SpeedArcView.fractionOf(0), 0f);
        assertEquals(0.5f, SpeedArcView.fractionOf(45), 1e-6f);
        assertEquals(1f, SpeedArcView.fractionOf(90), 1e-6f);
        assertEquals(1f, SpeedArcView.fractionOf(500), 0f);   // satura; 199 km/h cabe no número, o arco só cheia
    }

    @Test public void amortecimentoConvergeSemAtrasoPerceptivel() {
        float v = 0f;
        for (int i = 0; i < 9; i++) v = SpeedArcView.ease(v, 1f, 16f);   // ~9 quadros (~144 ms): >= 85% do salto
        assertTrue("v=" + v, v > 0.85f && v < 1f);
        for (int i = 0; i < 40; i++) v = SpeedArcView.ease(v, 1f, 16f);
        assertEquals(1f, v, 0f);                                        // chega EXATO (sem cauda infinita de invalidações)
        assertEquals(0.3f, SpeedArcView.ease(0.3f, 0.3f, 16f), 0f);       // parado: nada muda
        assertEquals(0.4f, SpeedArcView.ease(0.4f, 0.1f, 0f), 1e-6f);     // dt 0 não anda
        assertTrue(SpeedArcView.ease(0.8f, 0.2f, 16f) < 0.8f);           // desce também
    }
}
