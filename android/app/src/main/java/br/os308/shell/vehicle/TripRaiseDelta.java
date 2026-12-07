package br.os308.shell.vehicle;

/**
 * Litros e km de UMA viagem a partir da diferença dos acumulados do computador original (Trip A ou B, quadros Raise FD).
 * Lógica pura. Premissas (PROVÁVEL, não validadas no carro; ver docs/research/TRIP_AB_DELTA.md):
 * <ul>
 *   <li>litros acumulados do trip = distância (km, inteira) x consumo médio (L/100 km, resolução 0,1) / 100;</li>
 *   <li>o trip só zera pelo painel: queda do km acumulado = reset (a janela é fechada e o intervalo sem quadro cai para o OBD);</li>
 *   <li>a janela só vale com diferença &gt;= {@link #MIN_KM}, erro de arredondamento pequeno ({@link #errorL}) e distância
 *       compatível com a medida pelo 308 OS (senão: reset não visto, quadro velho, lacuna de dado) — nunca "ajusta" valor.</li>
 * </ul>
 * Cada observação carrega os acumulados próprios (OBD) do mesmo instante, para o chamador subtrair da estimativa o que o
 * Raise substitui.
 */
public final class TripRaiseDelta {
    public static final double MIN_KM = 5.0;
    /** Meia resolução: distância +-0,5 km (inteira) e consumo +-0,05 L/100 km (bruto/10). */
    public static final double KM_HALF = 0.5, L100_HALF = 0.05;

    /** Observação: acumulados do Raise + acumulados próprios no mesmo instante. */
    private static final class Obs {
        final double raiseKm, l100, ownKm, obdL, obdBaseKm;
        final long gapMs, fuelGapMs;
        final double fuelGapKm;

        Obs(double raiseKm, double l100, double ownKm, double obdL, double obdBaseKm, long gapMs, long fuelGapMs, double fuelGapKm) {
            this.raiseKm = raiseKm; this.l100 = l100; this.ownKm = ownKm; this.obdL = obdL; this.obdBaseKm = obdBaseKm; this.gapMs = gapMs;
            this.fuelGapMs = fuelGapMs; this.fuelGapKm = fuelGapKm;
        }

        /** Litros acumulados do trip; com km 0 é 0 (consumo "zero no quadro" logo após o reset). */
        double liters() { return raiseKm <= 0 ? 0 : raiseKm * l100 / 100.0; }
    }

    /** Resultado: soma das janelas válidas. */
    public static final class Result {
        public final double km, liters, obdLiters, obdBaseKm;
        public final int windows;
        /** TRIP-01: lacuna de combustível (tempo/distância) que as janelas válidas COBREM (acumulada só dentro de cada janela). */
        public final long fuelGapMs;
        public final double fuelGapKm;

        Result(double km, double liters, double obdLiters, double obdBaseKm, int windows, long fuelGapMs, double fuelGapKm) {
            this.km = km; this.liters = liters; this.obdLiters = obdLiters; this.obdBaseKm = obdBaseKm; this.windows = windows;
            this.fuelGapMs = fuelGapMs; this.fuelGapKm = fuelGapKm;
        }

        public boolean any() { return windows > 0 && km > 0 && liters > 0; }
    }

    private Obs start, last;
    private double sumKm, sumL, sumObdL, sumObdBase, sumGapKm;
    private long sumGapMs;
    private int windows, resets;

    /** Resets (queda do acumulado ou salto incompatível) detectados nesta viagem. */
    public int resets() { return resets; }

    /**
     * @param raiseKm km acumulado do trip (inteiro); @param l100 consumo médio acumulado (L/100 km; null/<=0 só vale com km 0)
     * @param ownKm/obdL/obdBaseKm acumulados próprios da viagem no mesmo instante; @param gapMs tempo sem dado da viagem até agora
     */
    public void observe(double raiseKm, Double l100, double ownKm, double obdL, double obdBaseKm, long gapMs) {
        observe(raiseKm, l100, ownKm, obdL, obdBaseKm, gapMs, 0, 0);
    }

    /**
     * Como acima, com a lacuna de combustível acumulada da viagem (tempo e distância SEM informação de combustível). A janela só
     * reconcilia a parte da lacuna acumulada ENTRE a primeira e a última observação dela (que o Raise cobriu com litros medidos);
     * a lacuna fora de qualquer janela válida continua lacuna. Janela inválida (reset, salto, arredondamento) não reconcilia nada.
     */
    public void observe(double raiseKm, Double l100, double ownKm, double obdL, double obdBaseKm, long gapMs, long fuelGapMs,
                        double fuelGapKm) {
        if (Double.isNaN(raiseKm) || Double.isInfinite(raiseKm) || raiseKm < 0) return;
        double c = l100 == null || l100.isNaN() || l100.isInfinite() || l100 <= 0 ? 0 : l100;
        if (c <= 0 && raiseKm > 0) return;   // sem consumo com km acumulado: observação inutilizável
        Obs o = new Obs(raiseKm, c, ownKm, obdL, obdBaseKm, gapMs, fuelGapMs, fuelGapKm);
        if (start == null) {
            start = o;
            last = o;
            return;
        }
        boolean reset = o.raiseKm < last.raiseKm - 0.5;
        boolean jump = !reset && o.raiseKm - last.raiseKm > (o.ownKm - last.ownKm) + tolerance(o.ownKm - last.ownKm)
                + gapKm(o.gapMs - last.gapMs);
        if (reset || jump) {
            resets++;
            closeWindow();
            start = o;
        }
        last = o;
    }

    private static double tolerance(double ownKm) { return 1.5 + 0.03 * Math.max(0, ownKm); }

    /** Distância máxima plausível nos intervalos sem dado de velocidade (130 km/h). */
    private static double gapKm(long gapMs) { return Math.max(0, gapMs) / 3_600_000.0 * 130.0; }

    /** Erro máximo de arredondamento (L) da diferença entre dois acumulados. */
    public static double errorL(double kmStart, double kmEnd, double l100) {
        return (kmStart + kmEnd) * L100_HALF / 100.0 + 2 * KM_HALF * l100 / 100.0;
    }

    private Result window(Obs s, Obs e) {
        if (s == null || e == null) return null;
        double dKm = e.raiseKm - s.raiseKm, own = e.ownKm - s.ownKm;
        if (dKm < MIN_KM) return null;
        double tol = tolerance(own), gap = gapKm(e.gapMs - s.gapMs);
        if (dKm < own - tol || dKm > own + tol + gap) return null;
        double dL = e.liters() - s.liters();
        if (!(dL > 0)) return null;
        double err = errorL(s.raiseKm, e.raiseKm, Math.max(s.l100, e.l100));
        if (err > Math.max(0.1, 0.2 * dL)) return null;
        return new Result(dKm, dL, e.obdL - s.obdL, e.obdBaseKm - s.obdBaseKm, 1, Math.max(0, e.fuelGapMs - s.fuelGapMs),
                Math.max(0, e.fuelGapKm - s.fuelGapKm));
    }

    private void closeWindow() {
        Result r = window(start, last);
        if (r != null) {
            sumKm += r.km; sumL += r.liters; sumObdL += r.obdLiters; sumObdBase += r.obdBaseKm; sumGapMs += r.fuelGapMs; sumGapKm += r.fuelGapKm;
            windows++;
        }
    }

    /** Soma das janelas fechadas + a atual (se já válida). */
    public Result result() {
        Result cur = window(start, last);
        if (cur == null) return new Result(sumKm, sumL, sumObdL, sumObdBase, windows, sumGapMs, sumGapKm);
        return new Result(sumKm + cur.km, sumL + cur.liters, sumObdL + cur.obdLiters, sumObdBase + cur.obdBaseKm, windows + 1,
                sumGapMs + cur.fuelGapMs, sumGapKm + cur.fuelGapKm);
    }
}
