package com.andrerinas.openheadunit.aap

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/**
 * Re-sincronização por assinatura do VERSION_RESPONSE (campo 2026-12-05). Só fixtures sintéticas de bytes (nenhum conteúdo
 * real do telefone). Prova o analisador e o contrato de leitura sem excesso; NÃO prova que o telefone responda enquanto
 * ainda despeja vídeo (isso é **não verificado** até um teste de campo).
 */
class VersionResponseResyncTest {

    private fun response(major: Int = 1, minor: Int = 7, status: Int = 0, extra: Int = 0): ByteArray {
        val len = 8 + extra
        val b = ByteArray(4 + len)
        b[1] = 3
        b[2] = (len shr 8).toByte(); b[3] = len.toByte()
        b[5] = 2
        b[6] = (major shr 8).toByte(); b[7] = major.toByte()
        b[8] = (minor shr 8).toByte(); b[9] = minor.toByte()
        b[10] = (status shr 8).toByte(); b[11] = status.toByte()
        return b
    }

    /** Lixo sintético sem nenhum 0x00 (não pode começar candidato), de tamanho n; o byte 1 (flags) é 0x11: cabeçalho em claro inválido. */
    private fun junk(n: Int, seed: Long = 1): ByteArray {
        val r = Random(seed)
        return ByteArray(n) { (1 + r.nextInt(255)).toByte() }.also { if (n > 1) it[1] = 0x11 }
    }

    /** Conexão falsa com buffer interno (como a USB): serve até `length` bytes; sem dados = leitura ociosa. */
    private class Wire(private val data: ByteArray) {
        var pos = 0
        var t = 0L
        var maxRead = 0
        fun receive(buf: ByteArray, length: Int, timeout: Int): Int {
            t += 1
            val n = minOf(length, data.size - pos)
            if (n <= 0) { t += timeout; return 0 }
            maxRead = maxOf(maxRead, length)
            System.arraycopy(data, pos, buf, 0, n)
            pos += n
            return n
        }
    }

    private fun reader(w: Wire) = HandshakeFrameReader({ w.t }, 100, true) { b, l, to -> w.receive(b, l, to) }

    @Test fun achaRespostaDepoisDeLixo() {
        val s = VersionResponseResync()
        val resp = response()
        val data = junk(500) + resp
        assertNull(s.feed(data, 0, 500))
        assertArrayEquals(resp, s.feed(data, 500, resp.size))
        assertEquals(500L, s.discarded)
    }

    @Test fun respostaComOpcoesAposOCabecalho() {
        val s = VersionResponseResync()
        val resp = response(extra = 20)
        assertArrayEquals(resp, s.feed(resp, 0, resp.size))
    }

    @Test fun respostaPartidaEmLeiturasPequenas() {
        val s = VersionResponseResync()
        val resp = response(status = 0xFFFF)
        var got: ByteArray? = null
        for (b in resp) got = s.feed(byteArrayOf(b), 0, 1) ?: got
        assertArrayEquals(resp, got)
    }

    @Test fun candidatosFalsosNaoSaoAceitos() {
        val s = VersionResponseResync()
        // 00 03 00 08 00 02 mas major 0 (invalido), e depois comprimento fora da faixa, e canal/flags errados
        val fake1 = response(major = 0)
        val fake2 = response().also { it[3] = 4 }          // length 4 < 8
        val fake3 = response().also { it[2] = 0x7F }       // length enorme
        val fake4 = response().also { it[1] = 1 }          // flags 1
        val fake5 = response().also { it[0] = 2 }          // canal 2
        val data = fake1 + fake2 + fake3 + fake4 + fake5 + junk(100)
        assertNull(s.feed(data, 0, data.size))
        val resp = response(major = 1, minor = 6)
        assertArrayEquals(resp, s.feed(resp, 0, resp.size))
    }

    @Test fun cabecalhoCandidatoDentroDeOutroCandidatoCompleta() {
        val s = VersionResponseResync()
        // "00 03 00 03" parece início mas morre (comprimento 3); a resposta real vem logo depois
        val resp = response()
        val data = byteArrayOf(0, 3, 0, 3) + resp
        assertArrayEquals(resp, s.feed(data, 0, data.size))
    }

    @Test fun limiteDeComprimento() {
        val ok = response(extra = VersionResponseResync.MAX_LENGTH - 8)
        assertArrayEquals(ok, VersionResponseResync().feed(ok, 0, ok.size))
        val big = response(extra = VersionResponseResync.MAX_LENGTH - 7)
        assertNull(VersionResponseResync().feed(big, 0, big.size))
    }

    @Test fun limiteDeBytesEncerra() {
        val s = VersionResponseResync(maxBytes = 1000)
        val d = junk(1200)
        s.feed(d, 0, 1200)
        assertTrue(s.exhausted)
    }

    @Test fun fluxoAleatorioNaoGeraFalsoPositivo() {
        // 2 MiB de bytes pseudoaleatórios COM zeros (estressa candidatos parciais "00 03"); só depois a resposta
        val r = Random(42)
        val noise = ByteArray(2 * 1024 * 1024) { r.nextInt(256).toByte() }
        val s = VersionResponseResync(maxBytes = Long.MAX_VALUE)
        val resp = response(major = 1, minor = 5)
        val data = noise + resp
        var off = 0
        var got: ByteArray? = null
        while (got == null && off < data.size) {
            val n = minOf(s.wanted(), data.size - off)
            assertTrue(n in 1..VersionResponseResync.MIN_FRAME)
            got = s.feed(data, off, n)
            off += n
        }
        assertArrayEquals(resp, got)
        assertEquals(data.size, off)    // não leu um byte além do quadro
    }

    // ---- via HandshakeFrameReader: semeado com o cabeçalho que já tinha sido consumido, sem ler além do quadro -------------

    @Test fun leitorLancaEResincronizaSemLerAlemDoQuadro() {
        val resp = response(minor = 7)
        val tail = byteArrayOf(0x11, 0x22, 0x33, 0x44, 0x55)     // o que viria depois (TLS ClientHello do telefone etc.)
        // os 4 primeiros bytes (7A 11 00 03) fazem o leitor lançar; o "00 03" semeado é o início da resposta real
        val data = byteArrayOf(0x7A, 0x11) + resp + tail
        val w = Wire(data)
        val rd = reader(w)
        var threw = false
        try { rd.readFrame(10_000) } catch (e: InvalidCleartextHeaderException) { threw = true }
        // o fluxo foi alinhado errado: o cabeçalho lido foi 7A 11 00 03 ... -> lança
        assertTrue(threw)
        val frame = rd.resyncVersionResponse(10_000)
        assertNotNull(frame)
        assertArrayEquals(resp, frame)
        assertEquals("a sobra tem de ficar na conexão", data.size - tail.size, w.pos)
        assertTrue(w.maxRead <= VersionResponseResync.MIN_FRAME)
        assertEquals(2L, rd.resyncDiscarded)
    }

    @Test fun lixoLongoAntesDaRespostaComVideoVelho() {
        // 300 KB de "vídeo velho" sintético (sem zeros) e então a resposta
        val resp = response(minor = 6, extra = 6)
        val data = junk(300_000, seed = 7) + resp + byteArrayOf(9, 9, 9)
        val w = Wire(data)
        val rd = reader(w)
        try { rd.readFrame(1_000_000) } catch (_: InvalidCleartextHeaderException) { }
        assertArrayEquals(resp, rd.resyncVersionResponse(1_000_000))
        assertEquals(data.size - 3, w.pos)
    }

    @Test fun semRespostaDevolveNullNoPrazo() {
        val w = Wire(junk(1000))
        val rd = reader(w)
        try { rd.readFrame(1_000_000) } catch (_: InvalidCleartextHeaderException) { }
        assertNull(rd.resyncVersionResponse(w.t + 2_000))
        assertTrue("o prazo é respeitado", w.t <= 2_000 + 200)
    }

    @Test fun limiteDeBytesDevolveNull() {
        val w = Wire(junk(100_000) + response())
        val rd = reader(w)
        try { rd.readFrame(1_000_000) } catch (_: InvalidCleartextHeaderException) { }
        assertNull(rd.resyncVersionResponse(1_000_000, maxBytes = 50_000))
        assertFalse(w.pos > 50_000 + VersionResponseResync.MIN_FRAME)
    }

    @Test fun excecaoDeCabecalhoInvalidoTemTipoProprio() {
        val w = Wire(junk(64))
        val rd = reader(w)
        var caught: java.io.IOException? = null
        try { rd.readFrame(10_000) } catch (e: java.io.IOException) { caught = e }
        assertTrue(caught is InvalidCleartextHeaderException)
        assertEquals("Invalid cleartext handshake header", caught!!.message)
    }
}
