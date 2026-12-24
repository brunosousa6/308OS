package br.os308.shell.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.SeriesBuffer;

/**
 * Últimos 60 s de rotação e carga do motor em duas linhas normalizadas (rpm 0..6000, carga 0..100 %). Lacunas (NaN) quebram a
 * linha: dado que não chegou nunca vira zero. Todos os arrays e Paints são criados no construtor; onDraw não aloca.
 */
public final class EngineChartView extends View {
    public static final int WINDOW_S = 60;
    private static final float RPM_MAX = 6000f, LOAD_MAX = 100f;

    private final Paint rpmLine = new Paint(Paint.ANTI_ALIAS_FLAG), loadLine = new Paint(Paint.ANTI_ALIAS_FLAG),
            grid = new Paint(), txt = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] rpm = new float[WINDOW_S], load = new float[WINDOW_S], pts = new float[WINDOW_S * 4];
    private final float pad, textPx;
    private int valid;
    private String empty = "sem dados";

    public EngineChartView(Context c, Ui ui) {
        super(c);
        pad = ui.dp(4);
        textPx = ui.dp(14);
        rpmLine.setColor(0xFF2EA8FF);
        loadLine.setColor(0xFF37D39A);
        for (Paint p : new Paint[] {rpmLine, loadLine}) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(ui.dp(2));
        }
        grid.setColor(ui.p.line);
        grid.setStrokeWidth(1);
        txt.setColor(ui.p.textDim);
        txt.setTextSize(textPx);
        java.util.Arrays.fill(rpm, Float.NaN);
        java.util.Arrays.fill(load, Float.NaN);
    }

    /** 1 Hz: copia as séries (já preenchidas pelo chamador em arrays próprios) e o texto de vazio; só então repinta. */
    public void set(SeriesBuffer rpmSeries, SeriesBuffer loadSeries, long nowMs, boolean simulated) {
        int a = rpmSeries.window(nowMs, WINDOW_S, rpm), b = loadSeries.window(nowMs, WINDOW_S, load);
        valid = Math.max(a, b);
        empty = simulated ? "SIMULADO: sem gravação" : "sem dados nos últimos 60 s";
        invalidate();
    }

    @Override
    protected void onDraw(Canvas cv) {
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float left = pad, right = w - pad, top = pad, bottom = h - pad - textPx - pad;
        if (right <= left || bottom <= top) return;
        for (int g = 0; g <= 2; g++) {
            if (g == 1 && valid == 0) continue;   // a linha do meio riscaria o texto de vazio
            float y = top + (bottom - top) * g / 2f;
            cv.drawLine(left, y, right, y, grid);
        }
        txt.setTextAlign(Paint.Align.LEFT);
        cv.drawText("-60 s", left, h - pad, txt);
        txt.setTextAlign(Paint.Align.RIGHT);
        cv.drawText("agora", right, h - pad, txt);
        if (valid == 0) {
            txt.setTextAlign(Paint.Align.CENTER);
            cv.drawText(empty, (left + right) / 2f, (top + bottom) / 2f + textPx * 0.35f, txt);
            return;
        }
        line(cv, rpm, RPM_MAX, left, right, top, bottom, rpmLine);
        line(cv, load, LOAD_MAX, left, right, top, bottom, loadLine);
    }

    private void line(Canvas cv, float[] d, float max, float left, float right, float top, float bottom, Paint p) {
        float dx = (right - left) / (WINDOW_S - 1), sy = bottom - top;
        int n = 0;
        for (int i = 0; i < WINDOW_S; i++) {
            float v = d[i];
            if (Float.isNaN(v)) continue;
            float x = left + dx * i, y = bottom - Math.min(1f, Math.max(0f, v / max)) * sy;
            boolean nextOk = i + 1 < WINDOW_S && !Float.isNaN(d[i + 1]);
            boolean prevOk = i > 0 && !Float.isNaN(d[i - 1]);
            if (nextOk) {
                pts[n++] = x;
                pts[n++] = y;
                pts[n++] = left + dx * (i + 1);
                pts[n++] = bottom - Math.min(1f, Math.max(0f, d[i + 1] / max)) * sy;
            } else if (!prevOk) {
                cv.drawCircle(x, y, p.getStrokeWidth() * 1.2f, dot(p));
            }
        }
        if (n > 0) cv.drawLines(pts, 0, n, p);
    }

    /** Ponto isolado na cor da linha, sem alocar (reaproveita o Paint de pontos). */
    private Paint dot(Paint like) {
        dot.setColor(like.getColor());
        return dot;
    }
}
