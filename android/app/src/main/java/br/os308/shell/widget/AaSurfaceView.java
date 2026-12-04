package br.os308.shell.widget;

import android.content.Context;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import br.os308.shell.projection.AaTouch;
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
    private int surfaceW, surfaceH;

    public AaSurfaceView(Context c) {
        super(c);
        getHolder().addCallback(this);
        for (int n = 1; n <= MAX_POINTERS; n++) { ids[n] = new int[n]; xs[n] = new float[n]; ys[n] = new float[n]; }
    }

    public void bind(EmbeddedAaProjection t) { target = t; }

    @Override public void surfaceCreated(SurfaceHolder h) { }

    @Override
    public void surfaceChanged(SurfaceHolder h, int format, int w, int hgt) {
        surfaceW = w;
        surfaceH = hgt;
        if (target != null) target.engine().attachSurface(h.getSurface(), w, hgt, getResources().getDisplayMetrics().densityDpi);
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
            x[i] = AaTouch.scale(e.getX(i), getWidth(), surfaceW);
            y[i] = AaTouch.scale(e.getY(i), getHeight(), surfaceH);
        }
        t.sendTouches(e.getActionMasked(), e.getActionIndex(), id, x, y, n);
        return true;
    }
}
