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

    @Test fun estadosDistintosEProtocolo() {
        val s = listOf(EngineState.IDLE, EngineState.CONNECTING, EngineState.RUNNING, EngineState.ERROR)
        assertEquals(s.size, s.toSet().size)
        assertEquals(8, EngineState.PROTOCOL_VERSION)   // C18: + onPhoneStatus ao fim da interface
        assertEquals(0, EngineState.SUSPEND_REVERSE and EngineState.SUSPEND_CALL)
        assertEquals(0, EngineState.HOME_APP)
        assertEquals(1, EngineState.HOME_LAUNCHER)
    }

    // ---- C18: canal PhoneStatus (chave, estados) ----
    @Test fun chavePhoneStatusDesligadaDeFabrica() {
        // build normal: desligada; build TESTE (-Pteste308=true): só o interruptor de build a liga
        assertEquals(com.andrerinas.openheadunit.BuildConfig.TESTE_308, EngineState.PHONE_STATUS_ENABLED)
        if (!com.andrerinas.openheadunit.BuildConfig.TESTE_308) assertFalse(EngineState.PHONE_STATUS_ENABLED)
    }

    @Test fun phoneStatusEstadosEspelhamOEnumDoParser() {
        // O :aa envia o ordinal de AaPhoneStatus.State: os PHONE_STATE_* têm de corresponder 1:1 (e na ordem).
        val all = AaPhoneStatus.State.values()
        assertEquals(listOf(EngineState.PHONE_STATE_UNKNOWN, EngineState.PHONE_STATE_IN_CALL, EngineState.PHONE_STATE_ON_HOLD,
            EngineState.PHONE_STATE_INACTIVE, EngineState.PHONE_STATE_INCOMING, EngineState.PHONE_STATE_CONFERENCED,
            EngineState.PHONE_STATE_MUTED), all.map { it.ordinal })
        assertEquals(-1, EngineState.PHONE_CALL_NONE)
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


    // ---- 0.6.0: sessão sem Surface (modo minimizado) ----
    @Test fun semSurfaceLegadoEsperaATela() {
        val off = EngineState.SURFACELESS_OFF
        assertFalse(SurfacelessPolicy.startReadingAtHandshake(false, off))
        assertTrue(SurfacelessPolicy.askShellForProjection(false, off))
        assertTrue(SurfacelessPolicy.startReadingAtHandshake(true, off))
        assertFalse(SurfacelessPolicy.askShellForProjection(true, off))
        assertTrue(SurfacelessPolicy.forwardPhoneProjectionRequest(off))
    }

    @Test fun semSurfaceLeEPedeNadaAoShell() {
        for (st in intArrayOf(EngineState.SURFACELESS_RELEASE_FOCUS, EngineState.SURFACELESS_KEEP_FOCUS)) {
            assertTrue(SurfacelessPolicy.startReadingAtHandshake(false, st))
            assertFalse(SurfacelessPolicy.askShellForProjection(false, st))
            assertFalse(SurfacelessPolicy.forwardPhoneProjectionRequest(st))
            assertTrue(SurfacelessPolicy.needsGeometryInit(false, st, false))
            assertFalse(SurfacelessPolicy.needsGeometryInit(false, st, true))
            assertFalse(SurfacelessPolicy.needsGeometryInit(true, st, false))
        }
    }

    @Test fun focoDeVideoSuprimidoSoNoPadraoSemSurface() {
        assertTrue(SurfacelessPolicy.suppressVideoFocus(false, EngineState.SURFACELESS_RELEASE_FOCUS))
        assertFalse(SurfacelessPolicy.suppressVideoFocus(false, EngineState.SURFACELESS_KEEP_FOCUS))
        assertFalse(SurfacelessPolicy.suppressVideoFocus(true, EngineState.SURFACELESS_RELEASE_FOCUS))
        assertFalse(SurfacelessPolicy.suppressVideoFocus(false, EngineState.SURFACELESS_OFF))
        assertTrue(SurfacelessPolicy.keepVideoFocusAtRunning(false, EngineState.SURFACELESS_KEEP_FOCUS))
        assertFalse(SurfacelessPolicy.keepVideoFocusAtRunning(true, EngineState.SURFACELESS_KEEP_FOCUS))
        assertFalse(SurfacelessPolicy.keepVideoFocusAtRunning(false, EngineState.SURFACELESS_RELEASE_FOCUS))
    }

    @Test fun saidaDaReSemSurfaceNaoDevolveFocoDeVideo() {
        assertFalse(SurfacelessPolicy.retakeVideoFocusOnResume(false, EngineState.SURFACELESS_RELEASE_FOCUS))
        assertTrue(SurfacelessPolicy.retakeVideoFocusOnResume(true, EngineState.SURFACELESS_RELEASE_FOCUS))
        assertTrue(SurfacelessPolicy.retakeVideoFocusOnResume(false, EngineState.SURFACELESS_KEEP_FOCUS))
        assertTrue(SurfacelessPolicy.retakeVideoFocusOnResume(false, EngineState.SURFACELESS_OFF))   // legado intacto
    }

    @Test fun estadoDeMidiaMapeado() {
        assertEquals(EngineState.MEDIA_PLAYING, MediaStateMap.of(2))
        assertEquals(EngineState.MEDIA_PAUSED, MediaStateMap.of(3))
        assertEquals(EngineState.MEDIA_PAUSED, MediaStateMap.of(1))
        assertEquals(EngineState.MEDIA_UNKNOWN, MediaStateMap.of(0))
    }

    @Test fun posicaoDeMidiaEspacadaMasMudancasPassam() {
        val t = MediaThrottle(1000L)
        assertTrue(t.shouldSend(0, "A", 1))
        assertFalse(t.shouldSend(300, "A", 1))
        assertTrue(t.shouldSend(1000, "A", 1))
        assertTrue(t.shouldSend(1100, "A", 2))     // estado mudou: passa
        assertTrue(t.shouldSend(1200, "B", 2))     // faixa mudou: passa
        t.reset()
        assertTrue(t.shouldSend(1250, "B", 2))
    }

    // ---- VideoFocusPlan (decisão única, sob o lock da Surface) ----
    private val REL = EngineState.SURFACELESS_RELEASE_FOCUS
    private val KEEP = EngineState.SURFACELESS_KEEP_FOCUS
    private val OFF = EngineState.SURFACELESS_OFF

    @Test fun handshakeSemSurfaceAdquireSupressaoSemEnviarFoco() {
        val p = VideoFocusPlan.plan(false, REL, suppressed = false, running = false, announce = false)
        assertTrue(p.acquire); assertFalse(p.release); assertFalse(p.sendNative); assertFalse(p.sendGain)
    }

    @Test fun handshakeComSurfaceNaoSuprime() {   // corrida: doAttach chegou antes; a releitura da Surface evita a tela preta
        assertTrue(VideoFocusPlan.plan(true, REL, suppressed = false, running = false, announce = false).none)
    }

    @Test fun transportStartedSemSurfaceEnviaNative() {
        val p = VideoFocusPlan.plan(false, REL, suppressed = true, running = true, announce = true)
        assertTrue(p.sendNative); assertFalse(p.acquire); assertFalse(p.sendGain)
    }

    @Test fun minimizarEmRunningReaplicaSupressaoENative() {
        val p = VideoFocusPlan.plan(false, REL, suppressed = false, running = true, announce = false)
        assertTrue(p.acquire); assertTrue(p.sendNative)
        // já suprimido e sem anúncio: nada (idempotente)
        assertTrue(VideoFocusPlan.plan(false, REL, suppressed = true, running = true, announce = false).none)
    }

    @Test fun trocarReleaseParaKeepLiberaASupressaoEConcedeFoco() {
        val p = VideoFocusPlan.plan(false, KEEP, suppressed = true, running = true, announce = false)
        assertTrue(p.release); assertTrue(p.sendGain); assertFalse(p.sendNative); assertFalse(p.acquire)
        assertTrue(VideoFocusPlan.plan(false, KEEP, suppressed = false, running = true, announce = true).sendGain)
    }

    @Test fun sairDoModoLiberaASupressao() {
        val p = VideoFocusPlan.plan(false, OFF, suppressed = true, running = true, announce = false)
        assertTrue(p.release); assertFalse(p.sendGain); assertFalse(p.sendNative)
        assertTrue(VideoFocusPlan.plan(true, REL, suppressed = true, running = true, announce = false).release)
    }
}
