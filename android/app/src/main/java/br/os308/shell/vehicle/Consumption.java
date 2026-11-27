package br.os308.shell.vehicle;

import java.util.Locale;

/**
 * Consumo SEMPRE em km/L. Conversão ÚNICA a partir de L/100 km (km/L = 100 / L100) quando a origem vier em L/100 km.
 * Sem dado válido => null (a UI mostra "—"). Nunca devolve infinito nem NaN. Sem dependência de Android.
 * Paridade com toolkit/twin.py (km_per_l / avg_km_per_l): os mesmos vetores de simulation/twin/expected.json.
 * Os limiares são do PROJETO (plausibilidade), não medidos no carro.
 */
public final class Consumption {
    private Consumption() {}

    /** Abaixo disso (&gt; 200 km/L) o denominador L/100 é tratado como inválido. */
    public static final double MIN_L100 = 0.5;
    /** Velocidade &lt;= isto = parado (mesma convenção do twin/provider simulado): consumo instantâneo indisponível. */
    public static final double STOPPED_KMH = 3.0;

    private static boolean ok(Double d) { return d != null && !d.isNaN() && !d.isInfinite(); }

    /** L/100 km positivo -> km/L; null se inválido (null/NaN/inf/&lt;=0/abaixo de MIN_L100). */
    public static Double kmPerL(Double l100) {
        if (!ok(l100) || l100 < MIN_L100) return null;
        return 100.0 / l100;
    }

    /** Como {@link #kmPerL(Double)}, e null se a velocidade conhecida indicar veículo parado (ou for inválida). */
    public static Double kmPerL(Double l100, Double speedKmh) {
        if (!ok(l100) || l100 < MIN_L100) return null;
        if (speedKmh != null && (!ok(speedKmh) || speedKmh <= STOPPED_KMH)) return null;
        return 100.0 / l100;
    }

    /**
     * Média acumulada em km/L: distância/combustível quando AMBOS válidos (&gt; 0); senão converte avgL100;
     * senão null. O mesmo limiar de plausibilidade vale nas duas vias.
     */
    public static Double avgKmPerL(Double distanceKm, Double fuelL, Double avgL100) {
        if (ok(distanceKm) && ok(fuelL) && distanceKm > 0 && fuelL > 0) {
            Double r = kmPerL(100.0 * fuelL / distanceKm);
            if (r != null) return r;
        }
        return kmPerL(avgL100);
    }

    public static Double d(Float f) { return f == null ? null : Double.valueOf(f.doubleValue()); }

    /** "12,3" (pt-BR, 1 casa) ou "—". */
    public static String format(Double kmPerL) {
        if (!ok(kmPerL)) return "—";
        return String.format(Locale.US, "%.1f", kmPerL).replace('.', ',');
    }
}
