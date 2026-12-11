package br.os308.shell.vehicle;

import java.util.Locale;

/**
 * ECO da Home (ROM09): compara o consumo MÉDIO da viagem atual com a referência semanal {@link DailyEconomy.WeekRef} (a mesma da tela de
 * 7 dias: Σkm ÷ Σlitros dos 7 dias completos anteriores a hoje, só dias com combustível válido). Unidade km/L (maior = melhor).
 * Estados: SEM_HISTORICO (referência abaixo da cobertura mínima), AGUARDANDO_VIAGEM (viagem atual abaixo de {@link #MIN_TRIP_KM} E de
 * {@link #MIN_TRIP_MS}), MELHOR / NA_REFERENCIA (±{@link #BAND_PCT}%) / PIOR. Viagem simulada nunca é comparada com referência real. Lógica pura.
 */
public final class EcoWeekly {
    public enum State { SEM_HISTORICO, AGUARDANDO_VIAGEM, MELHOR, NA_REFERENCIA, PIOR }

    /** Avaliação da viagem atual: >= 2 km OU >= 5 min de motor. */
    public static final double MIN_TRIP_KM = 2.0;
    public static final long MIN_TRIP_MS = 5 * 60_000L;
    /** Faixa "na referência": |delta| <= 3 %. */
    public static final double BAND_PCT = 3.0;

    public static final class Result {
        public final State state;
        /** (km/L atual ÷ km/L referência − 1) × 100; null fora de MELHOR/NA_REFERENCIA/PIOR. */
        public final Double deltaPct;
        public final Double curKmPerL, refKmPerL;
        public final int refDays;
        /** pt-BR curto: o que falta (SEM_HISTORICO / AGUARDANDO_VIAGEM); "" nos demais. */
        public final String missing;

        Result(State state, Double deltaPct, Double cur, Double ref, int refDays, String missing) {
            this.state = state;
            this.deltaPct = deltaPct;
            this.curKmPerL = cur;
            this.refKmPerL = ref;
            this.refDays = refDays;
            this.missing = missing == null ? "" : missing;
        }
    }

    private EcoWeekly() { }

    /** @param cur viagem atual (null = sem dados) @param ref referência da mesma fonte da tela de 7 dias @param simulated viagem atual simulada */
    public static Result evaluate(TripStats.Current cur, DailyEconomy.WeekRef ref, boolean simulated) {
        int days = ref == null ? 0 : ref.validDays;
        if (simulated) return new Result(State.SEM_HISTORICO, null, null, null, days, "simulado: sem comparação com o histórico real");
        if (ref == null || !ref.valid()) {
            double km = ref == null ? 0 : ref.km;
            return new Result(State.SEM_HISTORICO, null, null, null, days,
                    "faltam dados: " + days + " de " + DailyEconomy.WeekRef.MIN_DAYS + " dias ou " + oneDec(km) + " de "
                            + (int) DailyEconomy.WeekRef.MIN_KM + " km");
        }
        double km = cur == null || cur.km == null || !EcoPolicy.finite(cur.km) ? 0 : cur.km;
        long ms = cur == null ? 0 : cur.engineMs;
        boolean enough = cur != null && cur.available && !cur.idleOnly && (km >= MIN_TRIP_KM || ms >= MIN_TRIP_MS);
        Double kmpl = cur == null ? null : cur.kmPerL;
        if (!enough) return new Result(State.AGUARDANDO_VIAGEM, null, null, ref.kmPerL, days, missingText(cur, km, ms));
        if (kmpl == null || !EcoPolicy.finite(kmpl) || !(kmpl > 0)) {
            return new Result(State.AGUARDANDO_VIAGEM, null, null, ref.kmPerL, days, "sem dado de consumo da viagem");
        }
        double delta = (kmpl / ref.kmPerL - 1.0) * 100.0;
        State s = delta > BAND_PCT ? State.MELHOR : delta < -BAND_PCT ? State.PIOR : State.NA_REFERENCIA;
        return new Result(s, delta, kmpl, ref.kmPerL, days, "");
    }

    /** Histerese: sai de NA_REFERENCIA só com |delta| >= {@link #EXIT_PCT}; volta a ela com |delta| <= {@link #RETURN_PCT}. Estados sem número passam direto. */
    public static final double EXIT_PCT = 4.0, RETURN_PCT = 2.0;

    /** Estado de exibição com histerese (uma instância por card; a primeira avaliação numérica usa a faixa ±{@link #BAND_PCT}). */
    public static final class Display {
        private State shown;

        public void reset() { shown = null; }

        public Result update(Result r) {
            if (r == null || r.deltaPct == null) { shown = r == null ? null : r.state; return r; }
            double d = r.deltaPct;
            State next;
            if (shown == State.MELHOR || shown == State.PIOR || shown == State.NA_REFERENCIA) {
                if (shown == State.NA_REFERENCIA) next = d >= EXIT_PCT ? State.MELHOR : d <= -EXIT_PCT ? State.PIOR : State.NA_REFERENCIA;
                else if (Math.abs(d) <= RETURN_PCT) next = State.NA_REFERENCIA;
                else if (shown == State.MELHOR) next = d <= -EXIT_PCT ? State.PIOR : d < 0 ? State.NA_REFERENCIA : State.MELHOR;
                else next = d >= EXIT_PCT ? State.MELHOR : d > 0 ? State.NA_REFERENCIA : State.PIOR;
            } else {
                next = r.state;
            }
            shown = next;
            return next == r.state ? r : new Result(next, r.deltaPct, r.curKmPerL, r.refKmPerL, r.refDays, r.missing);
        }
    }

    private static String missingText(TripStats.Current cur, double km, long ms) {
        if (cur == null || !cur.available) return "aguardando dados da viagem";
        long minLeft = (long) Math.ceil((MIN_TRIP_MS - ms) / 60_000.0);
        return "faltam " + oneDec(MIN_TRIP_KM - km) + " km ou " + Math.max(1, minLeft) + " min";
    }

    static String oneDec(double v) { return String.format(Locale.ROOT, "%.1f", Math.max(0, v)).replace('.', ','); }
}
