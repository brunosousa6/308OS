package br.os308.shell.vehicle;

/** Fonte de dados do veículo. Implementações são SOMENTE LEITURA. */
public interface VehicleProvider {
    enum Status { AVAILABLE, UNAVAILABLE, BLOCKED }

    String id();

    /** Descrição curta para a UI (inclui o motivo quando indisponível/bloqueado). */
    String description();

    Status status();

    boolean isSimulated();

    /** Lê o estado atual. Nunca bloqueia por mais que alguns ms; retorna null se não houver dados. */
    VehicleSnapshot read(long nowMs);
}
