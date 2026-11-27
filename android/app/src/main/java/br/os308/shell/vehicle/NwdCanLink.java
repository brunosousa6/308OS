package br.os308.shell.vehicle;

/**
 * Canal de leitura com o serviço CAN da NWD. Abstração para o provedor ser testável na JVM; a implementação Android é
 * {@link NwdCanBinderLink}. Somente entrega dados recebidos (callbacks): não há operação de envio nesta interface.
 */
public interface NwdCanLink {
    enum State {
        /** Pacote/serviço da NWD não encontrado neste aparelho. */
        ABSENT,
        /** Ainda não iniciado (fonte não selecionada) ou já encerrado. */
        IDLE,
        /** bindService feito; aguardando onServiceConnected e a inscrição. */
        BINDING,
        /** Ligado e inscrito para receber o CarInfo. */
        CONNECTED,
        /** bindService recusado, inscrição recusada ou exceção. */
        FAILED,
        /** Serviço caiu (binder morreu); reconecta sozinho se o sistema o reiniciar. */
        DISCONNECTED
    }

    interface Sink {
        void onCarInfo(NwdCarInfo info);

        /** Payload do CarInfo incompatível com a ordem de campos conhecida (rejeitado por completo). */
        void onLayoutError(String why, long nowMs);

        /** Quadro legado em bytes (onDistributeCanData) recebido: NÃO decodificado; só contado. */
        void onLegacyBytes(int length, long nowMs);
    }

    /** O serviço existe? (consulta ao PackageManager; não liga nada). */
    boolean servicePresent();

    State state();

    /** Detalhe curto do estado (motivo de falha, inscrições feitas) para a UI de Diagnóstico. */
    String stateDetail();

    void start(Sink sink);

    void stop();
}
