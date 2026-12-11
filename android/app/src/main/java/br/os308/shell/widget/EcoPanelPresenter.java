package br.os308.shell.widget;

import java.util.Locale;

import br.os308.shell.vehicle.EcoScore;
import br.os308.shell.vehicle.EcoWeekly;
import br.os308.shell.vehicle.MyTrip;
import br.os308.shell.vehicle.TripStats;

/**
 * Painel ECO da Home Cockpit V2: transforma {@link EcoScore.Result} (já com a histerese do {@code EcoScore.Display}) e a viagem atual
 * em texto + forma da folha + tom. SEM matemática própria: o estado e o delta vêm do EcoScore; aqui só se decide COMO mostrar.
 * Regras (R2): estado + texto + número + origem (a cor nunca é o único canal: a forma da folha também muda); confiança BAIXA nunca fica
 * verde nem de alerta (tom neutro + "estimado, sem calibração"); sem referência / aguardando = sem número e sem cor de estado;
 * dado simulado leva o selo SIMULADO. Marcha lenta = "aguardando distância" (L/h e litros ficam na faixa DESDE A PARTIDA). Função pura (JVM).
 */
public final class EcoPanelPresenter {
    /** NEUTRAL = sem referência (folha tracejada); WAITING = aguardando viagem/distância (folha suave, sem número). Os nomes casam com {@link EcoLeafView.Mode}. */
    public enum Shape { FULL, HALF, ALERT, NEUTRAL, WAITING }
    public enum Tone { GOOD, NORMAL, WARN, NEUTRAL }

    public static final String NONE = "—";

    private EcoPanelPresenter() {}

    public static final class Model {
        public final Shape shape;
        public final Tone tone;
        public final String state, number, reason, origin, description;

        Model(Shape shape, Tone tone, String state, String number, String reason, String origin) {
            this.shape = shape;
            this.tone = tone;
            this.state = state;
            this.number = number;
            this.reason = reason;
            this.origin = origin;
            this.description = "ECO: " + state + (NONE.equals(number) ? "" : ", " + number) + ". " + reason;
        }
    }

    /** @param r resultado exibido (nunca null; null vira aguardando) @param cur viagem atual (origem/calibração) @param simulated dado simulado */
    public static Model of(EcoScore.Result r, TripStats.Current cur, boolean simulated) {
        String sim = simulated ? "SIMULADO · " : "";
        if (r == null) return new Model(Shape.NEUTRAL, Tone.NEUTRAL, "AGUARDANDO DADOS", NONE, "Aguardando dados da viagem", sim + "sem comparação");
        boolean low = r.confidence == TripStats.Confidence.LOW;
        switch (r.state) {
            case ECO_PLUS:
                return numeric(Shape.FULL, low ? Tone.NEUTRAL : Tone.GOOD, "ECO+", r, cur, sim, low);
            case NORMAL:
                return numeric(Shape.HALF, low ? Tone.NEUTRAL : Tone.NORMAL, "NORMAL", r, cur, sim, low);
            case ALTO_CONSUMO:
                return numeric(Shape.ALERT, low ? Tone.NEUTRAL : Tone.WARN, "ALTO CONSUMO", r, cur, sim, low);
            case SEM_REFERENCIA:
                return new Model(Shape.NEUTRAL, Tone.NEUTRAL, "SEM REFERÊNCIA", NONE, r.reason, sim + "sem comparação · precisa de histórico semanal");
            case AGUARDANDO_DISTANCIA:
                return new Model(Shape.NEUTRAL, Tone.NEUTRAL, "AGUARDANDO DISTÂNCIA", NONE, r.reason, sim + "sem km para comparar");
            default:
                return new Model(Shape.NEUTRAL, Tone.NEUTRAL, "AGUARDANDO DADOS", NONE, r.reason, sim + "sem comparação");
        }
    }

    /**
     * ECO ROM09 (EcoWeekly, km/L, referência = a da tela de 7 dias). Origem: {@code base: 7 dias completos (N dias)}; confiança BAIXA
     * nunca fica verde nem de alerta; simulado leva o selo SIMULADO e nunca tem número.
     */
    public static Model ofWeekly(EcoWeekly.Result r, TripStats.Current cur, boolean simulated) {
        String sim = simulated ? "SIMULADO · " : "";
        if (r == null) return new Model(Shape.WAITING, Tone.NEUTRAL, "AGUARDANDO VIAGEM", NONE, "Aguardando dados da viagem", sim + "sem comparação");
        String base = "base: 7 dias completos (" + r.refDays + (r.refDays == 1 ? " dia)" : " dias)");
        switch (r.state) {
            case SEM_HISTORICO:
                return new Model(Shape.NEUTRAL, Tone.NEUTRAL, "SEM HISTÓRICO", NONE, historyText(r), sim + base);
            case AGUARDANDO_VIAGEM:
                return new Model(Shape.WAITING, Tone.NEUTRAL, "AGUARDANDO VIAGEM", NONE, waitingText(r), sim + base);
            default:
                break;
        }
        boolean low = cur != null && cur.confidence == TripStats.Confidence.LOW;
        String pct = Math.round(Math.abs(r.deltaPct)) + "% ";
        String origin = sim + base + (low ? " · estimado" : "");
        switch (r.state) {
            case MELHOR:
                return new Model(Shape.FULL, low ? Tone.NEUTRAL : Tone.GOOD, "MELHOR", delta(r.deltaPct), pct + "melhor que sua média semanal", origin);
            case PIOR:
                return new Model(Shape.ALERT, low ? Tone.NEUTRAL : Tone.WARN, "PIOR", delta(r.deltaPct), pct + "pior que sua média semanal", origin);
            default:
                return new Model(Shape.HALF, low ? Tone.NEUTRAL : Tone.NORMAL, "NA REFERÊNCIA", delta(r.deltaPct),
                        "na sua média semanal (±" + (int) EcoWeekly.BAND_PCT + "%)", origin);
        }
    }

    /** Referência insuficiente: "Faltam X dias ou Y km válidos" (só o que realmente falta); mundos diferentes = texto próprio. */
    static String historyText(EcoWeekly.Result r) {
        if (r.worldMismatch) return "Simulado: sem comparação com o histórico real";
        int d = r.refMissingDays;
        long km = (long) Math.ceil(r.refMissingKm - 1e-9);
        if (d <= 0 && km <= 0) return "Sem histórico válido";
        return "Faltam " + d + (d == 1 ? " dia" : " dias") + " ou " + km + " km válidos";
    }

    /** Viagem atual insuficiente: "Mais X km para avaliar"; parado com motor ligado: "Consumo parado: X L/h" (nunca PIOR). */
    static String waitingText(EcoWeekly.Result r) {
        if (r.idle) return r.idleLph == null ? "Parado com motor ligado" : "Consumo parado: " + dec(r.idleLph) + " L/h";
        if (r.tripMissingKm > 0) return "Mais " + dec(r.tripMissingKm) + " km para avaliar";
        return r.missing.isEmpty() ? "Aguardando dados da viagem" : capital(r.missing);
    }

    private static String capital(String t) { return Character.toUpperCase(t.charAt(0)) + t.substring(1); }

    private static Model numeric(Shape shape, Tone tone, String state, EcoScore.Result r, TripStats.Current cur, String sim, boolean low) {
        String origin = sim + "vs. sua média de 7 dias" + (r.referenceL100 == null ? "" : " (" + dec(r.referenceL100) + " L/100 km)");
        if (low) {
            boolean est = cur != null && (cur.basis == MyTrip.FuelBasis.ESTIMATED || cur.basis == MyTrip.FuelBasis.MIXED) && !cur.calibrated;
            origin += " · " + (est ? "estimado, sem calibração" : "confiança baixa");
        } else if (cur != null) {
            origin += " · " + SinceStartPresenter.source(cur);
        }
        return new Model(shape, tone, state, delta(r.deltaPct), r.reason, origin);
    }

    /** "−7,2%" / "+12,4%" (uma casa, vírgula, sinal explícito); null/NaN = "—". */
    public static String delta(Double d) {
        if (d == null || d.isNaN() || d.isInfinite()) return NONE;
        String x = String.format(Locale.ROOT, "%.1f", Math.abs(d)).replace('.', ',');
        return (d < 0 && !"0,0".equals(x) ? "−" : "+") + x + "%";
    }

    private static String dec(double v) { return String.format(Locale.ROOT, "%.1f", v).replace('.', ','); }
}
