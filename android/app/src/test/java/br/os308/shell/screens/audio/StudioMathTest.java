package br.os308.shell.screens.audio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.widget.StepSliderView;

public class StudioMathTest {
    @Test public void gainSliderEndpointsAndCenter() {
        assertEquals(-12.0, StudioMath.stepToGain(0), 1e-12);
        assertEquals(0.0, StudioMath.stepToGain(24), 1e-12);
        assertEquals(12.0, StudioMath.stepToGain(48), 1e-12);
        assertEquals(0, StudioMath.gainToStep(-12));
        assertEquals(24, StudioMath.gainToStep(0));
        assertEquals(48, StudioMath.gainToStep(12));
    }

    @Test public void gainSliderRoundTripAndClamp() {
        for (int s = 0; s <= StudioMath.GAIN_STEPS; s++) assertEquals(s, StudioMath.gainToStep(StudioMath.stepToGain(s)));
        assertEquals(0, StudioMath.gainToStep(-99));
        assertEquals(48, StudioMath.gainToStep(99));
        assertEquals(0, StudioMath.gainToStep(Double.NaN));
        assertEquals(-12.0, StudioMath.stepToGain(-5), 1e-12);
        assertEquals(12.0, StudioMath.stepToGain(500), 1e-12);
        assertEquals(25, StudioMath.gainToStep(0.3));   // 0,3 dB -> 0,5 dB
    }

    @Test public void logAxisEndpointsAndOctaves() {
        assertEquals(10f, StudioMath.freqToX(20, 10f, 410f), 1e-3);
        assertEquals(410f, StudioMath.freqToX(20000, 10f, 410f), 1e-3);
        // 20 Hz -> 20 kHz = 3 décadas: 200 Hz a 1/3, 2 kHz a 2/3
        assertEquals(10f + 400f / 3f, StudioMath.freqToX(200, 10f, 410f), 1e-2);
        assertEquals(10f + 800f / 3f, StudioMath.freqToX(2000, 10f, 410f), 1e-2);
        // fora da faixa satura
        assertEquals(10f, StudioMath.freqToX(5, 10f, 410f), 1e-3);
        assertEquals(410f, StudioMath.freqToX(40000, 10f, 410f), 1e-3);
    }

    @Test public void logAxisRoundTrip() {
        for (double f : new double[] {20, 31, 100, 440, 1000, 4000, 16000, 20000}) {
            double back = StudioMath.xToFreq(StudioMath.freqToX(f, 30f, 530f), 30f, 530f);
            assertEquals(f, back, f * 1e-4);
        }
        assertEquals(20.0, StudioMath.xToFreq(-50f, 30f, 530f), 1e-9);
        assertEquals(20000.0, StudioMath.xToFreq(900f, 30f, 530f), 1e-6);
    }

    @Test public void dbAxisAndInverse() {
        assertEquals(10f, StudioMath.dbToY(12, 10f, 210f, 12), 1e-4);
        assertEquals(110f, StudioMath.dbToY(0, 10f, 210f, 12), 1e-4);
        assertEquals(210f, StudioMath.dbToY(-12, 10f, 210f, 12), 1e-4);
        assertEquals(10f, StudioMath.dbToY(30, 10f, 210f, 12), 1e-4);
        assertEquals(6.0, StudioMath.yToDb(60f, 10f, 210f, 12), 1e-9);
        assertEquals(-12.0, StudioMath.yToDb(999f, 10f, 210f, 12), 1e-9);
        assertEquals(0.0, StudioMath.yToDb(5f, 210f, 10f, 12), 1e-9);   // área inválida
    }

    @Test public void nearestNodeWithinRadius() {
        float[] xs = {50f, 100f, 300f}, ys = {50f, 60f, 200f};
        assertEquals(1, StudioMath.nearest(xs, ys, 3, 104f, 58f, 30f));
        assertEquals(-1, StudioMath.nearest(xs, ys, 3, 200f, 120f, 30f));
        assertEquals(0, StudioMath.nearest(xs, ys, 3, 70f, 55f, 30f));   // equidistante-ish: o mais perto
        assertEquals(-1, StudioMath.nearest(xs, ys, 0, 50f, 50f, 30f));
    }

    @Test public void filterSliderOffAndRoundTrip() {
        assertEquals(0, StudioMath.hzToStep(0, 20, 400, 40));
        assertEquals(0.0, StudioMath.stepToHz(0, 20, 400, 40), 0);
        assertEquals(20.0, StudioMath.stepToHz(1, 20, 400, 40), 0);
        assertEquals(400.0, StudioMath.stepToHz(40, 20, 400, 40), 0);
        for (int s = 1; s <= 40; s++) assertEquals("HPF passo " + s, s, StudioMath.hzToStep(StudioMath.stepToHz(s, 20, 400, 40), 20, 400, 40));
        for (int s = 1; s <= 30; s++) assertEquals("LPF passo " + s, s, StudioMath.hzToStep(StudioMath.stepToHz(s, 2000, 20000, 30), 2000, 20000, 30));
        assertEquals(1, StudioMath.hzToStep(5, 20, 400, 40));    // abaixo do mínimo -> 1º passo (ligado)
        assertEquals(40, StudioMath.hzToStep(9999, 20, 400, 40));
    }

    @Test public void linearSliderMapping() {
        // pré-amp -12..+6 em passos de 0,5 dB (36 passos)
        assertEquals(24, StudioMath.linToStep(0, -12, 0.5, 36));
        assertEquals(36, StudioMath.linToStep(6, -12, 0.5, 36));
        assertEquals(36, StudioMath.linToStep(20, -12, 0.5, 36));
        assertEquals(-12.0, StudioMath.stepToLin(0, -12, 0.5), 1e-12);
        assertEquals(6.0, StudioMath.stepToLin(36, -12, 0.5), 1e-12);
    }

    @Test public void paramSteppers() {
        double up = StudioMath.stepFreq(1000, +1), down = StudioMath.stepFreq(1000, -1);
        assertTrue(up > 1000 && up < 1300);
        assertTrue(down < 1000 && down > 800);
        assertEquals(20.0, StudioMath.stepFreq(20, -1), 1e-9);
        assertEquals(20000.0, StudioMath.stepFreq(20000, +1), 1e-9);
        assertEquals(1.1, StudioMath.stepQ(1.0, +1), 1e-9);
        assertEquals(2.0, StudioMath.stepQ(1.9, +1), 1e-9);
        assertEquals(2.5, StudioMath.stepQ(2.0, +1), 1e-9);
        assertEquals(2.0, StudioMath.stepQ(2.5, -1), 1e-9);
        assertEquals(1.9, StudioMath.stepQ(2.0, -1), 1e-9);
        assertEquals(0.3, StudioMath.stepQ(0.3, -1), 1e-9);
        assertEquals(10.0, StudioMath.stepQ(10.0, +1), 1e-9);
    }

    @Test public void formatting() {
        assertEquals("+3,5 dB", StudioMath.db(3.5));
        assertEquals("-2,0 dB", StudioMath.db(-2));
        assertEquals("0,0 dB", StudioMath.db(0.01));
        assertEquals("+3", StudioMath.dbShort(3));
        assertEquals("-3,5", StudioMath.dbShort(-3.5));
        assertEquals("0", StudioMath.dbShort(0));
        assertEquals("63 Hz", StudioMath.hz(63));
        assertEquals("1 kHz", StudioMath.hz(1000));
        assertEquals("1,25 kHz", StudioMath.hz(1250));
        assertEquals("16 kHz", StudioMath.hz(16000));
        assertEquals("1k", StudioMath.bandLabel(1000));
        assertEquals("31", StudioMath.bandLabel(31));
        assertEquals("1,0", StudioMath.q(1.0));
    }

    @Test public void stepSliderPositionMapping() {
        // vertical: de baixo (passo 0) para cima (passo 48)
        assertEquals(0, StepSliderView.stepAt(200f, 200f, 20f, 48));
        assertEquals(48, StepSliderView.stepAt(20f, 200f, 20f, 48));
        assertEquals(24, StepSliderView.stepAt(110f, 200f, 20f, 48));
        assertEquals(0, StepSliderView.stepAt(500f, 200f, 20f, 48));
        assertEquals(48, StepSliderView.stepAt(-50f, 200f, 20f, 48));
        // horizontal
        assertEquals(0, StepSliderView.stepAt(26f, 26f, 326f, 30));
        assertEquals(30, StepSliderView.stepAt(326f, 26f, 326f, 30));
        assertEquals(15, StepSliderView.stepAt(176f, 26f, 326f, 30));
        assertEquals(0, StepSliderView.stepAt(5f, 5f, 5f, 30));
    }
}
