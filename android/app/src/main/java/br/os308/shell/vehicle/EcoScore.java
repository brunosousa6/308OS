package br.os308.shell.vehicle;

import java.util.Locale;

/**
 * ECO (R2): compara a viagem ATUAL com a PRÓPRIA referência semanal ({@link DailyEconomy.Baseline}); nunca um selo absoluto de
 * eficiência nem "percentual da ECU". {@code delta = (V/R - 1) x 100} em L/100 km (os mesmos estados valem se o usuário exibir km/L).
 * Sem referência válida/comparável, dado curto, defasado ou incompleto: NUNCA ECO+ (nem NORMAL/ALTO). Sem inferir causa de consumo.
 * Lógica pura.
 */
public final class EcoScore {
    public enum State { ECO_PLUS, NORMAL, ALTO_CONSUMO, SEM_REFERENCIA, AGUARDANDO_DADOS, AGUARDANDO_DISTANCIA }

    public static final class Result {
        public final State state;
        /** null fora de ECO_PLUS/NORMAL/ALTO_CONSUMO. */
        public final Double deltaPct;
        /** Texto pt-BR curto, pronto para a folha (sem culpa nem instrução). */
        public final String reason;
        public final Double referenceL100;
        public final TripStats.Confidence confidence;
        /** Idade (ms) do último dado da viagem atual; -1 = desconhecida. */
        public final long displayAgeMs;

        public Result(State state, Double deltaPct, String reason, Double referenceL100, TripStats.Confidence confidence, long displayAgeMs) {
            this.state = state;
            this.deltaPct = deltaPct;
            this.reason = reason == null ? "" : reason;
            this.referenceL100 = referenceL100;
            this.confidence = confidence == null ? TripStats.Confidence.NONE : confidence;
            this.displayAgeMs = displayAgeMs;
        }

        /** Estado com número (comparação feita). */
        public boolean numeric() { return deltaPct != null; }
    }

    private EcoScore() { }

    /**
     * @param cur viagem atual ({@link TripStats#current}); null/indisponível = aguardando dados
     * @param engineMs tempo de motor ligado comprovado da viagem atual (ms)
     * @param coverage cobertura de combustível por distância da viagem atual (0..1); a de tempo vem de {@code cur}
     * @param b referência ({@link DailyEconomy#baseline}); null = sem referência
     */
    public static Result evaluate(TripStats.Current cur, long engineMs, double coverage, DailyEconomy.Baseline b, EcoPolicy p) {
        if (p == null) p = EcoPolicy.DEFAULT;
        if (cur == null || !cur.available) return waiting("Aguardando dados da viagem", cur);
        if (cur.stale) return waiting("Dados da viagem desatualizados", cur);
        if (cur.idleOnly || (cur.km != null && cur.km < p.idleKm)) {
            return new Result(State.AGUARDANDO_DISTANCIA, null, "Parado em marcha lenta: sem distância para comparar", refOf(b), cur.confidence, cur.dataAgeMs);
        }
        double coveredKm = cur.km == null ? 0 : cur.km * (EcoPolicy.finite(coverage) ? Math.max(0, Math.min(1, coverage)) : 0);
        Double v = cur.l100;
        if (v == null || !EcoPolicy.finite(v) || !(v > 0) || cur.confidence == TripStats.Confidence.NONE
                || !(coveredKm >= p.minCurrentKm) || engineMs < p.minCurrentEngineMs
                || !(coverage >= p.minCurrentCoverage) || !(cur.coverageTime >= p.minCurrentCoverage)) {
            return waiting("Aguardando dados da viagem", cur);
        }
        if (b == null || !b.valid || b.l100 == null || !EcoPolicy.finite(b.l100) || !(b.l100 > 0)) {
            String why = b == null || b.reason == null || b.reason.isEmpty() ? "Ainda sem histórico comparável" : b.reason;
            return new Result(State.SEM_REFERENCIA, null, why, null, cur.confidence, cur.dataAgeMs);
        }
        if (b.basis != null && (b.basis != cur.basis || b.calibrated != cur.calibrated)) {
            return new Result(State.SEM_REFERENCIA, null, "Histórico de outra fonte ou calibração: sem comparação", null, cur.confidence, cur.dataAgeMs);
        }
        double delta = (v / b.l100 - 1.0) * 100.0;
        State s = delta <= -p.enterPct ? State.ECO_PLUS : delta > p.enterPct ? State.ALTO_CONSUMO : State.NORMAL;
        return new Result(s, delta, reasonFor(s, delta, p), b.l100, cur.confidence, cur.dataAgeMs);
    }

    /** Texto pt-BR do estado numérico, a partir do delta (o limite exibido acompanha a política). */
    static String reasonFor(State s, double deltaPct, EcoPolicy p) {
        String x = String.format(Locale.ROOT, "%.1f", Math.abs(deltaPct)).replace('.', ',');
        switch (s) {
            case ECO_PLUS: return x + "% abaixo da sua média";
            case ALTO_CONSUMO: return x + "% acima da sua média";
            default: return "Dentro da sua média (±" + (int) Math.round(p.enterPct) + "%)";
        }
    }

    private static Result waiting(String why, TripStats.Current cur) {
        return new Result(State.AGUARDANDO_DADOS, null, why, null, cur == null ? TripStats.Confidence.NONE : cur.confidence,
                cur == null ? -1 : cur.dataAgeMs);
    }

    private static Double refOf(DailyEconomy.Baseline b) { return b != null && b.valid ? b.l100 : null; }

    /**
     * Histerese de exibição (uma instância por tela/folha, thread única): entra em ECO+/ALTO a ±{@code enterPct}, só sai a ±{@code exitPct};
     * a troca exige {@code stableSamples} amostras estáveis consecutivas e no máximo 1 a cada {@code minDisplayIntervalMs}.
     * Estados SEM número (sem referência, aguardando) aparecem NA HORA: perder dado/referência nunca deixa verde/âmbar antigo na tela.
     * O número mostrado só se renova a cada {@code minDisplayIntervalMs}. Relógio monotônico recuando = reinício.
     */
    public static final class Display {
        private final EcoPolicy p;
        private Result shown;
        private long lastShownMs, lastChangeMs;
        private State pending;
        private int pendingCount;

        public Display() { this(EcoPolicy.DEFAULT); }

        public Display(EcoPolicy policy) { this.p = policy == null ? EcoPolicy.DEFAULT : policy; }

        public void reset() { shown = null; pending = null; pendingCount = 0; }

        public Result update(Result raw, long monoMs) {
            if (raw == null) return shown;
            if (shown != null && monoMs < lastShownMs) reset();   // reinício do relógio/da viagem
            if (shown == null || !raw.numeric()) return take(raw, monoMs);
            State target = shown.numeric() ? target(shown.state, raw.deltaPct) : raw.state;
            if (target == shown.state) {
                pending = null;
                pendingCount = 0;
                if (monoMs - lastShownMs >= p.minDisplayIntervalMs) {
                    shown = new Result(shown.state, raw.deltaPct, reasonFor(shown.state, raw.deltaPct, p), raw.referenceL100, raw.confidence, raw.displayAgeMs);
                    lastShownMs = monoMs;
                }
                return shown;
            }
            if (pending == target) pendingCount++; else { pending = target; pendingCount = 1; }
            if (pendingCount >= p.stableSamples && monoMs - lastChangeMs >= p.minDisplayIntervalMs) {
                return take(new Result(target, raw.deltaPct, reasonFor(target, raw.deltaPct, p), raw.referenceL100, raw.confidence, raw.displayAgeMs), monoMs);
            }
            return shown;
        }

        private Result take(Result r, long monoMs) {
            boolean stateChanged = shown == null || shown.state != r.state;
            shown = r;
            lastShownMs = monoMs;
            if (stateChanged) lastChangeMs = monoMs;
            pending = null;
            pendingCount = 0;
            return shown;
        }

        /** Estado alvo com histerese: de ECO+/ALTO só sai ao cruzar exitPct; de NORMAL só entra ao cruzar enterPct. */
        private State target(State cur, double delta) {
            switch (cur) {
                case ECO_PLUS:
                    if (delta <= -p.exitPct) return State.ECO_PLUS;
                    break;
                case ALTO_CONSUMO:
                    if (delta >= p.exitPct) return State.ALTO_CONSUMO;
                    break;
                default:
                    break;
            }
            return delta <= -p.enterPct ? State.ECO_PLUS : delta > p.enterPct ? State.ALTO_CONSUMO : State.NORMAL;
        }
    }
}
