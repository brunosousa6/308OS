package br.os308.shell.vehicle;

/**
 * Fonte de velocidade que o scheduler OBD consulta SEM conhecer classes da NWD (P2-06/C1). Quem liga decide a origem
 * (hoje {@code VehicleApi.speedSample()}). Chamada na thread de coleta: deve ser barata, sem E/S e sem bloquear.
 * Devolver null = sem fonte (o OBD lê 010D normalmente).
 */
public interface ObdSpeedSource {
    SpeedSample speed();
}
