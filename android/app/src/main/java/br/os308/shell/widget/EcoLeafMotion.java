package br.os308.shell.widget;

/**
 * Tempos e curvas PUROS da folha ECO (sem Android, testáveis na JVM): crescimento na troca de estado e a brisa ocasional.
 * Crescimento: o contorno se desenha, o preenchimento sobe do cabo à ponta e as nervuras aparecem por último.
 */
final class EcoLeafMotion {
    /** Duração do crescimento (troca de estado ou primeira exibição). */
    static final long GROW_MS = 900L;
    /** Duração da brisa e intervalo entre duas brisas: entre elas a folha não pede nenhum quadro. */
    static final long BREEZE_MS = 1_600L, BREEZE_EVERY_MS = 8_000L;
    /** Primeira brisa ao aparecer (depois da troca de tela) e nova tentativa quando outra animação da folha está em curso. */
    static final long BREEZE_FIRST_MS = 700L, BREEZE_RETRY_MS = 1_000L;
    /** Intervalo mínimo entre quadros da brisa (~30 fps): a central decodifica o vídeo do Android Auto ao mesmo tempo. */
    static final long BREEZE_FRAME_MS = 30L;
    /** Amplitude máxima do balanço, em graus. */
    static final float SWAY_DEG = 5f;

    private EcoLeafMotion() { }

    static float clamp01(float v) { return v < 0f ? 0f : v > 1f ? 1f : v; }

    /** Trecho [a, b] de t remapeado para 0..1 com desaceleração suave. */
    private static float span(float t, float a, float b) {
        float x = clamp01((t - a) / (b - a));
        return x * x * (3f - 2f * x);
    }

    /** Fração do contorno já traçada. */
    static float trace(float t) { return span(t, 0f, 0.60f); }

    /** Altura do preenchimento, do cabo (0) à ponta (1). */
    static float rise(float t) { return span(t, 0.25f, 0.90f); }

    /** Presença das nervuras. */
    static float veins(float t) { return span(t, 0.55f, 1f); }

    /** Quanto do preenchimento do estado anterior ainda aparece. */
    static float leaving(float t) { return 1f - span(t, 0f, 0.35f); }

    /** Balanço em graus para b em 0..1: seno amortecido que começa e termina exatamente em zero. */
    static float sway(float b) {
        if (b <= 0f || b >= 1f) return 0f;
        float decay = (1f - b) * (1f - b);
        return (float) (SWAY_DEG * Math.sin(b * Math.PI * 4.0) * decay);
    }

    /** Posição do brilho ao longo da folha (-1 = antes do cabo, +1 = depois da ponta). */
    static float sheen(float b) { return -1f + 2f * span(b, 0.10f, 0.70f); }
}
