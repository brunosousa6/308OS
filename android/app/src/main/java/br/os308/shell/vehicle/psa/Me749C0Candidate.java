package br.os308.shell.vehicle.psa;

/**
 * Parser puro CANDIDATO de 32 bytes de DADOS do LID C0 da ECU ME749_EC5 (receita R7; nao inclui o cabecalho "61 C0").
 * Fonte: {@code vehicle/psa/me749_ec5_diag.json} (PSA-RE, commit 67f7581e..., Apache-2.0), LID_C0, length_bytes 32,
 * posicoes "byte.bit" com byte a partir de 1 (indice Java = byte - 1).
 *
 * <p>Sem transporte, sem envio de "21 C0", sem extracao de envelope KWP/CAN-TP (so depois de captura real). A ECU
 * efetiva, o transporte (PSA-RE: CAN-TP 0x6A8/0x688; carro observado: OBD por K-Line) e a semantica do percentual de
 * alcool (valor calculado pela ECU ou sensor?) sao NAO VERIFICADOS. Um valor decodificado aqui NAO e "etanol real".
 * Sem sentinela inventada para o percentual: o JSON nao declara nenhuma. Nao integrado a BoardFeed/Consumption/UI.
 */
public final class Me749C0Candidate {
    private Me749C0Candidate() { }

    public static final int PAYLOAD_LENGTH = 32;
    public static final String SOURCE = "ECU_PROPRIETARY_C0_CANDIDATE";
    public static final String PROVENANCE =
            "PSA-RE prototux@67f7581e7622410efdbb29c7eda3b86982b9b450 (Apache-2.0), ME749_EC5 LID C0; "
                    + "documentado, NAO verificado no carro nem na ECU";

    public static final double ALCOHOL_FACTOR = 0.39;           // PERCENTAGE_OF_ALCOHOL 20.7-20.0
    public static final double INJECTION_FACTOR = 0.85333335;   // INJECTION_TIME 5.7-5.0 (ms)
    public static final double FUEL_TEMP_OFFSET = -32.0;        // ESTIMATED_TEMPERATURE_FUEL 27.7-27.0

    public static final class Values {
        public final double alcoholPct;
        public final double injectionMs;
        /** null = valor bruto fora do enum documentado (0=NO, 1=YES). */
        public final Boolean decelCutoff;
        public final double estimatedFuelTempC;
        public final String source = SOURCE;
        public final String provenance = PROVENANCE;
        public final boolean candidate = true;
        public final boolean validatedOnVehicle = false;
        public final boolean simulated;

        Values(double alcoholPct, double injectionMs, Boolean decelCutoff, double estimatedFuelTempC,
               boolean simulated) {
            this.alcoholPct = alcoholPct;
            this.injectionMs = injectionMs;
            this.decelCutoff = decelCutoff;
            this.estimatedFuelTempC = estimatedFuelTempC;
            this.simulated = simulated;
        }
    }

    /** Decodifica 32 bytes de dados (nao o frame inteiro); null se tamanho != 32. {@code simulated}=true p/ fixtures. */
    public static Values decode(byte[] payload32, boolean simulated) {
        if (payload32 == null || payload32.length != PAYLOAD_LENGTH) return null;
        int rawAlcohol = payload32[19] & 0xFF;   // 20.7-20.0
        int rawInjection = payload32[4] & 0xFF;  // 5.7-5.0
        int rawCutoff = payload32[5] & 0xFF;     // 6.7-6.0
        int rawFuelTemp = payload32[26] & 0xFF;  // 27.7-27.0
        Boolean cutoff = rawCutoff == 0 ? Boolean.FALSE : rawCutoff == 1 ? Boolean.TRUE : null;
        return new Values(rawAlcohol * ALCOHOL_FACTOR, rawInjection * INJECTION_FACTOR, cutoff,
                rawFuelTemp + FUEL_TEMP_OFFSET, simulated);
    }
}
