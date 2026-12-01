package br.os308.shell.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import br.os308.shell.core.Palette;

/**
 * Barra horizontal do consumo instantâneo (km/L, 0..{@link #MAX}) com um marcador vertical no consumo médio.
 * Abaixo da média = laranja (gastando mais que o normal), na média ou acima = cor de destaque.
 * Sem leitura: só o trilho. Nada alocado em onDraw.
 */
public final class ConsumptionBar extends View {
    public static final float MAX = 30f;
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final int accent, warn;
    private Float inst, avg;

    public ConsumptionBar(Context c, Palette p) {
        super(c);
        accent = p.accent;
        warn = p.warn;
        track.setColor(p.line);
        mark.setColor(p.text);
        mark.setStrokeCap(Paint.Cap.ROUND);
    }

    /** Cor da barra (pura, testada): abaixo da média conhecida = aviso. */
    public static boolean belowAverage(Float inst, Float avg) {
        return inst != null && avg != null && inst < avg;
    }

    public void setValues(Float instKmL, Float avgKmL) {
        if (eq(inst, instKmL) && eq(avg, avgKmL)) return;
        inst = instKmL;
        avg = avgKmL;
        invalidate();
    }

    private static boolean eq(Float a, Float b) { return a == null ? b == null : (b != null && Math.abs(a - b) < 0.05f); }

    @Override
    protected void onDraw(Canvas c) {
        float h = getHeight(), w = getWidth();
        float bh = Math.min(h * 0.5f, 18f * getResources().getDisplayMetrics().density);
        float top = (h - bh) / 2f, rad = bh / 2f;
        r.set(0, top, w, top + bh);
        c.drawRoundRect(r, rad, rad, track);
        if (inst != null) {
            float f = DashGauge.frac(inst, MAX);
            fill.setColor(belowAverage(inst, avg) ? warn : accent);
            r.set(0, top, Math.max(bh, w * f), top + bh);
            c.drawRoundRect(r, rad, rad, fill);
        }
        if (avg != null) {
            float x = w * DashGauge.frac(avg, MAX);
            mark.setStrokeWidth(Math.max(2f, bh * 0.18f));
            c.drawLine(x, top - bh * 0.45f, x, top + bh * 1.45f, mark);
        }
    }
}
