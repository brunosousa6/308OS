package br.os308.shell.screens;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.View;

import java.util.List;
import java.util.Locale;

import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.TripSegment;

/**
 * Consumo por trecho de ~1 km (km/L). Todo trecho é ESTIMATIVA do OBD; a legenda diz isso e o formato distingue sem depender
 * de cor: barra cheia = estimativa com cobertura completa; barra HACHURADA com contorno tracejado = cobertura parcial;
 * contorno tracejado vazio = sem dado. Sem alocação em onDraw (tintas, retângulos e textos preparados em {@link #setData}).
 */
final class TripBarChart extends View {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), hatch = new Paint(Paint.ANTI_ALIAS_FLAG),
            dash = new Paint(Paint.ANTI_ALIAS_FLAG), axis = new Paint(), txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect bar = new Rect();
    private final float pad, textPx, hatchStep;
    private float[] kmpl = new float[0];
    private byte[] kind = new byte[0];   // 0 completo, 1 parcial, 2 sem dado
    private int count;
    private float max = 1f;
    private String maxTxt = "", midTxt = "", firstTxt = "", lastTxt = "", empty = "Sem trechos (a viagem precisa passar de 1 km).";

    TripBarChart(Context c, Ui ui) {
        super(c);
        pad = ui.dp(6);
        textPx = ui.dp(12);
        hatchStep = ui.dp(6);
        fill.setColor(ui.p.accent);
        hatch.setColor(ui.p.accent);
        hatch.setStyle(Paint.Style.STROKE);
        hatch.setStrokeWidth(Math.max(1, ui.dp(1.5f)));
        dash.setColor(ui.p.textDim);
        dash.setStyle(Paint.Style.STROKE);
        dash.setStrokeWidth(Math.max(1, ui.dp(1.5f)));
        dash.setPathEffect(new DashPathEffect(new float[] {ui.dp(4), ui.dp(3)}, 0));
        axis.setColor(ui.p.line);
        axis.setStrokeWidth(Math.max(1, ui.dp(1)));
        txt.setColor(ui.p.textDim);
        txt.setTextSize(textPx);
    }

    void setData(List<TripSegment> segs) {
        count = segs == null ? 0 : segs.size();
        if (kmpl.length < count) {
            kmpl = new float[count];
            kind = new byte[count];
        }
        float hi = 5f;
        for (int i = 0; i < count; i++) {
            TripSegment s = segs.get(i);
            Double v = s.kmPerL();
            kmpl[i] = v == null ? 0f : (float) Math.min(60.0, v);
            kind[i] = (byte) (v == null ? 2 : s.partial() ? 1 : 0);
            if (kmpl[i] > hi) hi = kmpl[i];
        }
        max = (float) Math.ceil(hi / 5f) * 5f;
        maxTxt = String.format(Locale.ROOT, "%d km/L est.", (int) max).replace('.', ',');
        midTxt = String.format(Locale.ROOT, "%d", (int) (max / 2));
        firstTxt = count > 0 ? "km 1" : "";
        lastTxt = count > 1 ? "km " + count : "";
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(resolveSize(0, w), resolveSize((int) (textPx * 14), h));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float top = pad + textPx, bottom = h - pad - textPx, left = pad + textPx * 1.5f, right = w - pad;
        c.drawLine(left, bottom, right, bottom, axis);
        c.drawLine(left, top, right, top, axis);
        c.drawText(maxTxt, left, top - textPx * 0.25f, txt);
        c.drawText(midTxt, pad, (top + bottom) / 2f + textPx * 0.35f, txt);
        if (count == 0) {
            c.drawText(empty, left + pad, (top + bottom) / 2f, txt);
            return;
        }
        float slot = (right - left) / Math.max(count, 1), gap = Math.min(slot * 0.2f, pad), bw = Math.max(1f, slot - gap);
        for (int i = 0; i < count; i++) {
            float x0 = left + slot * i + gap / 2f, x1 = x0 + bw;
            if (kind[i] == 2) {
                bar.set((int) x0, (int) (bottom - (bottom - top) * 0.15f), (int) x1, (int) bottom);
                c.drawRect(bar, dash);
                continue;
            }
            float y = bottom - (bottom - top) * (kmpl[i] / max);
            bar.set((int) x0, (int) y, (int) x1, (int) bottom);
            if (kind[i] == 0) {
                c.drawRect(bar, fill);
            } else {
                c.save();
                c.clipRect(bar);
                for (float d = -(bottom - y); d < bw; d += hatchStep) c.drawLine(x0 + d, bottom, x0 + d + (bottom - y), y, hatch);
                c.restore();
                c.drawRect(bar, dash);
            }
        }
        c.drawText(firstTxt, left, h - pad * 0.5f, txt);
        if (count > 1) c.drawText(lastTxt, right - txt.measureText(lastTxt), h - pad * 0.5f, txt);
    }
}
