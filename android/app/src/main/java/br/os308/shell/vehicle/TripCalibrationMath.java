package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Calcula um fator de calibração a partir do Trip A e da estimativa SpeedDensity. */
public final class TripCalibrationMath {
    private static final int L100_SENTINEL = 0xFFFF;
    private static final double MIN_COVERAGE = 0.8;
    private static final double MIN_FACTOR = 0.75;
    private static final double MAX_FACTOR = 1.25;
    private static final int MIN_SAMPLES = 3;

    public enum Source { REAL, SIMULADA, STALE, RESTORED }

    public enum Rejection {
        KM_INSUFICIENTE, L100_INVALIDO, L_BASE_INVALIDO, COBERTURA_INSUFICIENTE,
        FONTE_INVALIDA, KM_INCOMPATIVEL, FATOR_INVALIDO
    }

    public enum Status { AMOSTRA_INSUFICIENTE, PRECISA_REVISAO, CANDIDATO }

    public static final class Sample {
        public final int km;
        public final double oemLiters;
        public final double factor;
        /** Nulo para uma amostra aceita. */
        public final Rejection rejection;

        private Sample(int km, double oemLiters, double factor, Rejection rejection) {
            this.km = km;
            this.oemLiters = oemLiters;
            this.factor = factor;
            this.rejection = rejection;
        }

        public boolean accepted() { return rejection == null; }
    }

    public static final class Result {
        public final Status status;
        /** Mediana ponderada; NaN se houver menos de três amostras aceitas. */
        public final double factor;
        /** Desvio padrão populacional ponderado; NaN se houver menos de três aceitas. */
        public final double standardDeviation;
        public final int n;

        private Result(Status status, double factor, double standardDeviation, int n) {
            this.status = status;
            this.factor = factor;
            this.standardDeviation = standardDeviation;
            this.n = n;
        }
    }

    private TripCalibrationMath() { }

    /**
     * @param rawL100 consumo bruto sem sinal do quadro 0x34, em décimos de L/100 km
     * @param baseLiters litros SpeedDensity sem calibração, na mesma janela do Trip A
     * @param myTripKm distância própria na mesma janela do Trip A
     * @param coverage fração de cobertura da estimativa base na janela
     */
    public static Sample evaluate(int tripAKm, int rawL100, double baseLiters, double myTripKm,
                                  double coverage, Source source) {
        if (tripAKm < TripRaiseDelta.MIN_KM) return rejected(tripAKm, Rejection.KM_INSUFICIENTE);
        if (rawL100 <= 0 || rawL100 >= L100_SENTINEL) return rejected(tripAKm, Rejection.L100_INVALIDO);
        if (!Double.isFinite(baseLiters) || baseLiters <= 0) return rejected(tripAKm, Rejection.L_BASE_INVALIDO);
        if (!Double.isFinite(coverage) || coverage < MIN_COVERAGE) {
            return rejected(tripAKm, Rejection.COBERTURA_INSUFICIENTE);
        }
        if (source != Source.REAL) return rejected(tripAKm, Rejection.FONTE_INVALIDA);
        if (!Double.isFinite(myTripKm) || tripAKm > myTripKm * 1.1 + 1) {
            return rejected(tripAKm, Rejection.KM_INCOMPATIVEL);
        }

        double l100 = rawL100 / 10.0;
        double oemLiters = tripAKm * l100 / 100.0;
        double factor = oemLiters / baseLiters;
        if (!Double.isFinite(factor)) return rejected(tripAKm, Rejection.FATOR_INVALIDO);
        return new Sample(tripAKm, oemLiters, factor, null);
    }

    private static Sample rejected(int km, Rejection rejection) {
        return new Sample(km, Double.NaN, Double.NaN, rejection);
    }

    public static Result aggregate(List<Sample> samples) {
        List<Sample> accepted = new ArrayList<>();
        long totalKm = 0;
        for (Sample sample : samples) {
            if (sample.accepted()) {
                accepted.add(sample);
                totalKm += sample.km;
            }
        }

        int n = accepted.size();
        if (n < MIN_SAMPLES) {
            return new Result(Status.AMOSTRA_INSUFICIENTE, Double.NaN, Double.NaN, n);
        }

        accepted.sort(Comparator.comparingDouble(sample -> sample.factor));
        double median = weightedMedian(accepted, totalKm);
        Status status = median < MIN_FACTOR || median > MAX_FACTOR ? Status.PRECISA_REVISAO : Status.CANDIDATO;
        return new Result(status, median, weightedStandardDeviation(accepted, totalKm), n);
    }

    /** Usa o menor fator cuja distância acumulada atinge pelo menos metade do peso. */
    private static double weightedMedian(List<Sample> sorted, long totalKm) {
        long midpoint = (totalKm + 1) / 2;
        long cumulativeKm = 0;
        for (Sample sample : sorted) {
            cumulativeKm += sample.km;
            if (cumulativeKm >= midpoint) return sample.factor;
        }
        throw new AssertionError("Peso acumulado menor que o peso total");
    }

    private static double weightedStandardDeviation(List<Sample> sorted, long totalKm) {
        // A escala evita transbordamento ao elevar fatores grandes ao quadrado.
        double scale = sorted.get(sorted.size() - 1).factor;
        double mean = 0;
        for (Sample sample : sorted) {
            mean += (sample.factor / scale) * (sample.km / (double) totalKm);
        }
        double variance = 0;
        for (Sample sample : sorted) {
            double difference = sample.factor / scale - mean;
            variance += difference * difference * (sample.km / (double) totalKm);
        }
        return Math.sqrt(variance) * scale;
    }
}
