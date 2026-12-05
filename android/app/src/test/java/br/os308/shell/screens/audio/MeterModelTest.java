package br.os308.shell.screens.audio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MeterModelTest {
    @Test public void noMeasurementByDefault() {
        MeterModel m = new MeterModel();
        assertFalse(m.valid());
        assertEquals("—", m.value());
        assertEquals(0f, m.fraction(), 0);
        assertFalse(m.clipping(0));
    }

    @Test public void peakToDbfsAndFraction() {
        MeterModel m = new MeterModel();
        m.update(0.5f, 0, 0);
        assertEquals(-6.02, m.peakDbfs(), 0.01);
        assertEquals("-6,0 dBFS", m.value());
        assertEquals(0.9f, m.fraction(), 0.01f);
        m.update(1.0f, 0, 0);
        assertEquals(1f, m.fraction(), 1e-6);
        m.update(0f, 0, 0);
        assertEquals("silêncio", m.value());
    }

    @Test public void firstReadingNeverAlarmsEvenWithOldClipCount() {
        MeterModel m = new MeterModel();
        m.update(0.9f, 40, 1000);
        assertFalse(m.clipping(1000));
    }

    @Test public void clipDeltaLatchesForHoldTime() {
        MeterModel m = new MeterModel();
        m.update(0.9f, 5, 0);
        m.update(1.0f, 7, 1000);
        assertTrue(m.clipping(1000));
        assertTrue(m.clipping(1000 + MeterModel.HOLD_MS - 1));
        assertFalse(m.clipping(1000 + MeterModel.HOLD_MS));
        m.update(1.0f, 7, 5000);
        assertFalse(m.clipping(5000));
    }

    @Test public void counterResetAndRebaseAndClear() {
        MeterModel m = new MeterModel();
        m.update(0.9f, 10, 0);
        m.update(0.9f, 2, 100);   // nova faixa: contador voltou
        assertFalse(m.clipping(100));
        m.update(0.9f, 3, 200);
        assertTrue(m.clipping(200));
        m.rebase();
        assertFalse(m.clipping(200));
        m.update(0.9f, 4, 300);
        assertTrue(m.clipping(300));
        m.clear();
        assertFalse(m.valid());
        assertFalse(m.clipping(300));
    }
}
