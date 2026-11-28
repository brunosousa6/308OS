package br.os308.shell.vehicle;

/**
 * Ciclo de vida PURO da inscrição de portas (add tx 11 / remove tx 12) no CanService da NWD, SOMENTE LEITURA.
 * As operações reais (que passam por {@link NwdTxGuard}) são injetadas por {@link Ops}, o que torna testável na JVM
 * que o cancelamento acontece no stop/unbind e só uma vez.
 *
 * "Tentou inscrever" já basta para cancelar: se o add falhou sem sabermos se o serviço o aceitou, cancelar o que não
 * existe é inofensivo (padrão do 17/27).
 */
public final class NwdDoorSubscription {
    public interface Ops {
        public void add() throws Exception;

        public void remove() throws Exception;
    }

    private boolean attempted;
    private boolean active;
    private String error = "";

    /** Inscreve. Devolve true se aceito; em falha guarda o motivo e NÃO propaga (portas são melhor esforço). */
    public synchronized boolean subscribe(Ops ops) {
        if (attempted) return active;
        attempted = true;
        try {
            ops.add();
            active = true;
            error = "";
        } catch (Exception e) {
            active = false;
            error = e.getClass().getSimpleName() + (e.getMessage() == null ? "" : " " + e.getMessage());
        }
        return active;
    }

    /** Cancela (tx 12) se houve tentativa de inscrição; idempotente. Devolve true se enviou o cancelamento. */
    public synchronized boolean unsubscribe(Ops ops) {
        if (!attempted) return false;
        attempted = false;
        active = false;
        try {
            ops.remove();
        } catch (Exception e) {
            error = "remoção: " + e.getClass().getSimpleName();
        }
        return true;
    }

    /** Esquece sem enviar nada (o serviço morreu: a inscrição se foi com ele). */
    public synchronized void forget() {
        attempted = false;
        active = false;
    }

    public synchronized boolean active() { return active; }

    public synchronized boolean attempted() { return attempted; }

    public synchronized String error() { return error; }
}
