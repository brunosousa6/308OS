package br.os308.aaengine;

/** Eventos do motor do Android Auto (processo :aa) para o Shell. Chamadas oneway: nunca bloqueiam o motor. */
oneway interface IAaEngineCallback {
    /** state: EngineState.IDLE/CONNECTING/RUNNING/ERROR; reason: texto curto para a UI (pode ser vazio). */
    void onState(int state, String reason);
    /** Máscara de suspensão ativa (EngineState.SUSPEND_REVERSE | SUSPEND_CALL); 0 = vídeo e áudio liberados. */
    void onSuspended(int mask);
}
