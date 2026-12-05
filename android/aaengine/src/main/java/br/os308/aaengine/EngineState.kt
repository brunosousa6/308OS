package br.os308.aaengine

/**
 * Constantes do contrato Binder do motor (IAaEngine/IAaEngineCallback). `const val` de `object`: o compilador Java do Shell as
 * inlina, então o processo principal não carrega esta classe (nem Kotlin) em execução.
 */
object EngineState {
    /** v2: callback com eventos (projeção pedida, Home, navegação) e toque multi-ponto. v3: + setDspConfig/getDspStats/resetDspStats (Audio DSP). v4: + prepareForUpdate (preparação para atualização). */
    const val PROTOCOL_VERSION = 4

    const val IDLE = 0
    const val CONNECTING = 1
    const val RUNNING = 2
    const val ERROR = 3

    const val SUSPEND_REVERSE = 1
    const val SUSPEND_CALL = 2

    /** Destino de [br.os308.aaengine.IAaEngineCallback.onHomeRequested]. */
    const val HOME_APP = 0
    const val HOME_LAUNCHER = 1
}
