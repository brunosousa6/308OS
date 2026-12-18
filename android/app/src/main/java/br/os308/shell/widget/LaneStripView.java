package br.os308.shell.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import br.os308.shell.core.Palette;
import br.os308.shell.navigation.NavigationUiPolicy.LaneStripModel;

/**
 * Faixa de orientação de via do cartão do Android Auto (C20): as faixas da manobra corrente, no máximo 8, na ordem
 * física da via, com a recomendada marcada (cor de destaque, traço grosso e risco embaixo). Só desenha o que o
 * {@link LaneStripModel} — puro, sem android.*, testável na JVM — decidir: nada é deduzido aqui, e sem faixa nada
 * aparece. Vetorial (métricas e Path pré-montados fora do onDraw, rotação por célula): onDraw não aloca. Sem animação:
 * conteúdo que muda a ~1 Hz não se decora (regras de movimento da 1.1) — a mudança visível é o próprio conteúdo.
 */
public final class LaneStripView extends View {
    private static final float STROKE_DP = 2.5f;
    private static final float REC_STROKE_DP = 4f;
    private static final float SEP_DP = 1f;

    /** Ângulo por direção (graus; 0 = para cima; positivo = horário = à direita do motorista). */
    private static final float A_UTURN_LEFT = -150f, A_SHARP_LEFT = -85f, A_LEFT = -55f, A_SLIGHT_LEFT = -25f,
            A_STRAIGHT = 0f, A_SLIGHT_RIGHT = 25f, A_RIGHT = 55f, A_SHARP_RIGHT = 85f, A_UTURN_RIGHT = 150f;

    private final Paint arrow = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG),
            sep = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path chev = new Path();
    private final int cAccent, cDim, cSep;
    private final float strokePx, recStrokePx, sepPx;

    private int[] shapes = LaneStripModel.HIDDEN.shapes;
    private boolean[] recommended = LaneStripModel.HIDDEN.recommended;
    private int n;
    private boolean has;
    private float u, dotR, barHalf, barY;

    public LaneStripView(Context c, Palette p) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        strokePx = STROKE_DP * d;
        recStrokePx = REC_STROKE_DP * d;
        sepPx = SEP_DP * d;
        cAccent = p.accent;
        cDim = Palette.withAlpha(p.text, 0x5C);
        cSep = Palette.withAlpha(p.line, 0x66);
        arrow.setStyle(Paint.Style.STROKE);
        arrow.setStrokeJoin(Paint.Join.ROUND);
        arrow.setStrokeCap(Paint.Cap.ROUND);
        sep.setStrokeWidth(sepPx);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);   // a descrição vem do modelo (faixas + recomendada)
    }

    @Override public boolean hasOverlappingRendering() { return false; }

    /** Aplica o modelo (já decodificado pela política). Sem mudança de valor, não repinta; sem faixa, limpa e esvazia. */
    public void setModel(LaneStripModel m) {
        LaneStripModel v = m == null ? LaneStripModel.HIDDEN : m;
        if (same(v)) return;
        shapes = v.shapes;
        recommended = v.recommended;
        int newN = v.count();
        boolean recount = newN != n;
        n = newN;
        has = v.visible();
        setContentDescription(has ? v.contentDescription() : "");
        if (recount && getWidth() > 0 && getHeight() > 0) metrics();   // célula/glifo dependem de n
        invalidate();
    }

    private boolean same(LaneStripModel m) {
        return has == m.visible() && java.util.Arrays.equals(shapes, m.shapes)
                && java.util.Arrays.equals(recommended, m.recommended);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        metrics();
    }

    /** Métricas e Path do glifo (chamado no measure e quando a contagem de faixas muda); nunca em onDraw. */
    private void metrics() {
        float cell = getWidth() / (float) Math.max(1, n);
        float g = 0.72f * Math.min(cell, getHeight());   // glifo por célula
        u = g / 2f;
        dotR = Math.max(2f, 0.10f * Math.min(cell, getHeight()));
        barHalf = 0.30f * g;
        barY = getHeight() - Math.max(2f, 0.06f * getHeight());
        chev.reset();
        chev.moveTo(0, 0.45f * u);
        chev.lineTo(0, -0.45f * u);                               // haste
        chev.moveTo(-0.30f * u, -0.15f * u);
        chev.lineTo(0, -0.45f * u);
        chev.lineTo(0.30f * u, -0.15f * u);                      // ponta
    }

    @Override
    protected void onDraw(Canvas c) {
        if (!has || n == 0 || getWidth() <= 0) return;
        float cell = getWidth() / (float) n;
        for (int i = 0; i < n; i++) {
            float cx = cell * (i + 0.5f), cy = getHeight() / 2f;
            boolean rec = recommended[i];
            int shape = shapes[i];
            if (shape == LaneStripModel.SHAPE_UNKNOWN) {
                dot.setColor(rec ? cAccent : cDim);   // via sem direção conhecida: ponto neutro, nunca uma direção inventada
                c.drawCircle(cx, cy, rec ? dotR * 1.4f : dotR, dot);
            } else {
                c.save();
                c.translate(cx, cy);
                c.rotate(angleOf(shape));
                arrow.setStrokeWidth(rec ? recStrokePx : strokePx);
                arrow.setColor(rec ? cAccent : cDim);
                c.drawPath(chev, arrow);
                c.restore();
            }
            if (rec) {   // risco embaixo: a recomendada fica marcada mesmo sem enxergar cor
                arrow.setStrokeWidth(recStrokePx);
                arrow.setColor(cAccent);
                c.drawLine(cx - barHalf, barY, cx + barHalf, barY, arrow);
            }
        }
        sep.setColor(cSep);
        for (int i = 1; i < n; i++) c.drawLine(cell * i, 0, cell * i, getHeight(), sep);
    }

    private static float angleOf(int shape) {
        switch (shape) {
            case LaneStripModel.SHAPE_SLIGHT_LEFT: return A_SLIGHT_LEFT;
            case LaneStripModel.SHAPE_LEFT: return A_LEFT;
            case LaneStripModel.SHAPE_SHARP_LEFT: return A_SHARP_LEFT;
            case LaneStripModel.SHAPE_UTURN_LEFT: return A_UTURN_LEFT;
            case LaneStripModel.SHAPE_SLIGHT_RIGHT: return A_SLIGHT_RIGHT;
            case LaneStripModel.SHAPE_RIGHT: return A_RIGHT;
            case LaneStripModel.SHAPE_SHARP_RIGHT: return A_SHARP_RIGHT;
            case LaneStripModel.SHAPE_UTURN_RIGHT: return A_UTURN_RIGHT;
            default: return A_STRAIGHT;
        }
    }
}
