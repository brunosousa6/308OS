package br.os308.aaengine;

import android.view.Surface;
import br.os308.aaengine.IAaEngineCallback;

/**
 * Interface Binder do motor Android Auto incorporado (ADR-016). O serviço roda em android:process=":aa"; o Shell só comanda.
 * Toda chamada é segura de qualquer thread; nenhuma bloqueia o Shell (exceto o próprio trânsito do Binder).
 */
interface IAaEngine {
    /** Versão do contrato (EngineState.PROTOCOL_VERSION). */
    int protocolVersion();

    /** O callback recebe o estado atual logo ao registrar. */
    void registerCallback(IAaEngineCallback cb);
    void unregisterCallback(IAaEngineCallback cb);

    /** Entrega a Surface da SurfaceView do Shell; o vídeo é decodificado direto nela. width/height em pixels, dpi do display. */
    void attachSurface(in Surface surface, int width, int height, int dpi);
    /** A Surface sumiu: só PAUSA o vídeo; a sessão continua. */
    void detachSurface();

    /** action = MotionEvent.getActionMasked() (DOWN, UP, MOVE, CANCEL, POINTER_DOWN, POINTER_UP); x/y em pixels da Surface; pointer = id do dedo. */
    void sendTouch(int action, float x, float y, int pointer);
    /** code = KeyEvent.KEYCODE_* (MEDIA_NEXT, MEDIA_PREVIOUS, MEDIA_PLAY_PAUSE, VOICE_ASSIST/SEARCH): pressionar e soltar. */
    void sendKey(int code);
    /** "day", "night" ou "auto". */
    void setNightMode(String mode);

    /** Inicia a procura/conexão pelo telefone USB (AOA). Com falha, o motor reconecta sozinho com backoff enquanto desejado. */
    void connectUsb();
    /** Encerra a sessão e deixa de reconectar. */
    void disconnect();

    /** Ré ativa: pausa vídeo e áudio SEM derrubar a sessão; false retoma. */
    void suspendForReverse(boolean on);
    /** Chamada ativa (telefone do carro): idem. */
    void suspendForCall(boolean on);
}
