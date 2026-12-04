package br.os308.shell.projection;

/**
 * Backend de projeção (Android Auto etc.). O 308 Shell NÃO reimplementa o protocolo AA e NÃO compõe vídeo do receptor
 * em janela: um backend só informa estado e, no máximo, abre um receptor externo por intent pública.
 * Máquina de estados: UNAVAILABLE (sem receptor/sem suporte) · IDLE · CONNECTING · CONNECTED · FAILED · DISCONNECTED.
 */
public interface ProjectionBackend {
    enum State { UNAVAILABLE, IDLE, CONNECTING, CONNECTED, FAILED, DISCONNECTED }

    interface Listener { void onProjectionState(State s, String detail); }

    String id();

    /** Nome curto para a UI. */
    String label();

    State state();

    /** Explicação honesta do estado atual (motivo da indisponibilidade/falha, limites do backend). */
    String detail();

    /** true somente para o backend simulado: a UI deve mostrar a faixa SIMULADO. */
    boolean simulated();

    /** Inicia a conexão (ou abre o receptor). Em UNAVAILABLE não faz nada. */
    void connect();

    /** Encerra do lado do Shell (não mexe em estado interno do receptor). */
    void disconnect();

    /** Avanço de tempo para backends determinísticos; os demais ignoram. Chamado ~1 Hz pela tela visível. */
    void tick(long nowMs);

    void addListener(Listener l);

    void removeListener(Listener l);

    /** O Shell voltou ao primeiro plano (ex.: o usuário saiu do receptor externo). */
    void onReturnedToShell();

    /** O hub escolheu este backend (registrar ouvintes de sistema aqui, não no construtor). Padrão: nada. */
    default void onSelected() {}

    /** O hub trocou para outro backend (liberar o que onSelected registrou). Chamado depois de disconnect(). */
    default void onDeselected() {}

    /** Valor do canal adjacente `projection` do Digital Twin (disconnected|connecting|connected). */
    static String toAdjacent(State s) {
        switch (s) {
            case CONNECTING: return "connecting";
            case CONNECTED: return "connected";
            default: return "disconnected";
        }
    }
}
