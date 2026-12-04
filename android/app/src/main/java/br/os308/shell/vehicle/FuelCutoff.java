package br.os308.shell.vehicle;

/**
 * Heurística de corte de injeção (desaceleração com marcha engatada: a ECU zera a injeção). NÃO verificada no carro: os
 * limiares são premissas de projeto do perfil do veículo (consumption.cutoff_*), e o OBD-II não informa o corte.
 * Lógica pura (sem Android).
 *
 * <p>Há corte provável quando a rotação está acima da lenta ({@code cutoff_rpm_min}) E vale UMA das duas:
 * <ol>
 *   <li>borboleta (PID 11) fechada ({@code cutoff_throttle_max_pct}) e MAP, se lido, baixo (até 2x
 *       {@code cutoff_map_max_kpa}). Cuidado: em carros cujo PID 11 é a posição ABSOLUTA, a borboleta fechada lê ~10–15 %
 *       e esta via nunca dispara — falha para o lado seguro (nenhum corte falso);</li>
 *   <li>sem borboleta utilizável: MAP muito baixo ({@code cutoff_map_max_kpa}) E velocidade caindo
 *       ({@code cutoff_decel_min_kmh} entre dois snapshots seguidos, a até {@link #MAX_DECEL_GAP_MS}).</li>
 * </ol>
 * Dado ausente => false (nunca "corte" por falta de dado).
 */
public final class FuelCutoff {
    /** Intervalo máximo entre os dois snapshots usados para detectar desaceleração. */
    public static final long MAX_DECEL_GAP_MS = 3000;

    private FuelCutoff() {}

    private static boolean ok(Double d) { return d != null && !d.isNaN() && !d.isInfinite(); }

    /**
     * @param prevSpeedKmh velocidade do snapshot anterior (null = desconhecida) e {@code dtMs} o intervalo até este
     */
    public static boolean detect(Double rpm, Double mapKpa, Double throttlePct, Double speedKmh, Double prevSpeedKmh,
                                 long dtMs, VehicleProfile p) {
        if (!ok(rpm) || rpm < p.num("consumption.cutoff_rpm_min")) return false;
        double mapMax = p.num("consumption.cutoff_map_max_kpa");
        boolean mapKnown = ok(mapKpa) && mapKpa > 0;
        if (ok(throttlePct) && throttlePct >= 0 && throttlePct <= p.num("consumption.cutoff_throttle_max_pct")
                && (!mapKnown || mapKpa <= 2 * mapMax)) {
            return true;
        }
        if (!mapKnown || mapKpa > mapMax) return false;
        if (!ok(speedKmh) || !ok(prevSpeedKmh) || dtMs <= 0 || dtMs > MAX_DECEL_GAP_MS) return false;
        return prevSpeedKmh - speedKmh >= p.num("consumption.cutoff_decel_min_kmh");
    }
}
