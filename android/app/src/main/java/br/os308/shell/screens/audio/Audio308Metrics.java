package br.os308.shell.screens.audio;

/**
 * Medidas (dp) da tela 308 Audio e a estimativa de altura que o teste de encaixe usa. A tela usa as mesmas constantes, então o teste
 * de JVM acompanha o layout. Estimativa de modelo (não substitui a captura no AVD/central), no padrão de ConnectionsMetrics.
 */
public final class Audio308Metrics {
    /** Altura útil do miolo a 1024x600 mdpi entre o cabeçalho do shell e o dock (CockpitV3Layout: ~458 dp). */
    public static final int AVAILABLE_DP = 458;
    public static final int HEADER_DP = 48, GAP_DP = 8, BUTTON_DP = 48, CARD_PAD_DP = 10, CURVE_DP = 48;
    /** Linha de texto de 13 sp (mínimo) e de 15 sp; título de 20 sp. */
    public static final int LINE13_DP = 17, LINE15_DP = 19, VALUE20_DP = 26;

    private Audio308Metrics() { }

    private static int pad() { return 2 * (CARD_PAD_DP / 2 + 2); }

    /** Altura disponível para as três colunas (o rodapé ocupa o que o texto pede). */
    public static int columnsHeight(float fs) { return AVAILABLE_DP - HEADER_DP - footerNeeded(fs) - GAP_DP; }

    private static int scaled(int dp, float fontScale) { return Math.round(dp * fontScale); }

    /** Altura mínima do conteúdo fixo da coluna esquerda (a posição do som é flexível e recebe o que sobra). */
    public static int leftFixed(float fs) {
        return pad() + BUTTON_DP               // cabeçalho "Posição do som" + Centro
                + 4 + BUTTON_DP + 4            // loudness
                + 3 * scaled(LINE13_DP, fs)    // grave pesado (até 3 linhas)
                + 2 * scaled(LINE13_DP, fs)    // nota do volume (até 2 linhas)
                + 2;
    }

    public static int leftMin(float fs) { return leftFixed(fs) + MIN_STAGE_DP; }

    /** Altura mínima útil para a posição do som (balanço/fader). */
    public static final int MIN_STAGE_DP = 96;

    public static int centerFixed(float fs) {
        return pad() + BUTTON_DP + 6          // abas
                + CURVE_DP + 4                // curva
                + scaled(VALUE20_DP, fs) + scaled(LINE15_DP, fs) // valor e nome dos faders
                + 3 * scaled(LINE13_DP, fs) + 2;                 // nota
    }

    public static final int MIN_FADER_DP = 80;

    public static int centerMin(float fs) { return centerFixed(fs) + MIN_FADER_DP; }

    /** Aba DSP: abas, linha Bass Boost com passo (48), estado (2 linhas), HPF (48), A/B + estúdio (48) e nota (2 linhas). */
    public static int dspTab(float fs) {
        return pad() + BUTTON_DP + 6
                + BUTTON_DP + 4 + 2 * scaled(LINE13_DP, fs) + 6
                + BUTTON_DP + 6 + BUTTON_DP
                + 6 + 2 * scaled(LINE13_DP, fs);
    }

    /** Coluna direita sem o texto de status: presets 2x2, salvar+confirmar, desfazer+proteção (botões de 48 dp, até 2 linhas de 14 sp). */
    public static int rightFixed(float fs) {
        return pad() + 2 * BUTTON_DP + 6 + 6 + BUTTON_DP + 6 + BUTTON_DP;
    }

    /** Linhas de status (13 sp) que sobram na coluna direita. */
    public static int rightStatusLines(float fs) {
        int free = columnsHeight(fs) - rightFixed(fs) - 6;
        return Math.max(0, free / scaled(LINE13_DP, fs));
    }

    public static int footerNeeded(float fs) { return pad() + scaled(LINE15_DP, fs) + 2 * scaled(LINE13_DP, fs); }
}
