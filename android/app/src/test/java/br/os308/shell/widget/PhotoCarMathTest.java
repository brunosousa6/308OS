package br.os308.shell.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Foto real do 308 (PhotoCarView): contornos das luzes dentro da foto e passo de animação. */
public class PhotoCarMathTest {
    @Test public void contornosDentroDaFoto() {
        float[][] all = {PhotoCarView.HEAD_L, PhotoCarView.HEAD_R, PhotoCarView.DRL_L, PhotoCarView.DRL_R, PhotoCarView.TAIL};
        for (float[] p : all) {
            assertEquals(0, p.length % 2);
            for (int i = 0; i < p.length; i += 2) assertTrue(p[i] >= 0 && p[i] <= 1027 && p[i + 1] >= 0 && p[i + 1] <= 666);
        }
    }

    @Test public void passoEsuavizacao() {
        assertEquals(1f, PhotoCarView.step(0.9f, 1f, 100), 0f);
        assertEquals(0.5f, PhotoCarView.step(0.5f, 0.5f, 16), 0f);
        assertEquals(0.5f, PhotoCarView.ease(0.5f), 1e-6f);
    }
}
