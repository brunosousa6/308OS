package br.os308.shell.vehicle;

/**
 * Adaptador para os dados que o firmware NWD/MCU já publica.
 * BLOQUEADO: o protocolo (broadcasts, Binder, serial) é desconhecido até a engenharia reversa dos APKs
 * extraídos da central (docs/research/NWD_REVERSE_ENGINEERING.md). Nenhuma mensagem é inventada aqui.
 */
public final class NwdVehicleProvider implements VehicleProvider {
    @Override public String id() { return "nwd"; }
    @Override public String description() { return "NWD/MCU — bloqueado: protocolo desconhecido (aguardando extração dos APKs)"; }
    @Override public Status status() { return Status.BLOCKED; }
    @Override public boolean isSimulated() { return false; }
    @Override public VehicleSnapshot read(long nowMs) { return null; }
}
