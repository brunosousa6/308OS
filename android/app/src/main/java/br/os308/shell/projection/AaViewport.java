package br.os308.shell.projection;

/**
 * Geometria da Surface do AA embutido (função pura). O telefone desenha a UI no miolo do vídeo (shape MARGIN: margens anunciadas
 * = vídeo - tela, UI centrada). Com a tela do Shell menor ou igual ao vídeo, a SurfaceView ganha o tamanho do vídeo e é deslocada
 * por margens negativas dentro do contêiner (que recorta): 1:1, sem escala. Caso contrário preenche o contêiner (o sistema escala).
 * Mesma ideia do ProjectionViewScaler do Open Headunit (miolo centrado, sem deslocamento de toque).
 */
public final class AaViewport {
    /** Vídeo negociado pelo motor para 1024x600 (confirmado nos logs do carro: 1280x720, margens 256x120). */
    public static final int VIDEO_W = 1280, VIDEO_H = 720;

    /** Tela de referência (painel da central) do modo dividido "scale": o motor enxerga sempre esta área, como na tela cheia. */
    public static final int REF_W = 1024, REF_H = 600;

    /**
     * width/height/left/top: layout da SurfaceView no contêiner. boxW/boxH: área que o motor enxerga (attachSurface e margens).
     * touchLeft/touchTop: deslocamento do toque (px da view, <= 0) e scale: fator view->referência (1 = sem escala).
     */
    public final int width, height, left, top, boxW, boxH, touchLeft, touchTop;
    public final float scale;

    private AaViewport(int width, int height, int left, int top, int boxW, int boxH) {
        this(width, height, left, top, boxW, boxH, left, top, 1f);
    }

    private AaViewport(int width, int height, int left, int top, int boxW, int boxH, int touchLeft, int touchTop, float scale) {
        this.width = width; this.height = height; this.left = left; this.top = top; this.boxW = boxW; this.boxH = boxH;
        this.touchLeft = touchLeft; this.touchTop = touchTop; this.scale = scale;
    }

    public static AaViewport fit(int videoW, int videoH, int boxW, int boxH) {
        if (boxW > 0 && boxH > 0 && videoW >= boxW && videoH >= boxH)
            return new AaViewport(videoW, videoH, -((videoW - boxW) / 2), -((videoH - boxH) / 2), boxW, boxH);
        return new AaViewport(Math.max(boxW, 0), Math.max(boxH, 0), 0, 0, boxW, boxH);
    }

    /**
     * Modo dividido "scale" (alternativa ao recorte, atrás de chave): o motor enxerga a tela de referência refW x refH (sem re-anúncio de
     * margens); a view é o vídeo inteiro escalado por s = min(boxW/refW, boxH/refH) (letterbox centralizado no contêiner boxW x boxH),
     * de modo que o miolo refW x refH do vídeo caiba no contêiner. Sem esticar: a mesma escala nos dois eixos.
     */
    public static AaViewport fitScaled(int videoW, int videoH, int refW, int refH, int boxW, int boxH) {
        if (boxW <= 0 || boxH <= 0 || refW <= 0 || refH <= 0 || videoW < refW || videoH < refH) return fit(videoW, videoH, boxW, boxH);
        float s = Math.min(1f, Math.min((float) boxW / refW, (float) boxH / refH));
        int vw = Math.round(videoW * s), vh = Math.round(videoH * s);
        int cutX = Math.round((videoW - refW) * s / 2f), cutY = Math.round((videoH - refH) * s / 2f);
        int padX = Math.round((boxW - refW * s) / 2f), padY = Math.round((boxH - refH * s) / 2f);
        return new AaViewport(vw, vh, padX - cutX, padY - cutY, refW, refH, -cutX, -cutY, s);
    }

    /** Toque local com escala: (local + offset) / scale limitado a [0, box] (box em coordenadas de referência). */
    public static float toBox(float local, int offset, int box, float scale) {
        float v = (local + offset) / (scale > 0f ? scale : 1f);
        if (v < 0) return 0;
        return box > 0 && v > box ? box : v;
    }

    /** Toque local da SurfaceView (px) -> coordenada do contêiner/tela, limitada a [0, box]. O motor soma as margens do vídeo. */
    public static float toBox(float local, int offset, int box) {
        float v = local + offset;
        if (v < 0) return 0;
        return box > 0 && v > box ? box : v;
    }
}
