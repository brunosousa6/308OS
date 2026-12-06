package br.os308.aaengine

/** Backoff de reconexão do [AaEngineService] (lógica pura, testável na JVM): 2, 3, 5, 8 e 10 s (teto). */
object ReconnectBackoff {
    private val DELAYS_MS = longArrayOf(2000, 3000, 5000, 8000, 10000)

    /** Espera antes da tentativa de índice [attempt] (0 = primeira); índices fora da faixa usam o teto/piso. */
    fun delayMs(attempt: Int): Long = DELAYS_MS[attempt.coerceIn(0, DELAYS_MS.size - 1)]
}

/** Decide quando o serviço fica em primeiro plano (para o LMK não matar o processo :aa durante a sessão). */
object ForegroundPolicy {
    /**
     * Em primeiro plano só com sessão AA ativa: o Shell a deseja e há conexão em curso (CONNECTING) ou projeção rodando (RUNNING).
     * IDLE/ERROR (inclusive as pausas entre tentativas de reconexão) e "não desejada" saem do primeiro plano.
     */
    fun shouldRun(desired: Boolean, state: Int): Boolean =
        desired && (state == EngineState.CONNECTING || state == EngineState.RUNNING)
}

/** Permissão do microfone: perigosa a partir da API 23 (runtime); antes disso vale a do manifesto. */
object MicPermission {
    /** [granted] = resultado de checkSelfPermission(RECORD_AUDIO) == GRANTED. Só informa; o motor degrada sozinho sem o microfone. */
    fun isMissing(granted: Boolean): Boolean = !granted
}

/**
 * Margens (UpdateUiConfigRequest): campo 2026-12-04 - o TransportStarted vem ANTES do ServiceDiscoveryResponse, e a geometria
 * ainda é a provisória (_800x480 => L=400 T=240): o telefone desenhava só no miolo. Só reenvia com o discovery já anunciado
 * e margens vivas diferentes das anunciadas.
 */
object MarginSendPolicy {
    fun shouldSend(discoveryAnnounced: Boolean, matchesAnnounced: Boolean): Boolean = discoveryAnnounced && !matchesAnnounced
}

/**
 * Encerramento educado (campo 2026-12-04): ByeByeRequest ao encerrar o serviço/sessão. [WAIT_MS] limita a espera do
 * onDestroy (thread principal) pelo envio: ~150 ms da AapTransport.stop + fechamento do endpoint, com folga, nunca mais que isso.
 */
object ByeByePolicy {
    const val WAIT_MS = 600L
    /** Folga sobre [WAIT_MS] para o disconnect() (que entra no lock do CommManager) caber na espera da main. */
    const val MAIN_WAIT_MS = WAIT_MS + 200L
}

/**
 * onDestroy sem ANR: a parte educada ([polite]: disconnect + espera limitada do ByeBye) e o teardown pesado ([heavy]:
 * CommManager.destroy -> transport.stop/awaitTermination/videoDecoder.stop) rodam NUMA THREAD PRÓPRIA, nessa ordem.
 * A thread chamadora (main) só espera até [maxWaitMs] pelo fim do [polite]: nenhum lock nem join sem limite na main, e o
 * ByeBye (que recupera a sessão do celular) ainda sai antes de o serviço terminar o onDestroy. [heavy] segue em segundo plano.
 */
object GracefulShutdown {
    fun start(maxWaitMs: Long, polite: () -> Unit, heavy: () -> Unit): Thread {
        val politeDone = java.util.concurrent.CountDownLatch(1)
        val t = Thread({
            try { polite() } catch (_: Throwable) { /* o chamador registra; o teardown segue */ } finally { politeDone.countDown() }
            try { heavy() } catch (_: Throwable) { /* idem */ }
        }, "aa-shutdown")
        t.isDaemon = true
        t.start()
        try { politeDone.await(maxWaitMs, java.util.concurrent.TimeUnit.MILLISECONDS) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
        return t
    }
}

/**
 * Sessão sem Surface (0.6.0, modo minimizado). Separa o ciclo de vida da SESSÃO (USB/TLS/áudio/mídia/navegação) do da INTERFACE
 * (Surface/decoder). Evidência no código: (1) o motor concede o foco de vídeo sozinho após o setup do sink (AapControl), logo o
 * telefone manda vídeo com ou sem Surface; (2) VideoDecoder.decodeLocked retorna antes de criar o codec quando mSurface == null
 * (só captura parameter sets), isto é, "sem Surface" já é um estado suportado e barato; (3) doDetach (botão "308 OS" da tela Auto)
 * já deixa a sessão rodando sem Surface e manda VideoFocusEvent(gain=false). O único acoplamento era o startReading() do
 * HandshakeComplete condicionado à Surface. Lógica pura: testável na JVM.
 */
object SurfacelessPolicy {
    fun enabled(strategy: Int): Boolean = strategy == EngineState.SURFACELESS_RELEASE_FOCUS || strategy == EngineState.SURFACELESS_KEEP_FOCUS

    /** HandshakeComplete: ler o telefone agora (sem isso nem o áudio chega). Com Surface sempre; sem ela, só no modo sem Surface. */
    fun startReadingAtHandshake(surfacePresent: Boolean, strategy: Int): Boolean = surfacePresent || enabled(strategy)

    /** HandshakeComplete sem Surface: pedir ao Shell a tela do AA (comportamento legado). No modo sem Surface nunca. */
    fun askShellForProjection(surfacePresent: Boolean, strategy: Int): Boolean = !surfacePresent && !enabled(strategy)

    /**
     * Handshake sem Surface na estratégia padrão: SUPRIMIR o foco de vídeo (CommManager.deviceVideoControl). A supressão derruba todo
     * VideoFocusEvent(gain) (incluindo os ciclos de quadro-chave/warm relaunch, que de outro modo devolveriam o foco a uma Surface
     * inexistente) e envia o NATIVE, que o AapTransport guarda e emite logo depois do Config do sink de vídeo. Telefone para o vídeo;
     * áudio, mídia e navegação seguem. Liberada em doAttach (antes do gain=true), ao fim da sessão e ao sair do modo.
     */
    fun suppressVideoFocus(surfacePresent: Boolean, strategy: Int): Boolean =
        !surfacePresent && strategy == EngineState.SURFACELESS_RELEASE_FOCUS

    /** Alternativa (chave): sem Surface, mantém o foco de vídeo concedido; o decoder descarta os quadros (sem MediaCodec). */
    fun keepVideoFocusAtRunning(surfacePresent: Boolean, strategy: Int): Boolean =
        !surfacePresent && strategy == EngineState.SURFACELESS_KEEP_FOCUS

    /** Saída da ré/chamada: só retoma o foco de vídeo se há onde mostrá-lo (ou se o modo mantém o foco). */
    fun retakeVideoFocusOnResume(surfacePresent: Boolean, strategy: Int): Boolean =
        surfacePresent || strategy == EngineState.SURFACELESS_KEEP_FOCUS || !enabled(strategy)

    /** O pedido de projeção do telefone (AaSessionListener.onProjectionRequested) vai ao Shell? No modo sem Surface não: o Shell decide. */
    fun forwardPhoneProjectionRequest(strategy: Int): Boolean = !enabled(strategy)

    /** Geometria (HeadUnitScreenConfig.init) antes do discovery quando o handshake corre sem Surface. */
    fun needsGeometryInit(surfacePresent: Boolean, strategy: Int, resolutionLocked: Boolean): Boolean =
        !surfacePresent && enabled(strategy) && !resolutionLocked
}

/** Estado de reprodução do AA para o callback onMedia (MediaPlayback.MediaPlaybackStatus.State: 1=STOPPED, 2=PLAYING, 3=PAUSED). */
object MediaStateMap {
    fun of(protoState: Int): Int = when (protoState) {
        2 -> EngineState.MEDIA_PLAYING
        1, 3 -> EngineState.MEDIA_PAUSED
        else -> EngineState.MEDIA_UNKNOWN
    }
}

/** Limita a taxa de updates de posição (Binder oneway): metadados e mudança de estado passam sempre; só a posição é espaçada. */
class MediaThrottle(private val minIntervalMs: Long = 1000L) {
    private var lastMs = Long.MIN_VALUE
    private var lastTitle = ""
    private var lastState = -1
    fun shouldSend(nowMs: Long, title: String, state: Int): Boolean {
        val changed = title != lastTitle || state != lastState
        if (!changed && lastMs != Long.MIN_VALUE && nowMs - lastMs < minIntervalMs) return false
        lastMs = nowMs; lastTitle = title; lastState = state
        return true
    }
    fun reset() { lastMs = Long.MIN_VALUE; lastTitle = ""; lastState = -1 }
}

/**
 * Decisão ÚNICA de supressão/foco de vídeo (0.6.0), pura. O serviço a avalia e aplica sob o MESMO lock que protege `surface`,
 * relendo surface == null no momento de aplicar (sem corrida entre handshake/TransportStarted/setSurfaceless e doAttach).
 */
object VideoFocusPlan {
    data class Plan(val acquire: Boolean, val release: Boolean, val sendNative: Boolean, val sendGain: Boolean) {
        val none get() = !acquire && !release && !sendNative && !sendGain
    }

    /**
     * @param suppressed há supressão ativa agora.
     * @param running sessão em TransportStarted (só aí se envia foco).
     * @param announce true na entrada em TransportStarted (reenvia o foco do modo mesmo sem mudança de supressão).
     */
    fun plan(surfacePresent: Boolean, strategy: Int, suppressed: Boolean, running: Boolean, announce: Boolean): Plan {
        val want = SurfacelessPolicy.suppressVideoFocus(surfacePresent, strategy)
        val acquire = want && !suppressed
        // sem Surface em RELEASE a supressão fica; qualquer outra combinação (Surface, KEEP, OFF) a libera
        val release = suppressed && !want
        val native = running && want && (acquire || announce)
        val gain = running && SurfacelessPolicy.keepVideoFocusAtRunning(surfacePresent, strategy) && (announce || suppressed)
        return Plan(acquire, release, native, gain)
    }
}
