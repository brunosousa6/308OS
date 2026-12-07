package com.andrerinas.openheadunit.aap

/**
 * Porta de entrada do PCM de áudio do AA para o sink local (decoder/mixer/saída), com suspensão PERSISTENTE (P2-11).
 *
 * Ré e chamada suspendem a APRESENTAÇÃO, não o protocolo: a leitura USB/TLS e o ACK de cada DATA continuam (o ACK sai no `finally`
 * de AapMessageHandlerType, depois de [AapAudio.process], inclusive para bloco descartado aqui). Enquanto suspenso, nenhum bloco novo
 * chega ao sink: [offer] o descarta (e conta). Ao suspender, [Sink.discardQueued] joga fora a cauda já enfileirada (antes, a pausa
 * pontual de `pauseForIdle` deixava a cauda drenar e o sink seguia aceitando blocos novos, que se acumulavam e eram despejados na
 * retomada). Ao retomar não há nada acumulado: o próximo bloco reconstrói a faixa limpa.
 *
 * A suspensão pode ser definida ANTES do transporte existir ([initiallySuspended]) e é do processo/sessão do motor, não do
 * `AapTransport`. Minimizado NÃO usa isto (só ré/chamada). Sem android.*: testável na JVM com um sink falso.
 */
internal class SuspendablePcmIngress(private val sink: Sink, initiallySuspended: Boolean = false) {
    interface Sink {
        /** Entrega o bloco ao decodificador/saída. Só é chamado com o portão aberto. */
        fun write(channel: Int, start: Int, buf: ByteArray, len: Int)
        /** Descarta o que já está enfileirado/tocando (faixas paradas e fila esvaziada); a próxima escrita reconstrói. */
        fun discardQueued()
    }

    private val lock = Any()
    @Volatile var suspended: Boolean = initiallySuspended
        private set
    @Volatile var droppedBlocks: Long = 0
        private set
    @Volatile var deliveredBlocks: Long = 0
        private set

    /** Liga/desliga a suspensão (idempotente). Ao suspender, descarta a cauda; ao retomar, só reabre o portão. */
    fun setSuspended(on: Boolean) {
        synchronized(lock) {
            if (suspended == on) return
            suspended = on
            if (on) sink.discardQueued()
        }
    }

    /** @return true se o bloco foi entregue ao sink; false se descartado por suspensão (o chamador ainda deve dar o ACK). */
    fun offer(channel: Int, start: Int, buf: ByteArray, len: Int): Boolean {
        synchronized(lock) {
            if (suspended) { droppedBlocks++; return false }
            sink.write(channel, start, buf, len)
            deliveredBlocks++
            return true
        }
    }
}
