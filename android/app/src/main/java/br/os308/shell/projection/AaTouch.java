package br.os308.shell.projection;

/** Escala de toque da view para a Surface (o motor ainda aplica margens/fit da resolução negociada). Função pura, sem alocação. */
public final class AaTouch {
    private AaTouch() {}

    /** Converte uma coordenada da view (px) para a Surface (px), limitada a [0, surface]. view <= 0 devolve o valor limitado. */
    public static float scale(float v, int viewSize, int surfaceSize) {
        float s = viewSize > 0 && surfaceSize > 0 ? v * surfaceSize / viewSize : v;
        if (s < 0) return 0;
        return surfaceSize > 0 && s > surfaceSize ? surfaceSize : s;
    }
}
