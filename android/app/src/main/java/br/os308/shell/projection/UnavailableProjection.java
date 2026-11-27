package br.os308.shell.projection;

/** Padrão: projeção indisponível. Não conecta, não abre nada, não promete nada. */
public final class UnavailableProjection extends BaseProjection {
    public static final String ID = "unavailable";

    public UnavailableProjection() {
        super(State.UNAVAILABLE, "Projeção não configurada. Escolha um receptor externo ou o modo simulado.");
    }

    @Override public String id() { return ID; }
    @Override public String label() { return "Indisponível"; }
    @Override public boolean simulated() { return false; }
    @Override public void connect() { /* permanece UNAVAILABLE */ }
    @Override public void disconnect() { /* nada a encerrar */ }
}
