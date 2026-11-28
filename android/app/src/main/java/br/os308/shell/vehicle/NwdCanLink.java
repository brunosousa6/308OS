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

        /**
         * Quadro recebido pelo callback de PORTAS (addDoorCallBack, tx 1 do callback); já autenticado pelo uid da NWD.
         * Pode ser nulo/inválido: quem decodifica ({@link NwdDoorState}) trata como "desconhecido". Chamado em thread
         * de Binder, de forma síncrona para o serviço: retornar rápido.
         */
        void onDoorFrame(byte[] frame, long nowMs);

        /**
         * Chamada RECUSADA por uid diferente do pacote da NWD (diagnóstico de campo). {@code doors}=true: callback de
         * portas; false: callback do CarInfo. Só números (uid recebido e esperado); thread de Binder: só contar.
         */
        void onUidRefused(boolean doors, int callingUid, int expectedUid);

        /**
         * O vínculo com o serviço caiu (binder morreu / serviço desconectado) na sessão ATUAL. Eventos de porta perdidos
         * durante a queda tornam o estado antigo inválido: quem recebe volta as portas a "sem dados". Chamado FORA de lock.
         */
        void onLinkLost();
    }

    /** O serviço existe? (consulta ao PackageManager; não liga nada). */
    boolean servicePresent();

    State state();

    /** Detalhe curto do estado (motivo de falha, inscrições feitas) para a UI de Diagnóstico. */
    String stateDetail();

    void start(Sink sink);

    void stop();
}
