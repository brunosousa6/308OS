package br.os308.shell.vehicle.command;

/**
 * Parada de emergência de SOFTWARE: depois de acionada nenhuma nova TX sai e a operação pendente é abortada. NÃO promete desfazer
 * efeito físico. Só o usuário (ação explícita) rearma. Compartilhada por todos os comandos.
 */
public final class EmergencyStop {
    /** Causa da parada (enum fechado: sem texto livre). */
    public enum Cause { USER_BUTTON, FIELD_ANOMALY, SERVICE_DEATH, RADIO_OR_REVERSE_REGRESSION, UNSPECIFIED }

    private boolean stopped;
    private String reason = "";

    public synchronized void trip(Cause why) {
        stopped = true;
        reason = why == null ? Cause.UNSPECIFIED.name() : why.name();
    }

    public synchronized boolean isStopped() { return stopped; }

    public synchronized String reason() { return reason; }

    /** Rearme por ação explícita do usuário. */
    public synchronized void resetByUser() {
        stopped = false;
        reason = "";
    }
}
