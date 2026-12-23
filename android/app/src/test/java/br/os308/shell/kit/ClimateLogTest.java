package br.os308.shell.kit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ClimateLogTest {
    private static final long T0 = 1_000_000;
    private static final int O = ClimateLog.OUT_1;

    private final ClimateLog log = new ClimateLog();
    private final float[] out = new float[ClimateLog.SLOTS];

    /** Uma leitura por casa a partir de {@code from}; devolve o instante da última. */
    private long feed(long from, float... v) {
        for (int i = 0; i < v.length; i++) log.add(O, v[i], from + i * ClimateLog.SLOT_MS, false);
        return from + (v.length - 1) * ClimateLog.SLOT_MS;
    }

    /** Queda linear de {@code a} a {@code b} em {@code slots} casas. */
    private long ramp(long from, float a, float b, int slots) {
        long last = from;
        for (int i = 0; i <= slots; i++) {
            last = from + i * ClimateLog.SLOT_MS;
            log.add(O, a + (b - a) * i / slots, last, false);
        }
        return last;
    }

    /** 40 s parados em 27 °C; devolve a casa seguinte. */
    private long plateau() { return feed(T0, 27, 27, 27, 27) + ClimateLog.SLOT_MS; }

    @Test public void buracoFicaBuraco() {
        feed(T0, 20);
        feed(T0 + 3 * ClimateLog.SLOT_MS, 18);
        assertEquals(2, log.window(O, T0 + 3 * ClimateLog.SLOT_MS, out));
        assertEquals(20f, out[ClimateLog.SLOTS - 4], 0);
        assertTrue(Float.isNaN(out[ClimateLog.SLOTS - 3]));
        assertTrue(Float.isNaN(out[ClimateLog.SLOTS - 2]));
        assertEquals(18f, out[ClimateLog.SLOTS - 1], 0);
    }

    @Test public void consultaRepetidaDaMesmaLeituraNaoEsticaValor() {
        for (long now = T0; now <= T0 + 15_000; now += 1000) {
            long age = now - T0;
            log.add(O, 20, now - age, false);
        }
        assertEquals(1, log.window(O, T0 + 15_000, out));
    }

    @Test public void passadoDe30MinutosSai() {
        feed(T0, 20);
        assertEquals(1, log.window(O, T0 + 29 * 60_000, out));
        assertEquals(0, log.window(O, T0 + 30 * 60_000, out));
    }

    @Test public void simuladoERealNaoSeMisturam() {
        log.add(O, 9, T0, true);
        assertTrue(log.simulated());
        log.add(ClimateLog.CABIN, 27, T0 + ClimateLog.SLOT_MS, false);
        assertFalse(log.simulated());
        assertEquals(0, log.window(O, T0 + ClimateLog.SLOT_MS, out));
    }

    @Test public void fraseDaQueda() {
        long end = ramp(plateau(), 27, 9, 36);   // 6 minutos
        end = feed(end + ClimateLog.SLOT_MS, 9, 9, 9);
        assertEquals("saída a 9 °C em 6 minutos", log.phrase(O, end));
    }

    @Test public void fraseDeDegrauNoSingular() {
        long end = feed(plateau(), 9, 9);
        assertEquals("saída a 9 °C em 1 minuto", log.phrase(O, end));
    }

    @Test public void valorConstanteNaoTemFrase() {
        long end = feed(T0, 9.5f, 9.5f, 9.5f, 9.5f);
        assertNull(log.phrase(O, end));
    }

    @Test public void quedaCortadaPorBuracoNaoTemFrase() {
        long end = feed(T0, 27, 24);
        end = feed(end + 5 * ClimateLog.SLOT_MS, 15, 12, 9);
        assertNull(log.phrase(O, end));
    }

    @Test public void semLeituraRecenteNaoTemFrase() {
        long end = ramp(plateau(), 27, 9, 12);
        assertNull(log.phrase(O, end + 60_000));
    }

    @Test public void reaquecimentoApagaAFrase() {
        long end = ramp(plateau(), 27, 9, 12);
        end = feed(end + ClimateLog.SLOT_MS, 12, 16, 20);
        assertNull(log.phrase(O, end));
    }

    @Test public void valeOCicloMaisNovo() {
        long end = ramp(plateau(), 27, 9, 12);
        end = ramp(end + ClimateLog.SLOT_MS, 14, 25, 6);
        end = feed(end + ClimateLog.SLOT_MS, 25, 18, 11, 11);
        assertEquals("saída a 11 °C em 1 minuto", log.phrase(O, end));
    }

    @Test public void descidaJaEmAndamentoNaoTemFrase() {
        long end = ramp(T0, 27, 9, 36);
        assertNull(log.phrase(O, end));
    }

    @Test public void oscilacaoDoCompressorNaoTemFrase() {
        long end = feed(T0, 9, 9, 9, 9, 12, 12, 9, 9, 12, 12, 9);
        assertNull(log.phrase(O, end));
    }
}
