package br.os308.shell.vehicle;

/**
 * Contador CUMULATIVO (vida do app; não zera com "Zerar viagem") do combustível estimado por Speed Density, normalizado
 * para a VE base (fator 1,0) — base da calibração por abastecimentos ({@link FuelLog}). Só entram intervalos com velocidade
 * válida e ar estimado por MAP (vazão MAF lida não depende da VE e fica de fora). Dado SIMULADO nunca entra. Lógica pura.
 */
public final class FuelMeter {
    private long lastMs = -1;
    private double fuelBaseL, km;

    /**
     * Acumula o intervalo desde a última chamada. {@code lhBase}: L/h na VE base (null = sem estimativa por MAP neste
     * instante); {@code cutoff}: injeção cortada (conta distância com combustível zero); {@code sim}: dado simulado.
     */
    public void feed(long nowMs, Double speedKmh, Double lhBase, boolean cutoff, boolean sim) {
        long prev = lastMs;
        lastMs = nowMs;
        if (prev < 0 || sim) return;
        long dt = nowMs - prev;
        if (dt <= 0 || dt > TripEstimator.MAX_GAP_MS) return;
        if (speedKmh == null || speedKmh.isNaN() || speedKmh.isInfinite() || speedKmh < 0) return;
        if (lhBase == null || lhBase.isNaN() || lhBase.isInfinite() || lhBase < 0) return;
        km += speedKmh * dt / 3_600_000.0;
        if (!cutoff) fuelBaseL += lhBase * dt / 3_600_000.0;
    }

    /** Combustível estimado acumulado (L, na VE base). */
    public double fuelBaseL() { return fuelBaseL; }

    /** Distância acumulada com estimativa válida (km). */
    public double km() { return km; }

    public String save() { return "1;" + fuelBaseL + ";" + km; }

    /** Restaura o que {@link #save} gravou; texto inválido ou contador já em uso => false e nada muda. */
    public boolean restore(String s) {
        if (s == null || km > 0 || fuelBaseL > 0) return false;
        String[] p = s.split(";", -1);
        if (p.length != 3 || !"1".equals(p[0])) return false;
        try {
            double f = Double.parseDouble(p[1]), k = Double.parseDouble(p[2]);
            if (!(f >= 0 && f < 10_000_000) || !(k >= 0 && k < 100_000_000) || (f > 0 && k <= 0)) return false;
            fuelBaseL = f;
            km = k;
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    public void reset() {
        lastMs = -1;
        fuelBaseL = 0;
        km = 0;
    }
}
