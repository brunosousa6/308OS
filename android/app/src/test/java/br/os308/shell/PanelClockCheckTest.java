package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

import br.os308.shell.vehicle.PanelClockCheck;
import br.os308.shell.vehicle.RaiseFrameBook;

/**
 * C42 — verificação do relógio do painel ({@link PanelClockCheck}, lógica pura, relógio de parede INJETADO): sem referência
 * (GPS/celular) o resultado é NÃO verificado, nunca "hora certa"; central que ligou com data antiga nunca vira "hora certa";
 * diferença acima de 1 min avisa e pede o ajuste; amostra de referência projetada pela idade; decodificação do 0xA6 com as
 * amostras REAIS do campo 15/12/2026 (logcat_part11.txt). Puro (JVM, relógio falso); na central segue NÃO_TESTADO_CARRO.
 */
public class PanelClockCheckTest {
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");

    /** Époch UTC (mesma forma do RaiseLifecycleTest.utc — duplicado porque lá é package-private). */
    private static long utc(int y, int mo, int d, int h, int mi) {
        Calendar c = Calendar.getInstance(UTC);
        c.setLenient(false);
        c.clear();
        c.set(y, mo - 1, d, h, mi, 0);
        return c.getTimeInMillis();
    }

    /** Agora fictício: 18/12/2026 12:00 UTC. */
    private static final long NOW = utc(2026, 12, 18, 12, 0);

    /** Monta FD 08 A6 aa mm dd hh mi ck (ck = soma(len..payload) &amp; 0xFF, a regra confirmada do firmware). */
    private static String a6(int aa, int mm, int dd, int hh, int mi) {
        int sum = 0x08 + 0xA6 + aa + mm + dd + hh + mi;
        return String.format(Locale.ROOT, "FD08A6%02X%02X%02X%02X%02X%02X", aa, mm, dd, hh, mi, sum & 0xFF);
    }

    // ------------------------------------------------------------------ sem referência: nunca "hora certa" (aceite do C42)

    @Test public void semReferenciaFicaNaoVerificadoNuncaHoraCerta() {
        PanelClockCheck.Result r = PanelClockCheck.evaluate(NOW, null);
        assertEquals(PanelClockCheck.Status.UNVERIFIED_NO_REFERENCE, r.status);
        assertFalse("sem referência não abre o ajuste sozinho", r.openTimeSettings);
        assertEquals("sem comparação, sem diferença", Long.MIN_VALUE, r.diffMs);
        assertTrue(r.text, r.text.contains("Não verificado"));
        assertFalse("sem referência o app NÃO afirma que confere", r.text.contains("Confere"));
    }

    // ------------------------------------------------------------------ data antiga de boot nunca vira "hora certa" (aceite do C42)

    @Test public void centralComDataAntigaDeBootNuncaViraHoraCerta() {
        // típico de boot sem GPS: relógio parado em 2016
        PanelClockCheck.Result r = PanelClockCheck.evaluate(utc(2016, 3, 1, 8, 0), null);
        assertEquals(PanelClockCheck.Status.STALE_BOOT_DATE, r.status);
        assertTrue("data antiga AVISA e abre o ajuste", r.openTimeSettings);
        assertTrue(r.text, r.text.toLowerCase(Locale.ROOT).contains("data antiga"));
        assertFalse("boot com data antiga NUNCA confere", r.text.contains("Confere"));

        // piso do contrato: um ms antes é antiga; no piso, sem referência segue "não verificado"
        assertEquals(PanelClockCheck.Status.STALE_BOOT_DATE,
                PanelClockCheck.evaluate(PanelClockCheck.EARLIEST_PLAUSIBLE_MS - 1, null).status);
        assertEquals(PanelClockCheck.Status.UNVERIFIED_NO_REFERENCE,
                PanelClockCheck.evaluate(PanelClockCheck.EARLIEST_PLAUSIBLE_MS, null).status);
        assertEquals("piso = 2024-01-01T00:00:00Z", utc(2024, 1, 1, 0, 0), PanelClockCheck.EARLIEST_PLAUSIBLE_MS);

        // com referência boa, a data antiga TEM PRIORIDADE (fato mais acionável): avisa igual, nunca "confere"
        PanelClockCheck.Result comRef = PanelClockCheck.evaluate(utc(2016, 3, 1, 8, 0),
                new PanelClockCheck.Reference("GPS", NOW, 0));
        assertEquals(PanelClockCheck.Status.STALE_BOOT_DATE, comRef.status);
        assertTrue(comRef.openTimeSettings);
    }

    // ------------------------------------------------------------------ diferença acima de 1 min: avisar e abrir o ajuste

    @Test public void diferencaAcimaDeUmMinAvisaEPedeOAjusteNasDuasDirecoes() {
        // Android 5 min adiantado frente ao GPS
        PanelClockCheck.Result r = PanelClockCheck.evaluate(NOW, new PanelClockCheck.Reference("GPS", NOW - 5 * 60_000L, 0));
        assertEquals(PanelClockCheck.Status.OFF_MORE_THAN_TOLERANCE, r.status);
        assertTrue("acima de 1 min AVISA e abre o ajuste", r.openTimeSettings);
        assertEquals(5 * 60_000L, r.diffMs);
        assertTrue(r.text, r.text.contains("adiantada"));

        // Android 90 s atrasado frente ao celular
        PanelClockCheck.Result a = PanelClockCheck.evaluate(NOW, new PanelClockCheck.Reference("celular", NOW + 90_000L, 0));
        assertEquals(PanelClockCheck.Status.OFF_MORE_THAN_TOLERANCE, a.status);
        assertEquals(-90_000L, a.diffMs);
        assertTrue(a.text, a.text.contains("atrasada"));
    }

    @Test public void dentroDaToleranciaConfereComBordaExataDeUmMinuto() {
        assertEquals(PanelClockCheck.Status.MATCHES_REFERENCE,
                PanelClockCheck.evaluate(NOW, new PanelClockCheck.Reference("GPS", NOW, 0)).status);
        // exatamente 1 min: ainda dentro ("acima de 1 min" é o que avisa)
        assertEquals(PanelClockCheck.Status.MATCHES_REFERENCE,
                PanelClockCheck.evaluate(NOW, new PanelClockCheck.Reference("celular", NOW - 60_000L, 0)).status);
        assertEquals(PanelClockCheck.Status.MATCHES_REFERENCE,
                PanelClockCheck.evaluate(NOW, new PanelClockCheck.Reference("celular", NOW + 60_000L, 0)).status);
        // 1 ms acima da borda: avisa
        assertEquals(PanelClockCheck.Status.OFF_MORE_THAN_TOLERANCE,
                PanelClockCheck.evaluate(NOW, new PanelClockCheck.Reference("celular", NOW - 60_001L, 0)).status);
        PanelClockCheck.Result ok = PanelClockCheck.evaluate(NOW, new PanelClockCheck.Reference("GPS", NOW - 45_000L, 0));
        assertEquals("único caminho que afirma: confere", "Confere", ok.text.substring(0, 7));
        assertEquals("0 s", PanelClockCheck.durText(0));
        assertEquals("45 s", PanelClockCheck.durText(45_000L));
        assertEquals("5 min 03 s", PanelClockCheck.durText(303_000L));
    }

    // ------------------------------------------------------------------ amostra de referência: projeção pela idade

    @Test public void amostraDeReferenciaEProjetadaParaAgoraPelaIdade() {
        // GPS fix de 10 min atrás (hora do fix = 10 min atrás): projetado para agora → confere
        assertEquals(PanelClockCheck.Status.MATCHES_REFERENCE,
                PanelClockCheck.evaluate(NOW, new PanelClockCheck.Reference("GPS", NOW - 10 * 60_000L, 10 * 60_000L)).status);
        // mesma hora de amostra com idade zero: a projeção fica 10 min atrás → avisa
        PanelClockCheck.Result r = PanelClockCheck.evaluate(NOW, new PanelClockCheck.Reference("GPS", NOW - 10 * 60_000L, 0));
        assertEquals(PanelClockCheck.Status.OFF_MORE_THAN_TOLERANCE, r.status);
        assertEquals(10 * 60_000L, r.diffMs);
    }

    @Test public void referenciaVelhaDemaisOuAbsurdaNaoEConfiavel() {
        // idade no limite: usada (projeção confere)
        assertEquals(PanelClockCheck.Status.MATCHES_REFERENCE, PanelClockCheck.evaluate(NOW,
                new PanelClockCheck.Reference("GPS", NOW - PanelClockCheck.REF_MAX_AGE_MS, PanelClockCheck.REF_MAX_AGE_MS)).status);
        // 1 ms acima do prazo: não usada → não verificado, nunca "confere"
        assertEquals(PanelClockCheck.Status.UNVERIFIED_NO_REFERENCE, PanelClockCheck.evaluate(NOW,
                new PanelClockCheck.Reference("GPS", NOW - PanelClockCheck.REF_MAX_AGE_MS - 1,
                        PanelClockCheck.REF_MAX_AGE_MS + 1)).status);
        // idade negativa: impossível → não usada
        assertEquals(PanelClockCheck.Status.UNVERIFIED_NO_REFERENCE,
                PanelClockCheck.evaluate(NOW, new PanelClockCheck.Reference("GPS", NOW, -1)).status);
        // hora da amostra absurda (époch 0): não é referência de verdade
        assertEquals(PanelClockCheck.Status.UNVERIFIED_NO_REFERENCE,
                PanelClockCheck.evaluate(NOW, new PanelClockCheck.Reference("celular", 0, 0)).status);
    }

    // ------------------------------------------------------------------ relógio injetado: a lógica nunca lê o sistema direto

    /** Relógio de parede falso (hora civil, só anda quando o teste manda). */
    private static final class FakeWall implements PanelClockCheck.WallClock {
        long t;
        FakeWall(long start) { t = start; }

        @Override public long nowMs() { return t; }
    }

    @Test public void horaVemDoRelogioInjetadoNaoDoSistema() {
        FakeWall w = new FakeWall(NOW);
        PanelClockCheck c = new PanelClockCheck(w);
        assertEquals(NOW, c.nowWallMs());
        assertEquals(PanelClockCheck.Status.UNVERIFIED_NO_REFERENCE, c.check(null).status);

        w.t = utc(2016, 1, 2, 3, 4);   // relógio falso numa data antiga de boot
        PanelClockCheck.Result antiga = c.check(null);
        assertEquals("a data antiga veio do relógio INJETADO (o sistema real está depois de 2024)",
                PanelClockCheck.Status.STALE_BOOT_DATE, antiga.status);

        w.t = NOW + 5 * 60_000L;   // fake 5 min adiantado frente ao GPS
        assertEquals(PanelClockCheck.Status.OFF_MORE_THAN_TOLERANCE,
                c.check(new PanelClockCheck.Reference("GPS", NOW, 0)).status);
    }

    // ------------------------------------------------------------------ quadro 0xA6: amostras reais do campo 15/12/2026

    @Test public void decodificaOsQuadros0xA6ReaisDoCampo() {
        // logcat_part11.txt linha 96870: TIME_SET 19:28:20 → FD08A61A0C0F131C12 = 15/12/2026 19:28
        PanelClockCheck.A6 a = PanelClockCheck.decodeA6("FD08A61A0C0F131C12");
        assertNotNull(a);
        assertEquals(2026, a.year);
        assertEquals(12, a.month);
        assertEquals(15, a.day);
        assertEquals(19, a.hour);
        assertEquals(28, a.minute);
        assertEquals("15/12/2026 19:28", a.text());
        assertEquals(Long.valueOf(utc(2026, 12, 15, 19, 28)), a.epochMs(UTC));

        // linha 98024 (TIME_TICK 19:29:00) e linha 9237 (18:51): mesma moldura, minutos diferentes
        assertEquals("15/12/2026 19:29", PanelClockCheck.decodeA6("FD08A61A0C0F131D13").text());
        assertEquals("15/12/2026 18:51", PanelClockCheck.decodeA6("FD08A61A0C0F123328").text());
    }

    @Test public void quadro0xA6MolduraSomaOuFaixaErradaNuncaDecodifica() {
        assertNull(PanelClockCheck.decodeA6(null));
        assertNull(PanelClockCheck.decodeA6(""));
        assertNull(PanelClockCheck.decodeA6("FD08A61A0C0F131C1"));     // comprimento ímpar
        assertNull(PanelClockCheck.decodeA6("FD08A6"));                // curto demais
        assertNull(PanelClockCheck.decodeA6("FE08A61A0C0F131C12"));   // não é FD
        assertNull(PanelClockCheck.decodeA6("FD07A61A0C0F131C11"));   // len não é 08
        assertNull(PanelClockCheck.decodeA6("FD08A61A0C0F131C13"));   // soma errada (ck 12→13)
        assertNull(PanelClockCheck.decodeA6("FD08341A0C0F131CA0"));   // tipo não é 0xA6

        // faixas impossíveis dentro de uma moldura íntegra: nunca decodifica
        assertNull(PanelClockCheck.decodeA6(a6(0x1A, 0x00, 0x0F, 0x13, 0x1C)));   // mês 0
        assertNull(PanelClockCheck.decodeA6(a6(0x1A, 0x0D, 0x0F, 0x13, 0x1C)));   // mês 13
        assertNull(PanelClockCheck.decodeA6(a6(0x1A, 0x0C, 0x00, 0x13, 0x1C)));   // dia 0
        assertNull(PanelClockCheck.decodeA6(a6(0x1A, 0x0C, 0x20, 0x13, 0x1C)));   // dia 32
        assertNull(PanelClockCheck.decodeA6(a6(0x1A, 0x0C, 0x0F, 0x18, 0x1C)));   // hora 24
        assertNull(PanelClockCheck.decodeA6(a6(0x1A, 0x0C, 0x0F, 0x13, 0x3C)));   // minuto 60

        // o helper gera moldura íntegra (prova do contrário): decodifica normal
        assertEquals("15/12/2026 19:28", PanelClockCheck.decodeA6(a6(0x1A, 0x0C, 0x0F, 0x13, 0x1C)).text());

        // dia 31 num mês curto: o byte permite, o calendário não — data civil indisponível, sem inventar
        PanelClockCheck.A6 impossivel = PanelClockCheck.decodeA6(a6(0x1A, 0x02, 0x1F, 0x13, 0x1C));
        assertNotNull("31/02 decodifica (byte válido) para MOSTRAR o que foi enviado", impossivel);
        assertNull("mas não vira data civil", impossivel.epochMs(UTC));
    }

    // ------------------------------------------------------------------ caminho da tela: livro da Caixa CAN entrega o 0xA6

    @Test public void livroDaCaixaCanEntregaO0xA6ParaDecodificar() {
        RaiseFrameBook book = new RaiseFrameBook();
        book.onHex("FD08A61A0C0F131C12", 1_000_000L, 0, 1_000_000L, false);
        RaiseFrameBook.Entry e = null;
        for (RaiseFrameBook.Entry x : book.entries()) if (x.type == 0xA6) { e = x; break; }
        assertNotNull("0xA6 fora do catálogo vira cartão não catalogado do livro (C39)", e);
        assertTrue(e.seen);
        PanelClockCheck.A6 d = PanelClockCheck.decodeA6(e.hex);
        assertNotNull(d);
        assertEquals("15/12/2026 19:28", d.text());
    }
}
