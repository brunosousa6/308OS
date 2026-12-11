package br.os308.shell.screens;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.BoardModel;

/**
 * Gráfico de barras ou linhas da tela "Viagens e Custos". NaN = lacuna (sem dado): a barra não é desenhada e a linha quebra;
 * nunca vira zero. Tintas, vetores e textos são preparados em {@link #set}; {@code onDraw} não aloca. Legível a 1024x600
 * (eixos >= 14 dp, título 17 dp e legenda no próprio gráfico; gráfico único grande).
 */
final class TripCostChart extends View {
    private static final int MAXN = TripCostModel.MAX_POINTS;
    private final Paint[] ser = new Paint[3];
    private final Paint grid = new Paint(), txt = new Paint(Paint.ANTI_ALIAS_FLAG), title = new Paint(Paint.ANTI_ALIAS_FLAG),
            fill = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[][] data = new float[3][MAXN];
    private final float[] seg = new float[MAXN * 4];
    private final int[] colors = new int[3];
    private final float pad, textPx, titlePx;
    private int count, nSer;
    private final String[] legend = {"", "", ""};
    private boolean bars;
    private float hi;
    private String titleTxt = "", hiTxt = "", midTxt = "", zeroTxt = "", firstTxt = "", lastTxt = "", empty = "Sem dados no período";

    TripCostChart(Context c, Ui ui) {
        super(c);
        pad = ui.dp(6);
        float k = Math.max(1f, ui.p.fontScale);   // escala do tema (≥ 1): eixos 14 dp, título 17 dp no gráfico principal grande
        textPx = ui.dp(14) * k;
        titlePx = ui.dp(17) * k;
        colors[0] = ui.p.accent;
        colors[1] = ui.p.ok;
        colors[2] = ui.p.warn;
        for (int i = 0; i < 3; i++) {
            ser[i] = new Paint(Paint.ANTI_ALIAS_FLAG);
            ser[i].setColor(colors[i]);
            ser[i].setStyle(Paint.Style.STROKE);
            ser[i].setStrokeWidth(ui.dp(i == 0 ? 1.5f : 2.5f));
        }
        fill.setColor(ui.p.accent);
        dot.setColor(ui.p.accent);
        grid.setColor(ui.p.line);
        grid.setStrokeWidth(1);
        txt.setColor(ui.p.textDim);
        txt.setTextSize(textPx);
        title.setColor(ui.p.text);
        title.setTextSize(titlePx);
        title.setFakeBoldText(true);
        setBackground(ui.round(br.os308.shell.core.Palette.withAlpha(ui.p.text, 14), 12));
    }

    /** Chamado fora do desenho (pode alocar). */
    void set(TripCostModel.ChartSpec s) {
        count = Math.min(s.length(), MAXN);
        nSer = Math.min(s.series.length, 3);
        bars = s.bars;
        float mx = 0;
        for (int k = 0; k < nSer; k++) {
            for (int i = 0; i < count; i++) {
                float v = s.series[k][s.series[k].length - count + i];
                data[k][i] = v;
                if (!Float.isNaN(v) && v > mx) mx = v;
            }
        }
        hi = mx <= 0 ? 1f : mx * 1.1f;
        titleTxt = s.title + " (" + s.unit + ")";
        boolean money = s.unit.startsWith("R$");
        int dec = money ? 2 : 1;
        hiTxt = BoardModel.formatDec(hi, dec);
        midTxt = BoardModel.formatDec(hi / 2, dec);
        zeroTxt = "0";
        firstTxt = s.firstLabel;
        lastTxt = s.lastLabel;
        for (int k = 0; k < nSer; k++) legend[k] = s.legend[k];
        setContentDescription(titleTxt + (s.hasData() ? "" : ": sem dados no período"));
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        c.drawText(titleTxt, pad, pad + titlePx, title);
        if (nSer > 1) {
            float x = w - pad;
            int base = txt.getColor();
            for (int k = nSer - 1; k >= 0; k--) {   // legenda colorida, da direita para a esquerda
                txt.setColor(colors[k]);
                txt.setTextAlign(Paint.Align.RIGHT);
                c.drawText(legend[k], x, pad + titlePx, txt);
                x -= txt.measureText(legend[k]) + pad * 2;
            }
            txt.setColor(base);
            txt.setTextAlign(Paint.Align.LEFT);
        }
        float left = pad + txt.measureText(hiTxt) + pad, top = pad * 2 + titlePx + pad, right = w - pad, bottom = h - pad - textPx - pad;
        if (right - left < 10 || bottom - top < 10) return;
        float gh = bottom - top;
        c.drawLine(left, top, right, top, grid);
        c.drawLine(left, top + gh / 2, right, top + gh / 2, grid);
        c.drawLine(left, bottom, right, bottom, grid);
        c.drawText(hiTxt, pad, top + textPx * 0.8f, txt);
        c.drawText(midTxt, pad, top + gh / 2 + textPx * 0.4f, txt);
        c.drawText(zeroTxt, pad, bottom, txt);
        c.drawText(firstTxt, left, h - pad, txt);
        txt.setTextAlign(Paint.Align.RIGHT);
        c.drawText(lastTxt, right, h - pad, txt);
        txt.setTextAlign(Paint.Align.LEFT);
        boolean any = false;
        for (int k = 0; k < nSer && !any; k++) for (int i = 0; i < count; i++) if (!Float.isNaN(data[k][i])) { any = true; break; }
        if (!any) {
            txt.setTextAlign(Paint.Align.CENTER);
            c.drawText(empty, (left + right) / 2, (top + bottom) / 2, txt);
            txt.setTextAlign(Paint.Align.LEFT);
            return;
        }
        float cw = (right - left) / Math.max(1, count);
        if (bars) {
            float bw = Math.max(2f, cw * 0.7f);
            for (int i = 0; i < count; i++) {
                float v = data[0][i];
                if (Float.isNaN(v)) continue;   // lacuna: nada desenhado
                float cx = left + cw * (i + 0.5f), y = bottom - gh * Math.min(1f, v / hi);
                c.drawRect(cx - bw / 2, Math.min(y, bottom - 2f), cx + bw / 2, bottom, fill);
            }
            return;
        }
        for (int k = 0; k < nSer; k++) {
            int n = 0;
            for (int i = 0; i + 1 < count; i++) {
                float a = data[k][i], b = data[k][i + 1];
                if (Float.isNaN(a) || Float.isNaN(b)) continue;   // lacuna quebra a linha
                seg[n++] = left + cw * (i + 0.5f);
                seg[n++] = bottom - gh * Math.min(1f, a / hi);
                seg[n++] = left + cw * (i + 1.5f);
                seg[n++] = bottom - gh * Math.min(1f, b / hi);
            }
            if (n > 0) c.drawLines(seg, 0, n, ser[k]);
            if (k == 0) {   // pontos da série principal: viagem isolada (sem vizinhas) continua visível
                dot.setColor(colors[0]);
                for (int i = 0; i < count; i++) {
                    float v = data[0][i];
                    if (!Float.isNaN(v)) c.drawCircle(left + cw * (i + 0.5f), bottom - gh * Math.min(1f, v / hi), 3.5f, dot);
                }
            }
        }
    }
}
