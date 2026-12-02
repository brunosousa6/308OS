package br.os308.shell.audio;

/**
 * Cenas do console de som: {grave pesado, graves, médios, agudos, loudness} na escala -7..+7 em torno do centro
 * (loudness 0/1; o grave pesado só varia de 0 a +5 nas cenas). Java puro. Nenhuma passa de +5, para não distorcer.
 */
public final class EqScene {
    public static final String[] NAMES = {"Plano", "Rock", "Pop", "Voz", "Grave forte", "Noite"};
    private static final int[][] DATA = {{0, 0, 0, 0, 0}, {2, 3, -1, 3, 0}, {1, 1, 2, 2, 0}, {0, -2, 4, 1, 0}, {5, 5, 0, 0, 0}, {0, -3, 1, -1, 1}};
    /** Tipos do SettingFeature tx 6, na ordem dos dados. */
    public static final int[] TYPES = {7, 2, 1, 0, 17};

    private EqScene() {}

    public static int center(int max) { return max / 2; }

    /** Valor bruto 0..max para a cena e o canal; loudness devolve 0/1. */
    public static int raw(int scene, int channel, int max) {
        int d = DATA[scene][channel];
        if (TYPES[channel] == 17) return d;
        return Math.max(0, Math.min(max, center(max) + Math.round(d * max / 14f)));
    }

    /** "+3", "0", "-2" em relação ao centro. */
    public static String offset(int value, int max) {
        int d = value - center(max);
        return d > 0 ? "+" + d : String.valueOf(d);
    }
}
