package br.os308.aaengine

/**
 * Razões de suspensão da apresentação do AA (ré/chamada), como função pura do que o Shell afirmou (V3-04).
 *
 * A máscara e o portão de PCM mudam juntos, sob um lock (antes setSuspend, numa corrotina, e onEnded, no coletor de estado, os
 * alteravam sem atomicidade). O portão é o [Gate] (na produção, o CommManager, que o copia para cada transporte novo).
 *
 * Fim de sessão NÃO solta nada: a razão é física (ré engatada, chamada em curso) e a autoridade é o Shell, que só a retira com uma
 * liberação explícita. Antes, onEnded zerava a máscara e abria o portão; o transporte novo nascia aberto e só voltava a fechar quando
 * a reafirmação do Shell (callback, main, RPC, corrotina) chegasse, sem ordem garantida frente ao primeiro PCM do telefone.
 * O que muda de vida é o SERVIÇO: [onServiceCreated] zera tudo (o Shell reafirma ao registrar), para o portão do CommManager (que
 * sobrevive ao serviço no processo :aa) não ficar preso fechado.
 */
class SuspendReasons(private val gate: Gate) {
    interface Gate { fun setPresentationAudioSuspended(on: Boolean) }

    private val lock = Any()
    @Volatile var mask: Int = 0
        private set

    /** @return a máscara anterior se mudou (o chamador notifica o Shell fora do lock), ou -1 se nada mudou. */
    fun set(bit: Int, on: Boolean): Int = synchronized(lock) {
        val before = mask
        val after = if (on) before or bit else before and bit.inv()
        if (after == before) return@synchronized -1
        mask = after
        gate.setPresentationAudioSuspended(after != 0)   // vale já (antes do TransportStarted); descarta a cauda ao fechar
        before
    }

    /** Fim de sessão do transporte: nada é solto (ver doc da classe). Antes zerava a máscara e abria o portão (defeito V3-04). */
    fun onSessionEnded() { }

    /** Serviço novo no processo :aa: nenhuma razão herdada; o portão do CommManager acompanha. */
    fun onServiceCreated() {
        synchronized(lock) {
            mask = 0
            gate.setPresentationAudioSuspended(false)
        }
    }
}
