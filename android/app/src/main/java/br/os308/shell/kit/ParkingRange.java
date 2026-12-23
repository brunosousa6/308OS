package br.os308.shell.kit;

/**
 * Distância dos sensores de ré (cm) para o nível que a tela Estacionamento já desenha: 0 livre, 1 longe, 2 médio, 3 perto,
 * 4 crítico. Só vale com a ré engatada, porque o kit só é alimentado com ela. Sem dado = null, nunca "livre".
 */
public final class ParkingRange {
    private ParkingRange() { }

    /** O display mostra "nada à frente" como 255; medido no carro na etapa de aprender o sinal. */
    public static final int NOTHING_CM = 255;

    /** @param cm leitura do sensor; null = sem dado. {@code reverse} null = não sei se está em ré. */
    public static Integer level(Double cm, Boolean reverse) {
        if (cm == null || reverse == null || !reverse) return null;
        if (cm >= NOTHING_CM) return 0;
        return cm < 40 ? 4 : cm < 70 ? 3 : cm < 110 ? 2 : 1;
    }

    /** Menor distância entre os sensores que têm obstáculo; null = nenhum obstáculo conhecido. */
    public static Double nearest(Double[] cm) {
        Double best = null;
        for (Double d : cm) if (d != null && d < NOTHING_CM && (best == null || d < best)) best = d;
        return best;
    }
}
