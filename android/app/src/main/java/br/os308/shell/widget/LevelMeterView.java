package br.os308.shell.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import br.os308.shell.core.Palette;

/** Barra de pico (-60..0 dBFS) com borda vermelha quando há clipping. Atualizada por {@link #set}; onDraw não aloca. */
public final class LevelMeterView extends View {
    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG), bar = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final int ok, warn, bad;
    private final float d;
    private float frac;
    private boolean clip;

    public LevelMeterView(Context c, Palette p) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        ok = p.ok; warn = p.warn; bad = p.bad;
        bg.setColor(Palette.withAlpha(p.text, 34));
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(2 * d);
        edge.setColor(bad);
    }

    public void set(float fraction, boolean clipping) {
        float f = Math.max(0f, Math.min(1f, fraction));
        if (f != frac || clipping != clip) { frac = f; clip = clipping; invalidate(); }
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), rad = h / 2f;
        r.set(0, 0, w, h);
        c.drawRoundRect(r, rad, rad, bg);
        if (frac > 0f) {
            bar.setColor(clip || frac > 0.97f ? bad : (frac > 0.85f ? warn : ok));
            r.set(0, 0, Math.max(h, w * frac), h);
            c.drawRoundRect(r, rad, rad, bar);
        }
        if (clip) {
            r.set(d, d, w - d, h - d);
            c.drawRoundRect(r, rad, rad, edge);
        }
    }
}
