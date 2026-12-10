package br.os308.shell.vehicle.command;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.vehicle.NwdTripFrame;

/**
 * Único ponto que decide e dispara as consultas Raise (trio). Só existe {@link #requestTrio()} (sem argumento): nenhuma operação aceita
 * byte, texto ou número do chamador, e as ideias do catálogo (sem payload) não têm caminho de execução.
 *
 * <p>Modo REAL = desligado por padrão: exige {@link RealModeGate#BUILD_ALLOWS_REAL} E permissão local explícita E maturidade
 * {@link CommandMaturity#REAL_MINIMUM} nos 3 comandos E todas as pré-condições. Sem isso, a execução é SIMULADA (SimulatorTransport) e nada
 * sai. Sem polling automático: a solicitação é manual e {@link #poll()} só avalia a janela quando o chamador pede.
 *
 * <p>RX: o executor NUNCA grava dado. Só lê, pelo {@link RxObserver}, o que o caminho existente (log da NWD -> NwdTripStore) entregou,
 * com chegada dentro de [t0, t0+1 s]. Sem RX observável a consulta termina SEM dado.
 */
public final class VehicleCommandExecutor {
    public enum Mode { SIMULATED, REAL }

    private static final RaiseTripQuery[] TRIO = RaiseTripQuery.trio();

    private final VehicleFacts facts;
    private final RxObserver rx;
    private final CommandTransport simulator, real;
    private final RealModeGate.LocalPermission permission;
    private final EmergencyStop stop;
    private final CommandAudit audit;
    private final VehicleCommandCatalog catalog;
    private final boolean buildAllowsReal;
    private final MonoClock wall;
    private final CommandPolicy simPolicy = CommandPolicy.forRaiseTrio(), realPolicy = CommandPolicy.forRaiseTrio();

    // operação pendente (guardado por this)
    private boolean pending, pendingSimulated;
    private long t0;
    private int binderReturns;
    private QueryReport last;

    /** @param real transporte real (null = nenhum). O modo real continua fechado enquanto a flag de build for false. */
    public VehicleCommandExecutor(VehicleFacts facts, RxObserver rx, CommandTransport real, RealModeGate.LocalPermission permission,
                                  EmergencyStop stop, CommandAudit audit) {
        this(facts, rx, new SimulatorTransport(), real, permission, stop, audit, VehicleCommandCatalog.standard(),
                RealModeGate.BUILD_ALLOWS_REAL, null);
    }

    VehicleCommandExecutor(VehicleFacts facts, RxObserver rx, CommandTransport simulator, CommandTransport real,
                           RealModeGate.LocalPermission permission, EmergencyStop stop, CommandAudit audit,
                           VehicleCommandCatalog catalog, boolean buildAllowsReal, MonoClock wall) {
        this.facts = facts;
        this.rx = rx;
        this.simulator = simulator;
        this.real = real;
        this.permission = permission == null ? RealModeGate.DENIED : permission;
        this.stop = stop == null ? new EmergencyStop() : stop;
        this.audit = audit == null ? new CommandAudit() : audit;
        this.catalog = catalog;
        this.buildAllowsReal = buildAllowsReal;
        this.wall = wall != null ? wall : new MonoClock() {
            @Override public long nowMs() { return System.currentTimeMillis(); }
        };
        if (real != null) real.arm(false);
    }

    /** REAL só com flag de build + permissão local + transporte real; caso contrário SIMULATED. */
    public Mode mode() { return real != null && RealModeGate.open(buildAllowsReal, permission) ? Mode.REAL : Mode.SIMULATED; }

    public CommandPolicy policy() { return mode() == Mode.REAL ? realPolicy : simPolicy; }

    /** Kill switch local: desliga as políticas dos DOIS modos (trocar de modo não o contorna). */
    public void killSwitch() {
        simPolicy.killSwitch();
        realPolicy.killSwitch();
    }

    public CommandAudit audit() { return audit; }

    public synchronized QueryReport last() { return last; }

    private void log(CommandId id, String ev, String detail) {
        audit.record(rx.nowMs(), wall.nowMs(), catalog.capability(id).contract(), ev, detail);
    }

    private static CommandId idOf(RaiseTripQuery q) {
        switch (q) {
            case TRIP_INSTANT: return CommandId.RAISE_TRIP_INSTANT_QUERY;
            case TRIP_A: return CommandId.RAISE_TRIP_A_QUERY;
            default: return CommandId.RAISE_TRIP_B_QUERY;
        }
    }

    private synchronized QueryReport refuse(boolean sim, List<String> why, long now) {
        last = QueryReport.refused(sim, why, now);
        for (RaiseTripQuery q : TRIO) log(idOf(q), "REFUSED", String.valueOf(why));
        return last;
    }

    /**
     * Pede o trio 0x33/0x34/0x35 (ação MANUAL do usuário). Chamar fora da thread de UI (Binder). Nunca lança. O retorno é um
     * estado, nunca "sucesso" pelo retorno do Binder.
     */
    public synchronized QueryReport requestTrio() {
        long now = rx.nowMs();
        Mode mode = mode();
        boolean sim = mode == Mode.SIMULATED;
        List<String> why = new ArrayList<>();
        if (stop.isStopped()) why.add("parada de emergência acionada: " + stop.reason());
        if (pending) why.add("consulta já em andamento");
        for (RaiseTripQuery q : TRIO) {
            CommandCapability c = catalog.capability(idOf(q));
            if (sim ? !c.canSimulate() : !c.canRunReal()) {
                why.add(idOf(q) + ": maturidade " + c.maturity() + " insuficiente para " + mode);
            }
        }
        CommandTransport tx = sim ? simulator : real;
        if (!sim) {
            for (CommandPreconditions.Block b : CommandPreconditions.evaluate(
                    catalog.capability(CommandId.RAISE_TRIP_INSTANT_QUERY).contract().precondicoes, facts, rx)) {
                why.add(b.toString());
            }
            if (!tx.connected()) why.add("BINDER_CONNECTED: transporte sem canal vivo");
        }
        if (!why.isEmpty()) return refuse(sim, why, now);

        CommandPolicy policy = policy();
        CommandPolicy.Admission ad = policy.tryAdmit(now, TRIO.length);
        if (!ad.ok()) {
            why.add("política: " + ad.refusal + (ad.retryAfterMs > 0 ? " (tentar em " + (ad.retryAfterMs + 999) / 1000 + " s)" : ""));
            return refuse(sim, why, now);
        }
        t0 = now;
        pending = true;
        pendingSimulated = sim;
        binderReturns = 0;
        if (!sim) tx.arm(true);
        try {
            for (RaiseTripQuery q : TRIO) {
                CommandTransport.SendResult r = tx.send(q);
                log(idOf(q), r.binderReturned ? "TX_BINDER_RETURNED" : "TX_FAILED", r.detail);
                if (!r.binderReturned) {
                    why.add(q + ": " + r.detail);
                    return finish(QueryStatus.TX_FAILED, sim, why, null, null, false, true);
                }
                binderReturns++;
            }
        } finally {
            if (!sim) tx.arm(false);
        }
        if (sim) return finish(QueryStatus.SIMULATED, true, why, null, null, true, false);
        last = report(QueryStatus.AWAITING_RX, false, why, null, null, now);
        return last;
    }

    /** Avalia a janela de resposta. Idempotente; devolve o último relatório se não há nada pendente. */
    public synchronized QueryReport poll() {
        if (!pending) return last;
        long now = rx.nowMs();
        List<String> why = new ArrayList<>();
        if (stop.isStopped()) {
            why.add("parada de emergência: " + stop.reason());
            return finish(QueryStatus.ABORTED, false, why, null, null, false, false);
        }
        if (!real.connected()) {
            why.add("serviço da NWD morreu/desconectou durante a janela");
            return finish(QueryStatus.ABORTED, false, why, null, null, false, false);
        }
        Map<RaiseTripQuery, QueryReport.RxMatch> m = new EnumMap<>(RaiseTripQuery.class);
        Map<RaiseTripQuery, RxObserver.Arrival> a = new EnumMap<>(RaiseTripQuery.class);
        collect(m, a);
        boolean all = m.size() == TRIO.length;
        if (!all && now < t0 + CommandPolicy.TIMEOUT_MS) {
            last = report(QueryStatus.AWAITING_RX, false, why, m, a, now);
            return last;
        }
        String blocker = rx.health() == null ? "saúde do RX indisponível" : rx.health().blocker();
        boolean real33or35 = m.get(RaiseTripQuery.TRIP_INSTANT) != null || m.get(RaiseTripQuery.TRIP_B) != null;
        if (real33or35) return finish(QueryStatus.ANSWERED, false, why, m, a, true, false);
        if (blocker != null) {
            why.add("RX não observável: " + blocker);
            return finish(QueryStatus.SEM_RX_OBSERVAVEL, false, why, m, a, false, true);
        }
        if (!m.isEmpty()) {
            why.add("apenas 0x34 na janela (pode ser espontâneo)");
            return finish(QueryStatus.ANSWERED_AMBIGUOUS_ONLY, false, why, m, a, false, true);
        }
        why.add("nenhum quadro válido em " + CommandPolicy.TIMEOUT_MS + " ms");
        return finish(QueryStatus.NO_RESPONSE, false, why, m, a, false, true);
    }

    private void collect(Map<RaiseTripQuery, QueryReport.RxMatch> m, Map<RaiseTripQuery, RxObserver.Arrival> a) {
        for (RaiseTripQuery q : TRIO) {
            RxObserver.Arrival x = rx.latest(q);
            if (x == null || x.simulated || x.restored) continue;
            if (x.readMs < t0 || x.publishedMs < t0 || x.publishedMs > t0 + CommandPolicy.TIMEOUT_MS) continue;
            NwdTripFrame f = NwdTripFrame.parse(x.hex);
            if (f == null || !f.fd || !f.checksumOk || f.type != q.type()) continue;
            m.put(q, q == RaiseTripQuery.TRIP_A ? QueryReport.RxMatch.AMBIGUOUS : QueryReport.RxMatch.TEMPORAL_ASSOCIATION);
            a.put(q, x);
        }
    }

    private QueryReport report(QueryStatus s, boolean sim, List<String> why, Map<RaiseTripQuery, QueryReport.RxMatch> m,
                               Map<RaiseTripQuery, RxObserver.Arrival> a, long fin) {
        return new QueryReport(s, sim, why, binderReturns, t0,
                fin, m == null ? new EnumMap<RaiseTripQuery, QueryReport.RxMatch>(RaiseTripQuery.class) : m,
                a == null ? new EnumMap<RaiseTripQuery, RxObserver.Arrival>(RaiseTripQuery.class) : a);
    }

    /** Fecha a operação: avisa a política (falha só se {@code countFailure}; sucesso só se {@code success}) e audita. */
    private QueryReport finish(QueryStatus s, boolean sim, List<String> why, Map<RaiseTripQuery, QueryReport.RxMatch> m,
                               Map<RaiseTripQuery, RxObserver.Arrival> a, boolean success, boolean countFailure) {
        long now = rx.nowMs();
        CommandPolicy p = pendingSimulated ? simPolicy : realPolicy;
        if (success) p.complete(now, true);
        else if (countFailure) p.complete(now, false);
        else p.abort();
        pending = false;
        last = report(s, sim, why, m, a, now);
        for (RaiseTripQuery q : TRIO) log(idOf(q), s.name(), String.valueOf(why));
        return last;
    }
}
