package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Série de 7 dias locais (D-6..D, hoje PARCIAL) e referência semanal (7 dias completos anteriores a hoje) para barras e ECO (R2).
 * Lógica pura (sem Android/SQLite). Regras: {@code L/100 = 100 x SL / Skm} e {@code km/L = Skm / SL} (nunca média de médias); a
 * contabilidade de litros/km vem de {@link MyTrip#fuelL()}/{@link MyTrip#fuelKm()}; por padrão só viagens REAIS entram (a fábrica com
 * {@code simulatedWorld} monta tudo só com as do mesmo mundo: real nunca mistura com simulado); o dia é o dia LOCAL
 * do INÍCIO da viagem fechada (viagem que cruza 00:00 vai para o dia da partida); limites de dia por {@link Calendar} no fuso (DST),
 * nunca {@code n x 86 400 000}. Marcha lenta: os litros contam no dia; sem km coberto (&lt; {@link EcoPolicy#idleKm}) não há L/100 nem barra.
 */
public final class DailyEconomy {
    public static final int DAYS = 7;

    /** Um dia local. Campos públicos mutáveis só para montar fixtures de teste; {@link #build} entrega instâncias prontas. */
    public static final class Day {
        public long dayStartMs;
        /** Viagens reais fechadas que começaram neste dia (inclui as sem combustível válido). */
        public int trips;
        /** Destas, as com combustível válido (contam em km/litros). */
        public int tripsWithFuel;
        /** SfuelKm válidos (km COM dado de combustível). */
        public double km;
        /** SfuelL válidos, inclui marcha lenta. */
        public double liters;
        /** null sem km coberto (dia sem viagem, só marcha lenta ou sem dado): a barra fica ausente, nunca 0. */
        public Double l100;
        public Double kmPerL;
        /** Soma dos custos só das viagens precificadas; null se nenhuma tem preço. Nunca é o total quando {@link #costPartial}. */
        public Double costKnownBrl;
        public boolean costPartial;
        public int tripsWithoutPrice;
        /** SfuelKm / SdistKm das viagens com combustível (0 sem distância). */
        public double coverage;
        /** Pior confiança entre as viagens com combustível; NONE sem viagem com combustível. */
        public TripStats.Confidence confidence = TripStats.Confidence.NONE;
        /** "Estimado", "OEM (medido)", "Estimado + OEM" ou "—". */
        public String sourceLabel = "—";
        /** Dia de hoje: parcial (viagens ainda por vir / viagem aberta fora desta série). */
        public boolean today;

        public boolean hasBar() { return l100 != null && !Double.isNaN(l100); }
    }

    /** Referência dos 7 dias locais COMPLETOS anteriores a hoje (meia-noite D-7 .. meia-noite D, exclusivo). */
    public static final class Baseline {
        public boolean valid;
        /** pt-BR; só quando inválida. */
        public String reason = "";
        /** Nota pt-BR sobre exclusões/comparabilidade (vale também para referência válida); "" se nada a dizer. */
        public String note = "";
        /** null quando inválida (nenhum número de referência é inventado). */
        public Double l100;
        public Double kmPerL;
        public int trips, days;
        public double km, liters;
        /** Viagens reais fechadas na janela que NÃO entraram (inelegíveis ou de outra fonte/calibração). */
        public int excluded;
        public String sourceLabel = "—";
        /** Origem e calibração das viagens da referência: só são comparáveis viagens da mesma origem e mesmo status de calibração. */
        public MyTrip.FuelBasis basis;
        public boolean calibrated;
        public long fromMs, toMs;
        public int policyVersion;
    }

    /**
     * Referência ECO semanal (EcoWeekly): Σkm ÷ Σlitros dos dias COMPLETOS D-7..D-1 (hoje fora) com combustível válido. É a MESMA agregação por
     * dia das barras ({@link Day}); a tela de 7 dias e o card ECO da Home leem este objeto (um valor só).
     */
    public static final class WeekRef {
        /** Cobertura mínima: >= 3 dias válidos OU >= 30 km somados. */
        public static final int MIN_DAYS = 3;
        public static final double MIN_KM = 30.0;
        public final int validDays;
        public final double km, liters;
        /** null se a cobertura mínima não foi atingida (nenhum número é inventado). */
        public final Double kmPerL;
        public final long fromMs, toMs;
        /** Mundo da referência: true = montada só com viagens SIMULADAS (nunca comparável com viagem real, e vice-versa). */
        public final boolean simulated;
        /** Diagnóstico (D-7..D-1): viagens sem combustível válido que ficaram de fora. */
        public final int discardedNoFuel;
        /** Diagnóstico: viagens com combustível, mas em dia sem km suficiente (&lt; {@link EcoPolicy#idleKm}) para valer como dia da referência. */
        public final int discardedShortDay;
        /** Diagnóstico: viagens do OUTRO mundo (real x simulado) na janela, que a regra de mesmo mundo deixou de fora. */
        public final int otherWorldTrips;

        WeekRef(int validDays, double km, double liters, Double kmPerL, long fromMs, long toMs, boolean simulated,
                int discardedNoFuel, int discardedShortDay, int otherWorldTrips) {
            this.validDays = validDays;
            this.km = km;
            this.liters = liters;
            this.kmPerL = kmPerL;
            this.fromMs = fromMs;
            this.toMs = toMs;
            this.simulated = simulated;
            this.discardedNoFuel = discardedNoFuel;
            this.discardedShortDay = discardedShortDay;
            this.otherWorldTrips = otherWorldTrips;
        }

        public boolean valid() { return kmPerL != null; }

        /**
         * Referência a partir de totais prontos (pré-visualizações e fixtures de teste; produção usa {@link #build}). Aplica a mesma
         * cobertura mínima ({@link #MIN_DAYS} dias OU {@link #MIN_KM} km); sem descartes registrados.
         */
        public static WeekRef fromTotals(int validDays, double km, double liters, long fromMs, long toMs, boolean simulated) {
            boolean ok = (validDays >= MIN_DAYS || km >= MIN_KM) && km > 0 && liters > 0;
            return new WeekRef(validDays, km, liters, ok ? Double.valueOf(km / liters) : null, fromMs, toMs, simulated, 0, 0, 0);
        }

        /** Viagens do mesmo mundo na janela que NÃO entraram na referência. */
        public int discardedTrips() { return discardedNoFuel + discardedShortDay; }

        /** pt-BR para diagnóstico; "" se nada foi descartado. */
        public String discardSummary() {
            StringBuilder sb = new StringBuilder();
            if (discardedNoFuel > 0) sb.append(discardedNoFuel).append(" viagem(ns) sem combustível válido");
            if (discardedShortDay > 0) {
                if (sb.length() > 0) sb.append("; ");
                sb.append(discardedShortDay).append(" viagem(ns) em dia com km insuficiente");
            }
            if (otherWorldTrips > 0) {
                if (sb.length() > 0) sb.append("; ");
                sb.append(otherWorldTrips).append(simulated ? " viagem(ns) reais ignoradas (mundo simulado)" : " viagem(ns) simuladas ignoradas");
            }
            return sb.toString();
        }

        /** @param prior os 7 dias completos anteriores a hoje (nunca inclui hoje) */
        static WeekRef of(List<Day> prior, long fromMs, long toMs, boolean simulated, int discardedNoFuel, int otherWorldTrips) {
            int n = 0, shortDay = 0;
            double km = 0, l = 0;
            for (Day d : prior) {
                if (d.tripsWithFuel > 0 && d.hasBar() && d.km > 0 && d.liters > 0) { n++; km += d.km; l += d.liters; }
                else shortDay += d.tripsWithFuel;
            }
            boolean ok = (n >= MIN_DAYS || km >= MIN_KM) && km > 0 && l > 0;
            return new WeekRef(n, km, l, ok ? Double.valueOf(km / l) : null, fromMs, toMs, simulated, discardedNoFuel, shortDay, otherWorldTrips);
        }
    }

    public final List<Day> days;
    public final Baseline baseline;
    public final WeekRef weekRef;
    /** Viagens reais fechadas dos 7 dias exibidos sem combustível válido (não entram em km/litros). */
    public final int excludedTrips;

    DailyEconomy(List<Day> days, Baseline baseline, int excludedTrips, WeekRef weekRef) {
        this.weekRef = weekRef;
        this.days = days;
        this.baseline = baseline;
        this.excludedTrips = excludedTrips;
    }

    /**
     * @param closed viagens (qualquer ordem; as abertas/simuladas/nulas são ignoradas)
     * @param nowMs relógio civil atual (define "hoje")
     * @param tz fuso do aparelho
     * @param ledger {@link CalibrationLedger#entries}; pode ser null
     */
    public static DailyEconomy build(List<MyTrip> closed, long nowMs, TimeZone tz, List<CalibrationLedger.Entry> ledger, EcoPolicy p) {
        return build(closed, nowMs, tz, ledger, p, false);
    }

    /**
     * Igual a {@link #build(List, long, TimeZone, List, EcoPolicy)}, mas escolhendo o MUNDO: {@code simulatedWorld=false} usa só viagens reais
     * (produção), {@code true} só as simuladas (viagem atual simulada: referência coerente, nunca misturada com o histórico real).
     * {@link WeekRef#simulated} registra o mundo; {@link EcoWeekly#evaluate} só compara referência e viagem do mesmo mundo.
     */
    public static DailyEconomy build(List<MyTrip> closed, long nowMs, TimeZone tz, List<CalibrationLedger.Entry> ledger, EcoPolicy p,
                                     boolean simulatedWorld) {
        if (p == null) p = EcoPolicy.DEFAULT;
        if (tz == null) tz = TimeZone.getDefault();
        List<MyTrip> real = new ArrayList<>();
        List<MyTrip> otherWorld = new ArrayList<>();
        if (closed != null) for (MyTrip t : closed) {
            if (t == null || !t.closed) continue;
            if (t.simulated == simulatedWorld) real.add(t); else otherWorld.add(t);
        }

        // limites: starts[0..7] = início de D-7 .. D, starts[8] = início de amanhã (7 dias de barras = índices 1..7)
        long[] starts = new long[DAYS + 2];
        Calendar c = Calendar.getInstance(tz, Locale.ROOT);
        c.setTimeInMillis(nowMs);
        int y = c.get(Calendar.YEAR), m = c.get(Calendar.MONTH), d = c.get(Calendar.DAY_OF_MONTH);
        for (int i = 0; i < starts.length; i++) starts[i] = dayStart(tz, y, m, d + (i - DAYS));   // i=7 -> hoje

        // all = D-7..D (8 dias): D-7..D-1 alimentam a referência ECO ({@link WeekRef}); D-6..D são as barras exibidas
        List<Day> all = new ArrayList<>(DAYS + 1);
        for (int i = 0; i <= DAYS; i++) {
            Day day = new Day();
            day.dayStartMs = starts[i];
            day.today = i == DAYS;
            all.add(day);
        }
        int excluded = 0, refNoFuel = 0, otherInWindow = 0;
        for (MyTrip t : otherWorld) if (t.startMs >= starts[0] && t.startMs < starts[DAYS]) otherInWindow++;
        double[] distKm = new double[DAYS + 1];
        double[] fuelKmSum = new double[DAYS + 1];
        boolean[] est = new boolean[DAYS + 1], meas = new boolean[DAYS + 1];
        for (MyTrip t : real) {
            int idx = indexOf(starts, 0, DAYS + 1, t.startMs);
            if (idx < 0) continue;
            Day day = all.get(idx);
            day.trips++;
            double km = t.fuelKm(), l = t.fuelL();
            if (!t.hasFuel() || !EcoPolicy.finite(km) || !EcoPolicy.finite(l) || km < 0 || !(l > 0)) {
                if (idx >= 1) excluded++;
                if (idx < DAYS) refNoFuel++;   // janela da referência: D-7..D-1
                continue;
            }
            int k = idx;
            day.tripsWithFuel++;
            day.km += km;
            day.liters += l;
            if (EcoPolicy.finite(t.distKm) && t.distKm > 0) distKm[k] += t.distKm;
            fuelKmSum[k] += km;
            MyTrip.FuelBasis b = t.fuelBasis();
            if (b == MyTrip.FuelBasis.ESTIMATED || b == MyTrip.FuelBasis.MIXED) est[k] = true;
            if (b == MyTrip.FuelBasis.MEASURED || b == MyTrip.FuelBasis.MIXED) meas[k] = true;
            TripStats.Confidence conf = TripStats.confidence(t, ledger);
            day.confidence = day.tripsWithFuel == 1 ? conf : worst(day.confidence, conf);
            Double cost = t.costCovered();
            if (cost == null || !EcoPolicy.finite(cost)) {
                day.tripsWithoutPrice++;
            } else {
                day.costKnownBrl = (day.costKnownBrl == null ? 0.0 : day.costKnownBrl) + cost;
                if (t.cost() == null) day.costPartial = true;   // preço conhecido, mas litros só de parte da viagem
            }
        }
        for (int k = 0; k <= DAYS; k++) {
            Day day = all.get(k);
            if (day.tripsWithoutPrice > 0 && day.costKnownBrl != null) day.costPartial = true;
            if (day.tripsWithoutPrice > 0 && day.costKnownBrl == null) day.costPartial = false;   // sem nenhum preço: custo ausente, não "parcial"
            if (day.km >= p.idleKm && day.liters > 0) {
                day.l100 = 100.0 * day.liters / day.km;
                day.kmPerL = day.km / day.liters;
            }
            day.coverage = distKm[k] > 0 ? Math.min(1.0, fuelKmSum[k] / distKm[k]) : 0;
            day.sourceLabel = est[k] && meas[k] ? "Estimado + medido" : est[k] ? "Estimado" : meas[k] ? "Medido pelo carro" : "—";
        }
        List<Day> days = new ArrayList<>(all.subList(1, DAYS + 1));
        return new DailyEconomy(Collections.unmodifiableList(days), baseline(real, starts, ledger, p), excluded,
                WeekRef.of(all.subList(0, DAYS), starts[0], starts[DAYS], simulatedWorld, refNoFuel, otherInWindow));
    }

    // ---- referência

    private static Baseline baseline(List<MyTrip> real, long[] starts, List<CalibrationLedger.Entry> ledger, EcoPolicy p) {
        final long from = starts[0], to = starts[DAYS];
        Baseline b = new Baseline();
        b.fromMs = from;
        b.toMs = to;
        b.policyVersion = EcoPolicy.VERSION;
        // grupo de comparabilidade = origem do combustível + calibrada ou não
        final int NB = MyTrip.FuelBasis.values().length;
        double[] gKm = new double[NB * 2], gL = new double[NB * 2];
        int[] gTrips = new int[NB * 2];
        List<List<Long>> gStarts = new ArrayList<>();
        for (int i = 0; i < NB * 2; i++) gStarts.add(new ArrayList<Long>());
        int inWindow = 0;
        for (MyTrip t : real) {
            if (t.startMs < from || t.startMs >= to) continue;
            inWindow++;
            if (!p.eligibleForBaseline(t, ledger)) continue;
            int g = t.fuelBasis().ordinal() * 2 + (TripStats.isCalibrated(t, ledger) ? 1 : 0);
            gKm[g] += t.fuelKm();
            gL[g] += t.fuelL();
            gTrips[g]++;
            gStarts.get(g).add(t.startMs);
        }
        int eligible = 0, groupsUsed = 0;
        for (int g = 0; g < NB * 2; g++) { eligible += gTrips[g]; if (gTrips[g] > 0) groupsUsed++; }

        // dias locais distintos de cada grupo (pelos limites de dia calculados por Calendar)
        int[] gDays = new int[NB * 2];
        for (int g = 0; g < NB * 2; g++) gDays[g] = distinctDays(gStarts.get(g), starts);
        int best = -1;
        for (int g = 0; g < NB * 2; g++) {   // 1) grupos que cumprem o mínimo, o de mais km vence; 2) senão o de mais km, para explicar
            if (gTrips[g] == 0) continue;
            boolean ok = meets(gTrips[g], gDays[g], gKm[g], p);
            boolean bestOk = best >= 0 && meets(gTrips[best], gDays[best], gKm[best], p);
            if (best < 0 || (ok && !bestOk) || (ok == bestOk && gKm[g] > gKm[best])) best = g;
        }
        if (best < 0) {
            b.excluded = inWindow;
            b.reason = "Ainda sem histórico comparável: nenhuma viagem elegível nos 7 dias anteriores.";
            b.note = inWindow > 0 ? inWindow + " viagem(ns) excluída(s) (poucos km, cobertura baixa ou origem desconhecida)." : "";
            return b;
        }
        b.basis = MyTrip.FuelBasis.values()[best / 2];
        b.calibrated = (best % 2) == 1;
        b.sourceLabel = TripStats.sourceLabel(b.basis);
        b.trips = gTrips[best];
        b.days = gDays[best];
        b.km = gKm[best];
        b.liters = gL[best];
        b.excluded = inWindow - gTrips[best];
        StringBuilder note = new StringBuilder();
        if (b.excluded > 0) note.append(b.excluded).append(" viagem(ns) excluída(s)");
        if (groupsUsed > 1) {
            if (note.length() > 0) note.append("; ");
            note.append("fontes/calibrações mistas: só a mais frequente em km (").append(b.sourceLabel).append(b.calibrated ? ", calibrada" : ", não calibrada").append(") compõe a referência");
        }
        b.note = note.length() == 0 ? "" : note.append('.').toString();
        if (b.trips < p.minBaselineTrips) {
            b.reason = "Histórico insuficiente: " + b.trips + " de " + p.minBaselineTrips + " viagens elegíveis.";
        } else if (b.days < p.minBaselineDays) {
            b.reason = "Viagens em apenas " + b.days + " dia(s): são necessários " + p.minBaselineDays + " dias distintos.";
        } else if (!(b.km >= p.minBaselineKm)) {
            b.reason = "Distância insuficiente: " + oneDec(b.km) + " de " + oneDec(p.minBaselineKm) + " km com dado de combustível.";
        } else if (b.liters > 0) {
            b.valid = true;
            b.l100 = 100.0 * b.liters / b.km;
            b.kmPerL = b.km / b.liters;
        }
        if (!b.valid && b.reason.isEmpty()) b.reason = "Ainda sem histórico comparável.";
        return b;
    }

    private static boolean meets(int trips, int days, double km, EcoPolicy p) {
        return trips >= p.minBaselineTrips && days >= p.minBaselineDays && km >= p.minBaselineKm;
    }

    private static int distinctDays(List<Long> startsMs, long[] bounds) {
        java.util.HashSet<Integer> set = new java.util.HashSet<>();
        for (Long s : startsMs) set.add(indexOf(bounds, 0, DAYS, s));
        return set.size();
    }

    // ---- calendário

    /** Primeira hora do dia local (y/m/d, com dia fora do mês normalizado). Em DST sem 00:00 (ex.: Sao_Paulo antes de 2019) devolve 01:00. */
    static long dayStart(TimeZone tz, int y, int m, int d) {
        Calendar c = Calendar.getInstance(tz, Locale.ROOT);
        c.clear();
        c.set(y, m, d, 0, 0, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** Índice i tal que a[i] <= ms < a[i+1] para i em [lo, hi) ou -1. */
    private static int indexOf(long[] a, int lo, int hi, long ms) {
        for (int i = lo; i < hi; i++) if (ms >= a[i] && ms < a[i + 1]) return i;
        return -1;
    }

    private static TripStats.Confidence worst(TripStats.Confidence a, TripStats.Confidence b) {
        return a.ordinal() <= b.ordinal() ? a : b;
    }

    private static String oneDec(double v) { return String.format(Locale.ROOT, "%.1f", v).replace('.', ','); }
}
