package com.andrerinas.openheadunit.aap

/**
 * Re-sincronização por assinatura do VERSION_RESPONSE (308 OS; não existe no Open Headunit).
 *
 * Campo 2026-12-05 (T3): depois de reinstalar/reiniciar o Shell no meio de uma sessão, o telefone continua despejando vídeo da
 * sessão antiga. O descarte pré-VersionRequest ([StaleUsbDrain], teto 3 s) pode acabar no meio de um quadro; a resposta então é lida
 * fora de fronteira ("Invalid cleartext handshake header") e cada nova tentativa reabria o USB, ~50 s no total.
 *
 * Depois que a fronteira se perde não há como saber onde o próximo quadro começa; a única âncora honesta é a própria resposta ao
 * nosso VersionRequest, que tem forma fixa e verificável pelo mesmo [AapVersionNegotiation.parse] usado no caminho normal:
 * canal 0, flags 3, comprimento u16 (type + corpo, 8..[MAX_LENGTH]), type 0x0002, major u16 (1..255), minor u16 (0..255).
 * O status NÃO é restringido (telefones devolvem status != 0 em sessões que funcionam; ver [AapVersionNegotiation.Result.accepted]).
 * Chance de falso positivo em dados aleatórios ~2^-54 por posição (não medida em campo: **provável**, não confirmada).
 *
 * Contrato de leitura sem excesso: o chamador deve pedir à conexão no máximo [wanted] bytes por vez. Nenhum quadro de
 * VERSION_RESPONSE tem menos de [MIN_FRAME] bytes, então uma leitura de até [MIN_FRAME] bytes (ou menos que o resto do candidato
 * mais próximo de completar) jamais ultrapassa o fim do quadro: os bytes seguintes ficam na conexão para a fase TLS, que cria o
 * próprio leitor (AapSslContext) e perderia qualquer sobra deste. Funciona porque as conexões USB mantêm buffer interno.
 *
 * Limites: [maxBytes] de dados varridos e o prazo do chamador. Só para a fase de abertura da versão sobre USB; nunca em TLS.
 */
internal class VersionResponseResync(private val maxBytes: Long = DEFAULT_MAX_BYTES) {
    private val win = ByteArray(WINDOW)
    private var n = 0

    /** Bytes entregues a [feed] (inclui os semeados). */
    var scanned = 0L
        private set

    /** Bytes descartados como lixo (não pertencem a nenhum candidato). */
    var discarded = 0L
        private set

    /** Verdadeiro quando o limite de bytes acabou sem achar a resposta. */
    val exhausted: Boolean get() = scanned >= maxBytes

    private enum class C { NO, PARTIAL, COMPLETE }

    /** Quantos bytes ler da conexão agora, sem ultrapassar o fim de nenhum quadro candidato. Sempre >= 1. */
    fun wanted(): Int {
        // Teto MIN_FRAME: um candidato ainda não visto pode começar no primeiro byte novo e terminar a MIN_FRAME bytes dali.
        var best = MIN_FRAME
        for (i in 0 until n) {
            if (classify(i) != C.PARTIAL) continue
            val avail = n - i
            val end = if (avail >= 4) 4 + length(i) else MIN_FRAME
            val need = end - avail
            if (need < best) best = need
        }
        return best.coerceAtLeast(1)
    }

    /** Entrega bytes lidos. Devolve o quadro VERSION_RESPONSE completo (cabeçalho incluso) ou null. */
    fun feed(buf: ByteArray, off: Int, len: Int): ByteArray? {
        var o = off
        var l = len
        while (l > 0) {
            val room = WINDOW - n
            if (room == 0) { drop(1); continue }          // não ocorre com leituras limitadas por wanted(); só proteção
            val k = minOf(room, l)
            System.arraycopy(buf, o, win, n, k)
            n += k; o += k; l -= k; scanned += k
            val frame = scan()
            if (frame != null) return frame
        }
        return null
    }

    private fun scan(): ByteArray? {
        var lead = true
        var i = 0
        var dropLead = 0
        while (i < n) {
            when (classify(i)) {
                C.NO -> { if (lead) dropLead = i + 1 }
                C.PARTIAL -> lead = false
                C.COMPLETE -> {
                    val total = 4 + length(i)
                    val frame = win.copyOfRange(i, i + total)
                    val result = AapVersionNegotiation.parse(frame, frame.size)
                    if (result != null) {
                        discarded += i
                        // sobra (só se o chamador leu além de wanted()): fica descartada e contada
                        discarded += (n - i - total).coerceAtLeast(0)
                        n = 0
                        return frame
                    }
                    if (lead) dropLead = i + 1
                }
            }
            i++
        }
        if (dropLead > 0) drop(dropLead)
        return null
    }

    private fun drop(k: Int) {
        val c = k.coerceAtMost(n)
        System.arraycopy(win, c, win, 0, n - c)
        n -= c
        discarded += c
    }

    private fun u8(i: Int) = win[i].toInt() and 0xFF
    private fun length(i: Int) = (u8(i + 2) shl 8) or u8(i + 3)

    private fun classify(i: Int): C {
        val avail = n - i
        if (u8(i) != 0) return C.NO
        if (avail < 2) return C.PARTIAL
        if (u8(i + 1) != 3) return C.NO
        if (avail < 3) return C.PARTIAL
        if (u8(i + 2) > MAX_LENGTH shr 8) return C.NO
        if (avail < 4) return C.PARTIAL
        val len = length(i)
        if (len < 8 || len > MAX_LENGTH) return C.NO
        if (avail > 4 && u8(i + 4) != 0) return C.NO
        if (avail > 5 && u8(i + 5) != 2) return C.NO
        if (avail > 6 && u8(i + 6) != 0) return C.NO
        if (avail > 7 && u8(i + 7) == 0) return C.NO
        if (avail > 8 && u8(i + 8) != 0) return C.NO
        return if (avail >= 4 + len) C.COMPLETE else C.PARTIAL
    }

    companion object {
        /** Menor VERSION_RESPONSE possível: 4 (transporte) + type 2 + major 2 + minor 2 + status 2. */
        const val MIN_FRAME = 12
        const val MAX_LENGTH = 1024
        const val DEFAULT_MAX_BYTES = 16L * 1024 * 1024
        private const val WINDOW = 4 + MAX_LENGTH + MIN_FRAME
    }
}
