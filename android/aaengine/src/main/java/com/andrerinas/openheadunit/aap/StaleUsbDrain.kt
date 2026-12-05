package com.andrerinas.openheadunit.aap

/**
 * Janela do descarte de bytes velhos do endpoint USB antes do VersionRequest (campo 2026-12-04: reiniciar o Shell no meio de
 * uma sessão deixa o celular despejando vídeo da sessão antiga; com o descarte parando em 500 ms o VersionRequest entrava no
 * meio do fluxo e o handshake levava ~50 s com "Invalid cleartext header").
 *
 * Regra pura: a janela base é de [BASE_MS]; se ao fim dela os dados ainda chegam (último byte há menos de [FLOWING_MS]),
 * estende em passos de [STEP_MS] até [MAX_MS] contados do início. Silêncio (leitura ociosa antes do fim da janela) encerra.
 * Não envia nada ao telefone: só descarta o que ele já enviou.
 */
internal object StaleUsbDrain {
    const val BASE_MS = 500L
    const val STEP_MS = 500L
    const val MAX_MS = 3000L
    /** Uma leitura ociosa dura >= 100 ms (janela do HandshakeFrameReader); dado mais recente que isto = fluxo ainda ativo. */
    const val FLOWING_MS = 80L
    /** O leitor só devolve null por falta de tempo quando restam menos que a janela mínima de leitura USB. */
    const val MIN_WINDOW_MS = 100L

    /**
     * Chamada quando a leitura do descarte devolveu "sem quadro completo". Devolve o novo prazo absoluto (ms) para continuar
     * descartando, ou null para encerrar. [lastDataMs] < 0 = nenhum byte recebido.
     */
    fun extendedDeadline(startMs: Long, deadlineMs: Long, nowMs: Long, lastDataMs: Long): Long? {
        val hardEnd = startMs + MAX_MS
        if (nowMs >= hardEnd) return null
        if (lastDataMs < 0 || nowMs - lastDataMs > FLOWING_MS) return null          // ocioso: o telefone calou
        if (deadlineMs - nowMs >= MIN_WINDOW_MS) return null                         // parou antes do fim da janela
        val next = minOf(deadlineMs + STEP_MS, hardEnd)
        return if (next > deadlineMs) next else null                                 // teto atingido: sem laço ocupado
    }

    /** Estado da janela de descarte (prazo absoluto em ms de elapsedRealtime). */
    class Window(val startMs: Long) { @Volatile var deadlineMs: Long = startMs + BASE_MS }

    /**
     * Laço do descarte: [readFrame] (prazo) devolve true se leu um quadro completo (velho; segue descartando) e false se não
     * houve quadro (ocioso ou prazo). Termina em silêncio, ao atingir [MAX_MS] ou quando [retired]. Exceções de [readFrame]
     * sobem ao chamador (o prazo vigente fica em [Window.deadlineMs] para o descarte sem moldura).
     */
    inline fun drain(w: Window, now: () -> Long, retired: () -> Boolean, lastDataMs: () -> Long, readFrame: (Long) -> Boolean) {
        while (!retired()) {
            if (readFrame(w.deadlineMs)) continue
            w.deadlineMs = extendedDeadline(w.startMs, w.deadlineMs, now(), lastDataMs()) ?: break
        }
    }
}
