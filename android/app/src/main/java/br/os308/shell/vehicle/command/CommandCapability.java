package br.os308.shell.vehicle.command;

/** O que um comando pode fazer HOJE, derivado da maturidade e da existência de payload (nunca de uma flag solta). */
public final class CommandCapability {
    private final CommandContract contract;

    CommandCapability(CommandContract c) { this.contract = c; }

    public CommandContract contract() { return contract; }

    public CommandMaturity maturity() { return contract.statusHomologacao; }

    /** Pode rodar no simulador: payload conhecido e construtor + testes negativos verificados. */
    public boolean canSimulate() {
        return contract.payloadExatoHex != null && maturity().atLeast(CommandMaturity.SIMULATOR_VERIFIED);
    }

    /** Pode ser transmitido de verdade (ainda depende de build flag, permissão local, pré-condições e política). */
    public boolean canRunReal() {
        return contract.payloadExatoHex != null && maturity().atLeast(CommandMaturity.REAL_MINIMUM);
    }
}
