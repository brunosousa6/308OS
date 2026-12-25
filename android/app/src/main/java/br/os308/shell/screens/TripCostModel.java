package br.os308.shell.screens;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.CalibrationLedger;
import br.os308.shell.vehicle.DailyEconomy;
import br.os308.shell.vehicle.EcoWeekly;
import br.os308.shell.vehicle.MyTrip;
import br.os308.shell.vehicle.TripStats;
import br.os308.shell.vehicle.TripSummaries;

/**
 * Lógica de APRESENTAÇÃO da tela "Viagens e Custos" (spec 14). Java puro, sem android.*: formatação pt-BR, textos de custo
 * ("—" sem preço, "~" em estimado), lacunas (NaN, nunca zero), ordenação (nulos por último nos dois sentidos), séries dos gráficos
 * e linhas de detalhe. Todo número vem cru de {@link TripStats}; aqui só se arredonda. Sem nível de confiança "100%".
 */
public final class TripCostModel {
    private TripCostModel() { }

    public static final String DASH = "—";
    /** Máximo de pontos por gráfico (últimos N); evita barras ilegíveis em "Tudo". */
    public static final int MAX_POINTS = 60;

    // ---------------------------------------------------------------- formatação pt-BR

    public static String km(Double v) { return v == null ? DASH : BoardModel.formatDec(v, Math.abs(v) < 1 ? 2 : 1); }

    public static String liters(Double v) { return v == null ? DASH : BoardModel.formatDec(v, 2); }

    public static String kmPerL(Double v) { return v == null ? DASH : BoardModel.formatDec(v, 1); }

    /** "R$ 7,20", "~R$ 7,20" (estimado) ou "—" (sem custo: sem preço, parcial ou sem combustível). */
    public static String brl(Double v, boolean estimated) {
        return v == null ? DASH : (estimated ? "~" : "") + "R$ " + BoardModel.formatDec(v, 2);
    }

    public static String brlPerKm(Double v, boolean estimated) {
        return v == null ? DASH : (estimated ? "~" : "") + "R$ " + BoardModel.formatDec(v, 2) + "/km";
    }

    public static String duration(long ms) {
        if (ms < 0) return DASH;
        long m = Math.round(ms / 60000.0);
        return m >= 60 ? (m / 60) + " h " + String.format(Locale.ROOT, "%02d", m % 60) + " min" : m + " min";
    }

    /** Cobertura: nunca "100%" (cobertura mede disponibilidade de amostras, não erro). */
    public static String coverage(double frac) {
        if (Double.isNaN(frac) || frac < 0) return DASH;
        if (frac >= 0.995) return "completa";
        return Math.round(frac * 100) + "%";
    }

    public static String confidenceLabel(TripStats.Confidence c) {
        switch (c) {
            case MEDIUM: return "confiança média";
            case LOW: return "confiança baixa";
            default: return "sem confiança (sem combustível)";
        }
    }

    /** Rótulo curto da coluna "Confiança" da lista. */
    public static String confidenceShort(TripStats.Confidence c) {
        return c == TripStats.Confidence.MEDIUM ? "média" : c == TripStats.Confidence.LOW ? "baixa" : DASH;
    }

    public static String windowLabel(TripStats.Window w) {
        switch (w) {
            case TODAY: return "Hoje";
            case DAYS_7: return "7 dias";
            case DAYS_30: return "30 dias";
            default: return "Tudo";
        }
    }

    public static String basisLabel(MyTrip.FuelBasis b) {
        switch (b) {
            case ESTIMATED: return "Estimado (OBD)";
            case MEASURED: return "Medido pelo carro";
            case MIXED: return "Estimado + medido";
            default: return DASH;
        }
    }

    /** O custo da viagem é estimativa a menos que todo o combustível seja medido pelo computador original. */
    public static boolean estimatedCost(MyTrip t) { return t.fuelBasis() != MyTrip.FuelBasis.MEASURED; }

    private static String date(long ms, String pattern, TimeZone tz) {
        SimpleDateFormat f = new SimpleDateFormat(pattern, Locale.ROOT);
        f.setTimeZone(tz);
        return f.format(new Date(ms));
    }

    public static String dateTime(long ms, TimeZone tz) { return date(ms, "dd/MM/yyyy HH:mm", tz); }

    public static String shortDateTime(long ms, TimeZone tz) { return date(ms, "dd/MM HH:mm", tz); }

    // ---------------------------------------------------------------- linhas (lista)

    /** Uma viagem na lista: viagem gravada + ponto calculado pela API pura. */
    public static final class Row {
        public final MyTrip trip;
        public final TripStats.TripPoint pt;

        Row(MyTrip trip, TripStats.TripPoint pt) { this.trip = trip; this.pt = pt; }

        public String kmText() { return km(pt.km); }

        public String litersText() { return liters(pt.liters); }

        /** "— km/L" em marcha lenta (0 km) ou sem 1 km coberto: nunca divide por zero. */
        public String kmPerLText() { return kmPerL(pt.kmPerL); }

        public String costText() {
            if (pt.costBrl != null) return brl(pt.costBrl, estimatedCost(trip));
            if (pt.costPartial) return "~parcial";
            return DASH;
        }

        public String costPerKmText() { return brlPerKm(pt.costPerKm, estimatedCost(trip)); }
    }

    /** Linhas na ordem cronológica de {@code agg.perTrip}, ligando cada ponto à viagem gravada (pelo id). */
    public static List<Row> rows(List<MyTrip> source, TripStats.Aggregate agg) {
        Map<String, MyTrip> byId = new HashMap<>();
        for (MyTrip t : source) if (t != null && t.id != null) byId.put(t.id, t);
        List<Row> out = new ArrayList<>();
        for (TripStats.TripPoint p : agg.perTrip) {
            MyTrip t = byId.get(p.id);
            if (t != null) out.add(new Row(t, p));
        }
        return out;
    }

    public enum SortKey { DATE, KM, KM_PER_L, COST, LITERS }

    private static Double sortValue(Row r, SortKey k) {
        switch (k) {
            case KM: return r.pt.km;
            case KM_PER_L: return r.pt.kmPerL;
            case COST: return r.pt.costBrl;
            case LITERS: return r.pt.liters;
            default: return (double) r.pt.startMs;
        }
    }

    /** Ordena (cópia). Nulos ("—") vão SEMPRE para o fim, nos dois sentidos; empate = mais recente primeiro. */
    public static List<Row> sorted(List<Row> in, final SortKey key, final boolean descending) {
        List<Row> out = new ArrayList<>(in);
        Collections.sort(out, new Comparator<Row>() {
            @Override public int compare(Row a, Row b) {
                Double x = sortValue(a, key), y = sortValue(b, key);
                if (x == null && y == null) return Long.compare(b.pt.startMs, a.pt.startMs);
                if (x == null) return 1;
                if (y == null) return -1;
                int c = Double.compare(x, y);
                if (c != 0) return descending ? -c : c;
                return Long.compare(b.pt.startMs, a.pt.startMs);
            }
        });
        return out;
    }

    // ---------------------------------------------------------------- cartões

    public static final class Card {
        public final String label, value, sub;

        Card(String label, String value, String sub) { this.label = label; this.value = value; this.sub = sub; }
    }

    /** Resumo do período: 5 cartões (km, litros, R$, R$/km, km/L médio), com origem e confiança. */
    public static List<Card> cards(TripStats.Aggregate a, List<Row> rows) {
        List<Card> c = new ArrayList<>();
        boolean est = anyEstimated(rows);
        boolean none = a.trips == 0;
        String trips = a.trips + (a.trips == 1 ? " viagem" : " viagens") + (a.idleOnlyTrips > 0 ? " · " + a.idleOnlyTrips + " só marcha lenta" : "");
        c.add(new Card("Distância", none ? DASH : km(a.km) + " km", none ? "nenhuma viagem no período" : trips));
        boolean hasL = !none && a.liters > 0;
        c.add(new Card("Combustível", hasL ? liters(a.liters) + " L" : DASH, hasL ? origin(rows) : "sem litros confiáveis"));
        String costSub;
        if (none) costSub = "—";
        else if (a.costBrl == null) costSub = "sem preço ou cobertura parcial";
        else if (a.tripsWithoutCost > 0) costSub = "não inclui " + a.tripsWithoutCost + (a.tripsWithoutCost == 1 ? " viagem sem custo" : " viagens sem custo");
        else costSub = est ? "estimado (litros × preço)" : "medido × preço";
        if (!none && a.tripsWithAssumedPrice > 0) costSub += " · preço padrão assumido em " + a.tripsWithAssumedPrice;
        c.add(new Card("Custo", brl(a.costBrl, est), costSub));
        c.add(new Card("Custo por km", brlPerKm(a.costPerKm, est), a.costPerKm == null ? "sem viagens com custo" : "só viagens com custo"));
        String kmlSub;
        if (none) kmlSub = "—";
        else if (a.kmPerL == null) kmlSub = "sem 1 km coberto por combustível";
        else {
            double cov = a.km > 0 ? a.fuelKm / a.km : -1;
            kmlSub = (est ? "Estimado" : "Medido pelo carro") + " · " + confidenceLabel(a.confidence) + " · cobertura " + coverage(cov);
        }
        c.add(new Card("km/L médio", a.kmPerL == null ? DASH : kmPerL(a.kmPerL), kmlSub));
        return c;
    }

    private static boolean anyEstimated(List<Row> rows) {
        for (Row r : rows) if (r.trip.hasFuel() && r.trip.fuelBasis() != MyTrip.FuelBasis.MEASURED) return true;
        return false;
    }

    /** Origem dos litros do período: Estimado / OEM (medido) / Estimado + OEM (nunca "medido" para estimativa). */
    public static String origin(List<Row> rows) {
        boolean est = false, meas = false;
        for (Row r : rows) {
            MyTrip.FuelBasis b = r.trip.fuelBasis();
            if (b == MyTrip.FuelBasis.ESTIMATED || b == MyTrip.FuelBasis.MIXED) est = true;
            if (b == MyTrip.FuelBasis.MEASURED || b == MyTrip.FuelBasis.MIXED) meas = true;
        }
        return est && meas ? basisLabel(MyTrip.FuelBasis.MIXED) : meas ? basisLabel(MyTrip.FuelBasis.MEASURED) : est ? basisLabel(MyTrip.FuelBasis.ESTIMATED) : DASH;
    }

    // ---------------------------------------------------------------- gráficos

    /** Dados de um gráfico: séries com NaN = lacuna (sem dado; nunca zero). */
    public static final class ChartSpec {
        public final String title, unit, firstLabel, lastLabel;
        public final float[][] series;
        public final String[] legend;
        public final boolean bars;

        ChartSpec(String title, String unit, boolean bars, float[][] series, String[] legend, String first, String last) {
            this.title = title; this.unit = unit; this.bars = bars; this.series = series; this.legend = legend;
            this.firstLabel = first; this.lastLabel = last;
        }

        public int length() { return series.length == 0 ? 0 : series[0].length; }

        /** Há ao menos um valor real em alguma série. */
        public boolean hasData() {
            for (float[] s : series) for (float v : s) if (!Float.isNaN(v)) return true;
            return false;
        }
    }

    private static float f(Double d) { return d == null || d.isNaN() || d.isInfinite() ? Float.NaN : d.floatValue(); }

    private static List<TripStats.TripPoint> tail(List<TripStats.TripPoint> l) {
        return l.size() <= MAX_POINTS ? l : l.subList(l.size() - MAX_POINTS, l.size());
    }

    /** (1) km/L por viagem + médias móveis de 7 e 30 dias. */
    public static ChartSpec kmPerLChart(TripStats.Aggregate a, TimeZone tz) {
        List<TripStats.TripPoint> p = tail(a.perTrip);
        float[] v = new float[p.size()], m7 = new float[p.size()], m30 = new float[p.size()];
        for (int i = 0; i < p.size(); i++) { v[i] = f(p.get(i).kmPerL); m7[i] = f(p.get(i).ma7KmPerL); m30[i] = f(p.get(i).ma30KmPerL); }
        return new ChartSpec("km/L por viagem", "km/L", false, new float[][] {v, m7, m30}, new String[] {"viagem", "média 7 d", "média 30 d"},
                firstDay(p, tz), lastDay(p, tz));
    }

    /** (2) R$ por viagem (lacuna sem preço/parcial). */
    public static ChartSpec costChart(TripStats.Aggregate a, TimeZone tz) {
        List<TripStats.TripPoint> p = tail(a.perTrip);
        float[] v = new float[p.size()];
        for (int i = 0; i < p.size(); i++) v[i] = f(p.get(i).costBrl);
        return new ChartSpec("R$ por viagem", "R$", true, new float[][] {v}, new String[] {"custo"}, firstDay(p, tz), lastDay(p, tz));
    }

    /** (5) R$/km por viagem (marcha lenta e sem custo = lacuna). */
    public static ChartSpec costPerKmChart(TripStats.Aggregate a, TimeZone tz) {
        List<TripStats.TripPoint> p = tail(a.perTrip);
        float[] v = new float[p.size()];
        for (int i = 0; i < p.size(); i++) v[i] = f(p.get(i).costPerKm);
        return new ChartSpec("R$/km por viagem", "R$/km", true, new float[][] {v}, new String[] {"R$/km"}, firstDay(p, tz), lastDay(p, tz));
    }

    private static String firstDay(List<TripStats.TripPoint> p, TimeZone tz) { return p.isEmpty() ? "" : date(p.get(0).startMs, "dd/MM", tz); }

    private static String lastDay(List<TripStats.TripPoint> p, TimeZone tz) { return p.isEmpty() ? "" : date(p.get(p.size() - 1).startMs, "dd/MM", tz); }

    /** Período dos agregados: Tudo = mês, 30 dias = semana, Hoje/7 dias = dia. */
    public static TripSummaries.Period bucketPeriod(TripStats.Window w) {
        return w == TripStats.Window.ALL ? TripSummaries.Period.MONTH : w == TripStats.Window.DAYS_30 ? TripSummaries.Period.WEEK : TripSummaries.Period.DAY;
    }

    public static String bucketName(TripStats.Window w) {
        TripSummaries.Period p = bucketPeriod(w);
        return p == TripSummaries.Period.MONTH ? "mês" : p == TripSummaries.Period.WEEK ? "semana" : "dia";
    }

    /** Os agregados vêm do mais recente para o mais antigo; o gráfico é cronológico. */
    private static List<TripSummaries.Bucket> chrono(TripStats.Aggregate a) {
        List<TripSummaries.Bucket> src = bucketPeriod(a.window) == TripSummaries.Period.MONTH ? a.monthly
                : bucketPeriod(a.window) == TripSummaries.Period.WEEK ? a.weekly : a.daily;
        List<TripSummaries.Bucket> out = new ArrayList<>(src);
        Collections.reverse(out);
        return out.size() <= MAX_POINTS ? out : new ArrayList<>(out.subList(out.size() - MAX_POINTS, out.size()));
    }

    /** (2b) R$ por período. Lacuna quando nenhuma viagem do período tem custo completo. */
    public static ChartSpec costByPeriodChart(TripStats.Aggregate a) {
        List<TripSummaries.Bucket> b = chrono(a);
        float[] v = new float[b.size()];
        for (int i = 0; i < v.length; i++) v[i] = b.get(i).cost() == null ? Float.NaN : (float) b.get(i).costBase;
        return new ChartSpec("R$ por " + bucketName(a.window), "R$", true, new float[][] {v}, new String[] {"custo (viagens com custo)"},
                b.isEmpty() ? "" : b.get(0).label, b.isEmpty() ? "" : b.get(b.size() - 1).label);
    }

    /** (4) Litros por período (litros contabilizados; 0 = sem dado de combustível = lacuna). */
    public static ChartSpec litersByPeriodChart(TripStats.Aggregate a) {
        List<TripSummaries.Bucket> b = chrono(a);
        float[] v = new float[b.size()];
        for (int i = 0; i < v.length; i++) v[i] = b.get(i).fuelL > 0 ? (float) b.get(i).fuelL : Float.NaN;
        return new ChartSpec("Litros por " + bucketName(a.window), "L", true, new float[][] {v}, new String[] {"litros"},
                b.isEmpty() ? "" : b.get(0).label, b.isEmpty() ? "" : b.get(b.size() - 1).label);
    }

    /** (3) km por dia: série DENSA em dias de calendário local; dia sem viagem = lacuna (sem dado, não "0 km"). */
    public static ChartSpec kmPerDayChart(TripStats.Aggregate a, long nowMs, TimeZone tz) {
        if (a.kmPerDaySeries.isEmpty()) return new ChartSpec("km por dia", "km", true, new float[][] {new float[0]}, new String[] {"km"}, "", "");
        long today = TripSummaries.periodStart(nowMs, TripSummaries.Period.DAY, tz);
        long start = a.fromMs == Long.MIN_VALUE ? a.kmPerDaySeries.get(0).dayStartMs : Math.max(a.fromMs, TripSummaries.periodStart(a.fromMs, TripSummaries.Period.DAY, tz));
        Map<Long, Double> km = new HashMap<>();
        for (TripStats.DayKm d : a.kmPerDaySeries) km.put(d.dayStartMs, d.km);
        List<Long> days = new ArrayList<>();
        Calendar c = Calendar.getInstance(tz);
        c.setTimeInMillis(start);
        long guard = 0;
        while (c.getTimeInMillis() <= today && guard++ < 4000) {
            days.add(c.getTimeInMillis());
            c.add(Calendar.DAY_OF_MONTH, 1);
        }
        if (days.size() > MAX_POINTS) days = new ArrayList<>(days.subList(days.size() - MAX_POINTS, days.size()));
        float[] v = new float[days.size()];
        for (int i = 0; i < v.length; i++) { Double d = km.get(days.get(i)); v[i] = d == null ? Float.NaN : d.floatValue(); }
        return new ChartSpec("km por dia", "km", true, new float[][] {v}, new String[] {"km"},
                days.isEmpty() ? "" : date(days.get(0), "dd/MM", tz), days.isEmpty() ? "" : date(days.get(days.size() - 1), "dd/MM", tz));
    }

    // ---------------------------------------------------------------- detalhe

    /** Linhas de texto do detalhe de uma viagem (todas com a origem do dado). */
    public static List<String> detail(Row r, List<CalibrationLedger.Entry> ledger, TimeZone tz) {
        MyTrip t = r.trip;
        TripStats.TripPoint p = r.pt;
        boolean est = estimatedCost(t);
        List<String> l = new ArrayList<>();
        l.add("Início " + dateTime(t.startMs, tz) + " · Fim " + (t.endMs > 0 ? dateTime(t.endMs, tz) : DASH) + " · Duração " + duration(t.durationMs()));
        l.add("Distância " + km(p.km) + " km · Combustível " + (p.liters == null ? DASH : liters(p.liters) + " L") + " · Consumo "
                + (p.idleOnly ? "— km/L (só marcha lenta, sem distância)" : p.kmPerL == null ? "— km/L (menos de 1 km coberto)" : kmPerL(p.kmPerL) + " km/L"));
        String cost = p.costBrl != null ? brl(p.costBrl, est) : p.costPartial ? "~R$ " + BoardModel.formatDec(t.costCovered(), 2) + " (parcial: litros sem cobertura completa)" : DASH;
        l.add("Custo " + cost + " · R$/km " + brlPerKm(p.costPerKm, est));
        l.add("Preço " + (t.pricePerL == null ? "sem preço configurado (custo —)" : "R$ " + BoardModel.formatDec(t.pricePerL, 2) + "/L (" + t.priceSrcText() + ")")
                + (t.priceChanges > 0 ? " · mudou " + t.priceChanges + "x na viagem" : ""));
        l.add("Origem do combustível: " + basisLabel(t.fuelBasis()) + " · " + t.fuelSourceText());
        boolean calib = TripStats.isCalibrated(t, ledger);
        l.add("Cobertura: tempo " + (t.hasFuel() ? coverage(t.coverageTime()) : DASH) + " · distância " + (t.hasFuel() ? coverage(t.coverageTotal()) : DASH)
                + " · " + confidenceLabel(p.confidence) + (t.hasFuel() && !calib ? " · sem calibração" : ""));
        l.add("Parâmetros: " + (t.fuelParams == null || t.fuelParams.isEmpty() ? "não registrados (viagem anterior ao CALC 4)" : t.fuelParams)
                + (t.fuelMethod == null || t.fuelMethod.isEmpty() ? "" : " · método " + t.fuelMethod) + " · calibração validada: " + (calib ? "sim" : "não"));
        if (t.raiseL > 0 && t.raiseKm >= MyTrip.MIN_FUEL_KM) {
            l.add("Computador original" + (t.raiseTrip.isEmpty() ? "" : " (Trip " + t.raiseTrip + ")") + ": medido pelo computador original "
                    + kmPerL(t.raiseKm / t.raiseL) + " km/L em " + km(t.raiseKm) + " km (quantizado; só leitura)");
        }
        l.add("Fim: " + t.reasonText() + " · confiança do fim " + t.confidenceText() + (t.resumes > 0 ? " · retomada " + t.resumes + "x" : ""));
        return l;
    }

    // ---------------------------------------------------------------- arquivo CSV

    /** Nome do CSV do período filtrado (somente caracteres seguros). */
    public static String csvName(TripStats.Window w, long nowMs, TimeZone tz) {
        String win = w == TripStats.Window.TODAY ? "hoje" : w == TripStats.Window.DAYS_7 ? "7d" : w == TripStats.Window.DAYS_30 ? "30d" : "tudo";
        return "viagens_custos_" + win + "_" + date(nowMs, "yyyyMMdd_HHmmss", tz) + ".csv";
    }

    /** Viagens da janela em ordem cronológica inversa (mais recente primeiro, como o CSV padrão) para exportar. */
    public static List<MyTrip> exportTrips(List<Row> rows) {
        List<Row> byDate = sorted(rows, SortKey.DATE, true);
        List<MyTrip> out = new ArrayList<>();
        for (Row r : byDate) out.add(r.trip);
        return out;
    }

    // ---------------------------------------------------------------- resumo dos 7 dias (guia "7 dias")

    /** Cinco blocos de texto prontos do resumo dos 7 dias + leitura de tendência. Tudo vem de {@link DailyEconomy}; nada é inventado. */
    static final class WeekSummary {
        String consumption = DASH, consumptionSub = "sem km coberto por combustível";
        String km = DASH, kmSub = "";
        String liters = DASH, litersSub = "";
        String cost = DASH, costSub = "sem preço";
        String trips = "0", tripsSub = "nenhuma viagem real";
        String trend = "Sem viagens reais nos 7 dias.";
        boolean costPartial;
    }

    private static final double TREND_BAND_PCT = 3.0;

    /** Resumo ponderado: consumo = Σkm cobertos ÷ Σlitros (nunca média de médias); custo = só viagens com preço, com aviso se parcial. */
    static WeekSummary weekSummary(DailyEconomy e, DailyConsumptionModel.Unit unit) {
        if (e == null) return new WeekSummary();
        WeekSummary w = weekSummary(e.days, e.baseline, unit);
        if (e.weekRef != null) w.trend = trendEco(e.weekRef, e.days, unit);   // mesma referência do card ECO da Home (EcoWeekly)
        return w;
    }

    /** Tendência contra a referência ECO ({@link DailyEconomy.WeekRef}): o MESMO valor que o card ECO da Home usa. */
    static String trendEco(DailyEconomy.WeekRef ref, List<DailyEconomy.Day> days, DailyConsumptionModel.Unit unit) {
        double km = 0, l = 0;
        for (DailyEconomy.Day d : days) if (d.km > 0 && d.liters > 0) { km += d.km; l += d.liters; }
        if (km <= 0 || l <= 0) return "Sem consumo calculável nos 7 dias.";
        if (!ref.valid()) return "Sem referência ECO: " + ref.validDays + " de " + DailyEconomy.WeekRef.MIN_DAYS + " dias completos válidos ("
                + BoardModel.formatDec(ref.km, 1) + " de " + (int) DailyEconomy.WeekRef.MIN_KM + " km).";
        double pct = ((km / l) / ref.kmPerL - 1.0) * 100.0;   // + = rende mais (km/L)
        String rf = unit == DailyConsumptionModel.Unit.KMPL ? kmPerL(ref.kmPerL) + " km/L" : BoardModel.formatDec(100.0 / ref.kmPerL, 1) + " L/100 km";
        String tail = " (referência ECO: " + rf + ", " + ref.validDays + " dias completos antes de hoje)";
        if (Math.abs(pct) <= EcoWeekly.BAND_PCT) return "Consumo em linha com a referência" + tail + ".";
        return "Consumo " + BoardModel.formatDec(Math.abs(pct), 0) + "% " + (pct > 0 ? "menor" : "maior") + " que a referência" + tail + ".";
    }

    static WeekSummary weekSummary(List<DailyEconomy.Day> days, DailyEconomy.Baseline baseline, DailyConsumptionModel.Unit unit) {
        WeekSummary w = new WeekSummary();
        if (days == null) return w;
        if (unit == null) unit = DailyConsumptionModel.Unit.KMPL;
        double km = 0, l = 0, lAll = 0, known = 0;
        int trips = 0, withFuel = 0, unpriced = 0;
        boolean anyCost = false, partial = false;
        for (DailyEconomy.Day d : days) {
            trips += d.trips;
            withFuel += d.tripsWithFuel;
            if (d.liters > 0) lAll += d.liters;   // litros totais (inclui marcha lenta)
            if (d.km > 0 && d.liters > 0) { km += d.km; l += d.liters; }   // consumo: só dias com km coberto
            if (d.costKnownBrl != null) { known += d.costKnownBrl; anyCost = true; }
            if (d.costPartial) partial = true;
            unpriced += d.tripsWithoutPrice;
        }
        if (unpriced > 0 && anyCost) partial = true;
        w.costPartial = partial;
        if (trips == 0) return w;
        w.trips = Integer.toString(trips);
        w.tripsSub = withFuel == trips ? (trips == 1 ? "viagem real" : "viagens reais") : withFuel + " com combustível válido";
        if (km > 0) { w.km = km(km) + " km"; w.kmSub = "km com dado de combustível"; }
        else w.kmSub = "sem km coberto";
        if (lAll > 0) { w.liters = liters(lAll) + " L"; w.litersSub = "inclui marcha lenta"; }
        else w.litersSub = "sem litros confiáveis";
        if (km > 0 && l > 0) {
            boolean kmpl = unit == DailyConsumptionModel.Unit.KMPL;
            w.consumption = kmpl ? kmPerL(km / l) + " km/L" : BoardModel.formatDec(100.0 * l / km, 1) + " L/100 km";
            w.consumptionSub = "Σkm ÷ Σlitros";
        }
        if (anyCost) {
            w.cost = (partial ? "≥ " : "") + "R$ " + BoardModel.formatDec(known, 2);
            w.costSub = partial ? "PARCIAL: " + (unpriced == 1 ? "1 viagem" : unpriced + " viagens") + " sem preço" : "custo conhecido";
        } else w.costSub = "sem preço nas viagens";
        w.trend = trend(baseline, km, l);
        return w;
    }

    private static String trend(DailyEconomy.Baseline b, double km, double l) {
        if (km <= 0 || l <= 0) return "Sem consumo calculável nos 7 dias.";
        if (b == null || !b.valid) return "Sem referência semanal" + (b == null || b.reason == null || b.reason.isEmpty() ? "." : ": " + b.reason);
        Double ref = b.l100 != null && b.l100 > 0 ? b.l100 : (b.kmPerL != null && b.kmPerL > 0 ? Double.valueOf(100.0 / b.kmPerL) : null);
        if (ref == null) return "Sem referência semanal.";
        double pct = (100.0 * l / km / ref - 1.0) * 100.0;   // + = gasta mais por km
        String tail = " (referência: 7 dias completos antes de hoje)";
        if (Math.abs(pct) < TREND_BAND_PCT) return "Consumo em linha com a referência" + tail + ".";
        return "Consumo " + BoardModel.formatDec(Math.abs(pct), 0) + "% " + (pct < 0 ? "menor" : "maior") + " que a referência" + tail + ".";
    }

    /** "Simulado" não tem dados: simulado nunca é gravado nem somado ao real (estrutural: gravador e repositório descartam). */
    public static final String SIM_EMPTY = "Dado simulado não é gravado nem somado ao real: não há viagens simuladas para mostrar.";
}
