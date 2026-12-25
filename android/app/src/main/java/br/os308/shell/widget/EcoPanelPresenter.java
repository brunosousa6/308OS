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
        /**
         * Texto curto da Home V3 (tabela 2.3): "8,4% melhor", "Na sua média", "6,2% pior", "Formando sua média", "Aguardando 2 km" ou o motivo
         * real. A cor nunca substitui este texto. Segue o estado EXIBIDO (depois da histerese), nunca o delta cru.
         */
        public final String headline;
        /**
         * Chave quantizada do valor apresentado (|delta| em degraus de {@link #VALUE_STEP_PCT} pontos; 0 sem número). A folha só faz o pulso
         * de valor quando ela muda: oscilações de décimos não animam.
         */
        public final int valueKey;

        Model(Shape shape, Tone tone, String state, String number, String reason, String origin) {
            this(shape, tone, state, number, reason, origin, reason, 0, legacyDescription(state, number, reason));
        }

        Model(Shape shape, Tone tone, String state, String number, String reason, String origin, String headline, int valueKey) {
            this(shape, tone, state, number, reason, origin, headline, valueKey,
                    "ECO: " + headline + (origin == null || origin.length() == 0 ? "" : ". " + origin));
        }

        Model(Shape shape, Tone tone, String state, String number, String reason, String origin, String headline, int valueKey, String description) {
            this.shape = shape;
            this.tone = tone;
            this.state = state;
            this.number = number;
            this.reason = reason;
            this.origin = origin;
            this.headline = headline;
            this.valueKey = valueKey;
            this.description = description;
        }
    }

    static String legacyDescription(String state, String number, String reason) {
        return "ECO: " + state + (NONE.equals(number) ? "" : ", " + number) + ". " + reason;
    }

    /** Degrau (pontos percentuais de |delta|) da chave de valor que dispara o pulso da folha. */
    public static final double VALUE_STEP_PCT = 2.0;

    static int valueKey(Double delta) {
        return delta == null || delta.isNaN() || delta.isInfinite() ? 0 : 1 + (int) Math.floor(Math.abs(delta) / VALUE_STEP_PCT);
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
                return new Model(Shape.NEUTRAL, Tone.NEUTRAL, "SEM REFERÊNCIA", NONE, r.reason, sim + "sem comparação · precisa de histórico semanal",
                        "Formando sua média", 0, legacyDescription("SEM REFERÊNCIA", NONE, r.reason));
            case AGUARDANDO_DISTANCIA:
                return new Model(Shape.NEUTRAL, Tone.NEUTRAL, "AGUARDANDO DISTÂNCIA", NONE, r.reason, sim + "sem km para comparar",
                        "Aguardando distância", 0, legacyDescription("AGUARDANDO DISTÂNCIA", NONE, r.reason));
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
        if (r == null) return new Model(Shape.WAITING, Tone.NEUTRAL, "AGUARDANDO VIAGEM", NONE, "Aguardando dados da viagem", sim + "sem comparação",
                "Aguardando dados da viagem", 0);
        String base = r.refDays == 0 ? "compara com seus últimos 7 dias" : "base: 7 dias completos (" + r.refDays + (r.refDays == 1 ? " dia)" : " dias)");
        switch (r.state) {
            case SEM_HISTORICO:
                // mundos diferentes (real x simulado): não é "formando a média", é "sem comparação"
                return new Model(Shape.NEUTRAL, Tone.NEUTRAL, "SEM HISTÓRICO", NONE, historyText(r), sim + base,
                        r.worldMismatch ? "Sem comparação" : "Formando sua média", 0);
            case AGUARDANDO_VIAGEM:
                return new Model(Shape.WAITING, Tone.NEUTRAL, "AGUARDANDO VIAGEM", NONE, waitingText(r), sim + base, waitingHeadline(r), 0);
            default:
                break;
        }
        boolean partial = comparable(cur);
        boolean low = cur != null && cur.confidence == TripStats.Confidence.LOW && !partial;
        String pct = Math.round(Math.abs(r.deltaPct)) + "% ";
        // dado vencido: o estado e o número NÃO somem (nada de zero inventado), só a origem avisa que é o último dado conhecido
        String origin = sim + base + (low ? " · estimado" : partial ? " · parcial" : "") + (cur != null && cur.stale ? " · último dado (vencido)" : "");
        int key = valueKey(r.deltaPct);
        String mag = dec(Math.abs(r.deltaPct));
        switch (r.state) {
            case MELHOR:
                return new Model(Shape.FULL, low ? Tone.NEUTRAL : Tone.GOOD, "MELHOR", delta(r.deltaPct), pct + "melhor que sua média semanal", origin,
                        mag + "% melhor", key);
            case PIOR:
                return new Model(Shape.ALERT, low ? Tone.NEUTRAL : Tone.WARN, "PIOR", delta(r.deltaPct), pct + "pior que sua média semanal", origin,
                        mag + "% pior", key);
            default:
                return new Model(Shape.HALF, low ? Tone.NEUTRAL : Tone.NORMAL, "NA REFERÊNCIA", delta(r.deltaPct),
                        "na sua média semanal (±" + (int) EcoWeekly.BAND_PCT + "%)", origin, "Na sua média", 0);
        }
    }

    /**
     * Viagem com lacuna de combustível, mas de fonte confiável (medida ou calibrada) e com a MESMA cobertura mínima que a média semanal
     * exige: compara igual com igual, então a folha ganha cor (a origem diz "parcial"). Antes, 4 s sem OBD a deixavam cinza até o fim.
     */
    static boolean comparable(TripStats.Current c) {
        double min = br.os308.shell.vehicle.EcoPolicy.DEFAULT.minCoverage;
        return c != null && c.confidence == TripStats.Confidence.LOW && (c.calibrated || c.basis == MyTrip.FuelBasis.MEASURED)
                && c.coverageTime >= min && c.coverageDistance >= min;
    }

    /** "Aguardando 2 km" (falta de km), "Parado com motor ligado" / "Consumo parado: X L/h" (marcha lenta) ou o motivo real. */
    static String waitingHeadline(EcoWeekly.Result r) {
        if (r.idle) return waitingText(r);
        if (r.tripMissingKm > 0) return "Aguardando " + kmUp(r.tripMissingKm) + " km";
        return waitingText(r);
    }

    /** Km que faltam, arredondado PARA CIMA em 0,1 (nunca "0 km" com falta), sem ",0" final: 2 -> "2", 1,2 -> "1,2". */
    static String kmUp(double km) {
        double v = Math.ceil(km * 10.0 - 1e-9) / 10.0;
        String t = dec(v);
        return t.endsWith(",0") ? t.substring(0, t.length() - 2) : t;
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
        String head = r.deltaPct == null || r.deltaPct.isNaN() ? r.reason
                : shape == Shape.HALF ? "Na sua média"
                : dec(Math.abs(r.deltaPct)) + (shape == Shape.FULL ? "% melhor" : "% pior");
        return new Model(shape, tone, state, delta(r.deltaPct), r.reason, origin, head, valueKey(r.deltaPct), legacyDescription(state, delta(r.deltaPct), r.reason));
    }

    /** "−7,2%" / "+12,4%" (uma casa, vírgula, sinal explícito); null/NaN = "—". */
    public static String delta(Double d) {
        if (d == null || d.isNaN() || d.isInfinite()) return NONE;
        String x = String.format(Locale.ROOT, "%.1f", Math.abs(d)).replace('.', ',');
        return (d < 0 && !"0,0".equals(x) ? "−" : "+") + x + "%";
    }

    private static String dec(double v) { return String.format(Locale.ROOT, "%.1f", v).replace('.', ','); }
}
