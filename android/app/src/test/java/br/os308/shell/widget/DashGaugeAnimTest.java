package br.os308.shell.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Quadros pedidos pelo mostrador com relógio simulado (vsync de 16 ms). */
public class DashGaugeAnimTest {
    private final DashGauge.Anim a = new DashGauge.Anim();
    private long now = 10_000;

    /** Desenha até {@code ms} à frente, como a View: um quadro pelo pedido inicial e os seguintes só se needsFrame. */
    private int run(long ms, boolean invalidated) {
        int frames = 0;
        boolean pending = invalidated || a.needsFrame();
        for (long end = now + ms; now < end; now += 16) {
            if (!pending) continue;
            a.frame(now);
            frames++;
            pending = a.needsFrame();
        }
        return frames;
    }

    @Test
    public void marchaLentaDesenhaUmQuadroPorLeitura() {
        a.set(0f, 800f, now);
        run(1000, true);
        float[] rpm = {820, 790, 815, 800};
        int frames = 0;
        for (int i = 0; i < 10; i++) {
            a.set(0f, rpm[i % 4], now);
            frames += run(1000, true);
        }
        assertEquals(10, frames);   // antes: cerca de 36 por segundo
        assertEquals(rpm[9 % 4], a.rpmShown, 0.01f);
    }

    @Test
    public void soUmSinalTambemNaoReanimaComTremor() {
        a.set(null, 800f, now);
        run(1000, true);
        float[] rpm = {820, 790, 815, 800};
        int frames = 0;
        for (int i = 0; i < 4; i++) {
            a.set(null, rpm[i], now);
            frames += run(1000, true);
        }
        assertEquals(4, frames);
        a.set(60f, null, now);
        run(1000, true);
        frames = 0;
        for (int i = 0; i < 4; i++) {
            a.set(i % 2 == 0 ? 62f : 61f, null, now);
            frames += run(1000, true);
        }
        assertEquals(4, frames);
    }

    @Test
    public void mudancaRealAnimaETermina() {
        a.set(60f, 2500f, now);
        int frames = run(2000, true);
        assertTrue("" + frames, frames > 1 && frames <= 21);
        assertFalse(a.needsFrame());
        assertEquals(60f, a.speedShown, 0.01f);
        assertEquals(0, run(5000, false));   // sem valor novo, nenhum quadro
    }

    @Test
    public void novoAlvoDuranteAnimacaoNaoReiniciaORelogio() {
        a.set(60f, 2500f, now);
        run(200, true);
        a.set(70f, 2500f, now);
        run(200, true);
        assertFalse(a.needsFrame());
        assertEquals(70f, a.speedShown, 0.01f);
    }

    @Test
    public void varreduraDePartidaTermina() {
        a.sweep(now);
        assertTrue(run(3000, true) <= 90);
        assertFalse(a.needsFrame());
        assertEquals(0, run(5000, false));
    }

    @Test
    public void stopEncerraNoValorFinal() {
        a.sweep(now);
        a.set(90f, 3000f, now);
        run(32, true);
        a.stop();
        assertFalse(a.needsFrame());
        assertEquals(90f, a.speedShown, 0.01f);
        assertEquals(3000f, a.rpmShown, 0.01f);
    }

    @Test
    public void leituraPerdidaZeraSemAnimar() {
        a.set(60f, 2500f, now);
        run(1000, true);
        a.set(null, null, now);
        assertEquals(1, run(1000, true));
        assertEquals(0f, a.speedShown, 0f);
    }
}
