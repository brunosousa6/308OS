package br.os308.shell.vehicle;

/** Falha ao decodificar um CarInfo da NWD (dados faltando ou layout diferente do esperado). */
public final class NwdParseException extends RuntimeException {
    public NwdParseException(String message) { super(message); }
}
