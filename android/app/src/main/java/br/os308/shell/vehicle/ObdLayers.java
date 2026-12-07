package br.os308.shell.vehicle;

/**
 * Camadas do OBD, separadas (OBD-01): "conectado" NÃO é "ao vivo". Cada camada só vale se a anterior vale.
 * <ol>
 *   <li>{@link #transportOpen}: RFCOMM/TCP aberto (estado do enlace VERIFYING_ELM ou CONNECTED).</li>
 *   <li>{@link #elmResponding}: o ELM respondeu de forma verificável (prompt + identificação/OK) no init.</li>
 *   <li>{@link #protocolConfirmed}: ATDPN lido DEPOIS de um DATA nesta conexão ({@link #protocolId} != null).
 *       Observação, não fixação: o protocolo continua automático.</li>
 *   <li>{@link #validPids}: PIDs com a última resposta DATA dentro de {@link ObdScheduler#ALIVE_WINDOW_MS}.</li>
 *   <li>{@link #live}: houve DATA válido há no máximo {@link ObdScheduler#ALIVE_WINDOW_MS}; {@link #lastValidAgeMs}
 *       é a idade (-1 = nunca nesta sessão do provedor).</li>
 * </ol>
 */
public final class ObdLayers {
    public final boolean transportOpen, elmResponding, protocolConfirmed, live;
    public final String protocolId;
    public final int validPids;
    public final long lastValidAgeMs;

    public ObdLayers(boolean transportOpen, boolean elmResponding, String protocolId, int validPids, long lastValidAgeMs) {
        this.transportOpen = transportOpen;
        this.elmResponding = transportOpen && elmResponding;
        this.protocolId = this.elmResponding ? protocolId : null;
        this.protocolConfirmed = this.protocolId != null;
        this.validPids = this.elmResponding ? validPids : 0;
        this.lastValidAgeMs = lastValidAgeMs;
        this.live = this.elmResponding && lastValidAgeMs >= 0 && lastValidAgeMs <= ObdScheduler.ALIVE_WINDOW_MS;
    }

    /** Rótulo curto da camada mais alta alcançada. */
    public String level() {
        if (!transportOpen) return "sem_transporte";
        if (!elmResponding) return "transporte_aberto";
        if (!live) return protocolConfirmed ? "protocolo_sem_sinal" : "elm_sem_sinal";
        return "ao_vivo";
    }

    @Override public String toString() {
        return "ObdLayers(" + level() + ", proto=" + protocolId + ", pids=" + validPids + ", idade=" + lastValidAgeMs + "ms)";
    }
}
