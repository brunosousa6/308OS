package br.os308.aaengine

/**
 * Retenção da autoconexão durante a preparação para atualização (308 OS). Vive no processo :aa; expira sozinha ([TTL_MS]) para que
 * uma atualização cancelada sem o comando de retomada não deixe o Android Auto bloqueado até reiniciar. Tempo injetado (testável).
 */
class UpdateHold(private val ttlMs: Long = TTL_MS) {
    @Volatile private var until = 0L

    fun hold(nowMs: Long) { until = nowMs + ttlMs }
    fun release() { until = 0L }
    fun isHeld(nowMs: Long): Boolean = until != 0L && nowMs < until

    companion object { const val TTL_MS = 10 * 60_000L }
}

/**
 * Preparação explícita para atualizar o APK (308 OS), SEM depender de onDestroy: suspende a autoconexão, encerra a sessão com
 * ByeByeRequest (via [endSession]), espera de forma LIMITADA o fim do teardown e devolve o estado confirmado. Lógica pura: o
 * serviço injeta as ações. Quem confirma que USB e áudio foram liberados é o fim do trabalho de desconexão do CommManager
 * (doDisconnect: transport.stop -> ByeBye, quit/awaitTermination, videoDecoder.stop, closeAudio, connection.disconnect — confirmado
 * por leitura do código, não por teste no carro). Em timeout NADA é afirmado como liberado.
 */
object UpdatePrepare {
    const val DEFAULT_TIMEOUT_MS = 4000L
    const val MIN_TIMEOUT_MS = 500L
    const val MAX_TIMEOUT_MS = 6000L

    fun clamp(ms: Long): Long = if (ms <= 0L) DEFAULT_TIMEOUT_MS else ms.coerceIn(MIN_TIMEOUT_MS, MAX_TIMEOUT_MS)

    enum class Session {
        /** Não havia sessão nem teardown pendente. */
        NONE,
        /** A sessão foi encerrada e o teardown terminou dentro do prazo. */
        ENDED,
        /** O teardown não terminou no prazo: USB/áudio NÃO confirmados. */
        TIMEOUT,
    }

    class Report(val session: Session, val stateName: String, val elapsedMs: Long, val sessionWasActive: Boolean) {
        val confirmed: Boolean get() = session != Session.TIMEOUT

        /** Linha curta para `am broadcast` (data=...) e para o log (tag 308os.aa). */
        fun line(): String =
            "aa=" + (if (confirmed) "prepared" else "timeout") +
                ";hold=on;session=" + session.name.lowercase() + ";was_active=" + sessionWasActive + ";state=" + stateName +
                ";usb=" + (if (confirmed) "released" else "unconfirmed") +
                ";audio=" + (if (confirmed) "released" else "unconfirmed") + ";ms=" + elapsedMs
    }

    /**
     * Ordem: [holdAutoConnect] (antes de tudo, para nada reabrir o USB durante o encerramento), [endSession] (no-op sem
     * sessão), [awaitEnded] (true se o teardown terminou em até o prazo restante) e [isDisconnected] (estado final realmente
     * desconectado e sem conexão em andamento; se não, o resultado é TIMEOUT). [wasActive] diz se havia sessão em curso.
     */
    fun prepare(
        timeoutMs: Long,
        now: () -> Long,
        wasActive: () -> Boolean,
        holdAutoConnect: () -> Unit,
        endSession: () -> Unit,
        awaitEnded: (Long) -> Boolean,
        isDisconnected: () -> Boolean,
        stateName: () -> String,
    ): Report {
        val t0 = now()
        val budget = clamp(timeoutMs)
        val active = wasActive()
        holdAutoConnect()
        endSession()
        val remaining = (budget - (now() - t0)).coerceAtLeast(0L)
        // Conferido DEPOIS da espera: uma conexão disparada antes da retenção pode abrir a sessão depois de um disconnect() que foi no-op.
        val ended = awaitEnded(remaining) && isDisconnected()
        val session = when {
            !ended -> Session.TIMEOUT
            active -> Session.ENDED
            else -> Session.NONE
        }
        return Report(session, stateName(), now() - t0, active)
    }
}
