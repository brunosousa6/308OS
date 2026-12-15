package br.os308.shell.screens.audio;

import br.os308.audiodsp.DspConfig;

/**
 * Presets do 308 Audio (puro). Valores CONSERVADORES e SUBJETIVOS (pontos de partida; efeito não medido no carro).
 *
 * <p>Nativo (tx 6): só Graves (tipo 2) e Agudos (tipo 0), como desvio em passos em torno do centro (mcu_max/2); nunca o tipo 7
 * (grave pesado), nunca o tipo 1 (médios não são ofertados) e nunca o preset da central nem o loudness (este exige confirmação própria).
 * Tipos 0/2 levam a central ao ajuste personalizado (mcu_eq = 0), logo nenhum preset daqui pode ter a assinatura de reset do boot
 * (preset 1 + loudness 0): veja {@link BootSignatureGuard}.
 *
 * <p>DSP digital: sem subwoofer não se eleva 20-50 Hz. As bandas de 31 e 62 Hz nunca passam de 0 dB, todo realce de graves vem
 * acompanhado de HPF de 90 Hz (proteção dos falantes de porta; não é a chave física do Taramps) e o limitador fica ligado a -1 dBFS
 * com pré-amp automática.
 */
public final class Audio308Presets {
    public static final String MEU_SOM = "Meu Som", EQUILIBRADO = "Equilibrado", VOZ = "Voz", GRAVE_PRESENTE = "Grave Presente";
    /** Ordem de exibição (coluna direita). */
    public static final String[] NAMES = {MEU_SOM, EQUILIBRADO, VOZ, GRAVE_PRESENTE};
    /** Desvio máximo (passos de 1/14 da faixa) que um preset de fábrica pode pedir. */
    public static final int MAX_FACTORY_STEPS = 3;
    /** Realce nativo de graves (shelf analógico do PT2313, sem HPF em FM/BT: eleva também 20-50 Hz): no máximo este tanto de passos. */
    public static final int MAX_NATIVE_BASS_BOOST_STEPS = 1;
    /** HPF sugerido para os falantes de porta (só no DSP digital). */
    public static final double HPF_HZ = 90;
    public static final double SHELF_HZ = 110;

    /** Preset de fábrica; {@code null} em {@link #get} = nome desconhecido ou "Meu Som" (vem do perfil salvo). */
    public static final class Preset {
        public final String name;
        public final int bassSteps, trebleSteps;
        final double[] graphic;
        public final double bassBoostDb, hpfHz;

        Preset(String name, int bassSteps, int trebleSteps, double[] graphic, double bassBoostDb, double hpfHz) {
            this.name = name;
            this.bassSteps = bassSteps;
            this.trebleSteps = trebleSteps;
            this.graphic = graphic;
            this.bassBoostDb = bassBoostDb;
            this.hpfHz = hpfHz;
        }

        public double graphicDb(int band) { return graphic[band]; }
    }

    private static final Preset[] FACTORY = {
        new Preset(EQUILIBRADO, 0, 0, new double[] {0, 0, 0, 0, 0, 0, 0, 0, 0, 0}, 0, 0),
        new Preset(VOZ, -1, 1, new double[] {-2, -2, -1, 0, 1, 2, 3, 2, 0, -1}, 0, HPF_HZ),
        new Preset(GRAVE_PRESENTE, 1, 0, new double[] {-3, -2, 0, 1, 0, 0, 0, 0, 0, 0}, 2.5, HPF_HZ),
    };

    private Audio308Presets() { }

    public static Preset get(String name) {
        for (Preset p : FACTORY) if (p.name.equals(name)) return p;
        return null;
    }

    public static boolean isFactory(String name) { return get(name) != null; }

    /** Valor bruto 0..max de um desvio em passos (escala 1/14 da faixa, como as cenas antigas); centro = max/2. */
    public static int raw(int steps, int max) {
        int center = max / 2;
        return Math.max(0, Math.min(max, center + Math.round(steps * max / 14f)));
    }

    /** Config do DSP deste preset sobre {@code base} (mantém bypass, pré-amp e ordem de filtros do usuário; substitui a curva). */
    public static DspConfig dspFor(Preset p, DspConfig base) {
        DspConfig.Builder b = (base == null ? DspConfig.defaults() : base).toBuilder();
        b.setName(p.name).clearParametric().setGraphicDb(p.graphic);
        b.setBassBoost(SHELF_HZ, p.bassBoostDb);
        b.setHighPass(p.hpfHz, 2);
        b.setLimiter(true, DspConfig.CEILING_DEFAULT_DB);
        b.setAutoPreamp(true).setPreampDb(0);
        return b.build();
    }
}
