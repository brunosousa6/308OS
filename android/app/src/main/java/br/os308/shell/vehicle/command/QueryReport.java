package br.os308.shell.vehicle.command;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Resultado observável de uma solicitação do trio (só para exibir). Imutável. Não contém dado de viagem nem escreve em nenhum store. */
public final class QueryReport {
    /** Como a chegada se liga ao pedido. */
    public enum RxMatch { NONE, TEMPORAL_ASSOCIATION, AMBIGUOUS }

    private final QueryStatus status;
    private final boolean simulated;
    private final List<String> reasons;
    private final int binderReturns;
    private final long txStartMs, finishedMs;
    private final Map<RaiseTripQuery, RxMatch> matches;
    private final Map<RaiseTripQuery, RxObserver.Arrival> arrivals;

    QueryReport(QueryStatus status, boolean simulated, List<String> reasons, int binderReturns, long txStartMs, long finishedMs,
                Map<RaiseTripQuery, RxMatch> matches, Map<RaiseTripQuery, RxObserver.Arrival> arrivals) {
        this.status = status;
        this.simulated = simulated;
        this.reasons = Collections.unmodifiableList(new ArrayList<>(reasons));
        this.binderReturns = binderReturns;
        this.txStartMs = txStartMs;
        this.finishedMs = finishedMs;
        this.matches = new EnumMap<>(RaiseTripQuery.class);
        this.matches.putAll(matches);
        this.arrivals = new EnumMap<>(RaiseTripQuery.class);
        this.arrivals.putAll(arrivals);
    }

    static QueryReport refused(boolean simulated, List<String> reasons, long now) {
        return new QueryReport(QueryStatus.REFUSED, simulated, reasons, 0, -1, now,
                new EnumMap<RaiseTripQuery, RxMatch>(RaiseTripQuery.class), new EnumMap<RaiseTripQuery, RxObserver.Arrival>(RaiseTripQuery.class));
    }

    public QueryStatus status() { return status; }

    public boolean simulated() { return simulated; }

    /** Motivos concretos (recusa, falha, parada). */
    public List<String> reasons() { return reasons; }

    /** Quantos quadros o Binder aceitou sem exceção (NÃO é entrega). */
    public int binderReturns() { return binderReturns; }

    public long txStartMs() { return txStartMs; }

    public long finishedMs() { return finishedMs; }

    public RxMatch match(RaiseTripQuery q) {
        RxMatch m = matches.get(q);
        return m == null ? RxMatch.NONE : m;
    }

    /** Chegada associada (null se nenhuma). Só reflete o que o caminho de RX existente entregou. */
    public RxObserver.Arrival arrival(RaiseTripQuery q) { return arrivals.get(q); }

    /** Latência aparente (ms) entre o início do TX e a publicação estimada do quadro; -1 se não houve. */
    public long apparentLatencyMs(RaiseTripQuery q) {
        RxObserver.Arrival a = arrivals.get(q);
        return a == null || txStartMs < 0 ? -1 : Math.max(0, a.publishedMs - txStartMs);
    }
}
