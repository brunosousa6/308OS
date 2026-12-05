package br.os308.shell.screens.audio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.audiodsp.DspConfig;

public class CurveCalcTest {
    private static double at(double[] curve, double[] f, double hz) {
        int best = 0;
        for (int i = 1; i < f.length; i++) if (Math.abs(Math.log(f[i] / hz)) < Math.abs(Math.log(f[best] / hz))) best = i;
        return curve[best];
    }

    @Test public void flatConfigGivesFlatShape() {
        double[] f = StudioMath.logFreqs(96), out = new double[96];
        CurveCalc.shape(DspConfig.defaults(), f, out);
        for (double v : out) assertEquals(0.0, v, 1e-6);
    }

    @Test public void shapeIgnoresPreampAndBypass() {
        double[] f = StudioMath.logFreqs(96), out = new double[96];
        DspConfig c = DspConfig.defaults().toBuilder().setPreampDb(-6).setBypass(true).setGraphicDb(5, 6).build();
        CurveCalc.shape(c, f, out);
        assertEquals(6.0, at(out, f, 1000), 0.25);   // o ponto amostrado mais perto de 1 kHz (grade log de 96 pontos)
    }

    @Test public void graphicBandAtCenterMatchesSliderValue() {
        DspConfig c = DspConfig.defaults().toBuilder().setGraphicDb(5, 6).build();
        double[] f = {1000.0}, out = new double[1];
        CurveCalc.shape(c, f, out);
        assertEquals(6.0, out[0], 0.05);
    }

    @Test public void highPassCutsTheLowEnd() {
        double[] f = {25.0, 1000.0}, out = new double[2];
        CurveCalc.shape(DspConfig.defaults().toBuilder().setHighPass(100, 2).build(), f, out);
        assertTrue(out[0] < -10);
        assertEquals(0.0, out[1], 0.1);
    }

    @Test public void parametricNodeShowsItsGain() {
        double[] f = {2000.0}, out = new double[1];
        CurveCalc.shape(ParamEdit.set(ParamEdit.add(DspConfig.defaults()), 0, 2000, -5, 1.0), f, out);
        assertEquals(-5.0, out[0], 0.05);
    }
}
