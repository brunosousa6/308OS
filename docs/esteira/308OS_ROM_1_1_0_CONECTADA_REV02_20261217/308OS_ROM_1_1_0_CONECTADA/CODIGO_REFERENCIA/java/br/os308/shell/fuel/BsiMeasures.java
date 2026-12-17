package br.os308.shell.fuel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Decodificador OFFLINE do bloco de medidas 0xC9 da BSI (família T7, descrição do PSA-RE, Apache-2.0). Não envia nada.
 * A posição dos valores não é fixa: a BSI publica uma tabela com os índices presentes. Sem tabela válida não há leitura.
 */
public final class BsiMeasures {
    public static final int LID = 0xC9;
    public static final int FUEL_MEASURED = 30, FUEL_AVERAGE = 43, FUEL_DISPLAYED = 44, GAUGE_OHM = 48,
            OIL_LEVEL_PCT = 27, OUTSIDE_TEMP = 35, COOLANT_TEMP = 36, OIL_TEMP = 38, SERVICE_KM = 46, SERVICE_DAYS = 65;

    /** Largura em bits por índice; 0 = índice sem descrição (bloqueia a leitura). */
    private static final int[] BITS = new int[122];
    static {
        for (int i = 0; i < BITS.length; i++) BITS[i] = 1;
        for (int i : new int[] {8, 23, 26, 27, 28, 29, 35, 36, 37, 38, 39, 45, 51, 52, 53, 54, 58, 59, 60, 61, 71, 74, 75, 76, 77, 78, 79,
                82, 83, 84, 85, 88, 90, 91, 92, 94, 95, 96, 113, 115, 118, 119, 121}) BITS[i] = 8;
        for (int i : new int[] {30, 33, 40, 42, 43, 44, 46, 47, 48, 55, 56, 57, 63, 64, 65, 70, 72, 73, 80, 81, 86, 89, 111, 112, 114, 116}) BITS[i] = 16;
        for (int i : new int[] {62, 69, 99}) BITS[i] = 32;
        for (int i = 100; i <= 110; i++) BITS[i] = 0;
        BITS[120] = 0;
    }

    private BsiMeasures() { }

    /** Corpo da tabela da raiz C0 já remontado: [dígito baixo do LID][índices...] FF [...]. null = LID ausente ou tabela inválida. */
    public static int[] indexesOf(int lid, byte[] table) {
        if (table == null) return null;
        int at = 0;
        while (at < table.length) {
            int id = table[at++] & 0xFF;
            List<Integer> l = new ArrayList<>();
            boolean closed = false;
            while (at < table.length) { int v = table[at++] & 0xFF; if (v == 0xFF) { closed = true; break; } l.add(v); }
            if (id != (lid & 0x0F)) continue;
            if (!closed || l.isEmpty()) return null;   // registro cortado
            int[] o = new int[l.size()];
            for (int i = 0; i < o.length; i++) o[i] = l.get(i);
            return o;
        }
        return null;
    }

    /** Valores brutos por índice. Índice sem descrição, repetido, fora de ordem ou sobra/falta de bytes = null (nada de palpite). */
    public static Map<Integer, Long> decode(int[] indexes, byte[] data) {
        if (indexes == null || data == null) return null;
        Map<Integer, Long> m = new HashMap<>();
        int at = 0, bit = 0, last = -1;
        for (int i : indexes) {
            if (i <= last || i >= BITS.length || BITS[i] == 0) return null;
            last = i;
            if (BITS[i] == 1) {
                if (at >= data.length) return null;
                m.put(i, (long) (data[at] >> bit & 1));
                if (++bit == 8) { bit = 0; at++; }
            } else {
                if (bit > 0) { bit = 0; at++; }
                int n = BITS[i] / 8;
                if (at + n > data.length) return null;
                long v = 0;
                for (int k = 0; k < n; k++) v = v << 8 | data[at++] & 0xFF;
                m.put(i, v);
            }
        }
        if (bit > 0) at++;
        return at == data.length ? m : null;
    }

    /** Litros exibidos no painel; confere com o medido. null = ausente, fora de faixa ou incoerente. */
    public static Double displayedLiters(Map<Integer, Long> m, double capacityL) {
        if (m == null) return null;
        Long d = m.get(FUEL_DISPLAYED), r = m.get(FUEL_MEASURED);
        if (d == null) return null;
        double l = d * 0.01;
        if (l > capacityL * 1.1) return null;
        if (r != null && Math.abs(r * 0.01 - l) > capacityL * 0.35) return null;   // boia oscila em curva, mas não tanto
        return l;
    }
}
