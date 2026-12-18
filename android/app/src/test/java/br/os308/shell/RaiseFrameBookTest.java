package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

import br.os308.shell.vehicle.RaiseConfidence;
import br.os308.shell.vehicle.RaiseFrameBook;

/**
 * C39 — livro de cartões da Caixa CAN: catálogo do doc 06 (um cartão por tipo, inclusive os ignorados), valor/idade/mudanças
 * com grau, quadro com soma errada CONTADO e nunca exibido, tipo fora do catálogo em hexadecimal com mudança destacável e
 * fonte parada sem apagar nada. Puro (JVM, relógio falso); ao vivo na central segue NÃO_TESTADO_CARRO.
 */
public class RaiseFrameBookTest {
    /** Mesmo Trip A real do RaiseObservationTest: 10,3 L/100 km · 41 km/h · 61 km. */
    private static final String H34A = "FD093400670029003D0A";

    private final FakeMono mono = new FakeMono(2_000_000L);

    /** Monta um quadro FD íntegro: FD len tipo payload ck (ck = soma len..payload &amp; 0xFF, como o firmware). */
    private static String fd(int type, int... payload) {
        StringBuilder b = new StringBuilder("FD");
        int len = payload.length + 3;   // regra de campo: len = total-1 (conta o próprio byte len)
        append(b, len);
        append(b, type);
        int sum = len + type;
        for (int p : payload) {
            append(b, p);
            sum += p;
        }
        append(b, sum);
        return b.toString();
    }

    private static void append(StringBuilder b, int v) { b.append(String.format("%02X", v & 255)); }

    private static int indexOfType(List<RaiseFrameBook.Entry> es, int type) {
        for (int i = 0; i < es.size(); i++) if (es.get(i).type == type) return i;
        return -1;
    }

    private static RaiseFrameBook.Entry entryOf(RaiseFrameBook book, int type) {
        List<RaiseFrameBook.Entry> es = book.entries();
        int i = indexOfType(es, type);
        assertTrue("cartão do tipo 0x" + Integer.toHexString(type) + " deve existir", i >= 0);
        return es.get(i);
    }

    // ------------------------------------------------------------------ catálogo (item 1 e 2 do card)

    @Test public void catalogoDoDoc06UmCartaoPorTipo() {
        RaiseFrameBook b = new RaiseFrameBook();
        List<RaiseFrameBook.Entry> es = b.entries();
        assertEquals(RaiseFrameBook.catalogSize(), es.size());
        for (RaiseFrameBook.Entry e : es) {
            assertFalse("sem quadro, sem valor exibido", e.seen);
            assertNull(e.hex);
            assertEquals("sem quadro, nada mudou", 0, e.changes);
            assertEquals("idade desconhecida sem quadro", -1L, e.ageMs(mono.nowMs()));
            assertFalse(e.changedRecently(mono.nowMs(), 5000));
        }
        // item 2: tipos que a NWD recebe e o app ignorava precisam de cartão
        int[] ignorados = {0x37, 0x38, 0x3A, 0x3B, 0x3D, 0x3F};
        for (int t : ignorados) {
            assertTrue("tipo ignorado sem cartão: 0x" + Integer.toHexString(t), indexOfType(es, t) >= 0);
            assertEquals(RaiseFrameBook.Kind.NAMED, es.get(indexOfType(es, t)).kind);
        }
        assertEquals("Avisos do painel (talvez a reserva)", es.get(indexOfType(es, 0x37)).name);
        assertEquals("Ajustes do carro", es.get(indexOfType(es, 0x38)).name);
        assertEquals("Diagnóstico PSA", es.get(indexOfType(es, 0x3A)).name);
        for (int t : new int[] {0x3B, 0x3D, 0x3F}) assertEquals("Piloto e limitador", es.get(indexOfType(es, t)).name);
        assertEquals("Comum (velocidade, setas, cintos)", es.get(indexOfType(es, 0x7D)).name);
        assertEquals("Temperatura externa, portas, capô", es.get(indexOfType(es, 0x36)).name);
        for (int t : new int[] {0x33, 0x34, 0x35}) assertEquals(RaiseFrameBook.Kind.DECODED, es.get(indexOfType(es, t)).kind);
    }

    // ------------------------------------------------------------------ quadro decodificado (item 1)

    @Test public void tripADecodificaComGrauIdadeEMudancas() {
        RaiseFrameBook b = new RaiseFrameBook();
        b.onHex(H34A, mono.nowMs(), 1_000L, mono.nowMs(), false);
        mono.advance(2000);
        RaiseFrameBook.Entry a = entryOf(b, 0x34);
        assertTrue(a.seen);
        assertEquals(H34A, a.hex);
        assertEquals(2000L, a.ageMs(mono.nowMs()));
        assertEquals("primeiro quadro não é mudança", 0, a.changes);
        assertFalse(a.simulated);
        assertEquals(3, a.fields.size());
        assertEquals(10.3f, a.fields.get(0).value, 0.001f);   // consumo médio A: confirmado (2 amostras de painel)
        assertEquals("L/100 km", a.fields.get(0).unit);
        assertEquals(RaiseConfidence.Grade.CONFIRMED, a.fields.get(0).grade);
        assertEquals(41f, a.fields.get(1).value, 0.001f);      // velocidade média A: provável
        assertEquals("km/h", a.fields.get(1).unit);
        assertEquals(RaiseConfidence.Grade.PROBABLE, a.fields.get(1).grade);
        assertEquals(61f, a.fields.get(2).value, 0.001f);      // distância A: provável
        assertEquals(RaiseConfidence.Grade.PROBABLE, a.fields.get(2).grade);
    }

    @Test public void grausDeCertezaNosRotulosDoCard() {
        assertEquals("confirmado", RaiseFrameBook.gradeText(RaiseConfidence.Grade.CONFIRMED));
        assertEquals("a confirmar", RaiseFrameBook.gradeText(RaiseConfidence.Grade.PROBABLE));
        assertEquals("desconhecido", RaiseFrameBook.gradeText(RaiseConfidence.Grade.UNVERIFIED));
    }

    @Test public void quadroDiferenteContaMudancaEDestaqueRecente() {
        RaiseFrameBook b = new RaiseFrameBook();
        b.onHex(H34A, mono.nowMs(), 0, mono.nowMs(), false);
        mono.advance(1000);
        String outro = fd(0x34, 0x00, 0x60, 0x00, 0x32, 0x00, 0x46);
        b.onHex(outro, mono.nowMs(), 0, mono.nowMs(), false);
        RaiseFrameBook.Entry a = entryOf(b, 0x34);
        assertEquals(1, a.changes);
        assertTrue("mudou agora: destaque ligado", a.changedRecently(mono.nowMs(), 5000));
        mono.advance(10_000);
        assertFalse("janela passou: destaque desligado", a.changedRecently(mono.nowMs(), 5000));
    }

    @Test public void quadroRepetidoNaoContaMudanca() {
        RaiseFrameBook b = new RaiseFrameBook();
        b.onHex(H34A, mono.nowMs(), 0, mono.nowMs(), false);
        mono.advance(500);
        b.onHex(H34A, mono.nowMs(), 0, mono.nowMs(), false);
        RaiseFrameBook.Entry a = entryOf(b, 0x34);
        assertEquals("repetido renova a chegada, não a conta de mudanças", 0, a.changes);
        assertEquals("repetido agora: idade zero (publicação do último recebido)", 0L, a.ageMs(mono.nowMs()));
    }

    // ------------------------------------------------------------------ soma errada (aceite do C39)

    @Test public void somaErradaEContadaENuncaExibida() {
        RaiseFrameBook b = new RaiseFrameBook();
        b.onHex(H34A, mono.nowMs(), 0, mono.nowMs(), false);
        String ruim = H34A.substring(0, H34A.length() - 2) + "0B";   // checksum +1: soma errada
        b.onHex(ruim, mono.nowMs(), 0, mono.nowMs(), false);
        RaiseFrameBook.Entry a = entryOf(b, 0x34);
        assertEquals(1, a.refused);
        assertEquals("quadro com soma errada nunca vira valor", H34A, a.hex);
        assertEquals(10.3f, a.fields.get(0).value, 0.001f);   // valor segue o do último ÍNTEGRO
        assertEquals(0, a.changes);
    }

    // ------------------------------------------------------------------ tipos não decodificados (itens 2 e 3)

    @Test public void tipoNomeadoMostraHexSemDecodificar() {
        RaiseFrameBook b = new RaiseFrameBook();
        String f = fd(0x37, 0x01, 0x02, 0x03, 0x04);
        b.onHex(f, mono.nowMs(), 0, mono.nowMs(), false);
        RaiseFrameBook.Entry e = entryOf(b, 0x37);
        assertTrue(e.seen);
        assertEquals(f, e.hex);
        assertTrue("conteúdo desconhecido: sem linha de valor", e.fields.isEmpty());
        assertEquals(RaiseFrameBook.Kind.NAMED, e.kind);
    }

    @Test public void tipoForaDoCatalogoGanhaCartaoNaoCatalogadoEmHex() {
        RaiseFrameBook b = new RaiseFrameBook();
        String f1 = fd(0x99, 0xDE, 0xAD);
        b.onHex(f1, mono.nowMs(), 0, mono.nowMs(), true);   // replay/captura de laboratório: simulado
        List<RaiseFrameBook.Entry> es = b.entries();
        assertEquals(RaiseFrameBook.catalogSize() + 1, es.size());
        RaiseFrameBook.Entry e = es.get(es.size() - 1);   // não catalogados entram depois do catálogo fixo
        assertEquals(0x99, e.type);
        assertEquals(RaiseFrameBook.Kind.UNKNOWN, e.kind);
        assertTrue(e.name, e.name.contains("Não catalogado"));
        assertEquals(f1, e.hex);
        assertTrue("replay é sempre simulado", e.simulated);
        b.onHex(fd(0x99, 0xDE, 0xAE), mono.nowMs(), 0, mono.nowMs(), true);
        assertEquals("hex muda: conta para o destaque da tela", 1, entryOf(b, 0x99).changes);
    }

    @Test public void molduraErradaEContadaSemCartaoNovo() {
        RaiseFrameBook b = new RaiseFrameBook();
        b.onHex("XYZ", 0, 0, mono.nowMs(), false);   // nem é hexadecimal
        b.onHex("FD0", 0, 0, mono.nowMs(), false);   // comprimento ímpar
        b.onHex("AB093400670029003D0A", 0, 0, mono.nowMs(), false);   // não é FD nem 2E
        b.onHex("FD0534", 0, 0, mono.nowMs(), false);   // curto demais para ter tipo e soma
        assertEquals(4, b.malformed());
        assertEquals("moldura errada não cria cartão", RaiseFrameBook.catalogSize(), b.entries().size());
    }

    @Test public void quadroLegado2EDecodificaComGrauDesconhecido() {
        RaiseFrameBook b = new RaiseFrameBook();
        b.onHex("2E340600670029003DF8", mono.nowMs(), 0, mono.nowMs(), false);   // 2E legado íntegro
        RaiseFrameBook.Entry a = entryOf(b, 0x34);
        assertTrue(a.seen);
        assertEquals(10.3f, a.fields.get(0).value, 0.001f);
        assertEquals("formato 2E: unidade a confirmar", "", a.fields.get(0).unit);
        assertEquals(RaiseConfidence.Grade.UNVERIFIED, a.fields.get(0).grade);
        assertEquals(0, a.fields.get(0).samples);
    }

    // ------------------------------------------------------------------ fonte parada (item 4)

    @Test public void leitorParadoDeixaMotivoSemApagarCartoes() {
        RaiseFrameBook b = new RaiseFrameBook();
        b.onHex(H34A, mono.nowMs(), 0, mono.nowMs(), false);
        b.readerStopped("leitor NWD parado");
        assertEquals("leitor NWD parado", b.downReason());
        RaiseFrameBook.Entry a = entryOf(b, 0x34);
        assertTrue("cartão segue de pé, envelhecendo", a.seen);
        assertEquals(H34A, a.hex);
        mono.advance(30_000);
        assertEquals(30_000L, a.ageMs(mono.nowMs()));
        b.onHex(H34A, mono.nowMs(), 0, mono.nowMs(), false);   // quadro novo: fonte viva de novo
        assertNull(b.downReason());
        assertEquals("chegada renovada: idade zero no cartão vivo", 0L, entryOf(b, 0x34).ageMs(mono.nowMs()));
    }
}
