package br.os308.shell.vehicle.command;

/**
 * As três consultas informativas fechadas da caixa Raise (ADR-018 §3.1): item 0x33 (instantâneo/autonomia), 0x34 (Trip A) e
 * 0x35 (Trip B). Enum fechado: não existe consulta por byte/inteiro livre. Os bytes ficam em {@link RaiseTripQueryFrames}.
 */
public enum RaiseTripQuery {
    TRIP_INSTANT(0x33), TRIP_A(0x34), TRIP_B(0x35);

    private final int type;

    RaiseTripQuery(int type) { this.type = type; }

    /** Tipo do quadro de resposta (0x33/0x34/0x35), igual ao item pedido. */
    public int type() { return type; }

    /** O trio na ordem fixa de envio (cópia nova a cada chamada). */
    public static RaiseTripQuery[] trio() { return new RaiseTripQuery[] {TRIP_INSTANT, TRIP_A, TRIP_B}; }
}
