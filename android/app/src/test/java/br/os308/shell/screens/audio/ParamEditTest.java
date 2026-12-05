package br.os308.shell.screens.audio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.audiodsp.DspConfig;

public class ParamEditTest {
    @Test public void addPicksFreeFrequencyAndStopsAtEight() {
        DspConfig c = DspConfig.defaults();
        c = ParamEdit.add(c);
        assertEquals(1, c.parametricCount());
        assertEquals(1000.0, c.parametricFreq(0), 1e-9);
        assertEquals(3.0, c.parametricGainDb(0), 1e-9);
        assertEquals(ParamEdit.CUSTOM, c.name());
        c = ParamEdit.add(c);
        assertEquals(250.0, c.parametricFreq(1), 1e-9);
        for (int i = 0; i < 10; i++) c = ParamEdit.add(c);
        assertEquals(DspConfig.MAX_PARAMETRIC, c.parametricCount());
    }

    @Test public void setChangesOnlyTheChosenBand() {
        DspConfig c = ParamEdit.add(ParamEdit.add(DspConfig.defaults()));
        DspConfig n = ParamEdit.set(c, 1, 3000, -4.5, 2.0);
        assertEquals(c.parametricFreq(0), n.parametricFreq(0), 0);
        assertEquals(3000.0, n.parametricFreq(1), 1e-9);
        assertEquals(-4.5, n.parametricGainDb(1), 1e-9);
        assertEquals(2.0, n.parametricQ(1), 1e-9);
        assertEquals(2, n.parametricCount());
        assertSame(c, ParamEdit.set(c, 5, 1, 1, 1));
    }

    @Test public void removeShiftsTheList() {
        DspConfig c = ParamEdit.add(ParamEdit.add(ParamEdit.add(DspConfig.defaults())));
        double f1 = c.parametricFreq(1), f2 = c.parametricFreq(2);
        DspConfig n = ParamEdit.remove(c, 0);
        assertEquals(2, n.parametricCount());
        assertEquals(f1, n.parametricFreq(0), 1e-9);
        assertEquals(f2, n.parametricFreq(1), 1e-9);
        assertSame(c, ParamEdit.remove(c, -1));
        assertTrue(ParamEdit.remove(ParamEdit.remove(ParamEdit.remove(c, 0), 0), 0).parametricCount() == 0);
    }
}
