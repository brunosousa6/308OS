package br.os308.aaengine;

/** Eventos do motor do Android Auto (processo :aa) para o Shell. Chamadas oneway: nunca bloqueiam o motor. */
oneway interface IAaEngineCallback {
    /** state: EngineState.IDLE/CONNECTING/RUNNING/ERROR; reason: texto curto para a UI (pode ser vazio). */
    void onState(int state, String reason);
    /** Máscara de suspensão ativa (EngineState.SUSPEND_REVERSE | SUSPEND_CALL); 0 = vídeo e áudio liberados. */
    void onSuspended(int mask);
    /** O telefone pediu foco de vídeo (ex.: navegação): o Shell pode trazer a tela do Android Auto (exceto com ré/chamada). */
    void onProjectionRequested();
    /** O usuário tocou em "Sair" no Android Auto. target = EngineState.HOME_APP ou HOME_LAUNCHER. */
    void onHomeRequested(int target);
    /** Navegação curva a curva do telefone; distanceMeters = -1 quando desconhecida. */
    void onNavigation(String actionText, int distanceMeters, String road);
    void onNavigationEnded();
    /**
     * Agora tocando no telefone (v5). state = EngineState.MEDIA_*; durationSec/positionSec = -1 quando desconhecidos. Posição limitada
     * a ~1 Hz; sem capa do álbum (limite de ~1 MB da transação).
     */
    void onMedia(String title, String artist, int durationSec, int positionSec, int state);
}
