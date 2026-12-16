package br.os308.aaengine;

import android.view.Surface;
import br.os308.aaengine.IAaEngineCallback;

/**
 * Interface Binder do motor Android Auto incorporado (ADR-016). O serviço roda em android:process=":aa"; o Shell só comanda.
 * Os comandos de fluxo contínuo (toque, tecla, superfície) são oneway para não bloquear a UI do Shell; só os que precisam de
 * resposta ou de ordem forte (detachSurface) são síncronos.
 */
interface IAaEngine {
    /** Versão do contrato (EngineState.PROTOCOL_VERSION). */
    int protocolVersion();

    /** O callback recebe o estado atual logo ao registrar. */
    void registerCallback(IAaEngineCallback cb);
    void unregisterCallback(IAaEngineCallback cb);

    /** Entrega a Surface da SurfaceView do Shell; o vídeo é decodificado direto nela. width/height em pixels da Surface, dpi do display. */
    oneway void attachSurface(in Surface surface, int width, int height, int dpi);
    /** A Surface sumiu: só PAUSA o vídeo; a sessão continua. SÍNCRONO: o Shell a chama dentro de surfaceDestroyed. */
    void detachSurface();

    /** action = MotionEvent.getActionMasked() (DOWN, UP, MOVE, CANCEL, POINTER_DOWN, POINTER_UP); x/y em pixels da Surface; pointer = id do dedo. */
    oneway void sendTouch(int action, float x, float y, int pointer);
    /** Evento completo (multi-ponto): action = actionMasked, actionIndex = MotionEvent.getActionIndex(), um item por dedo em ids/xs/ys (pixels da Surface). */
    oneway void sendTouches(int action, int actionIndex, in int[] ids, in float[] xs, in float[] ys);
    /** code = KeyEvent.KEYCODE_* (MEDIA_NEXT, MEDIA_PREVIOUS, MEDIA_PLAY_PAUSE, VOICE_ASSIST/SEARCH): pressionar e soltar. */
    oneway void sendKey(int code);
    /** "day", "night" ou "auto" (auto = dia até o Shell informar). */
    oneway void setNightMode(String mode);

    /** Inicia a procura/conexão pelo telefone USB (AOA). Com falha, o motor reconecta sozinho com backoff enquanto desejado. */
    oneway void connectUsb();
    /** Encerra a sessão e deixa de reconectar. */
    oneway void disconnect();

    /** Ré ativa: pausa vídeo e áudio SEM derrubar a sessão; false retoma. */
    oneway void suspendForReverse(boolean on);
    /** Chamada ativa (telefone do carro): idem. */
    oneway void suspendForCall(boolean on);

    /** true se o app NÃO tem RECORD_AUDIO concedida (API 23+: permissão de runtime). O microfone do AA fica mudo, a sessão segue. Síncrono; o Shell consulta ao conectar. */
    boolean isMicPermissionMissing();

    // ---- v3 (308 OS Audio DSP). Métodos NOVOS sempre ao FIM: os códigos de transação dos anteriores não mudam. ----

    /**
     * Configuração do 308 OS Audio DSP (JSON de br.os308.audiodsp.DspConfig.toJson()) aplicada SÓ ao PCM de mídia do AA.
     * oneway; pode ser chamada a qualquer momento (ao conectar e a cada alteração). JSON inválido/vazio é ignorado. Sem nenhuma
     * chamada o motor fica em bypass (saída bit-exata).
     */
    oneway void setDspConfig(String json);
    /** Telemetria curta do DSP de mídia (JSON): {"v":1,"cfg":b,"bypass":b,"streams":n,"peak":0..1,"clip":n,"gr":dB}. */
    String getDspStats();
    /** Zera pico e contadores de clipping do DSP de mídia. */
    oneway void resetDspStats();

    // ---- v4 (308 OS: preparação para atualização). Método NOVO ao FIM (códigos antigos intactos); EngineState.PROTOCOL_VERSION = 4. ----
    /**
     * Preparação explícita para atualizar o APK, SEM depender de onDestroy. hold=true: suspende a autoconexão (retenção expira em
     * 10 min), encerra a sessão com ByeByeRequest, espera o teardown (USB/áudio liberados) por até timeoutMs (500..6000; <=0 = 4000)
     * e devolve uma linha "aa=prepared;hold=on;session=ended;state=IDLE;usb=released;audio=released;ms=..." (timeout => "unconfirmed").
     * hold=false: cancela a retenção ("aa=resumed;hold=off"). SÍNCRONO e LENTO: chamar fora da thread principal.
     */
    String prepareForUpdate(boolean hold, long timeoutMs);

    // ---- v5 (0.6.0: modos de apresentação). Método NOVO ao FIM; EngineState.PROTOCOL_VERSION = 5. ----
    /**
     * Estratégia da sessão sem Surface (EngineState.SURFACELESS_*): OFF = o handshake espera a Surface do Shell (tela cheia);
     * RELEASE_FOCUS/KEEP_FOCUS = lê o telefone sem Surface (áudio, mídia e navegação vivos) e não pede a tela ao Shell. O Shell envia
     * antes do connectUsb e a cada (re)ligação ao :aa. oneway.
     */
    oneway void setSurfaceless(int strategy);

    // ---- v7+ (T04, ROM 1.0.0: evento de volante tipado). Método NOVO ao FIM (códigos antigos intactos); PROTOCOL_VERSION NÃO muda. ----
    /**
     * Evento de volante tipado (docs/releases/1.0.0/WHEEL_EVENT_CONTRACT.md). Valores = constantes de WheelEventContract:
     * source (SRC_*), role (ROLE_*), provenance (PROV_*), phase (PHASE_*); keyType -1 = nulo. phase é sempre UNKNOWN para NWD_BROADCAST
     * (forçado no motor). Só role=AA chega à política existente (KeyDebouncePolicy/MediaKeyRoutingPolicy); não há segundo controle remoto.
     * Volume OEM continua local (ProjectionKeyPolicy.isLocalKey). oneway.
     */
    oneway void sendWheelEvent(int keyCode, int keyType, long monoMs, int source, int role, int provenance, int phase, String eventId);
}
