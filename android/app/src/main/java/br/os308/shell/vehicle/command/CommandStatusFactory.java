package br.os308.shell.vehicle.command;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;

import br.os308.shell.vehicle.MonoClock;

/**
 * Fábrica/fachada SOMENTE SIMULADA para a tela de status dos comandos (CMD02). Existe para que a UI, que não pode tocar
 * transporte, executor nem guarda, consiga mostrar o catálogo e rodar uma simulação do trio.
 *
 * <p>Garantias estruturais: {@link #simulatedOnly} não recebe nenhum transporte (só fatos e relógio); o único transporte criado aqui é o
 * simulador, que nunca toca Binder, UART nem NWD; nada aqui consulta {@code RealModeGate.tripQueryPermission}; o modo real não é
 * representável nesta classe. O caminho REAL continua exclusivo do executor/transporte já existentes, que ninguém liga ao app.
 *
 * <p>Esta classe NÃO usa o executor de consultas: a guarda de fiação proíbe qualquer chamada ao método de disparo do trio dentro do pacote.
 * A simulação repete, de forma mínima, o mesmo desenho: parada de emergência, maturidade do catálogo, política de taxa/falha e auditoria.
 */
public final class CommandStatusFactory {
    private static final CommandId[] TRIO_IDS = {
        CommandId.RAISE_TRIP_INSTANT_QUERY, CommandId.RAISE_TRIP_A_QUERY, CommandId.RAISE_TRIP_B_QUERY};

    private final VehicleFacts facts;
    private final MonoClock clock;
    private final VehicleCommandCatalog catalog = VehicleCommandCatalog.standard();
    private final SimulatorTransport simulator = new SimulatorTransport();
    private final CommandPolicy policy = CommandPolicy.forRaiseTrio();
    private final EmergencyStop stop = new EmergencyStop();
    private final CommandAudit audit = new CommandAudit();
    private QueryReport last;

    private CommandStatusFactory(VehicleFacts facts, MonoClock clock) {
        this.facts = facts;
        this.clock = clock;
        policy.enableByUser();   // política DESTA instância simulada; a política real (do executor) continua desligada por padrão
    }

    /** Única entrada. Não aceita transporte: a assinatura impede injetar o canal real. */
    public static CommandStatusFactory simulatedOnly(VehicleFacts facts, MonoClock clock) {
        return new CommandStatusFactory(facts, clock);
    }

    /** Sempre "SIMULADO": o modo real não existe nesta fachada. */
    public String modeLabel() { return "SIMULADO"; }

    /** Flag de build do modo real (constante {@code false} neste código). */
    public boolean realBuildFlag() { return RealModeGate.BUILD_ALLOWS_REAL; }

    public VehicleCommandCatalog catalog() { return catalog; }

    public CommandAudit audit() { return audit; }

    public EmergencyStop stop() { return stop; }

    public synchronized QueryReport last() { return last; }

    /** Quantos quadros o simulador registrou (nada foi transmitido). */
    public int simulatedFrameCount() { return simulator.wireLog().size(); }

    /** Pré-condições do comando que BLOQUEARIAM a execução real agora (informativo; desconhecido bloqueia). Vazio não libera nada. */
    public List<CommandPreconditions.Block> blockersIfReal(CommandId id) {
        CommandCapability c = catalog.capability(id);
        if (c == null) return Collections.emptyList();
        return CommandPreconditions.evaluate(c.contract().precondicoes, facts, null);
    }

    /** Simula o trio. Nada sai do processo. Ação manual; sem agendador. */
    public synchronized QueryReport simulateTrio() {
        long now = clock.nowMs();
        List<String> why = new ArrayList<>();
        if (stop.isStopped()) why.add("parada de emergência acionada: " + stop.reason());
        for (CommandId id : TRIO_IDS) {
            CommandCapability c = catalog.capability(id);
            if (!c.canSimulate()) why.add(id + ": maturidade " + c.maturity() + " insuficiente para SIMULADO");
        }
        if (!why.isEmpty()) return refuse(why, now);
        CommandPolicy.Admission ad = policy.tryAdmit(now, TRIO_IDS.length);
        if (!ad.ok()) {
            why.add("política: " + ad.refusal + (ad.retryAfterMs > 0 ? " (tentar em " + (ad.retryAfterMs + 999) / 1000 + " s)" : ""));
            return refuse(why, now);
        }
        int returned = 0;
        for (CommandId id : TRIO_IDS) {
            CommandTransport.SendResult r = simulator.send(id.raiseQuery());
            audit.record(now, System.currentTimeMillis(), catalog.capability(id).contract(),
                    r.binderReturned ? "SIMULATED_SEND" : "SIM_FAILED", r.detail);
            if (!r.binderReturned) {
                why.add(id + ": " + r.detail);
                policy.complete(clock.nowMs(), false);
                return last = report(QueryStatus.TX_FAILED, why, returned, now);
            }
            returned++;
        }
        policy.complete(clock.nowMs(), true);
        return last = report(QueryStatus.SIMULATED, why, returned, now);
    }

    private QueryReport refuse(List<String> why, long now) {
        for (CommandId id : TRIO_IDS) audit.record(now, System.currentTimeMillis(), catalog.capability(id).contract(), "REFUSED", String.valueOf(why));
        return last = QueryReport.refused(true, why, now);
    }

    private QueryReport report(QueryStatus s, List<String> why, int returned, long t0) {
        return new QueryReport(s, true, why, returned, t0, clock.nowMs(),
                new EnumMap<RaiseTripQuery, QueryReport.RxMatch>(RaiseTripQuery.class),
                new EnumMap<RaiseTripQuery, RxObserver.Arrival>(RaiseTripQuery.class));
    }
}
