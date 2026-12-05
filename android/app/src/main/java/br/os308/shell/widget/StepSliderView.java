package br.os308.shell.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import br.os308.shell.core.Palette;

/**
 * Slider de passo inteiro (0..steps), vertical ou horizontal, com alvo de toque grande (a view inteira; o cursor tem 44 dp
 * de lado maior). Salvar só ao soltar: {@code onMove} a cada mudança de passo, {@code onRelease} ao levantar o dedo.
 * Com {@code zero >= 0} o preenchimento parte desse passo (0 dB do EQ). onDraw não aloca.
 */
public final class StepSliderView extends View {
    public interface Listener { void onMove(int step); void onRelease(int step); }

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG), tick = new Paint(),
            knob = new Paint(Paint.ANTI_ALIAS_FLAG), mark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final boolean vertical;
    /** Passo do "zero" (marca e origem do preenchimento) ou -1 = preenche a partir do início. */
    private final int zero;
    private final int steps;
    private final float d;
    private int value;
    private boolean dragging;
    private Listener listener;

    public StepSliderView(Context c, Palette p, boolean vertical, int steps, int zero, int value) {
        super(c);
        this.vertical = vertical;
        this.steps = Math.max(1, steps);
        this.zero = zero;
        this.value = Math.max(0, Math.min(this.steps, value));
        d = c.getResources().getDisplayMetrics().density;
        track.setColor(Palette.withAlpha(p.text, 34));
        fill.setColor(p.accent);
        tick.setColor(Palette.withAlpha(p.text, 70));
        tick.setStrokeWidth(Math.max(1f, d));
        knob.setColor(p.surface2 | 0xFF000000);
        mark.setColor(p.accent);
        mark.setStrokeWidth(3 * d);
        setClickable(true);
    }

    public void setListener(Listener l) { listener = l; }

    public int value() { return value; }

    public boolean isDragging() { return dragging; }

    /** Define o valor sem avisar; ignorado durante o arraste. */
    public void setValue(int v) {
        if (dragging) return;
        int nv = Math.max(0, Math.min(steps, v));
        if (nv != value) { value = nv; invalidate(); }
    }

    /** Aparência apagada (p.ex. fora do ar); o toque continua. */
    public void setDim(boolean dim) { setAlpha(dim ? 0.5f : 1f); }

    // ---- geometria (pura, estática para teste)

    /** Posição (px) -> passo, com o trecho útil de {@code from} a {@code to} (a ordem de from/to indica a direção). */
    public static int stepAt(float pos, float from, float to, int steps) {
        if (from == to) return 0;
        float t = (pos - from) / (to - from);
        return Math.max(0, Math.min(steps, Math.round(t * steps)));
    }

    private float pad() { return 26 * d; }

    private float posOf(int step) {
        float t = step / (float) steps;
        if (vertical) return (getHeight() - pad()) + t * (pad() - (getHeight() - pad()));
        return pad() + t * (getWidth() - 2 * pad());
    }

    @Override protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f, pos = posOf(value), mid = zero >= 0 ? posOf(zero) : 0f;
        float tw = 5 * d;
        if (vertical) {
            r.set(cx - tw / 2, pad(), cx + tw / 2, getHeight() - pad());
            c.drawRoundRect(r, tw, tw, track);
            if (zero >= 0) c.drawLine(cx - 13 * d, mid, cx + 13 * d, mid, tick);
            float a = zero >= 0 ? mid : getHeight() - pad();
            r.set(cx - tw / 2, Math.min(a, pos), cx + tw / 2, Math.max(a, pos));
            c.drawRoundRect(r, tw, tw, fill);
            r.set(cx - 22 * d, pos - 15 * d, cx + 22 * d, pos + 15 * d);
            c.drawRoundRect(r, 8 * d, 8 * d, knob);
            c.drawLine(cx - 14 * d, pos, cx + 14 * d, pos, mark);
        } else {
            r.set(pad(), cy - tw / 2, getWidth() - pad(), cy + tw / 2);
            c.drawRoundRect(r, tw, tw, track);
            if (zero >= 0) c.drawLine(mid, cy - 13 * d, mid, cy + 13 * d, tick);
            float a = zero >= 0 ? mid : pad();
            r.set(Math.min(a, pos), cy - tw / 2, Math.max(a, pos), cy + tw / 2);
            c.drawRoundRect(r, tw, tw, fill);
            r.set(pos - 15 * d, cy - 22 * d, pos + 15 * d, cy + 22 * d);
            c.drawRoundRect(r, 8 * d, 8 * d, knob);
            c.drawLine(pos, cy - 14 * d, pos, cy + 14 * d, mark);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                getParent().requestDisallowInterceptTouchEvent(true);
                // segue
            case MotionEvent.ACTION_MOVE: {
                int v = vertical ? stepAt(e.getY(), getHeight() - pad(), pad(), steps) : stepAt(e.getX(), pad(), getWidth() - pad(), steps);
                if (v != value) { value = v; invalidate(); if (listener != null) listener.onMove(v); }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                if (listener != null) listener.onRelease(value);
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }
}
