package com.andrerinas.openheadunit.aap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Descarte de bytes velhos do USB antes do VersionRequest (campo 2026-12-04), com relógio e endpoint falsos. */
class StaleUsbDrainTest {

    /** Endpoint falso: despeja um quadro a cada 20 ms até [flowUntil]; leitura ociosa dura 100 ms; sem tempo para ler => nada. */
    private class FakePhone(private val flowUntil: Long) {
        var t = 0L
        var last = -1L
        var reads = 0
        fun read(deadline: Long): Boolean {
            reads++
            check(reads < 10_000) { "laço ocupado" }
            if (deadline - t < 100) return false
            if (t < flowUntil) { t += 20; last = t; return true }
            t += 100
            return false
        }
        fun drain(): StaleUsbDrain.Window {
            val w = StaleUsbDrain.Window(0)
            StaleUsbDrain.drain(w, { t }, { false }, { last }) { read(it) }
            return w
        }
    }

    @Test fun telefoneCaladoEncerraNaPrimeiraLeituraOciosa() {
        val p = FakePhone(flowUntil = 0)
        val w = p.drain()
        assertEquals(StaleUsbDrain.BASE_MS, w.deadlineMs)   // não estende
        assertEquals(100L, p.t)
    }

    @Test fun fluxoQueTerminaAntesDaJanelaNaoEstende() {
        val p = FakePhone(flowUntil = 300)
        val w = p.drain()
        assertEquals(StaleUsbDrain.BASE_MS, w.deadlineMs)
        assertTrue(p.t < StaleUsbDrain.BASE_MS)
    }

    @Test fun fluxoQueSeguePassaDaJanelaBaseEAteCalar() {
        val p = FakePhone(flowUntil = 1200)
        val w = p.drain()
        assertTrue("estendeu", w.deadlineMs > StaleUsbDrain.BASE_MS)
        assertTrue("só terminou depois de o telefone calar", p.t >= 1200)
        assertTrue(p.t < StaleUsbDrain.MAX_MS)
    }

    @Test fun fluxoInfinitoParaNoTeto() {
        val p = FakePhone(flowUntil = Long.MAX_VALUE)
        val w = p.drain()
        assertEquals(StaleUsbDrain.MAX_MS, w.deadlineMs)
        assertTrue(p.t <= StaleUsbDrain.MAX_MS)
    }

    @Test fun retiradaInterrompe() {
        val w = StaleUsbDrain.Window(0)
        var calls = 0
        StaleUsbDrain.drain(w, { 0 }, { calls > 0 }, { -1 }) { calls++; true }
        assertEquals(1, calls)
    }

    @Test fun politicaPura() {
        // sem byte recebido, ou ocioso: encerra
        assertNull(StaleUsbDrain.extendedDeadline(0, 500, 500, -1))
        assertNull(StaleUsbDrain.extendedDeadline(0, 500, 500, 300))
        // longe do fim da janela: leitura ociosa antecipada, encerra
        assertNull(StaleUsbDrain.extendedDeadline(0, 500, 200, 190))
        // fluxo ativo no fim da janela: +STEP
        assertEquals(1000L, StaleUsbDrain.extendedDeadline(0, 500, 480, 475))
        // teto de 3 s
        assertEquals(3000L, StaleUsbDrain.extendedDeadline(0, 2800, 2750, 2745))
        assertNull(StaleUsbDrain.extendedDeadline(0, 3000, 2950, 2950))
        assertNull(StaleUsbDrain.extendedDeadline(0, 3000, 3000, 3000))
    }

    @Test fun byeByeEsperaLimitada() {
        assertTrue(br.os308.aaengine.ByeByePolicy.WAIT_MS in 150L..1000L)
    }
}
