package br.os308.shell.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

import br.os308.shell.core.Palette;

/** Fader vertical de mesa de som: escala, trilho iluminado a partir da base (ou do centro) e botão. Toque em toda a coluna. onDraw não aloca. */
public final class FaderView extends View {
    public interface Listener { void onMove(int value); void onRelease(int value); }

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG), tick = new Paint(), knob = new Paint(Paint.ANTI_ALIAS_FLAG), mark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final int max, accent;
    private final boolean bipolar;
    private final float d;
    private int value;
    private Listener listener;

    public FaderView(Context c, Palette p, int max, int value, boolean bipolar) {
        super(c);
        this.max = Math.max(1, max);
        this.value = Math.max(0, Math.min(this.max, value));
        this.bipolar = bipolar;
        d = c.getResources().getDisplayMetrics().density;
        accent = p.accent;
        track.setColor(Palette.withAlpha(p.text, 28));
        tick.setColor(Palette.withAlpha(p.text, 60));
        tick.setStrokeWidth(d);
        mark.setColor(p.accent);
        mark.setStrokeWidth(3 * d);
        setClickable(true);
    }

    public void setListener(Listener l) { listener = l; }

    public int value() { return value; }

    public void setValue(int v) { value = Math.max(0, Math.min(max, v)); invalidate(); }

    /** Posição do toque (0 = topo) → valor. Pura. */
    static int valueAt(float y, float top, float bottom, int max) {
        if (bottom <= top) return 0;
        return Math.max(0, Math.min(max, Math.round((bottom - y) / (bottom - top) * max)));
    }

    private float top() { return 20 * d; }

    private float bottom() { return getHeight() - 20 * d; }

    private float yOf(float v) { return bottom() - (bottom() - top()) * v / max; }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        fill.setShader(new LinearGradient(0, 0, 0, h, accent, Palette.withAlpha(accent, 110), Shader.TileMode.CLAMP));
        knob.setShader(new LinearGradient(0, 0, 0, 34 * d, 0xFF5B6B80, 0xFF1B2431, Shader.TileMode.MIRROR));
    }

    @Override
    protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f, y = yOf(value);
        for (int i = 0; i <= max; i++) {
            float ty = yOf(i), len = i == max / 2 || i == 0 || i == max ? 13 * d : 7 * d;
            c.drawLine(cx - 22 * d - len, ty, cx - 22 * d, ty, tick);
            c.drawLine(cx + 22 * d, ty, cx + 22 * d + len, ty, tick);
        }
        r.set(cx - 4 * d, top(), cx + 4 * d, bottom());
        c.drawRoundRect(r, 4 * d, 4 * d, track);
        float base = bipolar ? yOf(max / 2) : bottom();
        r.set(cx - 4 * d, Math.min(base, y), cx + 4 * d, Math.max(base, y));
        c.drawRoundRect(r, 4 * d, 4 * d, fill);
        r.set(cx - 26 * d, y - 15 * d, cx + 26 * d, y + 15 * d);
        c.drawRoundRect(r, 8 * d, 8 * d, knob);
        c.drawLine(cx - 17 * d, y, cx + 17 * d, y, mark);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                // segue
            case MotionEvent.ACTION_MOVE:
                int v = valueAt(e.getY(), top(), bottom(), max);
                if (v != value) { setValue(v); if (listener != null) listener.onMove(v); }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (listener != null) listener.onRelease(value);
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }
}
