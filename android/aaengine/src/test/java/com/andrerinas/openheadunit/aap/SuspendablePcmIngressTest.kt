package com.andrerinas.openheadunit.aap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P2-11. Sink PCM FALSO: conta blocos e cauda. Harness JVM do portão de entrada do PCM; NÃO prova som, USB real nem o mixer do
 * Android (o encaixe em AapAudio/AapMessageHandlerType é conferido por leitura de código: o ACK está no `finally` do handler).
 */
class SuspendablePcmIngressTest {
    private class FakeSink : SuspendablePcmIngress.Sink {
        val written = ArrayList<Int>()      // um id por bloco recebido
        var queuedTail = 0                  // blocos "enfileirados" que tocariam depois da pausa
        var discards = 0
        override fun write(channel: Int, start: Int, buf: ByteArray, len: Int) { written.add(buf[start].toInt()); queuedTail++ }
        override fun discardQueued() { discards++; queuedTail = 0 }
    }

    private fun block(id: Int) = byteArrayOf(id.toByte(), 0, 0, 0)

    @Test fun suspendidoNenhumBlocoNovoChegaAoSink_eAcaudaEhDescartada() {
        val s = FakeSink(); val g = SuspendablePcmIngress(s)
        assertTrue(g.offer(1, 0, block(1), 4)); assertTrue(g.offer(1, 0, block(2), 4))
        assertEquals(2, s.queuedTail)
        g.setSuspended(true)
        assertEquals("cauda enfileirada descartada", 0, s.queuedTail)
        for (i in 10..40) assertFalse(g.offer(1, 0, block(i), 4))     // 'ré' dura 31 blocos
        assertEquals(listOf(1, 2), s.written)
        assertEquals(31, g.droppedBlocks.toInt())
    }

    @Test fun retomadaSemDespejoDeSomAcumulado() {
        val s = FakeSink(); val g = SuspendablePcmIngress(s)
        g.setSuspended(true)
        repeat(100) { g.offer(1, 0, block(it), 4) }
        g.setSuspended(false)
        assertEquals("nada acumulado para despejar", 0, s.queuedTail)
        assertTrue(s.written.isEmpty())
        assertTrue(g.offer(1, 0, block(99), 4))                       // só o bloco novo chega
        assertEquals(listOf(99), s.written)
    }

    @Test fun suspensaoDefinidaAntesDoTransportStartedValeParaOTransporteNovo() {
        // CommManager cria o AapAudio/portão já fechado quando a razão foi definida antes de o transporte existir
        val s = FakeSink(); val g = SuspendablePcmIngress(s, initiallySuspended = true)
        assertTrue(g.suspended)
        assertFalse(g.offer(1, 0, block(1), 4))
        assertTrue(s.written.isEmpty())
        g.setSuspended(false)
        assertTrue(g.offer(1, 0, block(2), 4))
    }

    @Test fun reafirmarOMesmoEstadoNaoRepeteDescarte_nemReabreSemQuerer() {
        val s = FakeSink(); val g = SuspendablePcmIngress(s)
        g.setSuspended(true); g.setSuspended(true)
        assertEquals(1, s.discards)
        g.setSuspended(false); g.setSuspended(false)
        assertEquals(1, s.discards)
    }

    @Test fun minimizadoNaoUsaOPortao_somContinua() {
        // minimizado/dividido/cheio não chamam setSuspended (só ré/chamada, via suspendMask): o PCM segue entregue
        val s = FakeSink(); val g = SuspendablePcmIngress(s)
        repeat(50) { assertTrue(g.offer(2, 0, block(it), 4)) }
        assertEquals(50, s.written.size)
        assertEquals(0, g.droppedBlocks.toInt())
    }

    @Test fun cadaOfertaDescartadaAindaPermiteOAckDoChamador() {
        // contrato: offer devolve false (descartado) sem lançar; o handler dá o ACK no finally independentemente do retorno
        val s = FakeSink(); val g = SuspendablePcmIngress(s); g.setSuspended(true)
        var acks = 0
        repeat(20) { try { g.offer(1, 0, block(it), 4) } finally { acks++ } }
        assertEquals(20, acks)
    }

    @Test fun reRazaoSeguidaDeOutraSoReabreQuandoAultimaSai() {
        // o motor liga o portão com suspendMask != 0: ré e chamada em qualquer ordem
        val s = FakeSink(); val g = SuspendablePcmIngress(s)
        var mask = 0
        fun set(bit: Int, on: Boolean) { mask = if (on) mask or bit else mask and bit.inv(); g.setSuspended(mask != 0) }
        set(1, true); set(2, true); set(1, false)
        assertFalse(g.offer(1, 0, block(1), 4))
        set(2, false)
        assertTrue(g.offer(1, 0, block(2), 4))
        set(2, true); set(1, true); set(2, false)
        assertFalse(g.offer(1, 0, block(3), 4))
        set(1, false)
        assertTrue(g.offer(1, 0, block(4), 4))
        assertEquals(2, s.discards)
    }
}
