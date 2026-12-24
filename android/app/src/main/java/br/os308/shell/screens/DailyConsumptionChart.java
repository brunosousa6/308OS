package br.os308.shell.screens;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

import br.os308.shell.core.Palette;

/**
 * Sete barras diárias + linha horizontal de referência semanal. Dia sem barra (NaN) fica vazio com o motivo escrito, nunca 0.
 * Tudo que o desenho precisa (tintas, geometria, textos) é preparado em {@link #bind}/{@link #onSizeChanged}; {@code onDraw} não
 * aloca. Toque seleciona a coluna inteira (largura/7 e altura toda: bem acima de 48 dp a 1024x600) e chama {@link OnSelect}.
 * Uso: {@code chart.bind(model, palette); chart.setOnSelect(...)}. Cores vêm do {@link Palette} (não há cores fixas).
 */
final class DailyConsumptionChart extends View {
    interface OnSelect { void onSelect(int index, DailyConsumptionModel.Bar bar); }

    private static final int N = DailyConsumptionModel.N;
    private final Paint barP = new Paint(Paint.ANTI_ALIAS_FLAG), partialP = new Paint(Paint.ANTI_ALIAS_FLAG),
            selP = new Paint(), selBg = new Paint(), axisP = new Paint(), refP = new Paint(Paint.ANTI_ALIAS_FLAG),
            valP = new Paint(Paint.ANTI_ALIAS_FLAG), dimP = new Paint(Paint.ANTI_ALIAS_FLAG), lblP = new Paint(Paint.ANTI_ALIAS_FLAG),
            titleP = new Paint(Paint.ANTI_ALIAS_FLAG), refTxtP = new Paint(Paint.ANTI_ALIAS_FLAG), emptyP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density, pad, textPx, titlePx, valPx;
    // geometria (preenchida em relayout)
    private final float[] colL = new float[N], colR = new float[N], barTop = new float[N];
    private float plotL, plotR, plotTop, plotBottom, refY, titleY, lblY1, lblY2, legendY, legendX, w, h;
    private boolean laidOut;

    private DailyConsumptionModel model;
    private Palette palette;
    private String lastKey;
    private int selected = -1;
    private OnSelect listener;

    DailyConsumptionChart(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        pad = 6 * density;
        textPx = 14 * density;   // piso de legibilidade: eixos/rótulos 14 sp, valores 16 sp, título 17 sp
        valPx = 16 * density;
        titlePx = 17 * density;
        axisP.setStrokeWidth(Math.max(1f, density));
        refP.setStyle(Paint.Style.STROKE);
        refP.setStrokeWidth(1.5f * density);   // referência discreta (1,5 dp, tracejada, translúcida): as barras são o protagonista
        refP.setPathEffect(new DashPathEffect(new float[]{8 * density, 6 * density}, 0));
        emptyP.setStyle(Paint.Style.STROKE);   // dia sem barra: caixa tracejada vazia (diferente de um zero real, que seria uma barra de altura 0)
        emptyP.setStrokeWidth(Math.max(1f, density));
        emptyP.setPathEffect(new DashPathEffect(new float[]{4 * density, 4 * density}, 0));
        selP.setStyle(Paint.Style.STROKE);
        selP.setStrokeWidth(2 * density);
        valP.setTextSize(valPx);
        valP.setTextAlign(Paint.Align.CENTER);
        valP.setFakeBoldText(true);
        dimP.setTextSize(textPx);
        dimP.setTextAlign(Paint.Align.CENTER);
        lblP.setTextSize(textPx);
        lblP.setTextAlign(Paint.Align.CENTER);
        titleP.setTextSize(titlePx);
        titleP.setFakeBoldText(true);
        refTxtP.setTextSize(textPx);
        refTxtP.setTextAlign(Paint.Align.RIGHT);
        refTxtP.setFakeBoldText(true);
        setMinimumHeight((int) (150 * density));
        setFocusable(true);
    }

    void setOnSelect(OnSelect l) { listener = l; }

    int selectedIndex() { return selected; }

    /** Chamado fora do desenho. Conteúdo e paleta idênticos: não faz nada (sem invalidate). */
    void bind(DailyConsumptionModel m, Palette p) {
        if (m == null || p == null) return;
        if (palette == p && lastKey != null && lastKey.equals(m.key)) return;
        if (palette != p) applyPalette(p);
        palette = p;
        model = m;
        lastKey = m.key;
        if (selected >= N) selected = -1;
        refreshDescription();
        relayout();
        invalidate();
    }

    /** Seleciona a coluna {@code i} (-1 limpa) e notifica; só redesenha se a seleção mudou. */
    void select(int i) {
        if (i < -1 || i >= N) return;
        boolean changed = i != selected;
        selected = i;
        if (changed) { refreshDescription(); invalidate(); }
        if (i >= 0 && listener != null && model != null) listener.onSelect(i, model.bars[i]);
    }

    private void applyPalette(Palette p) {
        barP.setColor(p.accent);
        partialP.setColor(Palette.withAlpha(p.accent, 120));
        selP.setColor(p.text);
        selBg.setColor(Palette.withAlpha(p.text, 22));
        axisP.setColor(p.line);
        refP.setColor(Palette.withAlpha(p.warn, 170));
        emptyP.setColor(p.textDim);
        valP.setColor(p.text);
        dimP.setColor(p.textDim);
        lblP.setColor(p.textDim);
        titleP.setColor(p.text);
    }

    private void refreshDescription() {
        if (model == null) return;
        String d = model.summary;
        if (selected >= 0) d += " Selecionado: " + model.bars[selected].detail + ".";
        setContentDescription(d);
    }

    @Override protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        super.onSizeChanged(nw, nh, ow, oh);
        relayout();
    }

    /** Recalcula a geometria só escrevendo nos arrays pré-alocados. */
    private void relayout() {
        w = getWidth();
        h = getHeight();
        laidOut = false;
        if (model == null || w <= 0 || h <= 0) return;
        titleY = pad + titlePx;
        plotL = pad;
        plotR = w - pad;
        plotTop = titleY + pad + valPx;               // folga para o valor sobre a barra mais alta
        legendY = h;   // sem linha própria de legenda: ela vai ao lado do título
        legendX = pad + titleP.measureText(model.title) + 14 * density;
        lblY2 = legendY - textPx - pad;
        lblY1 = lblY2 - textPx - 2;
        plotBottom = lblY1 - textPx - pad;
        if (plotR - plotL < 10 || plotBottom - plotTop < 10) return;
        float colW = (plotR - plotL) / N, gap = Math.min(colW * 0.22f, 14 * density), ph = plotBottom - plotTop;
        for (int i = 0; i < N; i++) {
            colL[i] = plotL + i * colW;
            colR[i] = colL[i] + colW;
            barTop[i] = plotBottom - DailyConsumptionModel.barHeight(model.bars[i].value, model.axisMax, ph);
        }
        refY = model.hasRef ? plotBottom - DailyConsumptionModel.barHeight(model.refValue, model.axisMax, ph) : Float.NaN;
        barGap = gap;
        emptyH = Math.min(30 * density, ph * 0.5f);
        laidOut = true;
    }

    private float barGap, emptyH;

    @Override protected void onDraw(Canvas c) {
        DailyConsumptionModel m = model;
        if (m == null || !laidOut) return;
        titleP.setTextAlign(Paint.Align.LEFT);
        c.drawText(m.title, pad, titleY, titleP);
        refTxtP.setColor(m.hasRef ? palette.warn : palette.textDim);   // laranja só rotula a linha de média
        c.drawText(m.refText, w - pad, titleY, refTxtP);
        c.drawLine(plotL, plotBottom, plotR, plotBottom, axisP);
        for (int i = 0; i < N; i++) {
            DailyConsumptionModel.Bar b = m.bars[i];
            float cx = (colL[i] + colR[i]) / 2;
            if (i == selected) c.drawRect(colL[i], plotTop - valPx - 2, colR[i], lblY2 + 4, selBg);
            if (b.hasBar()) {
                float l = colL[i] + barGap, r = colR[i] - barGap, t = barTop[i];
                c.drawRect(l, t, r, plotBottom, b.today ? partialP : barP);
                if (i == selected) c.drawRect(l, t, r, plotBottom, selP);
                float vy = t - 4 * density;
                // valor colado na linha de referência: sobe para cima da linha (fica legível; nada é alocado)
                if (!Float.isNaN(refY) && vy >= refY - 2 * density && vy - valPx <= refY + 2 * density) vy = refY - 4 * density;
                c.drawText(b.valueText, cx, vy, valP);
            } else {
                c.drawRect(colL[i] + barGap, plotBottom - emptyH, colR[i] - barGap, plotBottom, emptyP);
                c.drawText(b.sub, cx, plotBottom - 8 * density, dimP);   // motivo escrito dentro da caixa vazia: dia identificado, sem barra
            }
            c.drawText(b.label, cx, lblY1 + textPx, lblP);
            if (!b.tag.isEmpty()) c.drawText(b.tag, cx, lblY2 + textPx, dimP);
        }
        if (m.hasRef) c.drawLine(plotL, refY, plotR, refY, refP);
        dimP.setTextAlign(Paint.Align.LEFT);
        c.drawText(m.legend, legendX, titleY, dimP);
        dimP.setTextAlign(Paint.Align.CENTER);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) return laidOut && DailyConsumptionModel.slotAt(e.getX(), plotL, plotR, N) >= 0;
        if (a == MotionEvent.ACTION_UP && laidOut) {
            int i = DailyConsumptionModel.slotAt(e.getX(), plotL, plotR, N);
            if (i >= 0) { select(i); performClick(); }
            return true;
        }
        return a == MotionEvent.ACTION_MOVE || a == MotionEvent.ACTION_CANCEL;
    }

    @Override public boolean performClick() { return super.performClick(); }
}
