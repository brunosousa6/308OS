package br.os308.shell.widget;

import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.HeroProvenance;
import br.os308.shell.vehicle.MyTrip;
import br.os308.shell.vehicle.RaiseTrip;

/**
 * Apresentação ÚNICA de viagem (UI-01): funções puras (sem android.*) que produzem textos e marcas. Home, Bordo, Histórico e a
 * coluna do Android Auto chamam isto; o mesmo {@link MyTrip} / {@link BoardModel.Reading} rende o mesmo texto em todas as telas.
 *
 * Dois escopos, nunca trocados um pelo outro:
 * - COMPUTADOR DE BORDO (Trip A/B do Raise, velocidade, instantâneo, autonomia): {@link #board}; vem de {@link BoardModel.Reading}.
 *   Se o Raise não vale, a leitura de distância/média cai para a estimativa LOCAL do app e o rótulo diz "viagem local", nunca "Trip A".
 * - MINHA VIAGEM (registro por trajeto do app): {@link #myTrip}; distância, média, duração e litros do MESMO {@link MyTrip}.
 *
 * Marcas (sufixos do valor): "~" = estimada pelo OBD (nunca vira "medida" por cobertura 100%); "*" = parcial (cobertura abaixo
 * do mínimo; a média vale só para parte da viagem). Legado = registro anterior ao TRIP-01 (cobertura por tempo desconhecida).
 */
public final class TripPresenter {
    private TripPresenter() { }

    public enum Mark { OK, ESTIMATED, STALE, PARTIAL, LEGACY, UNAVAILABLE, SIMULATED }

    // ---------------------------------------------------------------- computador de bordo

    /** Uma leitura do computador de bordo pronta para exibir. */
    public static final class Cell {
        public final String value, unit, tag;
        public final Mark mark;
        Cell(String value, String unit, String tag, Mark mark) { this.value = value; this.unit = unit; this.tag = tag; this.mark = mark; }
        /** "11,8 km/L" ou "—". */
        public String text() { return unit.isEmpty() ? value : value + " " + unit; }
        /** Vencido ou sem dado: o número não deve parecer atual. */
        public boolean dim() { return mark == Mark.STALE || mark == Mark.UNAVAILABLE; }
    }

    /** Escopo da leitura: "Trip A" (Raise), "viagem local" (estimativa do app) ou "" (métrica instantânea/painel). */
    public static String scopeOf(BoardModel.Reading r) {
        if (r.metric != BoardModel.Metric.TRIP && r.metric != BoardModel.Metric.AVG) return "";
        if (r.origin == BoardModel.Origin.RAISE) return "Trip A";
        if (r.origin == BoardModel.Origin.ESTIMATED || r.estimated) return "viagem local";
        return "";
    }

    /** Rótulo da linha: "Distância · Trip A" / "Média · viagem local"; demais métricas mantêm o rótulo do modelo. */
    public static String boardName(BoardModel.Reading r) {
        String sc = scopeOf(r);
        if (r.metric == BoardModel.Metric.TRIP) return sc.isEmpty() ? "Distância" : "Distância · " + sc;
        if (r.metric == BoardModel.Metric.AVG) return sc.isEmpty() ? "Consumo médio" : "Consumo médio · " + sc;
        return r.metric.label;
    }

    /** Pior etiqueta real: "restaurado há 59 min · Carro (original) — NÃO VERIF." (52); "retido · " + fonte também cabe. Medido no AVD 1024x600 (ver V6_UI_CAPTURAS). */
    public static final int TAG_MAX_CHARS = 52;

    /** Valor mantido pela histerese: nunca sem "retido" nem sem fonte (tag vazia = "retido · fonte n/d"). */
    public static String heldTag(String liveTag) {
        return HeroProvenance.held(liveTag == null || liveTag.isEmpty() ? "fonte n/d" : liveTag);
    }

    /**
     * Fonte + grau + frescor de uma leitura (coluna do AA e Dividido). Reusa {@link HeroProvenance} (mesma lógica da Início, sem
     * segunda fórmula): o grau do Raise é o da PRÓPRIA variável; vencido/restaurado vem PRIMEIRO, com a idade; sem leitura = "sem dados".
     */
    public static String sourceTag(BoardModel.Reading r, RaiseTrip rt) {
        String base = HeroProvenance.ofReading(r, rt);
        if (r == null || r.state != BoardModel.State.STALE || HeroProvenance.NONE.equals(base)) return base;
        String core = base.startsWith(HeroProvenance.STATE_STALE) ? base.substring(HeroProvenance.STATE_STALE.length()) : base;
        return staleState(r, rt) + " · " + core;
    }

    /** Dividido: {valor, rótulo, fonte+frescor} da média; pura para o tique recalcular sem novo snapshot. */
    public static String[] splitAvg(BoardModel.Reading r, RaiseTrip rt) {
        Cell c = board(r, rt);
        String value = c.value + (c.mark == Mark.STALE ? " (vencido)" : c.mark == Mark.ESTIMATED ? "~" : "");
        return new String[] {value, boardName(r) + (c.unit.isEmpty() ? "" : " (" + c.unit + ")"), sourceTag(r, rt)};
    }

    /** "restaurado há X" / "vencido há X" (o item Raise só vale se ele mesmo não está ao vivo). */
    private static String staleState(BoardModel.Reading r, RaiseTrip rt) {
        RaiseTrip.Item it = r.origin == BoardModel.Origin.RAISE ? RaiseNote.item(rt, r.metric) : null;
        if (it != null && it.state != BoardModel.State.LIVE && it.state != BoardModel.State.MISSING) return RaiseNote.stateText(it);
        return r.ageMs == BoardModel.AGE_NONE ? "restaurado, sem dado novo" : BoardModel.staleText(r.ageMs);
    }

    /** Etiqueta curta (cabe na coluna do AA): "SIMULADO", "Trip A · vencido há 2 min", "estimado", "sem dado", "". */
    public static Cell board(BoardModel.Reading r, RaiseTrip rt) {
        String value = r.display(), unit = r.unit();
        String sc = scopeOf(r);
        // mesma lógica do Dividido (sourceTag): estado primeiro, depois fonte + grau; o escopo ("Trip A") já está no rótulo da linha
        if (r.isSimulated()) return new Cell(value, unit, sourceTag(r, rt), Mark.SIMULATED);
        if (r.value == null || r.state == BoardModel.State.MISSING) return new Cell("—", "", (sc.isEmpty() ? "" : sc + " · ") + "sem dado", Mark.UNAVAILABLE);
        String src = sourceTag(r, rt) + (r.estimated && r.origin != BoardModel.Origin.ESTIMATED ? " · estimado" : "");
        if (r.state == BoardModel.State.STALE) return new Cell(value, unit, src, Mark.STALE);
        return new Cell(value, unit, src, r.estimated ? Mark.ESTIMATED : Mark.OK);
    }

    // ---------------------------------------------------------------- Minha viagem

    /** Visão de UMA viagem do registro do app: todos os campos do mesmo objeto (mesmo id/intervalo). */
    public static final class MyTripView {
        public final String id;
        public final String distance;     // "12,3 km"
        public final String duration;     // "1h05" / "12 min"
        public final String avg;          // "9,8~*" ou "—"
        public final String avgUnit;      // "km/L" ou ""
        public final String liters;       // "1,25*" ou "—"
        public final String quality;      // "estimada · parcial", "medida · completa", "legado"...
        /** Base do consumo, independente de cobertura: Medido, Estimado, Medido + estimado ou Sem dado. */
        public final String fuelBasis;
        /** Cobertura, independente da base: Completa, Parcial ou Desconhecida (legado/sem dado). */
        public final String coverageState;
        public final String coverage;     // "cobertura 92% (tempo 88%)"
        public final Mark avgMark;
        public final boolean estimated, partial, legacy;
        /** "+2,0 km retidos (estimado)" ou "" sem retenção (também com 0 km, só parado por velocidade retida). */
        public final String retention;
        /** "total estimado 12,0 km · 12 km/h" ou "" (número separado da distância registrada e da média principal). */
        public final String total;
        /** Velocidade média da distância registrada: "10 km/h" ou "—". */
        public final String speed;
        MyTripView(String id, String distance, String duration, String avg, String avgUnit, String liters, String quality,
                   String fuelBasis, String coverageState, String coverage,
                   Mark avgMark, boolean estimated, boolean partial, boolean legacy, String retention, String total, String speed) {
            this.retention = retention; this.total = total; this.speed = speed;
            this.id = id; this.distance = distance; this.duration = duration; this.avg = avg; this.avgUnit = avgUnit; this.liters = liters;
            this.quality = quality; this.fuelBasis = fuelBasis; this.coverageState = coverageState; this.coverage = coverage;
            this.avgMark = avgMark; this.estimated = estimated; this.partial = partial; this.legacy = legacy;
        }
        /** Linha única "12,3 km · média 9,8~* km/L · 1h05" (histórico/AA/Home): sempre os três do mesmo id. */
        public String summary() {
            return distance + (retention.isEmpty() ? "" : " " + retention) + " · média " + avg + (avgUnit.isEmpty() ? "" : " " + avgUnit)
                    + " · " + duration;
        }
    }

    /** Fornece a visão; null para "sem viagem". */
    public static MyTripView myTrip(MyTrip t) {
        if (t == null) return null;
        Double a = t.avgKmPerL();
        boolean usable = a != null && !a.isNaN() && !a.isInfinite() && a > 0;
        MyTrip.FuelBasis fb = t.fuelBasis();
        boolean est = fb == MyTrip.FuelBasis.ESTIMATED || fb == MyTrip.FuelBasis.MIXED;
        boolean partial = usable && t.avgIsPartial();
        boolean legacy = t.legacyFuel();
        String avg = !usable ? "—" : BoardModel.formatDec(a, 1) + (est ? "~" : "") + (partial ? "*" : "");
        Mark m = !usable ? Mark.UNAVAILABLE : legacy ? Mark.LEGACY : partial ? Mark.PARTIAL : est ? Mark.ESTIMATED : Mark.OK;
        String liters = t.hasFuel() ? BoardModel.formatDec(t.fuelL(), 2) + (t.fuelComplete() ? "" : "*") : "—";
        Double sp = t.avgSpeedKmh(), spTot = t.totalAvgSpeedKmh();
        String ret = retentionShort(t);
        String total = ret.isEmpty() ? "" : "total estimado " + BoardModel.formatDec(t.totalKm(), 1) + " km"
                + (spTot == null ? "" : " · " + Math.round(spTot) + " km/h");
        return new MyTripView(t.id, BoardModel.formatDec(t.distKm, 1) + " km", duration(t.durationMs()), avg, usable ? "km/L" : "", liters,
                quality(t, usable, est, partial, legacy), fuelBasisLabel(t), coverageStateLabel(t), coverage(t), m, est, partial, legacy, ret, total,
                sp == null ? "—" : Math.round(sp) + " km/h");
    }

    /** Base do consumo sem embutir informação de cobertura ou atualidade. */
    public static String fuelBasisLabel(MyTrip t) {
        if (t == null) return "Sem dado";
        switch (t.fuelBasis()) {
            case MEASURED: return "Medido";
            case ESTIMATED: return "Estimado";
            case MIXED: return "Medido + estimado";
            default: return "Sem dado";
        }
    }

    /** Cobertura sem derivar aprovação da média: legado permanece desconhecido. */
    public static String coverageStateLabel(MyTrip t) {
        if (t == null) return "Desconhecida";
        if (t.legacyFuel()) return "Desconhecida (legado)";
        if (!t.hasFuel()) return "Desconhecida";
        return t.fuelComplete() ? "Completa" : "Parcial";
    }

    /** Qualidade em palavras, mesma em todas as telas. */
    static String quality(MyTrip t, boolean usable, boolean est, boolean partial, boolean legacy) {
        if (!t.hasFuel()) return "sem dado de combustível" + (legacy ? " · legado" : "");
        StringBuilder sb = new StringBuilder();
        MyTrip.FuelBasis fb = t.fuelBasis();
        sb.append(fb == MyTrip.FuelBasis.MIXED ? "medida + estimada" : est ? "estimada" : "medida");
        if (!usable) sb.append(" · sem média (menos de ").append((int) MyTrip.MIN_FUEL_KM).append(" km com litros)");
        else if (legacy) sb.append(partial ? " · parcial" : "");   // legado nunca é "completa"
        else sb.append(partial ? " · parcial" : " · completa");
        if (legacy) sb.append(" · legado (cobertura desconhecida)");
        return sb.toString();
    }

    /** "cobertura 92% da distância · 88% do tempo" (tempo só em registros novos). */
    public static String coverage(MyTrip t) {
        if (!t.hasFuel()) return "sem dado de combustível" + retainedNote(t);
        String d = "cobertura " + Math.round(100 * t.coverageTotal()) + "% da distância";
        String r = retainedNote(t);
        return (t.legacyFuel() ? d : d + " · " + Math.round(100 * t.coverageTime()) + "% do tempo") + r;
    }

    /** Velocidade CAN retida (fora de distKm): " · +1,2 km com velocidade retida (3 min)"; "" sem retenção. */
    public static String retainedNote(MyTrip t) {
        if (!t.hasRetention()) return "";
        String stopped = t.retainedStoppedMs > 0 ? " · " + duration(t.retainedStoppedMs) + " parado por velocidade retida (zero)" : "";
        if (t.retainedKm <= 0.05 && t.retainedMs <= 0) return stopped;
        return " · +" + String.format(java.util.Locale.ROOT, "%.1f", t.retainedKm).replace('.', ',') + " km com velocidade retida ("
                + duration(t.retainedMs) + ")" + stopped;
    }

    /** Marca curta (cabe em coluna compacta): "+2,0 km retidos (estimado)", "+ parado retido (estimado)" ou "". */
    public static String retentionShort(MyTrip t) {
        if (!t.hasRetention()) return "";
        if (t.retainedKm <= 0.05 && t.retainedMs <= 0) return "+ parado retido (estimado)";
        return "+" + String.format(java.util.Locale.ROOT, "%.1f", t.retainedKm).replace('.', ',') + " km retidos (estimado)";
    }

    /**
     * Pronto para o estado "estimado" da velocidade retida (campo retainedMs do MyTrip, ainda não existe): sufixo de qualidade
     * " · inclui 3 min de velocidade estimada"; "" sem retenção. Cabe ao chamador passar o valor quando o contrato chegar.
     */
    public static String retainedNote(long retainedMs) {
        return retainedMs <= 0 ? "" : " · inclui " + duration(retainedMs) + " de velocidade estimada";
    }

    /** Valor da média para a Home ("9,8~*" / "—"), idêntico ao dos demais. */
    public static String avgText(MyTrip t) { MyTripView v = myTrip(t); return v == null ? "—" : v.avg; }

    /** "1h05" / "12 min" (função pura). */
    public static String duration(long ms) {
        long m = Math.max(ms, 0L) / 60000L;
        return m >= 60 ? (m / 60) + "h" + (m % 60 < 10 ? "0" : "") + (m % 60) : m + " min";
    }

    /** Idade do último registro salvo (checkpoint; relógio civil) ou "" sem checkpoint. Não é a idade do dado ao vivo. */
    public static String savedAge(MyTrip t, long nowWallMs) {
        if (t == null || t.checkpointMs <= 0 || nowWallMs < t.checkpointMs) return "";
        return "salvo há " + BoardModel.ageText(nowWallMs - t.checkpointMs);
    }

    // ---------------------------------------------------------------- deslize do número (C33)

    /** Plano do deslize curto do número da viagem ao mudar (C33): o valor novo entra deslizando no lugar do antigo. */
    public static final class Slide {
        /** false = troca direta, sem deslize. */
        public final boolean animate;
        /** +1 = o novo entra por baixo (o número subiu); -1 = por cima (desceu). */
        public final int dir;
        /** Duração do deslize (o tempo de cartão da 1.1). */
        public final long ms;
        Slide(boolean animate, int dir, long ms) { this.animate = animate; this.dir = dir; this.ms = ms; }
    }

    /** Sem deslize: primeiro valor, "—" de qualquer lado ou número igual. */
    private static final Slide NO_SLIDE = new Slide(false, 0, 0L);

    /**
     * Deslize do número da viagem ao mudar (C33, curta que informa — "animação mostra mudança; não decora"): só o
     * NÚMERO decide. Marca ou sufixo que mudou sem mudar o número ("9,8~*" → "9,8"), "—" de qualquer lado, primeiro
     * valor (null/vazio) e número igual = troca direta. Puro (JVM): o mesmo plano serve Home, Bordo, Histórico e a
     * coluna do AA — quem desenha só traduz {@code dir} em translação e {@code ms} em duração.
     */
    public static Slide slide(String oldVal, String newVal) {
        if (oldVal == null || oldVal.isEmpty() || newVal == null || newVal.isEmpty()) return NO_SLIDE;
        Double o = leadingNumber(oldVal), n = leadingNumber(newVal);
        if (o == null || n == null || o.doubleValue() == n.doubleValue()) return NO_SLIDE;
        return new Slide(true, n > o ? 1 : -1, AnimBudget.TRIP_SLIDE_MS);
    }

    /** Número no começo do valor ("12,3 km" → 12,3; "9,8~*" → 9,8; "—" → null). Puro. */
    static Double leadingNumber(String val) {
        int end = 0;
        while (end < val.length()
                && (Character.isDigit(val.charAt(end)) || val.charAt(end) == ',' || val.charAt(end) == '.')) end++;
        if (end == 0) return null;
        try {
            double d = Double.parseDouble(val.substring(0, end).replace(',', '.'));
            return Double.isNaN(d) || Double.isInfinite(d) ? null : d;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
