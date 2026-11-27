package br.os308.shell.vehicle;

/** Erro estrutural do cenário inteiro (cabeçalho/JSON). Eventos ruins não levantam: viram TwinScenario.Reject. */
public final class TwinException extends RuntimeException {
    public TwinException(String m) { super(m); }
}
