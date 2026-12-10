package br.os308.shell.widget;

import static org.junit.Assert.assertEquals;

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
}
