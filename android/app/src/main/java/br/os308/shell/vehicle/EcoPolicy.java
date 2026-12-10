package br.os308.shell.vehicle;

import java.util.List;

/**
 * Limiares VERSIONADOS do ECO e da referência semanal (R2). São decisões de UX conservadoras, NÃO parâmetros da ECU nem fatos
 * automotivos comprovados; podem ser ajustados após validação em campo (subir {@link #VERSION} quando mudarem). Lógica pura.
 */
public final class EcoPolicy {
    public static final int VERSION = 1;
    public static final EcoPolicy DEFAULT = new EcoPolicy();

    /** Viagem candidata à referência: km com combustível e cobertura mínimos. */
    public final double minTripFuelKm = 2.0, minCoverage = 0.70;
    /** Referência: viagens elegíveis, dias distintos e km com combustível somados nos 7 dias completos anteriores a hoje. */
    public final int minBaselineTrips = 3, minBaselineDays = 2;
    public final double minBaselineKm = 30.0;
    /** Viagem atual: km cobertos, tempo de motor e cobertura (distância e tempo) mínimos antes de qualquer comparação. */
    public final double minCurrentKm = 3.0;
    public final long minCurrentEngineMs = 5 * 60_000L;
    public final double minCurrentCoverage = 0.70;
    /** Abaixo disto a distância é "marcha lenta": sem barra diária nem L/100 km. */
    public final double idleKm = 0.05;
    /** Histerese de exibição: entra em ECO+/ALTO a +-5 %, sai a +-3 %; 2 amostras estáveis; no máximo 1 troca a cada 20 s. */
    public final double enterPct = 5.0, exitPct = 3.0;
    public final int stableSamples = 2;
    public final long minDisplayIntervalMs = 20_000L;

    EcoPolicy() { }

    /**
     * Viagem apta a compor a referência: real (não simulada), fechada, números finitos e positivos, {@code fuelKm >= minTripFuelKm},
     * cobertura de distância (e de tempo, quando conhecida) {@code >= minCoverage} e origem do combustível conhecida (estimado/medido).
     * Calibração nova NUNCA requalifica viagem antiga (cada viagem é avaliada pela calibração com que foi estimada: veja
     * {@link TripStats#isCalibrated}); a comparabilidade entre fontes é tratada em {@link DailyEconomy.Baseline}.
     *
     * @param ledger reservado (a calibração entra na chave de comparabilidade, não na elegibilidade)
     */
    public boolean eligibleForBaseline(MyTrip t, List<CalibrationLedger.Entry> ledger) {
        if (t == null || t.simulated || !t.closed) return false;
        double km = t.fuelKm(), l = t.fuelL();
        if (!finite(km) || !finite(l) || !(l > 0) || !(km >= minTripFuelKm)) return false;
        if (!t.hasFuel() || t.fuelBasis() == MyTrip.FuelBasis.UNKNOWN) return false;
        double cd = t.coverageTotal();
        if (!finite(cd) || cd < minCoverage) return false;
        if (!t.legacyFuel()) {
            double ct = t.coverageTime();
            if (!finite(ct) || ct < minCoverage) return false;
        }
        return true;
    }

    static boolean finite(double v) { return !Double.isNaN(v) && !Double.isInfinite(v); }
}
