package br.os308.shell.widget;

import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.RaiseConfidence;
import br.os308.shell.vehicle.RaiseTrip;

/**
 * Rótulos do computador de bordo ORIGINAL (Raise) com estado (ao vivo / restaurado há X / vencido há X) e grau
 * (confirmado / provável / não verificado). Só texto: sem Android, testável na JVM. Dado antigo nunca aparece como atual:
 * o rótulo sempre diz a idade e o estado; "provável" e "não verificado" são marcados de forma discreta.
 */
public final class RaiseNote {
    private RaiseNote() { }

    /** " • provável" / " • não verificado" / "" (confirmado não precisa de ressalva). */
    public static String gradeSuffix(RaiseConfidence.Grade g) {
        if (g == RaiseConfidence.Grade.PROBABLE) return " • provável";
        if (g == RaiseConfidence.Grade.UNVERIFIED) return " • não verificado";
        return "";
    }

    /** "ao vivo" / "restaurado há 12 min" / "vencido há 3 min" / "sem dado". */
    public static String stateText(RaiseTrip.Item it) {
        if (it.state == BoardModel.State.MISSING) return "sem dado";
        if (it.state == BoardModel.State.LIVE) return "ao vivo";
        return (it.freshness == RaiseTrip.Freshness.RESTORED ? "restaurado há " : "vencido há ") + BoardModel.ageText(it.ageMs);
    }

    /** O item Raise que sustenta a métrica (null = a métrica não vem do Raise). */
    public static RaiseTrip.Item item(RaiseTrip rt, BoardModel.Metric m) {
        if (rt == null) return null;
        switch (m) {
            case INST: return rt.inst;
            case AVG: return rt.aAvg;
            case RANGE: return rt.range;
            case TRIP: return rt.aKm;
            default: return null;
        }
    }

    /** Rótulo de origem do cartão: o do {@link BoardModel.Reading#label()} e, se a leitura veio do Raise, estado + grau. */
    public static String label(BoardModel.Reading r, RaiseTrip rt) {
        if (r.origin != BoardModel.Origin.RAISE || r.state == BoardModel.State.MISSING) return r.label();
        RaiseTrip.Item it = item(rt, r.metric);
        if (it == null) return r.label();
        return r.originText() + " • " + stateText(it) + gradeSuffix(it.grade);
    }

    /** Linha de rodapé de um item Raise (tela de histórico): {@link RaiseTrip.Item#label()} + grau. */
    public static String itemLabel(RaiseTrip.Item it) {
        String base = it.label();
        return it.state == BoardModel.State.MISSING ? base : base + gradeSuffix(it.grade);
    }

    /** Valor numérico antigo (vencido/restaurado) recebe marca explícita para nunca parecer atual. */
    public static boolean isOld(RaiseTrip.Item it) {
        return it.value != null && it.state != BoardModel.State.LIVE;
    }
}
