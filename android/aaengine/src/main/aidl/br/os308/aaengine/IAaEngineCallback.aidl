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
     * a ~1 Hz; nunca leva a capa do álbum (limite de ~1 MB da transação): ela chega por {@link #onAlbumArt}.
     */
    void onMedia(String title, String artist, int durationSec, int positionSec, int state);
    /**
     * v6 (Cockpit V3): miniatura da capa da faixa. trackKey = hash de título+artista+duração (igual a AaMediaUi.trackKey no Shell);
     * path = arquivo JPEG (<= 256 px) em cacheDir/aa_art, gravado de forma atômica pelo :aa; "" = sem capa (placeholder). NUNCA leva bytes.
     * O Shell só aceita se trackKey for o da faixa atual (callback de faixa anterior é descartado) e só lê caminhos dentro de aa_art.
     * Não passa pelo limitador de onMedia (que é por título/estado). Método ao FIM da interface (códigos dos métodos antigos intactos).
     */
    void onAlbumArt(String trackKey, String path);
    /**
     * v7 (vc48): navegação TIPADA, no máximo ~1 Hz. maneuverCode = EngineState.NAV_* (UNKNOWN quando o telefone não informa a manobra:
     * o Shell nunca deduz direção do texto); navStatus = EngineState.NAV_STATUS_*; distanceMeters = -1 desconhecida; roundaboutExit = 0
     * desconhecida. Não leva dado de radar/câmera: o protocolo não tem esse evento. Método ao FIM da interface.
     */
    void onNavigationRich(String actionText, int distanceMeters, String road, int maneuverCode, int navStatus, int roundaboutExit);

    /**
     * T04: resultado da ADMISSÃO de um evento de volante (WheelEventContract.DECISION_*). reason = código curto (sem dado pessoal).
     * A decisão final de debounce/rota fica na política do motor e só aparece no log. Método ao FIM da interface.
     */
    void onWheelEventResult(String eventId, int decision, String reason);

    /**
     * v8 (C18, ADR-024): estado da chamada pelo canal PhoneStatus. state = EngineState.PHONE_STATE_* (PHONE_CALL_NONE = -1:
     * nenhuma chamada); seconds = duração informada; name/number = textos limpos pelo :aa (nunca em log); photoPath = foto
     * (revalidada <= 256 KiB) gravada de forma atômica em cacheDir/aa_phone numa fila própria, FORA do leitor/main —
     * NUNCA bytes pelo Binder; "" = sem foto. A ordem de chegada é preservada (fila single-thread). Método ao FIM da
     * interface, depois de onWheelEventResult. Ainda sem UI: o Shell guarda um snapshot para o C19.
     */
    void onPhoneStatus(int state, int seconds, String name, String number, String photoPath);

    /**
     * v8 (C20): viagem e faixas da manobra corrente, do MESMO snapshot decodificado do onNavigationRich (chega logo depois,
     * na mesma ordem). etaText = hora de chegada formatada pelo :aa (a que o telefone mandou, ou a derivada do tempo total;
     * "" = o telefone não informou); totalDistanceMeters = distância total restante (-1 = desconhecida). lanes = códigos
     * compactos, no máximo 8, na ordem física da via; 4 bits baixos = direção (0 desconhecida, 1 frente, 2 levemente à
     * esquerda, 3 levemente à direita, 4 esquerda, 5 direita, 6 fechada à esquerda, 7 fechada à direita, 8 retorno à
     * esquerda, 9 retorno à direita); o bit 16 marca a faixa recomendada (highlighted). Vazio = o telefone não mandou
     * faixas. Sem radar/câmera: o protocolo não tem esse evento. Método ao FIM da interface, depois de onPhoneStatus
     * (códigos dos métodos anteriores intactos; versão 8 do C18 mantida).
     */
    void onNavigationTrip(String etaText, int totalDistanceMeters, in int[] lanes);
}
