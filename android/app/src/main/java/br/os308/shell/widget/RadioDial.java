package br.os308.shell.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

import br.os308.shell.core.Palette;
import br.os308.shell.media.RadioMath;

/**
 * Dial FM 87,5–108 MHz: marcações a cada 1 MHz (números a cada 2), favoritas como pontos e o ponteiro na frequência
 * atual. Toque/arraste escolhe a frequência; ao soltar chama {@link Listener#onTune} (uma vez por gesto).
 * Nada alocado em onDraw.
 */
public final class RadioDial extends View {
    public interface Listener { void onTune(int freq10khz); }

    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG), num = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint needle = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String[] labels = new String[11];
    private Integer freq, dragging;
    private Integer[] presets = new Integer[RadioMath.PRESETS];
    private Listener listener;

    public RadioDial(Context c, Palette p) {
        super(c);
        tick.setColor(p.textDim);
        num.setColor(p.textDim);
        num.setTextAlign(Paint.Align.CENTER);
        needle.setColor(p.accent);
        needle.setStrokeCap(Paint.Cap.ROUND);
        dot.setColor(p.warn);
        for (int i = 0; i < labels.length; i++) labels[i] = String.valueOf(88 + i * 2);
    }

    public void setListener(Listener l) { listener = l; }

    public void setState(Integer f, Integer[] favs) {
        freq = f;
        presets = favs == null ? new Integer[RadioMath.PRESETS] : favs;
        invalidate();
    }

    private float pad() { return getWidth() * 0.03f; }

    private float xOf(int f) { float p = pad(); return p + RadioMath.frac(f) * (getWidth() - 2 * p); }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float p = pad();
        int f = RadioMath.fromFrac((e.getX() - p) / Math.max(1f, getWidth() - 2 * p));
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE:
                dragging = f;
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                dragging = null;
                freq = f;
                invalidate();
                if (listener != null) listener.onTune(f);
                return true;
            case MotionEvent.ACTION_CANCEL:
                dragging = null;
                invalidate();
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        float h = getHeight(), base = h * 0.62f;
        tick.setStrokeWidth(Math.max(1f, h * 0.02f));
        num.setTextSize(h * 0.2f);
        for (int mhz = 88; mhz <= 108; mhz++) {
            float x = xOf(mhz * 100);
            boolean major = mhz % 2 == 0;
            c.drawLine(x, base, x, base - h * (major ? 0.32f : 0.18f), tick);
            if (major) c.drawText(labels[(mhz - 88) / 2], x, h * 0.95f, num);
        }
        float r = h * 0.05f;
        for (Integer pf : presets) if (pf != null) c.drawCircle(xOf(pf), base + r * 2.2f, r, dot);
        Integer show = dragging != null ? dragging : freq;
        if (show != null) {
            float x = xOf(show);
            needle.setStrokeWidth(Math.max(3f, h * 0.045f));
            c.drawLine(x, h * 0.05f, x, base + r, needle);
        }
    }
}
