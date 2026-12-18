package br.os308.shell.fuel;

import java.util.Locale;

/**
 * Nível do tanque CALCULADO: parte de um tanque cheio (ou litros informados), soma abastecimentos e desconta o consumo.
 * Sempre devolve faixa, nunca um número seco, e nunca se apresenta como sensor. Leitura real (BSI) substitui o cálculo.
 */
public final class TankEstimator {
    /** Erro do consumo estimado sem e com calibração do fator. */
    static final double ERR_RAW = 0.20, ERR_CALIBRATED = 0.08;
    /** Salto de autonomia, com o carro parado, que sugere abastecimento. */
    public static final int REFUEL_JUMP_KM = 50;

    public enum Check { SEM_DADO, COERENTE, DIVERGE }

    public static final class Level {
        public final double low, high, liters, pct;
        public final boolean measured;
        Level(double l, double h, double v, double cap, boolean m) { low = l; high = h; liters = v; pct = 100 * v / cap; measured = m; }
        public String label() {
            if (measured) return String.format(Locale.ROOT, "%.0f L", liters).concat(" · lido do carro");
            return String.format(Locale.ROOT, "%.0f a %.0f L", Math.floor(low), Math.ceil(high)).concat(" · calculado");
        }
    }

    private final double capacity;
    private double liters, err;
    private boolean known, measured;

    public TankEstimator(double capacityL) {
        if (!(capacityL >= 20 && capacityL <= 120)) throw new IllegalArgumentException("capacidade");
        capacity = capacityL;
    }

    public synchronized void full() { liters = capacity; err = 2; known = true; measured = false; }

    /** Abastecimento parcial. Sem ponto de partida conhecido não há nível: devolve false. */
    public synchronized boolean added(double l) {
        if (!known || !(l > 0 && l <= capacity * 1.25)) return false;
        liters = Math.min(capacity, liters + l);
        err = Math.min(capacity, err + 0.5);
        measured = false;
        return true;
    }

    /** Litros gastos desde a última chamada (diferença do contador, nunca o acumulado). */
    public synchronized void consumed(double l, boolean calibrated) {
        if (!known || !(l > 0) || l > capacity) return;
        liters = Math.max(0, liters - l);
        err = Math.min(capacity, err + l * (calibrated ? ERR_CALIBRATED : ERR_RAW));
        measured = false;
    }

    /** Leitura real da BSI em litros. Fora da faixa é recusada. */
    public synchronized boolean measured(double l) {
        if (!(l >= 0 && l <= capacity * 1.1)) return false;
        liters = Math.min(capacity, l); err = 1; known = true; measured = true;
        return true;
    }

    public synchronized void forget() { known = false; measured = false; }

    /** null = desconhecido. Faixa maior que metade do tanque também: não ajuda ninguém. */
    public synchronized Level level() {
        if (!known || err > capacity / 4) return null;
        return new Level(Math.max(0, liters - err), Math.min(capacity, liters + err), liters, capacity, measured);
    }

    /** Confere o cálculo com a autonomia do painel. Só confere: nunca corrige o nível em silêncio. */
    public synchronized Check check(Double oemRangeKm, Double recentL100) {
        if (!known || oemRangeKm == null || recentL100 == null || !(oemRangeKm > 0 && oemRangeKm < 2000) || !(recentL100 >= 3 && recentL100 <= 30)) return Check.SEM_DADO;
        double byRange = oemRangeKm * recentL100 / 100, tolerance = err + 0.25 * byRange + 3;   // +3 L: reserva que o painel pode esconder
        return Math.abs(byRange - liters) <= tolerance ? Check.COERENTE : Check.DIVERGE;
    }

    /** Pergunta "abasteceu?" quando a autonomia sobe muito entre duas leituras com o carro parado. */
    public static boolean refuelSuspected(Double beforeKm, Double afterKm, boolean stoppedBetween) {
        return stoppedBetween && beforeKm != null && afterKm != null && beforeKm > 0 && afterKm < 2000 && afterKm - beforeKm >= REFUEL_JUMP_KM;
    }

    public synchronized String save() { return known ? String.format(Locale.ROOT, "1;%.3f;%.3f;%.3f", capacity, liters, err) : ""; }

    /** Capacidade diferente ou texto inválido = desconhecido. Leitura real restaurada volta como cálculo. */
    public synchronized boolean load(String s) {
        forget();
        try {
            String[] f = s.split(";");
            if (f.length != 4 || !"1".equals(f[0]) || Math.abs(Double.parseDouble(f[1]) - capacity) > 0.01) return false;
            double l = Double.parseDouble(f[2]), e = Double.parseDouble(f[3]);
            if (!(l >= 0 && l <= capacity && e >= 0 && e <= capacity)) return false;
            liters = l; err = e; known = true;
            return true;
        } catch (RuntimeException bad) { return false; }
    }
}
