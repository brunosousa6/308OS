package br.os308.aaengine

import com.andrerinas.openheadunit.BuildConfig

/**
 * Constantes do contrato Binder do motor (IAaEngine/IAaEngineCallback). `const val` de `object`: o compilador Java do Shell as
 * inlina, então o processo principal não carrega esta classe (nem Kotlin) em execução.
 */
object EngineState {
    /** v2: callback com eventos (projeção pedida, Home, navegação) e toque multi-ponto. v3: + setDspConfig/getDspStats/resetDspStats (Audio DSP). v4: + prepareForUpdate (preparação para atualização). v8 (C18): + callback onPhoneStatus (canal PhoneStatus). */
    const val PROTOCOL_VERSION = 8

    /** v7 (vc48): + callback onNavigationRich (manobra tipada). Códigos próprios e estáveis: nunca o ordinal do protobuf. */
    const val NAV_UNKNOWN = 0
    const val NAV_STRAIGHT = 1
    const val NAV_LEFT = 2
    const val NAV_RIGHT = 3
    const val NAV_SLIGHT_LEFT = 4
    const val NAV_SLIGHT_RIGHT = 5
    const val NAV_SHARP_LEFT = 6
    const val NAV_SHARP_RIGHT = 7
    const val NAV_UTURN_LEFT = 8
    const val NAV_UTURN_RIGHT = 9
    const val NAV_EXIT_LEFT = 10
    const val NAV_EXIT_RIGHT = 11
    const val NAV_ROUNDABOUT = 12

    const val NAV_STATUS_ENDED = 0
    const val NAV_STATUS_ACTIVE = 1      // há dados de manobra, sem confirmação de rota pelo telefone
    const val NAV_STATUS_CONFIRMED = 2   // o telefone informou rota ativa
    const val NAV_STATUS_REROUTING = 3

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

    // ---- v8 (C18, ADR-024): canal PhoneStatus ----

    /**
     * Chave do anúncio do PhoneStatusService (vazio, canal 12). DESLIGADA de fábrica: com false, nenhum byte nem ordem do
     * service discovery muda em relação ao comportamento atual.
     */
    const val PHONE_STATUS_ENABLED = BuildConfig.TESTE_308   // true só no APK TESTE (-Pteste308=true)

    /**
     * Estado da chamada em [br.os308.aaengine.IAaEngineCallback.onPhoneStatus]. Os PHONE_STATE_* espelham o enum
     * [AaPhoneStatus.State] (o :aa envia o ordinal; EngineLogicTest trava a correspondência).
     */
    const val PHONE_CALL_NONE = -1   // nenhuma chamada viva (lista vazia, fim de sessão ou limpeza)
    const val PHONE_STATE_UNKNOWN = 0
    const val PHONE_STATE_IN_CALL = 1
    const val PHONE_STATE_ON_HOLD = 2
    const val PHONE_STATE_INACTIVE = 3
    const val PHONE_STATE_INCOMING = 4
    const val PHONE_STATE_CONFERENCED = 5
    const val PHONE_STATE_MUTED = 6
}
