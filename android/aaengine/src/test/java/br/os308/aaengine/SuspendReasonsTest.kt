package br.os308.aaengine

import com.andrerinas.openheadunit.aap.SuspendablePcmIngress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * V3-04: fronteira entre sessões. O PCM é oferecido ao SuspendablePcmIngress real; o "transporte novo" copia o estado do portão
 * como o CommManager faz (CommManager.kt:1092, única linha imitada). O Shell NÃO reafirma nada nestes testes (callback retido).
 */
class SuspendReasonsTest {
    private class FakeSink : SuspendablePcmIngress.Sink {
        var writes = 0; var discards = 0
        override fun write(channel: Int, start: Int, buf: ByteArray, len: Int) { writes++ }
        override fun discardQueued() { discards++ }
    }

    /** Equivale ao CommManager: guarda o desejado e o aplica ao transporte vivo; transporte novo nasce com o valor guardado. */
    private class FakeComm : SuspendReasons.Gate {
        var wanted = false
        var sink = FakeSink(); var ingress = SuspendablePcmIngress(sink, wanted)
        override fun setPresentationAudioSuspended(on: Boolean) { wanted = on; ingress.setSuspended(on) }
        fun newTransport() { sink = FakeSink(); ingress = SuspendablePcmIngress(sink, wanted) }
        fun pcm(): Boolean = ingress.offer(1, 0, ByteArray(4), 4)
    }

    private val rev = EngineState.SUSPEND_REVERSE
    private val call = EngineState.SUSPEND_CALL

    @Test fun reverseActive_sessionEnds_newTransportPcmBeforeShellReaffirm_isNotAccepted() {
        val c = FakeComm(); val r = SuspendReasons(c)
        r.set(rev, true)
        r.onSessionEnded()          // callback onSuspended(0) fica retido: o Shell ainda não reafirmou
        c.newTransport()
        var acks = 0
        repeat(5) { try { assertFalse(c.pcm()) } finally { acks++ } }
        assertEquals(0, c.sink.writes); assertEquals(5L, c.ingress.droppedBlocks); assertEquals(5, acks)
        assertEquals(rev, r.mask)
    }

    @Test fun callActive_sessionEnds_newTransportPcmBeforeShellReaffirm_isNotAccepted() {
        val c = FakeComm(); val r = SuspendReasons(c)
        r.set(call, true); r.onSessionEnded(); c.newTransport()
        assertFalse(c.pcm()); assertEquals(0, c.sink.writes)
    }

    @Test fun staleReaffirmAfterRelease_andReleaseOfOneReasonKeepsTheOther_bothOrders() {
        for (first in listOf(rev, call)) {
            val second = if (first == rev) call else rev
            val c = FakeComm(); val r = SuspendReasons(c)
            r.set(first, true); r.set(second, true)
            r.onSessionEnded(); c.newTransport()
            r.set(first, false)                       // acaba uma razão: a outra segura
            assertFalse(c.pcm()); assertEquals(second, r.mask)
            r.set(first, true)                        // reafirmação atrasada: idempotente quanto ao portão
            assertFalse(c.pcm())
            r.set(second, false); r.set(first, false) // as duas acabam
            assertTrue(c.pcm()); assertEquals(0, r.mask)
        }
    }

    @Test fun release_afterSessionBoundary_resumesWithoutAccumulatedTail() {
        val c = FakeComm(); val r = SuspendReasons(c)
        r.set(rev, true); r.onSessionEnded(); c.newTransport()
        repeat(50) { c.pcm() }
        r.set(rev, false)
        assertEquals(0, c.sink.writes)   // nada acumulado para despejar
        assertTrue(c.pcm()); assertEquals(1, c.sink.writes)
    }

    @Test fun serviceRecreated_doesNotLeaveGateStuckClosed() {
        val c = FakeComm()                       // o CommManager sobrevive ao serviço (processo :aa)
        SuspendReasons(c).set(rev, true)
        val novo = SuspendReasons(c); novo.onServiceCreated()
        c.newTransport()
        assertTrue(c.pcm())                      // o Shell reafirma ao registrar, se a razão ainda valer
    }

    @Test fun setIsIdempotent_andReportsPreviousMaskOnlyOnChange() {
        val c = FakeComm(); val r = SuspendReasons(c)
        assertEquals(-1, r.set(rev, false))
        assertEquals(0, r.set(rev, true))
        assertEquals(-1, r.set(rev, true))
        assertEquals(rev, r.set(call, true))
    }
}
