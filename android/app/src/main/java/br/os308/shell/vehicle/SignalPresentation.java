package br.os308.shell.vehicle;

/**
 * R8 passo 7: textos da UI para tanque e mistura (etanol). Puro e testado na JVM; as telas so chamam estes metodos.
 * Regra unica: sem leitura valida o texto diz isso (nunca 0 inventado); a mistura e "lida" so quando o carro informou,
 * senao e "estimada (premissa E{n})", nunca "medida".
 */
public final class SignalPresentation {
    private SignalPresentation() { }

    public static final String TANK_NONE = "Tanque: sem leitura válida";

    /**
     * Nivel de tanque aproveitavel (0..100 %), ou null. Mesmo criterio da autonomia do BoardModel: abaixo de 1 % costuma ser
     * sensor sem leitura, e NaN/fora de faixa nunca e nivel.
     */
    public static Float validTankPct(Float pct) {
        if (pct == null || pct.isNaN() || pct.isInfinite() || pct < 1f || pct > 100f) return null;
        return pct;
    }

    /** "Tanque: 62%" ou {@link #TANK_NONE}. */
    public static String tankText(Float pct) {
        Float v = validTankPct(pct);
        return v == null ? TANK_NONE : "Tanque: " + Math.round(v) + "%";
    }

    /**
     * Mistura usada na estimativa de consumo. {@code readPct} = etanol LIDO do carro (PID 52) ou null; {@code premisePct} = premissa
     * do perfil/configuracao (padrao E30) ou null. Simulado recebe o selo.
     */
    public static String mixtureText(Double readPct, Double premisePct, boolean simulated) {
        String pre = simulated ? "SIMULADO · " : "";
        if (valid(readPct)) return pre + "Mistura: lida (E" + Math.round(readPct) + ")";
        if (valid(premisePct)) return pre + "Mistura: estimada (premissa E" + Math.round(premisePct) + ")";
        return pre + "Mistura: sem leitura válida";
    }

    private static boolean valid(Double p) {
        return p != null && !p.isNaN() && !p.isInfinite() && p >= 0 && p <= 100;
    }
}
