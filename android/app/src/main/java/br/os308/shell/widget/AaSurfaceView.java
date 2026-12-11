package br.os308.shell.widget;

import android.content.Context;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import br.os308.shell.projection.AaViewport;
import br.os308.shell.projection.EmbeddedAaProjection;

/**
 * Superfície do Android Auto embutido (ADR-016): entrega a Surface ao motor no processo :aa (que decodifica direto nela) e
 * repassa o toque em pixels da Surface. Nenhuma alocação por toque: os vetores são reutilizados (o Binder copia na chamada).
 */
public final class AaSurfaceView extends SurfaceView implements SurfaceHolder.Callback {
    private static final int MAX_POINTERS = 10;
    // um conjunto de vetores por número de dedos (1..10): o Binder serializa o vetor inteiro, e assim não há cópia nem alocação por toque
    private final int[][] ids = new int[MAX_POINTERS + 1][];
    private final float[][] xs = new float[MAX_POINTERS + 1][], ys = new float[MAX_POINTERS + 1][];
    private EmbeddedAaProjection target;
    private Runnable onSurface;
    // área visível (contêiner) e deslocamento da view dentro dela: o motor, o mapa de toque e as margens usam estas, não o tamanho do buffer
    private int boxW, boxH, offX, offY;
    private float scale = 1f;

    public AaSurfaceView(Context c) {
        super(c);
        getHolder().addCallback(this);
        for (int n = 1; n <= MAX_POINTERS; n++) { ids[n] = new int[n]; xs[n] = new float[n]; ys[n] = new float[n]; }
    }

    public void bind(EmbeddedAaProjection t) { target = t; }

    /** Chamado na thread principal depois de a Surface ser entregue ao motor (reaplica o imersivo e registra o diagnóstico). */
    public void setOnSurface(Runnable r) { onSurface = r; }

    /** Define a área visível (tela) e o deslocamento desta view (<= 0) dentro dela; chamado antes de a view ficar visível. */
    public void setViewport(AaViewport v) { boxW = v.boxW; boxH = v.boxH; offX = v.touchLeft; offY = v.touchTop; scale = v.scale; }

    /**
     * Campo 2026-12-11: no recorte 1:1 a view (1280x720) é maior que o contêiner e o "buraco" que a SurfaceView abre na janela
     * cobria a coluna Minha viagem e a barra superior (ficavam pretas). O buraco fica limitado ao contêiner (pai).
     */
    @Override
    public boolean gatherTransparentRegion(android.graphics.Region region) {
        if (region == null || !(getParent() instanceof android.view.View)) return super.gatherTransparentRegion(region);
        android.graphics.Region mine = new android.graphics.Region();
        boolean opaque = super.gatherTransparentRegion(mine);
        android.view.View box = (android.view.View) getParent();
        int[] loc = new int[2];
        box.getLocationInWindow(loc);
        mine.op(loc[0], loc[1], loc[0] + box.getWidth(), loc[1] + box.getHeight(), android.graphics.Region.Op.INTERSECT);
        region.op(mine, android.graphics.Region.Op.UNION);
        return opaque;
    }

    @Override public void surfaceCreated(SurfaceHolder h) { }

    @Override
    public void surfaceChanged(SurfaceHolder h, int format, int w, int hgt) {
        // ao motor vai a área visível (1024x600), nunca o buffer 1280x720: é ela que define as margens anunciadas
        int vw = boxW > 0 ? boxW : w, vh = boxH > 0 ? boxH : hgt;
        if (target != null) target.engine().attachSurface(h.getSurface(), vw, vh, getResources().getDisplayMetrics().densityDpi);
        if (onSurface != null) onSurface.run();
    }

    /** Síncrono: o motor precisa soltar a Surface antes de este método retornar. */
    @Override
    public void surfaceDestroyed(SurfaceHolder h) {
        if (target != null) target.engine().detachSurface();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        EmbeddedAaProjection t = target;
        if (t == null) return false;
        int n = Math.min(e.getPointerCount(), MAX_POINTERS);
        if (n < 1) return true;
        int[] id = ids[n];
        float[] x = xs[n], y = ys[n];
        for (int i = 0; i < n; i++) {
            id[i] = e.getPointerId(i);
            x[i] = AaViewport.toBox(e.getX(i), offX, boxW > 0 ? boxW : getWidth(), scale);
            y[i] = AaViewport.toBox(e.getY(i), offY, boxH > 0 ? boxH : getHeight(), scale);
        }
        t.sendTouches(e.getActionMasked(), e.getActionIndex(), id, x, y, n);
        return true;
    }
}
