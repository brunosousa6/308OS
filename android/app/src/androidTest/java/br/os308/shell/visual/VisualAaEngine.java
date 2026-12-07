package br.os308.shell.visual;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Surface;

import br.os308.shell.media.CallStateHub;
import br.os308.shell.projection.EmbeddedAaProjection;

/** In-process motor for visual cases. Draws only an abstract frame into the Shell's real SurfaceView. */
final class VisualAaEngine implements EmbeddedAaProjection.Engine {
    // EngineState.RUNNING is the production Binder protocol's numeric state.
    private static final int RUNNING = 2;

    private final CallStateHub calls;
    private EmbeddedAaProjection target;
    private final CallStateHub.Listener listener = snapshot -> target.onCallState(snapshot.state, snapshot.fresh());
    boolean surfaceAttached;
    boolean call;
    boolean reverse;
    int paintCount;
    int touches;

    VisualAaEngine(CallStateHub calls) {
        this.calls = calls;
    }

    @Override public boolean present() { return true; }

    @Override public boolean bind(EmbeddedAaProjection projection) {
        target = projection;
        calls.addListener(listener);
        return true;
    }

    void reportRunning(EmbeddedAaProjection projection) {
        projection.onEngineState(RUNNING, "SIMULADO");
    }

    @Override public void unbind() {
        calls.removeListener(listener);
        calls.resetForTest();
        target = null;
        call = false;
        reverse = false;
        detachSurface();
    }

    @Override public boolean bound() { return target != null; }

    @Override public void connectUsb() {
        throw new IllegalStateException("fixture só admite callback local de conexão");
    }

    @Override public void releaseUpdateHold() {}
    @Override public void disconnect() { detachSurface(); }
    @Override public void suspendForReverse(boolean on) { reverse = on; }
    @Override public void suspendForCall(boolean on) { call = on; }
    @Override public void setNightMode(String mode) {}
    @Override public void sendKey(int code) {}

    @Override public void attachSurface(Surface surface, int width, int height, int dpi) {
        if (surface == null || !surface.isValid() || !bound()) return;
        surfaceAttached = true;
        Canvas canvas = surface.lockCanvas(null);
        if (canvas == null) return;
        try {
            canvas.drawColor(0xFF192639);
            Paint stripe = new Paint();
            stripe.setColor(0xFF253951);
            stripe.setStrokeWidth(2);
            int w = canvas.getWidth(), h = canvas.getHeight();
            for (int x = -h; x < w; x += 80) canvas.drawLine(x, h, x + h, 0, stripe);
        } finally {
            surface.unlockCanvasAndPost(canvas);
        }
        paintCount++;
    }

    @Override public void detachSurface() { surfaceAttached = false; }

    @Override public void sendTouches(int action, int actionIndex, int[] ids, float[] xs, float[] ys, int count) {
        touches++;
    }
}
