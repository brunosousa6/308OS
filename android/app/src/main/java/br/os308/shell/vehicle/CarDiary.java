package br.os308.shell.vehicle;

import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

/**
 * Diário do carro (C24): junta o que JÁ existe — o plano de manutenção e o registro de abastecimentos — num resumo de
 * um olhar: próximo serviço por km e por data, custo por km do mês contra o mês anterior e o aviso de vencimento para
 * a Home. Lógica pura (testada na JVM) e sem persistência própria: recebe os {@link MaintenancePlan.Status} e os
 * {@link FuelLog.Entry} que as telas já calculam e só organiza.
 *
 * <p>Honestidade herdada das fontes: a parte em km só existe com hodômetro REAL (CAN) — sem hodômetro o diário NUNCA
 * promete data (km restante não vira estimativa de dia; a data só vem do intervalo em meses com a data real do último
 * serviço). O custo vem dos preços DIGITADOS nos abastecimentos (manuais, nunca estimados): lançamento sem preço não
 * entra no custo e isso é dito.
 *
 * <p>Janela de km do mês: do hodômetro do último abastecimento ANTES do mês até o último do mês (ou até o hodômetro
 * REAL atual, no mês corrente). Os meses emendam sem folga nem sobreposição: a janela de um mês começa exatamente onde
 * a do anterior termina. Sem abastecimento antes do mês a janela vale só do 1º lançamento do mês (e é marcada parcial).
 *
 * <p>Aviso: item a {@link #WARN_KM} km ou {@link #WARN_DAYS} dias do vencimento (ou já vencido), SÓ com o carro parado
 * — quem chama decide "parado" (velocidade real &le; {@code Consumption.STOPPED_KMH}); andando, nada aparece.
 */
public final class CarDiary {
    private CarDiary() { }

    /** Janela do aviso: o item entra no aviso a esta distância do vencimento em km. */
    public static final double WARN_KM = 500;
    /** Janela do aviso em dias (parte calculada por data). */
    public static final long WARN_DAYS = 15;
    /** Diferença abaixo da qual o custo por km está "em linha" com o mês anterior (%). */
    public static final double BAND_PCT = 3.0;

    private static final String[] MONTHS = {"jan", "fev", "mar", "abr", "mai", "jun", "jul", "ago", "set", "out", "nov", "dez"};

    // ---------------------------------------------------------------- próximo serviço

    /** Próximo serviço: o mais perto do vencimento por km e o mais perto por data (null = parte indisponível). */
    public static final class Next {
        public final MaintenancePlan.Status byKm, byDate;

        Next(MaintenancePlan.Status byKm, MaintenancePlan.Status byDate) { this.byKm = byKm; this.byDate = byDate; }

        /** Duas linhas prontas; sem hodômetro real a parte em km fica "sem cálculo" e NENHUMA data é prometida. */
        public String text() {
            StringBuilder b = new StringBuilder();
            b.append("Por km: ");
            if (byKm == null) b.append("sem cálculo agora (hodômetro real ausente ou último serviço sem km)\n");
            else b.append(byKm.item.label).append(" — ").append(byKm.remainingKm <= 0
                    ? "VENCIDO há " + BoardModel.formatDec(-byKm.remainingKm, 0) + " km"
                    : "faltam " + BoardModel.formatDec(byKm.remainingKm, 0) + " km").append('\n');
            b.append("Por data: ");
            if (byDate == null) b.append("sem data de último serviço");
            else b.append(byDate.item.label).append(" — ").append(byDate.remainingDays <= 0
                    ? "VENCIDO há " + (-byDate.remainingDays) + " dias"
                    : "faltam " + byDate.remainingDays + " dias");
            return b.toString();
        }
    }

    /** O item com menos km restante e o com menos dias restantes (empate: o primeiro da lista). */
    public static Next nextService(List<MaintenancePlan.Status> all) {
        MaintenancePlan.Status km = null, date = null;
        if (all != null) for (MaintenancePlan.Status s : all) {
            if (s.remainingKm != null && (km == null || s.remainingKm < km.remainingKm)) km = s;
            if (s.remainingDays != null && (date == null || s.remainingDays < date.remainingDays)) date = s;
        }
        return new Next(km, date);
    }

    // ---------------------------------------------------------------- custo por km do mês

    /** Um mês do caderno de abastecimentos. Null = sem dado (nunca 0 no lugar de "sem dado"). */
    public static final class MonthSide {
        /** Lançamentos no mês. */
        public final int entries;
        /** Litros lançados no mês. */
        public final double liters;
        /** R$ dos lançamentos COM preço (preço digitado); null = nenhum com preço. */
        public final Double cost;
        /** Lançamentos sem preço (não entram no custo). */
        public final int unpriced;
        /** Janela de hodômetro do mês; null = sem janela. */
        public final Double km;
        /** Janela começa no 1º lançamento do mês (nada antes dele): km de antes não contam. */
        public final boolean kmPartial;
        /** Janela esticada até o hodômetro REAL atual (só faz sentido no mês corrente). */
        public final boolean kmToNow;
        /** custo ÷ km; null sem um dos dois. */
        public final Double costPerKm;

        MonthSide(int entries, double liters, Double cost, int unpriced, Double km, boolean kmPartial, boolean kmToNow) {
            this.entries = entries;
            this.liters = liters;
            this.cost = cost;
            this.unpriced = unpriced;
            this.km = km;
            this.kmPartial = kmPartial;
            this.kmToNow = kmToNow;
            this.costPerKm = cost != null && km != null && km > 0 ? Double.valueOf(cost / km) : null;
        }
    }

    /** Mês corrente × mês anterior do caderno, com a comparação do custo por km. */
    public static final class Month {
        public final MonthSide now, prev;
        /** Rótulos curtos dos meses ("dez", "nov"). */
        public final String nowLabel, prevLabel;

        Month(MonthSide now, MonthSide prev, String nowLabel, String prevLabel) {
            this.now = now;
            this.prev = prev;
            this.nowLabel = nowLabel;
            this.prevLabel = prevLabel;
        }

        /** "custo por km 8% maior que o mês passado" · "em linha com o mês passado" · "sem comparação (...)". */
        public String compareText() {
            if (now.costPerKm == null || prev.costPerKm == null) return "sem comparação (um dos meses sem custo/km)";
            double pct = (now.costPerKm / prev.costPerKm - 1.0) * 100.0;
            if (Math.abs(pct) < BAND_PCT) return "custo por km em linha com o mês passado";
            return "custo por km " + BoardModel.formatDec(Math.abs(pct), 0) + "% " + (pct > 0 ? "maior" : "menor") + " que o mês passado";
        }

        /** Bloco pronto (3 linhas) para a tela "Viagens e Custos". */
        public String text() {
            StringBuilder b = new StringBuilder();
            b.append("Abastecimentos de ").append(nowLabel).append(": ");
            if (now.entries == 0) b.append("nenhum lançamento");
            else {
                b.append(now.entries).append(now.entries == 1 ? " lançamento · " : " lançamentos · ")
                        .append(BoardModel.formatDec(now.liters, 1)).append(" L · preço digitado");
                if (now.cost != null) b.append(" · R$ ").append(BoardModel.formatDec(now.cost, 2));
                else b.append(" · sem preço lançado");
                if (now.unpriced > 0) b.append(" (").append(now.unpriced)
                        .append(now.unpriced == 1 ? " sem preço não conta" : " sem preço não contam").append(")");
            }
            b.append('\n');
            b.append("km de ").append(nowLabel).append(": ");
            if (now.km == null) b.append("sem janela de hodômetro");
            else {
                b.append(BoardModel.formatDec(now.km, 0)).append(" km")
                        .append(now.kmToNow ? " até agora" : " até o último abastecimento do mês");
                if (now.kmPartial) b.append(", contados só do 1º do mês");
            }
            b.append('\n');
            b.append("custo por km de ").append(nowLabel).append(": ")
                    .append(now.costPerKm != null ? "R$ " + BoardModel.formatDec(now.costPerKm, 2)
                            : "sem cálculo (sem preço ou sem janela)")
                    .append(" · ").append(prevLabel).append(": ")
                    .append(prev.costPerKm != null ? "R$ " + BoardModel.formatDec(prev.costPerKm, 2) + "/km" : "sem custo/km");
            if (now.costPerKm != null && prev.costPerKm != null) b.append(" · ").append(compareText());
            return b.toString();
        }
    }

    /**
     * Caderno do mês corrente × anterior. {@code odoNowKm}: hodômetro REAL atual (estica a janela do mês corrente até
     * agora; leitura velha, menor que a do último lançamento, é ignorada) ou null.
     */
    public static Month month(List<FuelLog.Entry> es, long nowMs, TimeZone tz, Double odoNowKm) {
        Calendar c = Calendar.getInstance(tz);
        c.setTimeInMillis(nowMs);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.set(Calendar.DAY_OF_MONTH, 1);
        long startNow = c.getTimeInMillis();
        int mNow = c.get(Calendar.MONTH);
        c.add(Calendar.MONTH, -1);
        long startPrev = c.getTimeInMillis();
        MonthSide prev = side(es, startPrev, startNow, null);   // mês fechado: nunca estica com o hodômetro de agora
        MonthSide now = side(es, startNow, Long.MAX_VALUE, odoNowKm);
        return new Month(now, prev, MONTHS[mNow], MONTHS[(mNow + 11) % 12]);
    }

    /** Um mês do caderno: lançamentos, custo com preço e janela de hodômetro [último antes do mês, último do mês]. */
    private static MonthSide side(List<FuelLog.Entry> es, long startMs, long endMs, Double odoNowKm) {
        int n = 0, unpriced = 0;
        double liters = 0, cost = 0;
        boolean anyPriced = false;
        Double kmStart = null, kmEnd = null, firstIn = null;
        if (es != null) for (FuelLog.Entry e : es) {
            if (e.atMs < startMs) {
                if (kmStart == null || e.odometerKm > kmStart) kmStart = e.odometerKm;
                continue;
            }
            if (e.atMs >= endMs) continue;
            n++;
            liters += e.liters;
            if (e.pricePerL == null) unpriced++;
            else { cost += e.liters * e.pricePerL; anyPriced = true; }
            if (kmEnd == null || e.odometerKm > kmEnd) kmEnd = e.odometerKm;
            if (firstIn == null || e.odometerKm < firstIn) firstIn = e.odometerKm;
        }
        boolean toNow = false;
        if (odoNowKm != null && (kmEnd == null || odoNowKm > kmEnd)) { kmEnd = odoNowKm; toNow = true; }
        Double km = null;
        boolean partial = false;
        if (kmEnd != null) {
            Double base = kmStart;
            if (base == null && n > 0 && firstIn != null && firstIn < kmEnd) { base = firstIn; partial = true; }
            if (base != null && kmEnd > base) km = kmEnd - base;
        }
        return new MonthSide(n, liters, anyPriced ? Double.valueOf(cost) : null, unpriced, km, partial, toNow);
    }

    // ---------------------------------------------------------------- aviso para a Home

    /** Aviso do diário: o serviço mais urgente dentro da janela; {@link #NONE} quando não há o que mostrar. */
    public static final class Warning {
        public static final Warning NONE = new Warning(null, "", "");
        /** Item que gerou o aviso (null em {@link #NONE}). */
        public final MaintenancePlan.Status status;
        /** Chip curto, 1 linha: "Óleo: faltam 320 km". */
        public final String chipText;
        /** Motivo com o rótulo completo do item ("Óleo e filtro de óleo: faltam 320 km · 10 dias"). */
        public final String reason;

        Warning(MaintenancePlan.Status status, String chipText, String reason) {
            this.status = status;
            this.chipText = chipText;
            this.reason = reason;
        }

        public boolean visible() { return status != null; }
    }

    /**
     * Aviso: o item mais urgente a {@link #WARN_KM} km ou {@link #WARN_DAYS} dias do vencimento (ou vencido).
     * {@code carStopped}: andando não se avisa — a Home só chama com o carro parado. Sem hodômetro a parte em km não
     * avisa e NUNCA vira data prometida.
     */
    public static Warning warning(List<MaintenancePlan.Status> all, boolean carStopped) {
        if (!carStopped || all == null) return Warning.NONE;
        MaintenancePlan.Status best = null;
        double bestScore = 1;
        for (MaintenancePlan.Status s : all) {
            double score = urgency(s);
            if (score > 1.0) continue;   // fora da janela (não vale nem para VENCIDO: score negativo sempre entra)
            if (best == null || score < bestScore) { best = s; bestScore = score; }
        }
        if (best == null) return Warning.NONE;
        return new Warning(best, chip(best), best.item.label + ": " + best.text());
    }

    /** Menor = mais urgente. Km e dias na MESMA régua (fração da janela de aviso); sem a dimensão = infinito. */
    static double urgency(MaintenancePlan.Status s) {
        double km = s.remainingKm == null ? Double.POSITIVE_INFINITY : s.remainingKm / WARN_KM;
        double d = s.remainingDays == null ? Double.POSITIVE_INFINITY : s.remainingDays / (double) WARN_DAYS;
        return Math.min(km, d);
    }

    /** Texto curto do chip: só as dimensões que estão na janela, vencido junto quando as duas passaram do prazo. */
    private static String chip(MaintenancePlan.Status s) {
        String name = shortName(s.item.id, s.item.label);
        String kmPart = null, dayPart = null;
        if (s.remainingKm != null && s.remainingKm <= WARN_KM)
            kmPart = s.remainingKm <= 0 ? "VENCIDO há " + BoardModel.formatDec(-s.remainingKm, 0) + " km"
                    : "faltam " + BoardModel.formatDec(s.remainingKm, 0) + " km";
        if (s.remainingDays != null && s.remainingDays <= WARN_DAYS)
            dayPart = s.remainingDays <= 0 ? "VENCIDO há " + (-s.remainingDays) + " dias"
                    : "faltam " + s.remainingDays + " dias";
        if (kmPart != null && dayPart != null && s.remainingKm <= 0 && s.remainingDays <= 0)
            return name + ": VENCIDO há " + BoardModel.formatDec(-s.remainingKm, 0) + " km e " + (-s.remainingDays) + " dias";
        if (kmPart != null && dayPart != null && dayPart.startsWith("faltam "))
            dayPart = dayPart.substring("faltam ".length());   // "faltam 400 km · 5 dias": o verbo não se repete
        String join = kmPart == null ? dayPart : dayPart == null ? kmPart : kmPart + " · " + dayPart;
        return name + ": " + join;
    }

    /** Rótulo curto do item para o chip (o rótulo completo vai no motivo). */
    static String shortName(String id, String label) {
        if ("oil".equals(id)) return "Óleo";
        if ("air_filter".equals(id)) return "Filtro de ar";
        if ("spark_plugs".equals(id)) return "Velas";
        if ("timing_belt".equals(id)) return "Correia dentada";
        if ("tires".equals(id)) return "Pneus";
        if ("service".equals(id)) return "Revisão";
        return label == null ? id : label;
    }
}
