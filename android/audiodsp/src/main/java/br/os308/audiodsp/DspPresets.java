package br.os308.audiodsp;

/**
 * Presets de fábrica. Os valores são pontos de partida SUBJETIVOS (provável, não verificado no carro): devem ser
 * ajustados de ouvido na central. Todos mantêm a pré-amp automática ligada e o limitador a -1 dBFS.
 * Ordem das bandas: 31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k Hz.
 */
public final class DspPresets {
    private DspPresets() { }

    public static final int PLANO = 0;
    public static final int GRAVES_SUAVES = 1;
    public static final int VOZ = 2;
    public static final int ROCK = 3;
    public static final int CLASSICO = 4;
    public static final int LOUDNESS_LEVE = 5;
    public static final int COUNT = 6;

    private static final String[] NAMES = {
        "Plano", "Graves suaves", "Voz", "Rock", "Clássico", "Loudness leve"
    };

    public static String name(int id) { return NAMES[id]; }

    public static DspConfig get(int id) {
        DspConfig.Builder b = new DspConfig.Builder().setName(NAMES[id]);
        switch (id) {
            case GRAVES_SUAVES:
                b.setGraphicDb(new double[]{3, 3, 2, 1, 0, 0, 0, 0, 0, 0});
                b.setBassBoost(90, 2);
                break;
            case VOZ:
                // corta o grave extremo e realça a faixa de inteligibilidade (1-4 kHz)
                b.setGraphicDb(new double[]{-2, -2, -1, 0, 1, 2, 3, 2, 0, -1});
                b.setHighPass(60, 2);
                break;
            case ROCK:
                b.setGraphicDb(new double[]{4, 3, 1, 0, -1, -1, 0, 2, 3, 3});
                break;
            case CLASSICO:
                b.setGraphicDb(new double[]{1, 1, 0, 0, 0, 0, 0, 1, 2, 2});
                break;
            case LOUDNESS_LEVE:
                b.setGraphicDb(new double[]{4, 3, 1, 0, 0, 0, 0, 1, 2, 3});
                break;
            case PLANO:
            default:
                break;
        }
        return b.build();
    }

    public static DspConfig byName(String name) {
        for (int i = 0; i < COUNT; i++) if (NAMES[i].equals(name)) return get(i);
        return get(PLANO);
    }
}
