package br.os308.shell.audio;

/**
 * Ponto de ligação (somente leitura) entre o motor Android Auto e o Audio Studio: quem tem a conexão Binder com o :aa
 * (hoje AndroidAaEngine) registra um {@link Provider}; o Audio Studio consulta a telemetria do DSP de mídia. Sem provedor
 * registrado a UI mostra "não verificado" (nunca "ativo"). {@code dspStatsJson()} é Binder síncrono: chamar FORA da main.
 */
public final class AaDspTelemetry {
    public interface Provider {
        /** JSON de IAaEngine.getDspStats(), ou null se o motor não está conectado. */
        String dspStatsJson();
        /** Zera pico e contadores de clipping do DSP de mídia (IAaEngine.resetDspStats). */
        void resetDspStats();
    }

    private static volatile Provider provider;

    private AaDspTelemetry() { }

    public static void set(Provider p) { provider = p; }

    public static Provider get() { return provider; }
}
