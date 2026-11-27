package br.os308.shell.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

import br.os308.shell.core.Palette;

/** Mostrador em arco, leve (só desenha quando o valor muda). */
public final class GaugeView extends View {
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint value = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint unitP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final float max;
    private final String unit;
    private final float redFrom;
    private final int warnColor;
    private final int okColor;
    private Float v;

    public GaugeView(Context c, Palette p, float max, String unit, float redFrom) {
        super(c);
        this.max = max;
        this.unit = unit;
        this.redFrom = redFrom;
        okColor = p.accent;
        warnColor = p.bad;
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeCap(Paint.Cap.ROUND);
        track.setColor(p.line);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeCap(Paint.Cap.ROUND);
        value.setColor(p.text);
        value.setTextAlign(Paint.Align.CENTER);
        value.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        unitP.setColor(p.textDim);
        unitP.setTextAlign(Paint.Align.CENTER);
    }

    public void setValue(Float nv) {
        if (nv == null ? v == null : (v != null && Math.abs(nv - v) < 0.05f)) return;
        v = nv;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float s = Math.min(getWidth(), getHeight());
        float sw = s * 0.07f;
        float cx = getWidth() / 2f, cy = getHeight() / 2f + s * 0.06f, rad = s / 2f - sw;
        track.setStrokeWidth(sw);
        arc.setStrokeWidth(sw);
        r.set(cx - rad, cy - rad, cx + rad, cy + rad);
        c.drawArc(r, 135, 270, false, track);
        if (v != null) {
            float frac = Math.max(0, Math.min(1, v / max));
            arc.setColor(v >= redFrom ? warnColor : okColor);
            c.drawArc(r, 135, 270 * frac, false, arc);
        }
        value.setTextSize(s * 0.26f);
        c.drawText(v == null ? "—" : String.valueOf(Math.round(v)), cx, cy + s * 0.08f, value);
        unitP.setTextSize(s * 0.09f);
        c.drawText(unit, cx, cy + s * 0.24f, unitP);
    }
}
