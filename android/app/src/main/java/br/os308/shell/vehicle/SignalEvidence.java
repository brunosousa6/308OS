package br.os308.shell.vehicle;

import br.os308.shell.vehicle.psa.PsaCanEvidence;

/**
 * R8: evidencia de UM sinal, com origem e confianca explicitas. DTO PURO e imutavel (sem Android, sem E/S, sem loop proprio):
 * quem ja le (SignalBank/VehicleApi/BoardFeed) monta a evidencia e {@link SignalPrecedence} escolhe a fonte por sinal.
 *
 * <p>Regras embutidas no construtor (nao dependem de quem chama):
 * <ul>
 *   <li>valor nulo/NaN/infinito NAO vira evidencia ({@link #of} devolve null): ausencia e "sem leitura", nunca 0;</li>
 *   <li>{@code vehicleConfirmed} so existe para origem lida do carro: simulado, ESTIMATED e MANUAL forcam false;</li>
 *   <li>uma evidencia vinda de {@link PsaCanEvidence} (candidata, so replay) e SEMPRE {@code vehicleConfirmed=false}.</li>
 * </ul>
 * Classificacao de fatos: {@link Confidence#CONFIRMED} = validado no carro; PROBABLE = decoder documentado/premissa de projeto;
 * UNVERIFIED = candidato sem validacao.
 */
public final class SignalEvidence {
    public enum OriginClass { OEM_CAN, OEM_RAISE, OBD_MODE01, ECU_PROPRIETARY, ESTIMATED, MANUAL }

    public enum Confidence { CONFIRMED, PROBABLE, UNVERIFIED }

    public final String signalId;
    public final Double value;
    public final String unit;
    public final String source;
    public final OriginClass originClass;
    /** Instante monotonico (ms) da resposta valida; {@link SignalBank#NEVER} se desconhecido (nunca e "ao vivo"). */
    public final long receivedMonoMs;
    /** Idade no instante da montagem ({@code nowMonoMs - receivedMonoMs}); Long.MAX_VALUE se o instante e desconhecido. */
    public final long ageMs;
    public final Confidence confidence;
    /** Versao do coeficiente de calibracao em vigor ({@link CalibrationLedger}); 0 = nunca calibrado / nao se aplica. */
    public final int calibrationVersion;
    public final boolean simulated;
    public final boolean vehicleConfirmed;

    private SignalEvidence(String signalId, Double value, String unit, String source, OriginClass originClass, long receivedMonoMs,
                           long nowMonoMs, Confidence confidence, int calibrationVersion, boolean simulated, boolean vehicleConfirmed) {
        this.signalId = signalId;
        this.value = value;
        this.unit = unit == null ? "" : unit;
        this.source = source == null ? "" : source;
        this.originClass = originClass;
        this.receivedMonoMs = receivedMonoMs;
        this.ageMs = receivedMonoMs == SignalBank.NEVER ? Long.MAX_VALUE : Math.max(0, nowMonoMs - receivedMonoMs);
        this.confidence = confidence == null ? Confidence.UNVERIFIED : confidence;
        this.calibrationVersion = Math.max(0, calibrationVersion);
        this.simulated = simulated;
        this.vehicleConfirmed = vehicleConfirmed && !simulated && readFromVehicle(originClass);
    }

    /** Origem que e uma LEITURA do carro (as demais sao premissa/estimativa/digitado e nunca sao "confirmadas no veiculo"). */
    static boolean readFromVehicle(OriginClass c) {
        return c != OriginClass.ESTIMATED && c != OriginClass.MANUAL;
    }

    /**
     * Monta a evidencia, ou devolve null se faltar id/origem ou o valor for nulo/NaN/infinito.
     * {@code vehicleConfirmed} e apenas o PEDIDO do chamador; o construtor o anula para simulado/estimado/manual.
     */
    public static SignalEvidence of(String signalId, Double value, String unit, String source, OriginClass originClass,
                                    long receivedMonoMs, long nowMonoMs, Confidence confidence, int calibrationVersion,
                                    boolean simulated, boolean vehicleConfirmed) {
        if (signalId == null || signalId.isEmpty() || originClass == null) return null;
        if (value == null || value.isNaN() || value.isInfinite()) return null;
        return new SignalEvidence(signalId, value, unit, source, originClass, receivedMonoMs, nowMonoMs, confidence,
                calibrationVersion, simulated, vehicleConfirmed);
    }

    /**
     * Ponte de leitura para a evidencia CANDIDATA PSA (R6/R7): origem OEM_CAN, confianca UNVERIFIED e
     * {@code vehicleConfirmed=false} fixos. Nao liga nada ao app: so descreve o candidato para o relatorio de replay e para provar,
     * em teste, que {@link SignalPrecedence} nunca o escolhe.
     */
    public static SignalEvidence fromPsaCandidate(String signalId, PsaCanEvidence e, long nowMonoMs) {
        if (e == null) return null;
        return of(signalId, e.value, e.unit, PsaCanEvidence.SOURCE, OriginClass.OEM_CAN, e.receivedAtMonoMs, nowMonoMs,
                Confidence.UNVERIFIED, 0, e.simulated, false);
    }

    @Override public String toString() {
        return "SignalEvidence{" + signalId + "=" + value + " " + unit + " " + originClass + " " + source + " idade=" + ageMs
                + "ms " + confidence + (vehicleConfirmed ? " CONFIRMADO" : "") + (simulated ? " SIMULADO" : "") + "}";
    }
}
