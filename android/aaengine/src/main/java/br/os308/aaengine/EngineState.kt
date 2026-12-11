package br.os308.aaengine

/**
 * Constantes do contrato Binder do motor (IAaEngine/IAaEngineCallback). `const val` de `object`: o compilador Java do Shell as
 * inlina, então o processo principal não carrega esta classe (nem Kotlin) em execução.
 */
object EngineState {
    /** v2: callback com eventos (projeção pedida, Home, navegação) e toque multi-ponto. v3: + setDspConfig/getDspStats/resetDspStats (Audio DSP). v4: + prepareForUpdate (preparação para atualização). */
    const val PROTOCOL_VERSION = 6

    /** v6 (Cockpit V3): + callback onAlbumArt(trackKey, path) com a miniatura da capa em cacheDir/aa_art (nunca bytes pelo Binder). */

    /**
     * v5 (0.6.0, modos de apresentação): + setSurfaceless (sessão sem Surface: handshake, áudio, mídia e navegação sem a tela do
     * Shell) e callback onMedia (título/artista/posição para o cartão da Home). Estratégias de [setSurfaceless]:
     */
    const val SURFACELESS_OFF = 0            // legado: o handshake espera a Surface do Shell (tela cheia)
    const val SURFACELESS_RELEASE_FOCUS = 1  // padrão do modo minimizado: sem Surface, foco de vídeo NATIVE após o setup
    const val SURFACELESS_KEEP_FOCUS = 2     // alternativa (chave): sem Surface, mantém o foco e o decoder descarta os quadros

    /** Estado de reprodução em [br.os308.aaengine.IAaEngineCallback.onMedia]. */
    const val MEDIA_UNKNOWN = 0
    const val MEDIA_PLAYING = 1
    const val MEDIA_PAUSED = 2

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
