package br.os308.shell.widget;

import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.MyTrip;
import br.os308.shell.vehicle.TripStats;

/**
 * UI01: texto do bloco "DESDE A PARTIDA" (Home do Cockpit V2) a partir de {@link TripStats.Current}. Função pura (JVM).
 * Regras de honestidade: sem dado = "—" (nunca 0 falso); custo "—" sem preço (viagem nova não tem preço padrão); custo sempre "~"
 * (estimativa) e "(parcial)" quando só parte dos litros tem preço; a etiqueta diz o que o número é (Estimado/OEM), nunca "medido" para
 * estimativa. Não é Trip A/B do computador original (esse acumula por dias): o rótulo do bloco é da viagem atual.
 */
public final class SinceStartPresenter {
    public static final String TITLE = "DESDE A PARTIDA";
    public static final String NONE = "—";

    private SinceStartPresenter() {}

    /** Linhas prontas para a tela (todas as strings não nulas). */
    public static final class Model {
        public final boolean available, stale, estimated, idle;
        public final String avgLabel, avg, avgUnit, distance, liters, cost, time, source, fresh, footer;

        Model(boolean available, boolean stale, boolean estimated, boolean idle, String avgLabel, String avg, String avgUnit, String distance,
              String liters, String cost, String time, String source, String fresh, String footer) {
            this.available = available;
            this.idle = idle;
            this.liters = liters;
            this.stale = stale;
            this.estimated = estimated;
            this.avgLabel = avgLabel;
            this.avg = avg;
            this.avgUnit = avgUnit;
            this.distance = distance;
            this.cost = cost;
            this.time = time;
            this.source = source;
            this.fresh = fresh;
            this.footer = footer;
        }
    }

    public static String unitLabel(boolean l100) { return l100 ? "L/100 km" : "km/L"; }

    public static Model of(TripStats.Current c, boolean l100) {
        if (c == null || !c.available) {
            return new Model(false, false, false, false, "Média", NONE, unitLabel(l100), NONE, NONE, NONE, NONE, "Sem viagem", "", "Aguardando partida (viagem em andamento)");
        }
        String avg = NONE;
        // marcha lenta (sem distância): km/L não se aplica; mostra L/h explícito (nunca "—" mudo nem número inventado)
        Double v = c.idleOnly ? c.litersPerHour : l100 ? c.l100 : c.kmPerL;
        if (v != null && !v.isNaN() && !v.isInfinite() && v > 0) avg = BoardModel.formatDec(v, 1);
        String liters = c.liters == null || c.liters.isNaN() || c.liters.isInfinite() ? NONE : BoardModel.formatDec(c.liters, c.liters < 10 ? 2 : 1) + " L";
        String distance = c.km == null ? NONE : BoardModel.formatDec(c.km, 1) + " km";
        String cost = c.costBrl != null ? "~R$ " + BoardModel.formatDec(c.costBrl, 2)
                : c.costCoveredBrl != null ? "~R$ " + BoardModel.formatDec(c.costCoveredBrl, 2) + " (parcial)" : NONE;
        String time = c.durationMs <= 0 ? NONE : clock(c.durationMs);
        boolean est = c.basis == MyTrip.FuelBasis.ESTIMATED || c.basis == MyTrip.FuelBasis.MIXED;
        return new Model(true, c.stale, est, c.idleOnly, c.idleOnly ? "Só marcha lenta" : "Média", avg, c.idleOnly ? "L/h" : unitLabel(l100), distance, liters, cost, time,
                source(c), fresh(c.dataAgeMs, c.stale), footer(c));
    }

    /** "hh:mm" (spec: 00:32); horas podem passar de 99 sem cortar. */
    public static String clock(long ms) {
        long m = Math.max(ms, 0L) / 60000L;
        return (m / 60 < 10 ? "0" : "") + (m / 60) + ":" + (m % 60 < 10 ? "0" : "") + (m % 60);
    }

    /** Etiqueta da origem dos litros. ESTIMATED = vazão de ar do OBD (MyTrip.FuelBasis); MEASURED = deltas do computador original. */
    static String source(TripStats.Current c) {
        switch (c.basis) {
            case ESTIMATED: return "Estimado (OBD)";
            case MEASURED: return "OEM (medido)";
            case MIXED: return "Estimado (OBD) + OEM";
            default: return "Sem dado de combustível";
        }
    }

    /** Frescor do dado: desconhecido e vencido são explícitos (o chamador passa -1 quando não há leitura). */
    static String fresh(long ageMs, boolean stale) {
        if (ageMs < 0) return "sem leitura recente";
        long s = ageMs / 1000;
        if (!stale && s < 5) return "agora";   // degraus de 5 s: o texto não muda a cada tick (sem redraw de 1 Hz)
        String t = s < 60 ? (s / 5 * 5) + " s" : s < 3600 ? (s / 60) + " min" : (s / 3600) + " h";
        return stale ? "desatualizado há " + t : "há " + t;
    }

    static String footer(TripStats.Current c) {
        String price = c.pricePerL == null ? "Sem preço (defina em Ajustes)"
                : "R$ " + BoardModel.formatDec(c.pricePerL, 2) + "/L" + ("usuario".equals(c.priceSrc) ? " · informado" : "abastecimento".equals(c.priceSrc) ? " · último abastecimento"
                : "misto".equals(c.priceSrc) ? " · variou na viagem" : "");
        boolean est = c.basis == MyTrip.FuelBasis.ESTIMATED || c.basis == MyTrip.FuelBasis.MIXED;
        return est && !c.calibrated ? price + " · precisão não validada" : price;
    }
}
