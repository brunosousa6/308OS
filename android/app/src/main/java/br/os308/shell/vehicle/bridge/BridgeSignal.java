package br.os308.shell.vehicle.bridge;

import br.os308.shell.vehicle.NwdTripFrame;
import br.os308.shell.vehicle.RaiseConfidence;

/**
 * Sinal tipado da Vehicle Bridge v1 (O-07, PASSIVA: nenhuma escrita). Contrato: {@code valor} é null sempre que {@code valido} é
 * false (ausente, vencido, sentinela, sem evidência): NUNCA zero fictício. {@code timestampMs} é a estimativa MONOTÔNICA da
 * publicação do quadro (base de {@code VehicleBridge.nowMs()}); a hora civil ({@code timestampWallMs}) só serve para exibir e
 * nunca decide validade.
 */
public final class BridgeSignal {
    /** Origem do dado (o que o produziu). */
    public enum Origin { AIDL_CARINFO, RAISE_LOGCAT, OBD, ESTIMADO }

    /** Grau do VALOR (mapeia {@link RaiseConfidence.Grade}): confirmado / provável / não verificado. */
    public enum Confidence { CONFIRMADO, PROVAVEL, NAO_VERIFICADO }

    /**
     * Catálogo v1 = só o que os quadros FD da Raise sustentam (0x33 instantâneo/autonomia, 0x34 Trip A, 0x35 Trip B; NÃO são IDs CAN).
     * Sem evidência nos docs, o campo não existe aqui: ver {@code docs/research/RAISE_CAPTURE_ANALYSIS.md} (tabela de 2026-12-06).
     */
    public enum Id {
        RANGE_KM(NwdTripFrame.INSTANT, 1, "km"),
        INST_CONSUMPTION_L100(NwdTripFrame.INSTANT, 0, "L/100km"),
        INST_DISTANCE_KM(NwdTripFrame.INSTANT, 2, "km"),
        TRIP_A_AVG_CONSUMPTION_L100(NwdTripFrame.TRIP_A, 0, "L/100km"),
        TRIP_A_AVG_SPEED_KMH(NwdTripFrame.TRIP_A, 1, "km/h"),
        TRIP_A_DISTANCE_KM(NwdTripFrame.TRIP_A, 2, "km"),
        TRIP_B_AVG_CONSUMPTION_L100(NwdTripFrame.TRIP_B, 0, "L/100km"),
        TRIP_B_AVG_SPEED_KMH(NwdTripFrame.TRIP_B, 1, "km/h"),
        TRIP_B_DISTANCE_KM(NwdTripFrame.TRIP_B, 2, "km");

        /** Tipo do quadro (0x33/0x34/0x35) e posição do u16 (0 = consumo, 1 = autonomia/velocidade média, 2 = distância). */
        public final int frameType, slot;
        public final String unit;

        Id(int frameType, int slot, String unit) {
            this.frameType = frameType;
            this.slot = slot;
            this.unit = unit;
        }

        /** Variável do quadro na rubrica de confiança (fonte única: {@link RaiseConfidence}). */
        public RaiseConfidence.Field field() { return RaiseConfidence.fieldOf(frameType, slot); }
    }

    public final Id id;
    /** Valor na unidade de {@link #unidade}; null quando {@link #valido} é false. */
    public final Double valor;
    public final String unidade;
    public final Origin origem;
    /** Instante (monotônico, base da ponte) estimado da publicação do quadro; {@link Long#MIN_VALUE} sem quadro. */
    public final long timestampMs;
    /** Hora civil da chegada: só exibição; {@link Long#MIN_VALUE} sem quadro. */
    public final long timestampWallMs;
    public final long ttlMs;
    public final boolean valido;
    public final Confidence confianca;
    /** Idade em ms na hora da leitura ({@code -1} sem quadro). */
    public final long idadeMs;
    /** Motivo quando {@link #valido} é false (null quando válido). */
    public final String motivo;
    /** O quadro veio de fonte simulada: nunca é dado real (regra 3). */
    public final boolean simulado;

    BridgeSignal(Id id, Double valor, Origin origem, long timestampMs, long timestampWallMs, long ttlMs, boolean valido,
                 Confidence confianca, long idadeMs, String motivo, boolean simulado) {
        this.id = id;
        this.valor = valido ? valor : null;
        this.unidade = id.unit;
        this.origem = origem;
        this.timestampMs = timestampMs;
        this.timestampWallMs = timestampWallMs;
        this.ttlMs = ttlMs;
        this.valido = valido && valor != null;
        this.confianca = confianca;
        this.idadeMs = idadeMs;
        this.motivo = this.valido ? null : motivo;
        this.simulado = simulado;
    }

    static Confidence of(RaiseConfidence.Grade g) {
        switch (g) {
            case CONFIRMED: return Confidence.CONFIRMADO;
            case PROBABLE: return Confidence.PROVAVEL;
            default: return Confidence.NAO_VERIFICADO;
        }
    }

    @Override public String toString() {
        return id + "=" + (valido ? valor + " " + unidade : "indisponivel (" + motivo + ")") + " [" + origem + ", " + confianca + "]";
    }
}
