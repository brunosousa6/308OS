package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * API PURA do motor de viagens para a UI (spec 14): viagem atual "desde a partida" e agregados por período. Sem Android, sem
 * formatação: TODOS os números saem crus (double/long) e nulos quando não existem. Arredondamento e decimal pt-BR são da UI.
 *
 * <p>Regras: nada é zero inventado (sem litros confiáveis = null, não 0); zero km não é zero consumo (marcha lenta tem litros, L/h e
 * custo, com km/L null); a confiança NUNCA é "alta" só por cobertura ({@link Confidence} não tem esse nível): consumo estimado
 * sem calibração validada fica em {@link Confidence#LOW}.
 */
public final class TripStats {
    private TripStats() { }

    /** Nível de confiança do consumo. Sem nível "alto" por desenho: a cobertura mede disponibilidade de amostras, não erro do estimador. */
    public enum Confidence { NONE, LOW, MEDIUM }

    public enum Window { TODAY, DAYS_7, DAYS_30, ALL }

    /** Dado mais velho que isto (ms) = vencido ("Último dado"). */
    public static final long STALE_MS = 10_000;
    /** Distância (km) abaixo da qual a viagem é "só marcha lenta" (km/L não se aplica). */
    public static final double IDLE_ONLY_KM = 0.05;

    /** Viagem atual desde a partida. {@code available=false} = nenhuma viagem aberta (todos os campos nulos/0). */
    public static final class Current {
        public final boolean available;
        /** Distância medida (km); a retida/estimada por velocidade CAN sem nova observação fica em {@link #retainedKm}. */
        public final Double km;
        public final double retainedKm;
        /** Litros contabilizados (estimados e/ou medidos pelo Raise); null sem combustível confiável. */
        public final Double liters;
        /** km/L e L/100 km da base coberta (km com litros ÷ litros desses km); null com menos de 1 km coberto ou litros 0. */
        public final Double kmPerL, l100;
        /** L/h médio nos trechos com combustível conhecido (marcha lenta); null com menos de 1 min conhecido. */
        public final Double litersPerHour;
        /** Custo (R$) quando a cobertura é completa e todos os litros têm preço; null = "—". */
        public final Double costBrl;
        /** Custo dos litros contabilizados mesmo parcial (UI: "~R$ x (parcial)"); null sem preço. */
        public final Double costCoveredBrl;
        public final boolean costPartial;
        public final Double pricePerL;
        /** "usuario", "abastecimento", "misto" (variou na viagem) ou "" (sem preço). */
        public final String priceSrc;
        public final int priceChanges;
        public final long durationMs, engineMs;
        public final MyTrip.FuelBasis basis;
        /** "Estimado", "OEM (medido)", "Estimado + OEM" ou "—". Nunca "medido" para estimativa. */
        public final String sourceLabel;
        public final double coverageTime, coverageDistance;
        public final Confidence confidence;
        /** Idade (ms) do último dado recebido; -1 = desconhecida. */
        public final long dataAgeMs;
        public final boolean stale;
        /** Há ao menos um trecho cheio-a-cheio válido calibrando a estimativa. false = "Precisão não validada". */
        public final boolean calibrated;
        /** Só marcha lenta até agora (sem distância): km/L e L/100 km não se aplicam. */
        public final boolean idleOnly;

        Current(boolean available, Double km, double retainedKm, Double liters, Double kmPerL, Double l100, Double lph, Double cost,
                Double costCovered, boolean costPartial, Double price, String priceSrc, int priceChanges, long durationMs, long engineMs,
                MyTrip.FuelBasis basis, String sourceLabel, double covTime, double covDist, Confidence confidence, long ageMs, boolean stale,
                boolean calibrated, boolean idleOnly) {
            this.available = available;
            this.km = km;
            this.retainedKm = retainedKm;
            this.liters = liters;
            this.kmPerL = kmPerL;
            this.l100 = l100;
            this.litersPerHour = lph;
            this.costBrl = cost;
            this.costCoveredBrl = costCovered;
            this.costPartial = costPartial;
            this.pricePerL = price;
            this.priceSrc = priceSrc;
            this.priceChanges = priceChanges;
            this.durationMs = durationMs;
            this.engineMs = engineMs;
            this.basis = basis;
            this.sourceLabel = sourceLabel;
            this.coverageTime = covTime;
            this.coverageDistance = covDist;
            this.confidence = confidence;
            this.dataAgeMs = ageMs;
            this.stale = stale;
            this.calibrated = calibrated;
            this.idleOnly = idleOnly;
        }
    }

    private static final Current NONE = new Current(false, null, 0, null, null, null, null, null, null, false, null, "", 0, 0, 0,
            MyTrip.FuelBasis.UNKNOWN, "—", 0, 0, Confidence.NONE, -1, false, false, false);

    /**
     * @param open viagem aberta (tipicamente {@code MyTripService.get().recorder().current()}) ou qualquer {@link MyTrip}; null = nenhuma
     * @param lastDataAgeMs idade do último dado recebido (agora - último tick), -1 = desconhecida
     * @param ledger {@link CalibrationLedger#entries}: a calibração é avaliada POR VIAGEM pelo coeficiente com que ela foi estimada
     */
    public static Current current(MyTrip open, long lastDataAgeMs, List<CalibrationLedger.Entry> ledger) {
        if (open == null) return NONE;
        boolean calibrated = isCalibrated(open, ledger);
        boolean hasFuel = open.hasFuel();
        Double liters = hasFuel ? Double.valueOf(open.fuelL()) : null;
        Double kmPerL = open.avgKmPerL();
        Double l100 = kmPerL == null ? null : Double.valueOf(100.0 / kmPerL);
        Double covered = hasFuel ? open.costCovered() : null;
        Double cost = hasFuel ? open.cost() : null;
        boolean partial = covered != null && cost == null;
        MyTrip.FuelBasis basis = hasFuel ? open.fuelBasis() : MyTrip.FuelBasis.UNKNOWN;   // litros soltos sem base de combustível não são "Estimado"
        boolean stale = lastDataAgeMs < 0 || lastDataAgeMs > STALE_MS;
        return new Current(true, open.distKm, open.retainedKm, liters, kmPerL, l100, hasFuel ? open.litersPerHour() : null, cost, covered, partial,
                open.avgPricePerL(), open.priceSrc == null ? "" : open.priceSrc, open.priceChanges, open.durationMs(), open.engineMs, basis,
                sourceLabel(basis), open.legacyFuel() ? open.coverageTotal() : open.coverageTime(), open.coverageTotal(),
                confidence(open, calibrated), lastDataAgeMs, stale, calibrated, open.distKm < IDLE_ONLY_KM);
    }

    /**
     * A estimativa desta viagem usou um coeficiente de calibração VALIDADO? Lê {@code calib=N} de {@code fuelParams} (todas as ocorrências:
     * se o coeficiente mudou no meio, todos têm de valer); vale se a versão N existe no livro com ao menos 1 trecho cheio-a-cheio.
     * Sem {@code calib=} (viagens anteriores ao CALC 4) = não calibrada. Uma calibração aplicada DEPOIS nunca promove viagens antigas.
     */
    public static boolean isCalibrated(MyTrip t, List<CalibrationLedger.Entry> ledger) {
        String p = t.fuelParams;
        if (p == null || ledger == null || ledger.isEmpty()) return false;
        int i = 0;
        boolean any = false;
        while ((i = p.indexOf("calib=", i)) >= 0) {
            int j = i + 6, e = j;
            while (e < p.length() && Character.isDigit(p.charAt(e))) e++;
            if (e == j || e - j > 6) return false;
            int v = Integer.parseInt(p.substring(j, e));
            boolean ok = false;
            if (v > 0) for (CalibrationLedger.Entry en : ledger) if (en.version == v && en.intervals > 0) ok = true;
            if (!ok) return false;
            any = true;
            i = e;
        }
        return any;
    }

    static String sourceLabel(MyTrip.FuelBasis b) {
        switch (b) {
            case ESTIMATED: return "Estimado";
            case MEASURED: return "Medido pelo carro";
            case MIXED: return "Estimado + medido";
            default: return "—";
        }
    }

    /**
     * Sem combustível = NONE. MEDIUM exige cobertura completa E (valor medido pelo Raise OU estimativa calibrada). Todo o resto = LOW.
     * Cobertura de 100% de amostras com estimativa não calibrada continua LOW.
     */
    public static Confidence confidence(MyTrip t, List<CalibrationLedger.Entry> ledger) {
        return confidence(t, isCalibrated(t, ledger));
    }

    static Confidence confidence(MyTrip t, boolean calibrated) {
        MyTrip.FuelBasis b = t.fuelBasis();
        if (!t.hasFuel() || b == MyTrip.FuelBasis.UNKNOWN) return Confidence.NONE;
        if (!t.fuelComplete()) return Confidence.LOW;
        boolean basisOk = b == MyTrip.FuelBasis.MEASURED || calibrated;
        return basisOk ? Confidence.MEDIUM : Confidence.LOW;
    }

    // ---- agregados

    /** Uma viagem na série dos gráficos (ordem cronológica). */
    public static final class TripPoint {
        public final String id;
        public final long startMs;
        public final double km;
        public final Double liters, kmPerL, l100, costBrl, costPerKm;
        /** Média móvel de km/L dos 7 e dos 30 dias até esta viagem (ΣkmCobertos/Σlitros; nunca média de médias); null sem 1 km coberto. */
        public final Double ma7KmPerL, ma30KmPerL;
        public final Confidence confidence;
        public final boolean idleOnly, costPartial;

        TripPoint(MyTrip t, Double ma7, Double ma30, List<CalibrationLedger.Entry> ledger) {
            id = t.id;
            startMs = t.startMs;
            km = t.distKm;
            liters = t.hasFuel() ? Double.valueOf(t.fuelL()) : null;
            kmPerL = t.avgKmPerL();
            l100 = kmPerL == null ? null : Double.valueOf(100.0 / kmPerL);
            costBrl = t.hasFuel() ? t.cost() : null;
            costPartial = t.hasFuel() && costBrl == null && t.costCovered() != null;
            costPerKm = costBrl != null && t.distKm >= IDLE_ONLY_KM ? Double.valueOf(costBrl / t.distKm) : null;
            ma7KmPerL = ma7;
            ma30KmPerL = ma30;
            confidence = confidence(t, ledger);
            idleOnly = t.distKm < IDLE_ONLY_KM;
        }
    }

    public static final class DayKm {
        public final long dayStartMs;
        public final double km;

        DayKm(long d, double km) { this.dayStartMs = d; this.km = km; }
    }

    public static final class Aggregate {
        public final Window window;
        /** Início da janela (início do dia local); Long.MIN_VALUE em ALL. */
        public final long fromMs;
        public final int trips;
        public final double km, liters, fuelKm;
        public final long durationMs;
        /** ΣkmCobertos/Σlitros (nunca média dos km/L das viagens); null sem 1 km coberto. */
        public final Double kmPerL, l100;
        /** Σ custo das viagens com custo completo (R$); null se nenhuma tem. */
        public final Double costBrl;
        /** R$/km = Σcusto ÷ Σkm das viagens que têm custo; null sem elas. */
        public final Double costPerKm;
        /** km por dia do período (km ÷ dias da janela; em ALL, dias desde a primeira viagem); null sem viagens. */
        public final Double kmPerDay;
        public final int periodDays;
        /** Viagens sem custo (sem preço, parcial ou sem combustível): o total em R$ é só das demais. */
        public final int tripsWithoutCost;
        /** Viagens cujo preço é o PADRÃO antigo (6,00 "padrao" das versões anteriores): preço assumido, não informado. */
        public final int tripsWithAssumedPrice;
        public final int idleOnlyTrips;
        public final Confidence confidence;
        public final List<TripPoint> perTrip;
        public final List<DayKm> kmPerDaySeries;
        /** Litros e custo por dia/semana (seg-dom)/mês; mais recente primeiro. */
        public final List<TripSummaries.Bucket> daily, weekly, monthly;

        Aggregate(Window w, long from, int trips, double km, double liters, double fuelKm, long dur, Double kmPerL, Double cost, Double costPerKm,
                  Double kmPerDay, int days, int noCost, int assumed, int idle, Confidence conf, List<TripPoint> pts, List<DayKm> dk,
                  List<TripSummaries.Bucket> d, List<TripSummaries.Bucket> wk, List<TripSummaries.Bucket> mo) {
            window = w; fromMs = from; this.trips = trips; this.km = km; this.liters = liters; this.fuelKm = fuelKm; durationMs = dur;
            this.kmPerL = kmPerL; l100 = kmPerL == null ? null : Double.valueOf(100.0 / kmPerL);
            costBrl = cost; this.costPerKm = costPerKm; this.kmPerDay = kmPerDay; periodDays = days; tripsWithoutCost = noCost;
            tripsWithAssumedPrice = assumed; idleOnlyTrips = idle; confidence = conf;
            perTrip = pts; kmPerDaySeries = dk; daily = d; weekly = wk; monthly = mo;
        }
    }

    /**
     * Agregados Hoje/7 dias/30 dias/Tudo (dias de calendário LOCAL: "Hoje" = desde 00:00; 7 dias = hoje + 6 anteriores). Viagens
     * simuladas ficam de fora. A lista de entrada pode vir em qualquer ordem.
     */
    public static Aggregate aggregate(List<MyTrip> all, Window w, long nowMs, TimeZone tz, List<CalibrationLedger.Entry> ledger) {
        List<MyTrip> real = new ArrayList<>();
        for (MyTrip t : all) if (t != null && !t.simulated && t.closed) real.add(t);
        Collections.sort(real, new Comparator<MyTrip>() {
            @Override public int compare(MyTrip a, MyTrip b) { return Long.compare(a.startMs, b.startMs); }
        });
        long today = TripSummaries.periodStart(nowMs, TripSummaries.Period.DAY, tz);
        long from;
        int days;
        switch (w) {
            case TODAY: from = today; days = 1; break;
            case DAYS_7: from = addDays(today, -6, tz); days = 7; break;
            case DAYS_30: from = addDays(today, -29, tz); days = 30; break;
            default:
                from = Long.MIN_VALUE;
                days = real.isEmpty() ? 0 : Math.max(1, daysBetween(TripSummaries.periodStart(real.get(0).startMs, TripSummaries.Period.DAY, tz), today, tz) + 1);
        }
        List<MyTrip> in = new ArrayList<>();
        for (MyTrip t : real) if (t.startMs >= from) in.add(t);
        double km = 0, liters = 0, fuelKm = 0, costSum = 0, costKm = 0;
        long dur = 0;
        int withCost = 0, noCost = 0, assumed = 0, idle = 0;
        java.util.Map<Long, Double> perDay = new java.util.TreeMap<>();
        List<TripPoint> pts = new ArrayList<>();
        boolean anyFuel = false, allMediumOrBetter = true;
        for (MyTrip t : in) {
            km += t.distKm;
            dur += t.durationMs();
            if (t.hasFuel()) {
                liters += t.fuelL();
                fuelKm += t.fuelKm();
                anyFuel = true;
            }
            if (confidence(t, ledger) != Confidence.MEDIUM) allMediumOrBetter = false;
            Double c = t.hasFuel() ? t.cost() : null;
            if (c != null) {
                costSum += c;
                costKm += t.distKm >= IDLE_ONLY_KM ? t.distKm : 0;
                withCost++;
            } else {
                noCost++;
            }
            if ("padrao".equals(t.priceSrc)) assumed++;
            if (t.distKm < IDLE_ONLY_KM) idle++;
            long d = TripSummaries.periodStart(t.startMs, TripSummaries.Period.DAY, tz);
            Double prev = perDay.get(d);
            perDay.put(d, (prev == null ? 0 : prev) + t.distKm);
            pts.add(new TripPoint(t, movingKmPerL(real, t.startMs, 7, tz), movingKmPerL(real, t.startMs, 30, tz), ledger));
        }
        List<DayKm> series = new ArrayList<>();
        for (java.util.Map.Entry<Long, Double> e : perDay.entrySet()) series.add(new DayKm(e.getKey(), e.getValue()));
        Double kmPerL = fuelKm >= MyTrip.MIN_FUEL_KM && liters > 0 ? Double.valueOf(fuelKm / liters) : null;
        Double cost = withCost > 0 ? Double.valueOf(costSum) : null;
        Double costPerKm = withCost > 0 && costKm > 0 ? Double.valueOf(costSum / costKm) : null;
        Double kmPerDay = days > 0 && !in.isEmpty() ? Double.valueOf(km / days) : null;
        Confidence conf = !anyFuel ? Confidence.NONE : allMediumOrBetter ? Confidence.MEDIUM : Confidence.LOW;
        return new Aggregate(w, from, in.size(), km, liters, fuelKm, dur, kmPerL, cost, costPerKm, kmPerDay, days, noCost, assumed, idle, conf, pts,
                series, TripSummaries.group(in, TripSummaries.Period.DAY, tz), TripSummaries.group(in, TripSummaries.Period.WEEK, tz),
                TripSummaries.group(in, TripSummaries.Period.MONTH, tz));
    }

    /** Média móvel de km/L: viagens com início em (ref - dias, ref] (dias corridos); ΣkmCobertos ÷ Σlitros; null sem 1 km coberto. */
    static Double movingKmPerL(List<MyTrip> sortedAsc, long refMs, int days, TimeZone tz) {
        long lo = refMs - days * 86_400_000L;
        double km = 0, l = 0;
        for (MyTrip t : sortedAsc) {
            if (t.startMs > refMs) break;
            if (t.startMs <= lo || !t.hasFuel()) continue;
            km += t.fuelKm();
            l += t.fuelL();
        }
        return km >= MyTrip.MIN_FUEL_KM && l > 0 ? Double.valueOf(km / l) : null;
    }

    private static long addDays(long dayStartMs, int n, TimeZone tz) {
        Calendar c = Calendar.getInstance(tz, Locale.ROOT);
        c.setTimeInMillis(dayStartMs);
        c.add(Calendar.DAY_OF_MONTH, n);
        return c.getTimeInMillis();
    }

    private static int daysBetween(long fromDayStart, long toDayStart, TimeZone tz) {
        Calendar c = Calendar.getInstance(tz, Locale.ROOT);
        c.setTimeInMillis(fromDayStart);
        int n = 0;
        while (c.getTimeInMillis() < toDayStart && n < 100_000) {
            c.add(Calendar.DAY_OF_MONTH, 1);
            n++;
        }
        return n;
    }
}
