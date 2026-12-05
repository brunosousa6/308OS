package br.os308.shell.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import br.os308.shell.core.Palette;
import br.os308.shell.screens.audio.StudioMath;

/**
 * Curva de resposta do 308 OS Audio DSP: eixo de frequência logarítmico 20 Hz–20 kHz, +-12 dB. Mostra a FORMA do EQ
 * (HPF/LPF/bass/gráfico/paramétrico) e uma linha tracejada com o ganho geral (pré-amp). No modo paramétrico os nós
 * (frequência/ganho) podem ser arrastados. onDraw não aloca: caminhos, tintas e textos são pré-criados; as posições vêm
 * de arrays preenchidos fora do desenho.
 */
public final class DspCurveView extends View {
    public interface NodeListener {
        void onNodeSelect(int index);
        /** Durante o arraste (frequência e ganho já arredondados). */
        void onNodeMove(int index, double hz, double gainDb);
        /** Soltou: hora de salvar. */
        void onNodeRelease(int index);
    }

    private static final int N = 96;
    private static final double[] FREQS = StudioMath.logFreqs(N);
    private static final double[] GRID_HZ = {20, 50, 100, 200, 500, 1000, 2000, 5000, 10000, 20000};
    private static final String[] GRID_TXT = {"20", "50", "100", "200", "500", "1k", "2k", "5k", "10k", "20k"};
    private static final double[] GRID_DB = {12, 6, 0, -6, -12};
    private static final String[] GRID_DB_TXT = {"+12", "+6", "0", "-6", "-12"};

    private final Paint grid = new Paint(), zero = new Paint(), label = new Paint(Paint.ANTI_ALIAS_FLAG), curve = new Paint(Paint.ANTI_ALIAS_FLAG),
            fill = new Paint(Paint.ANTI_ALIAS_FLAG), gainLine = new Paint(Paint.ANTI_ALIAS_FLAG), node = new Paint(Paint.ANTI_ALIAS_FLAG),
            ring = new Paint(Paint.ANTI_ALIAS_FLAG), plot = new Paint(Paint.ANTI_ALIAS_FLAG), warnTxt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path line = new Path(), area = new Path();
    private final RectF box = new RectF();
    private final float d;
    private final int accent, textColor;

    private final double[] db = new double[N];
    private final float[] px = new float[N], py = new float[N];
    private final float[] nx = new float[8], ny = new float[8];
    private final double[] nf = new double[8], ng = new double[8];
    private int nodes, selected = -1, dragging = -1;
    private boolean dimmed, hasCurve;
    private double gainDb;
    private String gainText = "";
    private String dimText = "";
    private NodeListener listener;
    private float left, top, right, bottom;

    public DspCurveView(Context c, Palette p) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        accent = p.accent;
        textColor = p.text;
        grid.setColor(Palette.withAlpha(p.text, 26));
        grid.setStrokeWidth(Math.max(1f, d));
        zero.setColor(Palette.withAlpha(p.text, 90));
        zero.setStrokeWidth(Math.max(1f, 1.5f * d));
        label.setColor(p.textDim);
        label.setTextSize(12 * d);
        label.setTextAlign(Paint.Align.CENTER);
        curve.setStyle(Paint.Style.STROKE);
        curve.setStrokeWidth(3 * d);
        curve.setStrokeJoin(Paint.Join.ROUND);
        curve.setColor(accent);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(Palette.withAlpha(accent, 52));
        gainLine.setStyle(Paint.Style.STROKE);
        gainLine.setStrokeWidth(Math.max(1f, 1.5f * d));
        gainLine.setColor(p.warn);
        gainLine.setPathEffect(new DashPathEffect(new float[] {8 * d, 6 * d}, 0));
        node.setColor(accent);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(3 * d);
        ring.setColor(p.text);
        plot.setColor(Palette.withAlpha(p.text, 10));
        warnTxt.setColor(p.warn);
        warnTxt.setTextSize(13 * d);
        warnTxt.setTextAlign(Paint.Align.LEFT);
    }

    public void setNodeListener(NodeListener l) { listener = l; }

    /** Ganho geral (pré-amp total) e seu rótulo, p.ex. "geral -3,5 dB". Vazio = sem linha. */
    public void setGain(double gainDb, String text) {
        this.gainDb = gainDb;
        this.gainText = text == null ? "" : text;
        invalidate();
    }

    /** DSP em bypass: a curva fica apagada e um aviso é escrito no canto. */
    public void setDimmed(boolean dim, String text) {
        dimmed = dim;
        dimText = text == null ? "" : text;
        invalidate();
    }

    /** Curva em dB nos pontos de {@link StudioMath#logFreqs(int)} com 96 pontos (use {@link #freqs()}). */
    public void setCurve(double[] values) {
        if (values == null || values.length < N) return;
        System.arraycopy(values, 0, db, 0, N);
        hasCurve = true;
        project();
        invalidate();
    }

    /** Frequências (Hz) que {@link #setCurve} espera (compartilhado; não modificar). */
    public static double[] freqs() { return FREQS; }

    /** Nós paramétricos (até 8); selected = índice destacado ou -1. */
    public void setNodes(int n, double[] f, double[] g, int selected) {
        if (dragging >= 0) return;   // não mexe durante o arraste
        nodes = Math.max(0, Math.min(8, n));
        for (int i = 0; i < nodes; i++) { nf[i] = f[i]; ng[i] = g[i]; }
        this.selected = selected;
        projectNodes();
        invalidate();
    }

    private void layout() {
        left = 34 * d;
        right = getWidth() - 16 * d;
        top = 10 * d;
        bottom = getHeight() - 22 * d;
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        layout();
        project();
        projectNodes();
    }

    private void project() {
        for (int i = 0; i < N; i++) {
            px[i] = StudioMath.freqToX(FREQS[i], left, right);
            py[i] = StudioMath.dbToY(db[i], top, bottom, StudioMath.DB_RANGE);
        }
    }

    private void projectNodes() {
        for (int i = 0; i < nodes; i++) {
            nx[i] = StudioMath.freqToX(nf[i], left, right);
            ny[i] = StudioMath.dbToY(ng[i], top, bottom, StudioMath.DB_RANGE);
        }
    }

    @Override protected void onDraw(Canvas c) {
        box.set(left, top, right, bottom);
        c.drawRoundRect(box, 6 * d, 6 * d, plot);
        for (int i = 0; i < GRID_HZ.length; i++) {
            float x = StudioMath.freqToX(GRID_HZ[i], left, right);
            c.drawLine(x, top, x, bottom, grid);
            c.drawText(GRID_TXT[i], x, getHeight() - 5 * d, label);
        }
        label.setTextAlign(Paint.Align.RIGHT);
        for (int i = 0; i < GRID_DB.length; i++) {
            float y = StudioMath.dbToY(GRID_DB[i], top, bottom, StudioMath.DB_RANGE);
            c.drawLine(left, y, right, y, GRID_DB[i] == 0 ? zero : grid);
            c.drawText(GRID_DB_TXT[i], left - 5 * d, y + 4 * d, label);
        }
        label.setTextAlign(Paint.Align.CENTER);
        int a = dimmed ? 70 : 255;
        if (hasCurve) {
            float y0 = StudioMath.dbToY(0, top, bottom, StudioMath.DB_RANGE);
            line.reset();
            area.reset();
            line.moveTo(px[0], py[0]);
            area.moveTo(px[0], y0);
            area.lineTo(px[0], py[0]);
            for (int i = 1; i < N; i++) { line.lineTo(px[i], py[i]); area.lineTo(px[i], py[i]); }
            area.lineTo(px[N - 1], y0);
            area.close();
            fill.setAlpha(dimmed ? 16 : 52);
            c.drawPath(area, fill);
            curve.setAlpha(a);
            c.drawPath(line, curve);
        }
        if (!gainText.isEmpty() && Math.abs(gainDb) >= 0.25) {
            float y = StudioMath.dbToY(gainDb, top, bottom, StudioMath.DB_RANGE);
            line.reset();
            line.moveTo(left, y);
            line.lineTo(right, y);
            c.drawPath(line, gainLine);
            warnTxt.setTextAlign(Paint.Align.RIGHT);
            c.drawText(gainText, right - 4 * d, y + (gainDb > 0 ? 16 * d : -5 * d), warnTxt);
        }
        for (int i = 0; i < nodes; i++) {
            node.setAlpha(a);
            c.drawCircle(nx[i], ny[i], (i == selected ? 12 : 9) * d, node);
            if (i == selected) c.drawCircle(nx[i], ny[i], 15 * d, ring);
        }
        if (dimmed && !dimText.isEmpty()) {
            warnTxt.setTextAlign(Paint.Align.LEFT);
            c.drawText(dimText, left + 8 * d, top + 18 * d, warnTxt);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (listener == null || nodes == 0) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                int hit = StudioMath.nearest(nx, ny, nodes, e.getX(), e.getY(), 30 * d);
                if (hit < 0) return false;
                dragging = hit;
                selected = hit;
                getParent().requestDisallowInterceptTouchEvent(true);
                listener.onNodeSelect(hit);
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (dragging < 0) return false;
                double hz = StudioMath.niceHz(StudioMath.xToFreq(e.getX(), left, right));
                hz = Math.max(StudioMath.F_MIN, Math.min(StudioMath.F_MAX, hz));
                double g = Math.round(StudioMath.yToDb(e.getY(), top, bottom, StudioMath.DB_RANGE) / StudioMath.GAIN_STEP_DB) * StudioMath.GAIN_STEP_DB;
                nf[dragging] = hz;
                ng[dragging] = g;
                projectNodes();
                invalidate();
                listener.onNodeMove(dragging, hz, g);
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (dragging < 0) return false;
                int i = dragging;
                dragging = -1;
                listener.onNodeRelease(i);
                return true;
            }
            default:
                return true;
        }
    }
}
