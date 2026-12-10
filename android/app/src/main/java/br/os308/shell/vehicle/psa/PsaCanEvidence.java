package br.os308.shell.vehicle.psa;

/**
 * Evidencia CANDIDATA de um sinal CAN PSA decodificado a partir de quadro CAN BRUTO (captura/replay).
 * DTO puro: sem Android, sem transporte, sem promocao a VehicleSnapshot/BoardFeed.
 *
 * <p>{@link #validatedOnVehicle} e SEMPRE false: nao existe construtor que o aceite. Nenhum fixture sintetico,
 * YAML externo ou replay promove o sinal a "confirmado"; isso exige ensaio no carro e decisao do arquiteto.
 */
public final class PsaCanEvidence {
    public static final String BUS_HS_IS = "HS.IS";
    public static final String BUS_LS_CONF = "LS.CONF";
    public static final String SOURCE = "PSA_CAN_PASSIVE_CANDIDATE";
    /** Proveniencia documental (PSA-RE, Apache-2.0); nao validada no veiculo. */
    public static final String PROVENANCE =
            "PSA-RE prototux@67f7581e7622410efdbb29c7eda3b86982b9b450 (Apache-2.0); documentado, NAO verificado no carro";

    public final int canId;
    public final String bus;
    public final String signal;
    public final Double value;
    public final String unit;
    public final long receivedAtMonoMs;
    public final String source = SOURCE;
    public final String provenance = PROVENANCE;
    public final boolean candidate = true;
    public final boolean simulated;
    public final boolean validatedOnVehicle = false;

    public PsaCanEvidence(int canId, String bus, String signal, Double value, String unit,
                          long receivedAtMonoMs, boolean simulated) {
        if (!BUS_HS_IS.equals(bus) && !BUS_LS_CONF.equals(bus)) {
            throw new IllegalArgumentException("barramento PSA desconhecido: " + bus);
        }
        if (signal == null || signal.isEmpty()) throw new IllegalArgumentException("signal vazio");
        if (value == null || value.isNaN() || value.isInfinite()) {
            throw new IllegalArgumentException("value invalido: valor nulo/invalido nao vira evidencia");
        }
        if (canId < 0 || canId > 0x7FF) throw new IllegalArgumentException("canId 11 bits fora da faixa: " + canId);
        this.canId = canId;
        this.bus = bus;
        this.signal = signal;
        this.value = value;
        this.unit = unit == null ? "" : unit;
        this.receivedAtMonoMs = receivedAtMonoMs;
        this.simulated = simulated;
    }

    @Override public String toString() {
        return "PsaCanEvidence{0x" + Integer.toHexString(canId) + " " + bus + " " + signal + "=" + value + " " + unit
                + " [CANDIDATO, NAO VERIFICADO" + (simulated ? ", SIMULADO" : "") + "]}";
    }
}
