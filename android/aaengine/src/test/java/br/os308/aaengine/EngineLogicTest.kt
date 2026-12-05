package br.os308.aaengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineLogicTest {
    @Test fun backoffSequenciaETeto() {
        val seq = (0..6).map { ReconnectBackoff.delayMs(it) }
        assertEquals(listOf(2000L, 3000L, 5000L, 8000L, 10000L, 10000L, 10000L), seq)
    }

    @Test fun backoffIndiceNegativoUsaPiso() {
        assertEquals(2000L, ReconnectBackoff.delayMs(-3))
    }

    @Test fun backoffNaoDecresce() {
        var prev = 0L
        for (i in 0..20) { val d = ReconnectBackoff.delayMs(i); assertTrue(d >= prev); prev = d }
    }

    @Test fun foregroundSoComSessaoDesejadaEAtiva() {
        assertTrue(ForegroundPolicy.shouldRun(true, EngineState.CONNECTING))
        assertTrue(ForegroundPolicy.shouldRun(true, EngineState.RUNNING))
        assertFalse(ForegroundPolicy.shouldRun(true, EngineState.IDLE))
        assertFalse(ForegroundPolicy.shouldRun(true, EngineState.ERROR))
    }

    @Test fun foregroundSaiAoDesconectar() {
        for (s in listOf(EngineState.IDLE, EngineState.CONNECTING, EngineState.RUNNING, EngineState.ERROR))
            assertFalse(ForegroundPolicy.shouldRun(false, s))
    }

    @Test fun estadosDistintosEProtocoloV3() {
        val s = listOf(EngineState.IDLE, EngineState.CONNECTING, EngineState.RUNNING, EngineState.ERROR)
        assertEquals(s.size, s.toSet().size)
        assertEquals(3, EngineState.PROTOCOL_VERSION)
        assertEquals(0, EngineState.SUSPEND_REVERSE and EngineState.SUSPEND_CALL)
        assertEquals(0, EngineState.HOME_APP)
        assertEquals(1, EngineState.HOME_LAUNCHER)
    }

    @Test fun micPermissao() {
        assertTrue(MicPermission.isMissing(false))
        assertFalse(MicPermission.isMissing(true))
    }

    @Test fun margensSoDepoisDoDiscovery() {
        assertFalse(MarginSendPolicy.shouldSend(discoveryAnnounced = false, matchesAnnounced = false))
        assertFalse(MarginSendPolicy.shouldSend(discoveryAnnounced = false, matchesAnnounced = true))
        assertFalse(MarginSendPolicy.shouldSend(discoveryAnnounced = true, matchesAnnounced = true))
        assertTrue(MarginSendPolicy.shouldSend(discoveryAnnounced = true, matchesAnnounced = false))
    }

    @Test fun shutdownMainNaoEsperaMaisQueOLimiteMesmoComPoliteTravado() {
        val release = java.util.concurrent.CountDownLatch(1)
        val heavyRan = java.util.concurrent.CountDownLatch(1)
        val t0 = System.nanoTime()
        val th = GracefulShutdown.start(150, polite = { release.await() }, heavy = { heavyRan.countDown() })
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertTrue("main bloqueou $ms ms", ms < 1000)
        assertEquals(1L, heavyRan.count)          // o teardown pesado só roda depois do polite
        release.countDown()
        assertTrue(heavyRan.await(2, java.util.concurrent.TimeUnit.SECONDS))
        th.join(2000)
    }

    @Test fun shutdownPoliteAntesDoHeavyEHeavyForaDaMain() {
        val order = java.util.Collections.synchronizedList(ArrayList<String>())
        val main = Thread.currentThread()
        var heavyThread: Thread? = null
        val th = GracefulShutdown.start(2000, polite = { order.add("polite") }, heavy = { order.add("heavy"); heavyThread = Thread.currentThread() })
        th.join(2000)
        assertEquals(listOf("polite", "heavy"), order)
        assertTrue(heavyThread !== main)
    }

    @Test fun shutdownHeavyRodaMesmoSePoliteLancar() {
        val ran = java.util.concurrent.CountDownLatch(1)
        val th = GracefulShutdown.start(500, polite = { throw IllegalStateException("x") }, heavy = { ran.countDown() })
        assertTrue(ran.await(2, java.util.concurrent.TimeUnit.SECONDS))
        th.join(2000)
    }

}
