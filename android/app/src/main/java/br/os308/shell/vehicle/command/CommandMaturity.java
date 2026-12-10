package br.os308.shell.vehicle.command;

/** Maturidade por comando (spec 15). A ordem do enum é a ordem de promoção; nunca pula etapa sem decisão humana registrada. */
public enum CommandMaturity {
    IDEA, SOURCE_FOUND, REPLAY_VERIFIED, SIMULATOR_VERIFIED, BENCH_VERIFIED, PARKED_PILOT_APPROVED, VEHICLE_VERIFIED, USER_ENABLED;

    /** Mínima para qualquer transmissão REAL (piloto parado aprovado por decisão humana para o comando exato). */
    public static final CommandMaturity REAL_MINIMUM = PARKED_PILOT_APPROVED;

    public boolean atLeast(CommandMaturity other) { return compareTo(other) >= 0; }
}
