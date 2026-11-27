package br.os308.shell.vehicle;

/**
 * "Nenhuma fonte": padrão honesto do launcher enquanto não houver fonte real validada (NWD bloqueado, ADR-004).
 * read() devolve null e a Vehicle API publica o snapshot "sem dados" (nada simulado, nada decorativo).
 */
public final class NoSourceProvider implements VehicleProvider {
    public static final String ID = "none";

    @Override public String id() { return ID; }

    @Override public String description() { return "Nenhuma fonte (indisponível)"; }

    @Override public Status status() { return Status.AVAILABLE; }

    @Override public boolean isSimulated() { return false; }

    @Override public VehicleSnapshot read(long nowMs) { return null; }
}
