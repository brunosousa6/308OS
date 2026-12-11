package br.os308.shell.vehicle;

import java.util.Locale;

/**
 * ECO da Home (ROM09): compara o consumo MÉDIO da viagem atual com a referência semanal {@link DailyEconomy.WeekRef} (a mesma da tela de
 * 7 dias: Σkm ÷ Σlitros dos 7 dias completos anteriores a hoje, só dias com combustível válido). Unidade km/L (maior = melhor).
 * Estados: SEM_HISTORICO (referência abaixo da cobertura mínima), AGUARDANDO_VIAGEM (viagem atual abaixo de {@link #MIN_TRIP_KM} E de
 * {@link #MIN_TRIP_MS}), MELHOR / NA_REFERENCIA (±{@link #BAND_PCT}%) / PIOR. Só se compara no MESMO mundo: viagem simulada x referência real (ou o
 * inverso) = SEM_HISTORICO; simulada x simulada e real x real seguem a mesma regra. Lógica pura.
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
        /** pt-BR curto: o que falta (SEM_HISTORICO / AGUARDANDO_VIAGEM); "" nos demais. Texto de diagnóstico; a Home exibe o do apresentador. */
        public final String missing;
        /** Referência e viagem de mundos diferentes (real x simulado): nunca comparadas. */
        public final boolean worldMismatch;
        /** Dados estruturados do que falta (o apresentador monta o texto): dias/km de referência, km da viagem atual. */
        public final int refMissingDays;
        public final double refMissingKm, tripMissingKm;
        /** Parado com motor ligado (viagem aberta sem distância): L/h médio (null se desconhecido); {@link #idle} indica o caso. */
        public final boolean idle;
        public final Double idleLph;

        Result(State state, Double deltaPct, Double cur, Double ref, int refDays, String missing) {
            this(state, deltaPct, cur, ref, refDays, missing, false, 0, 0, 0, false, null);
        }

        Result(State state, Double deltaPct, Double cur, Double ref, int refDays, String missing, boolean worldMismatch,
               int refMissingDays, double refMissingKm, double tripMissingKm, boolean idle, Double idleLph) {
            this.state = state;
            this.deltaPct = deltaPct;
            this.curKmPerL = cur;
            this.refKmPerL = ref;
            this.refDays = refDays;
            this.missing = missing == null ? "" : missing;
            this.worldMismatch = worldMismatch;
            this.refMissingDays = refMissingDays;
            this.refMissingKm = refMissingKm;
            this.tripMissingKm = tripMissingKm;
            this.idle = idle;
            this.idleLph = idleLph;
        }

        /** Mesmo resultado com outro estado de exibição (histerese). */
        Result withState(State s) {
            return new Result(s, deltaPct, curKmPerL, refKmPerL, refDays, missing, worldMismatch, refMissingDays, refMissingKm, tripMissingKm, idle, idleLph);
        }
    }

    private EcoWeekly() { }

    /**
     * @param cur viagem atual (null = sem dados) @param ref referência (mesma fonte da tela de 7 dias)
     * @param simulated viagem atual simulada: só compara com referência SIMULADA ({@link DailyEconomy.WeekRef#simulated}); real x simulado = SEM_HISTORICO
     */
    public static Result evaluate(TripStats.Current cur, DailyEconomy.WeekRef ref, boolean simulated) {
        int days = ref == null ? 0 : ref.validDays;
        if (ref != null && ref.simulated != simulated) {
            return new Result(State.SEM_HISTORICO, null, null, null, days, "simulado: sem comparação com o histórico real", true, 0, 0, 0, false, null);
        }
        if (ref == null || !ref.valid()) {
            double km = ref == null ? 0 : ref.km;
            return new Result(State.SEM_HISTORICO, null, null, null, days,
                    "faltam dados: " + days + " de " + DailyEconomy.WeekRef.MIN_DAYS + " dias ou " + oneDec(km) + " de "
                            + (int) DailyEconomy.WeekRef.MIN_KM + " km",
                    false, Math.max(0, DailyEconomy.WeekRef.MIN_DAYS - days), Math.max(0, DailyEconomy.WeekRef.MIN_KM - km), 0, false, null);
        }
        double km = cur == null || cur.km == null || !EcoPolicy.finite(cur.km) ? 0 : cur.km;
        long ms = cur == null ? 0 : cur.engineMs;
        // parado com motor ligado (viagem aberta sem distância): só mostra o consumo parado, nunca vira PIOR
        if (cur != null && cur.available && cur.idleOnly) {
            Double lph = cur.litersPerHour != null && EcoPolicy.finite(cur.litersPerHour) && cur.litersPerHour >= 0 ? cur.litersPerHour : null;
            return new Result(State.AGUARDANDO_VIAGEM, null, null, ref.kmPerL, days, "parado com motor ligado", false, 0, 0,
                    Math.max(0, MIN_TRIP_KM - km), true, lph);
        }
        boolean enough = cur != null && cur.available && (km >= MIN_TRIP_KM || ms >= MIN_TRIP_MS);
        Double kmpl = cur == null ? null : cur.kmPerL;
        if (!enough) {
            boolean open = cur != null && cur.available;   // sem viagem aberta não há "mais X km": só aguardando dados
            return new Result(State.AGUARDANDO_VIAGEM, null, null, ref.kmPerL, days, missingText(cur, km, ms), false, 0, 0,
                    open ? Math.max(0, MIN_TRIP_KM - km) : 0, false, null);
        }
        if (kmpl == null || !EcoPolicy.finite(kmpl) || !(kmpl > 0)) {
            return new Result(State.AGUARDANDO_VIAGEM, null, null, ref.kmPerL, days, "sem dado de consumo da viagem", false, 0, 0, 0, false, null);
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
            return next == r.state ? r : r.withState(next);
        }
    }

    private static String missingText(TripStats.Current cur, double km, long ms) {
        if (cur == null || !cur.available) return "aguardando dados da viagem";
        long minLeft = (long) Math.ceil((MIN_TRIP_MS - ms) / 60_000.0);
        return "faltam " + oneDec(MIN_TRIP_KM - km) + " km ou " + Math.max(1, minLeft) + " min";
    }

    static String oneDec(double v) { return String.format(Locale.ROOT, "%.1f", Math.max(0, v)).replace('.', ','); }
}
