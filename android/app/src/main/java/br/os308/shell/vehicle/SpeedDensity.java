package br.os308.shell.vehicle;

/**
 * Vazão de ar ESTIMADA (g/s) por pressão do coletor, rotação e temperatura de admissão, para carros sem MAF (o 308 não
 * responde ao PID 0110). Gás ideal, motor de 4 tempos. {@link #VE} é premissa de PROJETO, não calibrada no carro, e
 * corte de injeção não é detectado: o resultado é sempre rotulado "Estimado". Sem a cilindrada informada não há conta.
 */
public final class SpeedDensity {
    /** Eficiência volumétrica média (premissa; não verificada). */
    public static final double VE = 0.80;
    private static final double R = 8.314, MOLAR_AIR = 28.97;

    private SpeedDensity() {}

    private static boolean in(Double v, double lo, double hi) {
        return v != null && !v.isNaN() && v >= lo && v <= hi;
    }

    /** null se algum dado faltar ou sair da faixa plausível. */
    public static Double airGs(Double mapKpa, Double rpm, Double intakeC, Double displacementL) {
        if (!in(mapKpa, 10, 255) || !in(rpm, 300, 8000) || !in(intakeC, -40, 120) || !in(displacementL, 0.8, 4.0)) return null;
        return mapKpa * displacementL * VE * rpm / 120 * MOLAR_AIR / (R * (intakeC + 273.15));
    }
}
