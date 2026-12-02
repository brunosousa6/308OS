package br.os308.shell.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.view.View;

import br.os308.shell.core.Motion;
import br.os308.shell.core.Palette;

/** Curva ILUSTRATIVA dos quatro ajustes (não é medição do som). Anima até o novo desenho e para. onDraw não aloca. */
public final class EqCurveView extends View {
    private static final float[] POS = {0.07f, 0.26f, 0.55f, 0.86f}, WIDTH = {0.09f, 0.14f, 0.17f, 0.17f};
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), area = new Paint(Paint.ANTI_ALIAS_FLAG), grid = new Paint(), txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path(), fill = new Path();
    private final float[] shown = new float[4], target = new float[4];
    private final float d;
    private long last;

    public EqCurveView(Context c, Palette p) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(3 * d);
        line.setColor(p.accent);
        area.setColor(Palette.withAlpha(p.accent, 46));
        grid.setColor(Palette.withAlpha(p.text, 22));
        txt.setColor(p.textDim);
        txt.setTextSize(12 * d);
    }

    /** -1..+1 por canal. */
    public void setLevels(float heavy, float bass, float mid, float treble) {
        target[0] = heavy; target[1] = bass; target[2] = mid; target[3] = treble;
        last = 0;
        invalidate();
    }

    /** Altura da curva em x (0..1). Pura. */
    static float curve(float[] lv, float x) {
        float s = 0;
        for (int i = 0; i < 4; i++) {
            float u = (x - POS[i]) / WIDTH[i];
            s += lv[i] * (float) Math.exp(-u * u);
        }
        return Math.max(-1f, Math.min(1f, s * 0.8f));
    }

    @Override
    protected void onDraw(Canvas c) {
        long t = SystemClock.uptimeMillis();
        float k = Motion.light() ? 1f : Math.min(1f, (last == 0 ? 16 : Math.min(100, t - last)) / 90f);
        last = t;
        boolean moving = false;
        for (int i = 0; i < 4; i++) {
            float df = target[i] - shown[i];
            if (Math.abs(df) < 0.004f) shown[i] = target[i];
            else { shown[i] += df * k; moving = true; }
        }
        float w = getWidth(), h = getHeight(), mid = h / 2f;
        for (int i = 1; i < 10; i++) c.drawLine(w * i / 10f, 0, w * i / 10f, h, grid);
        for (int i = 0; i <= 4; i++) c.drawLine(0, h * i / 4f, w, h * i / 4f, grid);
        path.rewind();
        fill.rewind();
        fill.moveTo(0, h);
        for (int i = 0; i <= 64; i++) {
            float x = w * i / 64f, y = mid - curve(shown, i / 64f) * (mid - 4 * d);
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            fill.lineTo(x, y);
        }
        fill.lineTo(w, h);
        fill.close();
        c.drawPath(fill, area);
        c.drawPath(path, line);
        c.drawText("Curva ilustrativa", 8 * d, 16 * d, txt);
        if (moving) postInvalidateOnAnimation();
    }
}
