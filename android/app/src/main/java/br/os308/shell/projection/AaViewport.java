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

    public final int width, height, left, top, boxW, boxH;

    private AaViewport(int width, int height, int left, int top, int boxW, int boxH) {
        this.width = width; this.height = height; this.left = left; this.top = top; this.boxW = boxW; this.boxH = boxH;
    }

    public static AaViewport fit(int videoW, int videoH, int boxW, int boxH) {
        if (boxW > 0 && boxH > 0 && videoW >= boxW && videoH >= boxH)
            return new AaViewport(videoW, videoH, -((videoW - boxW) / 2), -((videoH - boxH) / 2), boxW, boxH);
        return new AaViewport(Math.max(boxW, 0), Math.max(boxH, 0), 0, 0, boxW, boxH);
    }

    /** Toque local da SurfaceView (px) -> coordenada do contêiner/tela, limitada a [0, box]. O motor soma as margens do vídeo. */
    public static float toBox(float local, int offset, int box) {
        float v = local + offset;
        if (v < 0) return 0;
        return box > 0 && v > box ? box : v;
    }
}
