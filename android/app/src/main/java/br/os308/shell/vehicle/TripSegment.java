package br.os308.shell.vehicle;

/**
 * Trecho (~1 km) de uma viagem, para o gráfico de consumo. O combustível do trecho é SEMPRE estimado pelo OBD (o Raise não
 * tem resolução para 1 km); {@link #partial()} marca trecho com cobertura incompleta e {@link #kmPerL()} é null sem dado.
 */
public final class TripSegment {
    public final int idx;
    public final long startMs;
    public final double km, fuelL, fuelKm;

    public TripSegment(int idx, long startMs, double km, double fuelL, double fuelKm) {
        this.idx = idx;
        this.startMs = startMs;
        this.km = km;
        this.fuelL = fuelL;
        this.fuelKm = fuelKm;
    }

    public double coverage() { return km <= 0 ? 0 : Math.min(1.0, fuelKm / km); }

    /** Sem dado utilizável de combustível neste trecho. */
    public boolean noData() { return fuelKm < 0.3 || fuelL <= 0; }

    /** Há dado, mas a cobertura é incompleta. */
    public boolean partial() { return !noData() && coverage() < MyTrip.MIN_COVERAGE; }

    /** km/L do trecho = km cobertos ÷ litros; null sem dado. */
    public Double kmPerL() { return noData() ? null : Double.valueOf(fuelKm / fuelL); }
}
