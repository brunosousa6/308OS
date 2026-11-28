package br.os308.shell.vehicle;

/**
 * Canal de leitura dos broadcasts de estado da NWD (ré, iluminação, aviso de portas). Abstração para o provider ser
 * testável na JVM; a implementação Android é {@link NwdBroadcastReceiverLink}. Somente ENTREGA o que recebe: não há
 * operação de envio (ADR-004/ADR-006).
 */
public interface NwdBroadcastLink {
    enum State {
        /** Não iniciado (fonte não selecionada) ou já encerrado. */
        IDLE,
        /** Receiver registrado. */
        ACTIVE,
        /** Registro recusado ou exceção. */
        FAILED
    }

    interface Sink {
        /**
         * Broadcast recebido. {@code primary} = extra principal da ação (valor BRUTO, sem interpretar; null se ausente ou
         * ilegível); {@code checkFrom} = {@code extra_check_from} (só para a ação de ré; null nas demais).
         */
        void onBroadcast(String action, Object primary, Object checkFrom, long nowMs);

        /** Estado inicial lido de Settings.System ({@link NwdBroadcastDecode#SETTING_MISSING} se a chave não existe). */
        void onSetting(String key, int value, long nowMs);
    }

    State state();

    /** Detalhe curto para o Diagnóstico (motivo de falha). */
    String detail();

    void start(Sink sink);

    void stop();
}
