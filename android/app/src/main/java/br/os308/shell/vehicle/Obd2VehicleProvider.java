package br.os308.shell.vehicle;

/**
 * Esqueleto do provedor OBD-II (ELM327). A conexão física (Bluetooth SPP/Wi-Fi) ainda não está implementada:
 * o decodificador ({@link Obd2Decoder}) está pronto e testado. Retorna UNAVAILABLE até haver adaptador.
 */
public final class Obd2VehicleProvider implements VehicleProvider {
    @Override public String id() { return "obd2"; }
    @Override public String description() { return "OBD-II (ELM327) — sem adaptador configurado"; }
    @Override public Status status() { return Status.UNAVAILABLE; }
    @Override public boolean isSimulated() { return false; }
    @Override public VehicleSnapshot read(long nowMs) { return null; }
}
