package br.os308.shell.fuel;

import static org.junit.Assert.*;

import java.io.ByteArrayOutputStream;
import java.util.Map;

import org.junit.Test;

public class BsiMeasuresTest {
    // ---- BSI: exemplos SINTÉTICOS montados pela descrição pública, não são captura do carro
    private static final byte[] TABLE = {0, 21, (byte) 0xFF, 9, 0, 2, 30, 31, 35, 43, 44, 48, (byte) 0xFF};

    private static byte[] block(int measured, int average, int shown) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(2);                                       // índices 0 e 2: bits 0 e 1
        o.write(measured >> 8); o.write(measured);        // 30
        o.write(1);                                       // 31
        o.write(130);                                     // 35
        o.write(average >> 8); o.write(average);
        o.write(shown >> 8); o.write(shown);
        o.write(0); o.write(180);                         // 48
        return o.toByteArray();
    }

    @Test public void blocoC9PelaTabela() {
        int[] idx = BsiMeasures.indexesOf(BsiMeasures.LID, TABLE);
        Map<Integer, Long> m = BsiMeasures.decode(idx, block(3120, 3000, 3050));
        assertEquals(0L, (long) m.get(0)); assertEquals(1L, (long) m.get(2)); assertEquals(1L, (long) m.get(31));
        assertEquals(30.5, BsiMeasures.displayedLiters(m, 60), 0.001);
        assertEquals(180L, (long) m.get(BsiMeasures.GAUGE_OHM));
        assertEquals(25.0, m.get(BsiMeasures.OUTSIDE_TEMP) * 0.5 - 40, 0.001);
    }

    @Test public void qualquerDuvidaBloqueia() {
        int[] idx = BsiMeasures.indexesOf(BsiMeasures.LID, TABLE);
        byte[] ok = block(3120, 3000, 3050);
        assertNull("falta byte", BsiMeasures.decode(idx, java.util.Arrays.copyOf(ok, ok.length - 1)));
        assertNull("sobra byte", BsiMeasures.decode(idx, java.util.Arrays.copyOf(ok, ok.length + 1)));
        assertNull("índice sem descrição", BsiMeasures.decode(new int[] {30, 105}, new byte[8]));
        assertNull("fora de ordem", BsiMeasures.decode(new int[] {44, 30}, new byte[4]));
        assertNull("tabela cortada", BsiMeasures.indexesOf(BsiMeasures.LID, new byte[] {9, 30, 44}));
        assertNull("sem o bloco", BsiMeasures.indexesOf(BsiMeasures.LID, new byte[] {0, 21, (byte) 0xFF}));
        assertNull("acima do tanque", BsiMeasures.displayedLiters(BsiMeasures.decode(idx, block(7000, 7000, 7000)), 60));
        assertNull("medido e exibido brigam", BsiMeasures.displayedLiters(BsiMeasures.decode(idx, block(100, 3000, 5000)), 60));
    }

    /** Larguras conferidas com a descrição do PSA-RE (soma por classe). */
    @Test public void largurasDoPsaRe() {
        int[] all = new int[100];
        for (int i = 0; i < 100; i++) all[i] = i;
        for (int n = 60; n < 160; n++) if (BsiMeasures.decode(all, new byte[n]) != null) { System.out.println("C9 indices 0-99 = " + n + " bytes"); return; }
        fail("nenhum tamanho fecha");
    }
}
