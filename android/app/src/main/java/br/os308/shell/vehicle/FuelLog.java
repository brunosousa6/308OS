package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import br.os308.shell.core.KeyValueStore;

/**
 * Registro de abastecimentos (digitado pelo usuário) e calibração da VE por tanque cheio. Lógica pura (testada na JVM);
 * persistida como texto em uma chave das Prefs ({@link #KEY}).
 *
 * <p>Método tanque-cheio a tanque-cheio: entre dois abastecimentos COMPLETOS, litros reais = soma dos litros lançados
 * depois do primeiro até o segundo (parciais incluídos); km = diferença do hodômetro. A estimativa do mesmo trecho vem do
 * {@link FuelMeter} (cada lançamento guarda os contadores do momento). Fator = consumo real / consumo estimado (L/100 km)
 * na VE base; só vale com cobertura mínima da estimativa e valores coerentes. Dado simulado NUNCA é aceito.
 */
public final class FuelLog {
    public static final String KEY = "fuel_log";
    public static final int MAX_ENTRIES = 120;
    /** Últimos N intervalos válidos que entram no fator (mais recentes). */
    public static final int CALIB_WINDOW = 5;
    /** Plausibilidade do consumo real de um trecho (L/100 km) e do fator bruto do trecho. */
    static final double MIN_L100 = 2.0, MAX_L100 = 40.0, RAW_FACTOR_MIN = 0.5, RAW_FACTOR_MAX = 2.0;

    /** Um abastecimento. Campos opcionais são null (nunca 0 no lugar de "sem dado"). */
    public static final class Entry {
        public final long atMs;
        public final double liters, odometerKm;
        public final boolean full;
        /** Preço por litro (R$); null = não informado. */
        public final Double pricePerL;
        /** Combustível lançado: % de etanol (30 = gasolina, 65 = meio a meio, 100 = etanol). */
        public final int ethanolPct;
        /** Contadores do {@link FuelMeter} no momento do lançamento (null = sem estimativa). */
        public final Double meterFuelL, meterKm;

        public Entry(long atMs, double liters, double odometerKm, boolean full, Double pricePerL, int ethanolPct,
                     Double meterFuelL, Double meterKm) {
            this.atMs = atMs;
            this.liters = liters;
            this.odometerKm = odometerKm;
            this.full = full;
            this.pricePerL = pricePerL;
            this.ethanolPct = ethanolPct;
            this.meterFuelL = meterFuelL;
            this.meterKm = meterKm;
        }

        /** Motivo da invalidez ou null. O limite de litros segue o tanque do perfil (+25 %). */
        public String validate() {
            if (atMs <= 0) return "data inválida";
            double max = VehicleProfile.get().tankL() * 1.25;
            if (!(liters >= 1 && liters <= max)) return "litros fora de 1 a " + Math.round(max);
            if (!(odometerKm > 0 && odometerKm < 10_000_000)) return "hodômetro inválido";
            if (pricePerL != null && !(pricePerL >= 0.5 && pricePerL <= 30)) return "preço fora de R$ 0,50 a 30,00";
            if (ethanolPct < 0 || ethanolPct > 100) return "combustível inválido";
            if ((meterFuelL == null) != (meterKm == null)) return "contadores incoerentes";
            if (meterFuelL != null && !(meterFuelL >= 0 && meterKm >= 0 && !meterFuelL.isInfinite() && !meterKm.isInfinite()))
                return "contadores inválidos";
            return null;
        }
    }

    public enum AddResult { OK, SIMULATED, INVALID, ODOMETER_NOT_INCREASING, DATE_BEFORE_LAST, FULL }

    /** Trecho entre dois tanques cheios. */
    public static final class Interval {
        public final Entry from, to;
        public final double km, liters;
        /** Consumo real do trecho (km/L). */
        public final double realKmPerL;
        /** Fator bruto (real/estimado, L/100 km) quando há estimativa válida do trecho; senão null. */
        public final Double rawFactor;
        /** true = entra na calibração. */
        public final boolean valid;
        public final String reason;
        /** Custo do trecho (R$) se TODOS os lançamentos tinham preço; senão null. */
        public final Double cost;
        final double estL100;
        final boolean tooShort;

        Interval(Entry from, Entry to, double km, double liters, Double rawFactor, double estL100, boolean valid, String reason, Double cost) {
            this.from = from;
            this.to = to;
            this.km = km;
            this.liters = liters;
            this.realKmPerL = km / liters;
            this.rawFactor = rawFactor;
            this.estL100 = estL100;
            this.valid = valid;
            this.reason = reason;
            this.cost = cost;
            this.tooShort = reason != null && reason.startsWith("trecho curto");
        }
    }

    /** Resumo da calibração e dos custos. */
    public static final class Calibration {
        public final int validIntervals;
        /** Fator da VE (limitado à faixa do perfil) ou null sem intervalo válido. */
        public final Double factor;
        public final Double rawFactor;
        public final boolean clamped;
        /** Consumo real médio de todos os trechos cheio-a-cheio (km/L); null sem trecho. */
        public final Double realKmPerL;
        /** R$/km nos trechos com preço em todos os lançamentos; null sem trecho assim. */
        public final Double costPerKm;
        public final int totalIntervals;

        Calibration(int valid, Double factor, Double raw, boolean clamped, Double realKmPerL, Double costPerKm, int total) {
            this.validIntervals = valid;
            this.factor = factor;
            this.rawFactor = raw;
            this.clamped = clamped;
            this.realKmPerL = realKmPerL;
            this.costPerKm = costPerKm;
            this.totalIntervals = total;
        }
    }

    private final KeyValueStore.Writable store;
    private final List<Entry> entries = new ArrayList<>();

    public FuelLog(KeyValueStore.Writable store) {
        this.store = store;
        reload();
    }

    /** Relê do armazenamento (após importar um backup). */
    public synchronized void reload() {
        entries.clear();
        entries.addAll(parse(store.getString(KEY, "")));
    }

    public synchronized List<Entry> entries() { return Collections.unmodifiableList(new ArrayList<>(entries)); }

    public synchronized int size() { return entries.size(); }

    public synchronized Entry last() { return entries.isEmpty() ? null : entries.get(entries.size() - 1); }

    /**
     * Acrescenta um abastecimento. {@code fromSimulated}: a fonte de dados ativa é simulada => recusado (simulado nunca vira
     * histórico real). Hodômetro estritamente crescente e data não anterior ao último lançamento.
     */
    public synchronized AddResult add(Entry e, boolean fromSimulated) {
        if (fromSimulated) return AddResult.SIMULATED;
        if (e.validate() != null) return AddResult.INVALID;
        Entry l = last();
        if (l != null) {
            if (e.odometerKm <= l.odometerKm) return AddResult.ODOMETER_NOT_INCREASING;
            if (e.atMs < l.atMs) return AddResult.DATE_BEFORE_LAST;
        }
        if (entries.size() >= MAX_ENTRIES) entries.remove(0);
        entries.add(e);
        persist();
        return AddResult.OK;
    }

    public synchronized boolean removeLast() {
        if (entries.isEmpty()) return false;
        entries.remove(entries.size() - 1);
        persist();
        return true;
    }

    /**
     * Lançamentos cuja marca "tanque cheio" pode ser corrigida: só os que têm um tanque cheio DEPOIS. O nível do tanque parte do
     * último cheio, então mudar os anteriores não mexe nele; para o último existe {@link #removeLast}.
     */
    public synchronized List<Entry> fixable() {
        int lastFull = -1;
        for (int i = 0; i < entries.size(); i++) if (entries.get(i).full) lastFull = i;
        return lastFull <= 0 ? new ArrayList<Entry>() : new ArrayList<>(entries.subList(0, lastFull));
    }

    /** Corrige a marca "tanque cheio" de um lançamento de {@link #fixable}; litros, preço e contadores ficam como estavam. */
    public synchronized boolean setFull(long atMs, boolean full) {
        for (Entry f : fixable()) {
            if (f.atMs != atMs || f.full == full) continue;
            entries.set(entries.indexOf(f), new Entry(f.atMs, f.liters, f.odometerKm, full, f.pricePerL, f.ethanolPct, f.meterFuelL, f.meterKm));
            persist();
            return true;
        }
        return false;
    }

    /** Trecho mais recente que não fecha com a estimativa ou com um consumo possível; null = nenhum. */
    public synchronized Interval suspicious() {
        List<Interval> all = intervals();
        for (int i = all.size() - 1; i >= 0; i--) {
            String r = all.get(i).reason;
            if (r != null && r.contains("incoerente")) return all.get(i);
        }
        return null;
    }

    /** Substitui tudo (importação já validada); sem entradas inválidas. */
    public synchronized void replaceAll(List<Entry> list) {
        entries.clear();
        for (Entry e : list) if (e.validate() == null) entries.add(e);
        while (entries.size() > MAX_ENTRIES) entries.remove(0);
        persist();
    }

    private void persist() { store.putString(KEY, serialize(entries)); }

    // ---- texto: "1,atMs,liters,odo,full,price|-,eth,meterFuel|-,meterKm|-" por linha

    static String serialize(List<Entry> list) {
        StringBuilder sb = new StringBuilder();
        for (Entry e : list) {
            sb.append("1,").append(e.atMs).append(',').append(e.liters).append(',').append(e.odometerKm).append(',')
                    .append(e.full ? 1 : 0).append(',').append(e.pricePerL == null ? "-" : e.pricePerL.toString()).append(',')
                    .append(e.ethanolPct).append(',').append(e.meterFuelL == null ? "-" : e.meterFuelL.toString()).append(',')
                    .append(e.meterKm == null ? "-" : e.meterKm.toString()).append('\n');
        }
        return sb.toString();
    }

    /** Linhas inválidas são ignoradas (nunca exceção). */
    static List<Entry> parse(String text) {
        List<Entry> out = new ArrayList<>();
        if (text == null) return out;
        for (String line : text.split("\n")) {
            String[] p = line.trim().split(",", -1);
            if (p.length != 9 || !"1".equals(p[0])) continue;
            try {
                Entry e = new Entry(Long.parseLong(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]), "1".equals(p[4]),
                        p[5].equals("-") ? null : Double.valueOf(p[5]), Integer.parseInt(p[6]),
                        p[7].equals("-") ? null : Double.valueOf(p[7]), p[8].equals("-") ? null : Double.valueOf(p[8]));
                if (e.validate() == null) out.add(e);
            } catch (NumberFormatException ex) {
                // linha ignorada
            }
        }
        return out;
    }

    // ---- cálculo

    /** Trechos tanque-cheio a tanque-cheio (os parciais entre eles somam litros). */
    public synchronized List<Interval> intervals() {
        VehicleProfile p = VehicleProfile.get();
        double minKm = p.num("calibration.min_interval_km"), minCover = p.num("calibration.min_estimate_coverage");
        List<Interval> out = new ArrayList<>();
        Entry base = null;
        double liters = 0;
        boolean allPriced = true;
        double cost = 0;
        for (Entry e : entries) {
            if (base == null) {
                if (e.full) base = e;
                liters = 0;
                allPriced = true;
                cost = 0;
                continue;
            }
            liters += e.liters;
            if (e.pricePerL == null) allPriced = false; else cost += e.liters * e.pricePerL;
            if (!e.full) continue;
            double km = e.odometerKm - base.odometerKm;
            Double raw = null;
            double estL100 = 0;
            String reason = null;
            if (km < minKm) reason = "trecho curto (< " + Math.round(minKm) + " km)";
            double l100 = 100.0 * liters / km;
            if (reason == null && !(l100 >= MIN_L100 && l100 <= MAX_L100)) reason = "consumo real incoerente (perdeu um abastecimento?)";
            if (reason == null) {
                if (base.meterFuelL == null || e.meterFuelL == null) {
                    reason = "sem estimativa no trecho";
                } else {
                    double df = e.meterFuelL - base.meterFuelL, dk = e.meterKm - base.meterKm;
                    if (df <= 0 || dk <= 0) reason = "sem estimativa no trecho";
                    else if (dk < minCover * km) reason = "estimativa cobriu só " + Math.round(100 * dk / km) + " % do trecho";
                    else {
                        estL100 = 100.0 * df / dk;
                        raw = l100 / estL100;
                        if (raw < RAW_FACTOR_MIN || raw > RAW_FACTOR_MAX) {
                            reason = "estimativa incoerente com o real";
                            raw = null;
                        }
                    }
                }
            }
            out.add(new Interval(base, e, km, liters, raw, estL100, reason == null, reason, allPriced ? Double.valueOf(cost) : null));
            base = e;
            liters = 0;
            allPriced = true;
            cost = 0;
        }
        return out;
    }

    /** Calibração e custos com os trechos atuais. */
    public synchronized Calibration calibration() {
        VehicleProfile p = VehicleProfile.get();
        List<Interval> all = intervals();
        double sumKm = 0, sumL = 0, costKm = 0, costSum = 0;
        List<Interval> valid = new ArrayList<>();
        for (Interval i : all) {
            if (i.km <= 0) continue;
            if (i.tooShort) continue;   // trecho curto distorce as médias reais
            sumKm += i.km;
            sumL += i.liters;
            if (i.cost != null) {
                costKm += i.km;
                costSum += i.cost;
            }
            if (i.valid) valid.add(i);
        }
        Double real = sumL > 0 ? Double.valueOf(sumKm / sumL) : null;
        Double costPerKm = costKm > 0 ? Double.valueOf(costSum / costKm) : null;
        if (valid.isEmpty()) return new Calibration(0, null, null, false, real, costPerKm, all.size());
        int from = Math.max(0, valid.size() - CALIB_WINDOW);
        double num = 0, den = 0;
        for (int k = from; k < valid.size(); k++) {
            Interval i = valid.get(k);
            num += i.liters;                       // litros reais do trecho
            den += i.estL100 * i.km / 100.0;       // litros estimados para a MESMA distância (consumo estimado x km reais)
        }
        double raw = num / den;
        double lo = p.num("speed_density.ve_factor_min"), hi = p.num("speed_density.ve_factor_max");
        double f = Math.max(lo, Math.min(hi, raw));
        return new Calibration(valid.size(), f, raw, f != raw, real, costPerKm, all.size());
    }
}
