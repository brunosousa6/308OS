package br.os308.shell.vehicle.command;

/** Verdade de três valores para pré-condições: DESCONHECIDO nunca é tratado como seguro (vira bloqueio com motivo). */
public enum Tri {
    TRUE, FALSE, UNKNOWN;

    public static Tri of(Boolean b) { return b == null ? UNKNOWN : b.booleanValue() ? TRUE : FALSE; }
}
