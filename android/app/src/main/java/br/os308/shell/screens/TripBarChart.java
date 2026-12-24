package br.os308.shell.screens;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.List;
import java.util.Locale;

import br.os308.shell.core.Palette;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.TripSegment;

/**
 * Consumo por trecho de ~1 km (km/L). Todo trecho é ESTIMATIVA do OBD; a legenda diz isso e o formato distingue sem depender
 * de cor: barra cheia = estimativa com cobertura completa; barra HACHURADA com contorno tracejado = cobertura parcial;
 * contorno tracejado vazio = sem dado. Sem alocação em onDraw (tintas, retângulos e textos preparados em {@link #setData}).
 * C34: tocar num trecho o destaca e entrega o texto dele ({@link OnSelect}: km, km/L estimado e cobertura; sem inventar custo).
 */
final class TripBarChart extends View {
    /** Trecho tocado: índice (0 = km 1) e o texto. */
    interface OnSelect { void onSelect(int index, String info); }

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), hatch = new Paint(Paint.ANTI_ALIAS_FLAG),
            dash = new Paint(Paint.ANTI_ALIAS_FLAG), axis = new Paint(), txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect bar = new Rect();
    private final Paint selP = new Paint();
    private final float pad, textPx, hatchStep, slopPx;
    private String[] info = new String[0];
    private OnSelect onSelect;
    private int selected = -1;
    private float plotL, plotR, downX, downY;
    private boolean down;
    private float[] kmpl = new float[0];
    private byte[] kind = new byte[0];   // 0 completo, 1 parcial, 2 sem dado
    private int count;
    private float max = 1f;
    private String maxTxt = "", midTxt = "", firstTxt = "", lastTxt = "", empty = "Sem trechos (a viagem precisa passar de 1 km).";

    TripBarChart(Context c, Ui ui) {
        super(c);
        pad = ui.dp(6);
        textPx = ui.dp(14);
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
        selP.setColor(Palette.withAlpha(ui.p.text, 40));
        slopPx = ViewConfiguration.get(c).getScaledTouchSlop();
    }

    void setOnSelect(OnSelect l) { onSelect = l; }

    void setData(List<TripSegment> segs) {
        count = segs == null ? 0 : segs.size();
        selected = -1;
        if (kmpl.length < count) {
            kmpl = new float[count];
            kind = new byte[count];
        }
        if (info.length < count) info = new String[count];
        float hi = 5f;
        for (int i = 0; i < count; i++) {
            TripSegment s = segs.get(i);
            Double v = s.kmPerL();
            kmpl[i] = v == null ? 0f : (float) Math.min(60.0, v);
            kind[i] = (byte) (v == null ? 2 : s.partial() ? 1 : 0);
            if (kmpl[i] > hi) hi = kmpl[i];
            info[i] = "km " + (i + 1) + "  ·  " + (v == null ? "sem dado de combustível (km/L —)"
                    : String.format(Locale.ROOT, "%.1f km/L estimado", v).replace('.', ',') + (kind[i] == 1 ? "  ·  cobertura parcial" : "  ·  cobertura completa"))
                    + "  ·  " + String.format(Locale.ROOT, "%.2f km", s.km).replace('.', ',') + " no trecho";
        }
        max = (float) Math.ceil(hi / 5f) * 5f;
        maxTxt = String.format(Locale.ROOT, "%d km/L est.", (int) max).replace('.', ',');
        midTxt = String.format(Locale.ROOT, "%d", (int) (max / 2));
        firstTxt = count > 0 ? "km 1" : "";
        lastTxt = count > 1 ? "km " + count : "";
        invalidate();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                down = true;
                return true;
            case MotionEvent.ACTION_UP:
                if (down && Math.abs(e.getX() - downX) <= slopPx && Math.abs(e.getY() - downY) <= slopPx) {
                    int i = TripCostChart.slotAt(e.getX(), plotL, plotR, count);
                    if (i >= 0) {
                        selected = i;
                        invalidate();
                        performClick();
                        if (onSelect != null) onSelect.onSelect(i, info[i]);
                    }
                }
                down = false;
                return true;
            case MotionEvent.ACTION_CANCEL:
                down = false;
                return true;
            default:
                return true;
        }
    }

    @Override public boolean performClick() { return super.performClick(); }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(resolveSize(0, w), resolveSize((int) (textPx * 14), h));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float top = pad + textPx, bottom = h - pad - textPx, left = pad + textPx * 1.5f, right = w - pad;
        plotL = left;
        plotR = right;
        c.drawLine(left, bottom, right, bottom, axis);
        c.drawLine(left, top, right, top, axis);
        c.drawText(maxTxt, left, top - textPx * 0.25f, txt);
        c.drawText(midTxt, pad, (top + bottom) / 2f + textPx * 0.35f, txt);
        if (count == 0) {
            c.drawText(empty, left + pad, (top + bottom) / 2f, txt);
            return;
        }
        float slot = (right - left) / Math.max(count, 1), gap = Math.min(slot * 0.2f, pad), bw = Math.max(1f, slot - gap);
        if (selected >= 0 && selected < count) c.drawRect(left + slot * selected, top, left + slot * (selected + 1), bottom, selP);   // trecho tocado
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
