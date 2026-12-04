package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import org.junit.Test;

/** Série circular de 1 amostra/s: lacuna é NaN (ausência não é zero), dado velho sai da janela, sem alocação por leitura. */
public class SeriesBufferTest {
    private static final long T0 = 1_000_000_000L;

    @Test public void amostrasNormaisEntramEmOrdem() {
        SeriesBuffer b = new SeriesBuffer();
        for (int i = 0; i < 5; i++) b.push(T0 + i * 1000L, 10 + i);
        float[] out = new float[5];
        assertEquals(5, b.window(T0 + 4000, 5, out));
        assertArrayEquals(new float[] {10, 11, 12, 13, 14}, out, 0f);
    }

    @Test public void ausenciaNaoViraZeroNemEhInterpolada() {
        SeriesBuffer b = new SeriesBuffer();
        b.push(T0, 5);
        b.push(T0 + 3000, 8);
        float[] out = new float[4];
        assertEquals(2, b.window(T0 + 3000, 4, out));
        assertEquals(5f, out[0], 0f);
        assertTrue(Float.isNaN(out[1]));
        assertTrue(Float.isNaN(out[2]));
        assertEquals(8f, out[3], 0f);
    }

    @Test public void semNenhumaAmostraTudoELacuna() {
        float[] out = new float[10];
        assertEquals(0, new SeriesBuffer().window(T0, 10, out));
        for (float v : out) assertTrue(Float.isNaN(v));
        assertTrue(Float.isNaN(new SeriesBuffer().latest(T0, 60)));
    }

    @Test public void nanInfinitoENegativoSaoIgnorados() {
        SeriesBuffer b = new SeriesBuffer();
        b.push(T0, Float.NaN);
        b.push(T0 + 1000, Float.POSITIVE_INFINITY);
        b.push(-5, 3f);
        assertTrue(Float.isNaN(b.latest(T0 + 1000, 10)));
    }

    @Test public void dadoVelhoSaiDaJanelaELatestRespeitaIdade() {
        SeriesBuffer b = new SeriesBuffer();
        b.push(T0, 42f);
        float[] out = new float[10];
        assertEquals(0, b.window(T0 + 60_000, 10, out));        // 60 s depois: fora da janela de 10 s
        assertEquals(42f, b.latest(T0 + 5000, 10), 0f);
        assertTrue(Float.isNaN(b.latest(T0 + 11_000, 10)));      // mais velha que 10 s: sem leitura
    }

    @Test public void maisDeUmaAmostraNoMesmoSegundoValeAUltima() {
        SeriesBuffer b = new SeriesBuffer();
        b.push(T0 + 100, 1f);
        b.push(T0 + 900, 2f);
        assertEquals(2f, b.latest(T0 + 900, 5), 0f);
    }

    @Test public void voltaCircularSobrescreveSemMisturar() {
        SeriesBuffer b = new SeriesBuffer();
        for (int i = 0; i < SeriesBuffer.CAPACITY + 10; i++) b.push(T0 + i * 1000L, i);
        float[] out = new float[SeriesBuffer.CAPACITY];
        long now = T0 + (SeriesBuffer.CAPACITY + 9) * 1000L;
        assertEquals(SeriesBuffer.CAPACITY, b.window(now, SeriesBuffer.CAPACITY, out));
        assertEquals(10f, out[0], 0f);
        assertEquals((float) (SeriesBuffer.CAPACITY + 9), out[SeriesBuffer.CAPACITY - 1], 0f);
    }

    @Test public void clearApagaTudo() {
        SeriesBuffer b = new SeriesBuffer();
        b.push(T0, 1f);
        b.clear();
        assertTrue(Float.isNaN(b.latest(T0, 10)));
    }

    @Test public void janelaMaiorQueOBufferEOutLimitada() {
        SeriesBuffer b = new SeriesBuffer();
        float[] out = new float[3];
        b.push(T0, 1f);
        assertEquals(1, b.window(T0, 5000, out));   // limitada a out.length, sem exceção
    }

    @Test public void relogioParaTrasDescartaAmostrasFuturas() {
        SeriesBuffer b = new SeriesBuffer();
        for (int i = 0; i < 20; i++) b.push(T0 + i * 1000L, 10f + i);
        b.push(T0 - 600_000L, 99f);                               // relógio voltou 10 min
        float[] out = new float[10];
        assertEquals(1, b.window(T0 - 600_000L, 10, out));        // só a amostra nova
        assertEquals(99f, b.latest(T0 - 600_000L, 3), 0f);
        assertEquals(0, b.window(T0 + 19_000L, 10, out));         // nada "do futuro" na janela antiga
        b.push(T0 - 600_000L + 1000L, 100f);                      // jitter pequeno para trás (<= 2 s) não limpa
        b.push(T0 - 600_000L + 500L, 101f);
        assertEquals(100f, b.latest(T0 - 600_000L + 1000L, 0), 0f);
    }
}
