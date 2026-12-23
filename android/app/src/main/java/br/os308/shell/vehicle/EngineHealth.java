package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Saúde do motor por COMPARAÇÃO com ele mesmo: resume cada viagem e avisa quando a de hoje foge do costume deste carro, com o mesmo
 * combustível. Não diz qual peça falhou. Só usa leitura real que o OBD já entrega: água, correção longa e curta, rotação, velocidade.
 */
public final class EngineHealth {
    /** Resumo de uma viagem. Campo null = não deu para medir nesta viagem. */
    public static final class Trip {
        public final long endedAtMs;
        public final int ethanolPct;
        /** Média da correção longa e da curta, com o motor quente e andando (%). */
        public final Double longTrim, shortTrim;
        /** Segundos até a água chegar a 75 °C, só quando partiu fria (30 °C ou menos). */
        public final Double warmupS;
        public final Double maxWaterC;
        /** Quanto a marcha lenta oscila (desvio, rpm), motor quente e parado. */
        public final Double idleJitter;

        public Trip(long endedAtMs, int ethanolPct, Double longTrim, Double shortTrim, Double warmupS, Double maxWaterC, Double idleJitter) {
            this.endedAtMs = endedAtMs;
            this.ethanolPct = ethanolPct;
            this.longTrim = longTrim;
            this.shortTrim = shortTrim;
            this.warmupS = warmupS;
            this.maxWaterC = maxWaterC;
            this.idleJitter = idleJitter;
        }

        String save() {
            return endedAtMs + "," + ethanolPct + "," + f(longTrim) + "," + f(shortTrim) + "," + f(warmupS) + "," + f(maxWaterC) + "," + f(idleJitter);
        }

        private static String f(Double d) { return d == null ? "" : String.format(Locale.US, "%.2f", d); }
    }

    public enum Finding { FUEL_ADDING, FUEL_REMOVING, SLOW_WARMUP, HOTTER, ROUGH_IDLE }

    static final double HOT_C = 80, COLD_START_C = 30, WARM_C = 75;
    static final int MIN_SAMPLES = 40, KEEP = 40, MIN_HISTORY = 6, STREAK = 3;

    private final List<Trip> trips = new ArrayList<>();
    // viagem em curso
    private double sumL, sumS, sumI, sumI2, maxC = -100;
    private int nL, nS, nI;
    private long startAt = Long.MIN_VALUE;
    private Double warm;
    private boolean coldStart;

    /** Uma chamada por leitura nova; null = sem dado agora. */
    public void onSample(long atMs, Double waterC, Double rpm, Double kmh, Double longPct, Double shortPct) {
        if (waterC == null || rpm == null || rpm < 400) return;
        if (startAt == Long.MIN_VALUE) { startAt = atMs; coldStart = waterC <= COLD_START_C; }
        maxC = Math.max(maxC, waterC);
        if (coldStart && warm == null && waterC >= WARM_C) warm = (atMs - startAt) / 1000.0;
        if (waterC < HOT_C || kmh == null) return;
        if (kmh > 25) {
            if (longPct != null) { sumL += longPct; nL++; }
            if (shortPct != null) { sumS += shortPct; nS++; }
        } else if (kmh < 1) { sumI += rpm; sumI2 += rpm * rpm; nI++; }
    }

    /** Fecha a viagem. Devolve null (e não guarda) se não houve dado suficiente para resumo nenhum. */
    public Trip finish(long wallMs, int ethanolPct) {
        Double idle = nI < MIN_SAMPLES ? null : Math.sqrt(Math.max(0, sumI2 / nI - (sumI / nI) * (sumI / nI)));
        Trip t = nL < MIN_SAMPLES && warm == null && idle == null ? null
                : new Trip(wallMs, ethanolPct, nL < MIN_SAMPLES ? null : sumL / nL, nS < MIN_SAMPLES ? null : sumS / nS, warm, maxC > -100 ? maxC : null, idle);
        sumL = sumS = sumI = sumI2 = 0;
        nL = nS = nI = 0;
        maxC = -100;
        startAt = Long.MIN_VALUE;
        warm = null;
        coldStart = false;
        if (t != null) add(t);
        return t;
    }

    void add(Trip t) { trips.add(t); if (trips.size() > KEEP) trips.remove(0); }

    public List<Trip> trips() { return new ArrayList<>(trips); }

    private interface Pick { Double of(Trip t); }

    /** Fuga do costume nas últimas {@value #STREAK} viagens com o mesmo combustível, contra a mediana das anteriores. +1 acima, -1 abaixo, 0 normal ou sem base. */
    private int shift(Pick p, double margin) {
        List<Double> v = new ArrayList<>();
        if (trips.isEmpty()) return 0;
        int fuel = trips.get(trips.size() - 1).ethanolPct;
        for (Trip t : trips) if (Math.abs(t.ethanolPct - fuel) <= 15 && p.of(t) != null) v.add(p.of(t));
        if (v.size() < MIN_HISTORY + STREAK) return 0;
        List<Double> old = new ArrayList<>(v.subList(0, v.size() - STREAK));
        Collections.sort(old);
        double base = old.get(old.size() / 2);
        int up = 0, down = 0;
        for (double d : v.subList(v.size() - STREAK, v.size())) { if (d > base + margin) up++; if (d < base - margin) down++; }
        return up == STREAK ? 1 : down == STREAK ? -1 : 0;
    }

    public List<Finding> findings() {
        List<Finding> l = new ArrayList<>();
        int trim = shift(t -> t.longTrim, 6);
        if (trim > 0) l.add(Finding.FUEL_ADDING);
        if (trim < 0) l.add(Finding.FUEL_REMOVING);
        if (shift(t -> t.warmupS, 180) > 0) l.add(Finding.SLOW_WARMUP);
        if (shift(t -> t.maxWaterC, 6) > 0) l.add(Finding.HOTTER);
        if (shift(t -> t.idleJitter, 40) > 0) l.add(Finding.ROUGH_IDLE);
        return l;
    }

    /** O que mudou, em linguagem de dono. Sem culpado: quem acha a peça é a oficina. */
    public static String text(Finding f) {
        switch (f) {
            case FUEL_ADDING: return "O motor passou a pedir mais combustível que o costume nas últimas 3 viagens. Vale pedir uma verificação.";
            case FUEL_REMOVING: return "O motor passou a tirar combustível em relação ao costume nas últimas 3 viagens. Vale pedir uma verificação.";
            case SLOW_WARMUP: return "O motor está demorando mais para esquentar que o costume.";
            case HOTTER: return "A água está passando da temperatura de costume. Confira o nível com o motor frio.";
            default: return "A marcha lenta está oscilando mais que o costume.";
        }
    }

    public String save() {
        StringBuilder b = new StringBuilder("1");
        for (Trip t : trips) b.append(';').append(t.save());
        return b.toString();
    }

    public void restore(String s) {
        trips.clear();
        if (s == null || !s.startsWith("1")) return;
        String[] rows = s.split(";");
        for (int i = 1; i < rows.length; i++) {
            try {
                String[] f = rows[i].split(",", -1);
                add(new Trip(Long.parseLong(f[0]), Integer.parseInt(f[1]), d(f[2]), d(f[3]), d(f[4]), d(f[5]), d(f[6])));
            } catch (RuntimeException bad) { /* linha estragada: perde só ela */ }
        }
    }

    private static Double d(String s) { return s.isEmpty() ? null : Double.valueOf(s); }
}
