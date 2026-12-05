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
}
