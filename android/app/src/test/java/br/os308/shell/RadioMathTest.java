package br.os308.shell;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import br.os308.shell.media.RadioMath;

public class RadioMathTest {
    @Test public void passoDeZeroVirgulaUmComLimites() {
        assertEquals(9860, RadioMath.step(9850, 1));
        assertEquals(9840, RadioMath.step(9850, -1));
        assertEquals(RadioMath.FM_MAX, RadioMath.step(10800, 1));
        assertEquals(RadioMath.FM_MIN, RadioMath.step(8750, -1));
        assertEquals(9860, RadioMath.step(9853, 1));   // alinha à grade de 0,1
    }

    @Test public void rotuloEmMhzComVirgula() {
        assertEquals("98,5", RadioMath.fmText(9850));
        assertEquals("102,3", RadioMath.fmText(10230));
        assertEquals("87,5", RadioMath.fmText(8750));
        assertEquals("—", RadioMath.fmText(null));
    }

    @Test public void dialFracaoEToqueVoltamAFrequencia() {
        assertEquals(0f, RadioMath.frac(8750), 1e-6f);
        assertEquals(1f, RadioMath.frac(10800), 1e-6f);
        assertEquals(9780, RadioMath.fromFrac(RadioMath.frac(9780)));
        assertEquals(RadioMath.FM_MIN, RadioMath.fromFrac(-0.3f));
        assertEquals(RadioMath.FM_MAX, RadioMath.fromFrac(1.4f));
    }

    @Test public void favoritasParseESalvar() {
        Integer[] p = RadioMath.parsePresets("9850,,10230,abc,99999,8750");
        assertArrayEquals(new Integer[] {9850, null, 10230, null, null, 8750}, p);
        assertEquals("9850,,10230,,,8750", RadioMath.formatPresets(p));
        Integer[] q = RadioMath.setPreset(p, 1, 9410);
        assertEquals(Integer.valueOf(9410), q[1]);
        assertNull(p[1]);                                   // não altera o original
        assertEquals(6, RadioMath.parsePresets("").length);
        assertEquals(6, RadioMath.parsePresets(null).length);
        assertNull(RadioMath.setPreset(p, 1, 5000)[1]);     // fora da faixa FM não grava
    }

    @Test public void soFmEhSintonizavelPorToque() {
        assertEquals(true, RadioMath.isFm(0));
        assertEquals(true, RadioMath.isFm(2));
        assertEquals(false, RadioMath.isFm(3));
        assertEquals(false, RadioMath.isFm(null));
    }
}
