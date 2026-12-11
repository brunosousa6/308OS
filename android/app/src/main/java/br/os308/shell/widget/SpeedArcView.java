package br.os308.shell.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/**
 * Arco do velocímetro da Home Cockpit V2: trilha de 240 graus (abertura embaixo) e arco preenchido proporcional à velocidade. Só decora e dá
 * leitura de relance; o NÚMERO fica em TextView (setTextIfChanged) por cima. Sem sombra, sem blur, sem animação: o arco avança em degraus de
 * {@link #STEP_KMH} km/h e só invalida quando o degrau muda. Paint/RectF alocados uma vez (nenhuma alocação em onDraw).
 */
public final class SpeedArcView extends View {
    public static final float MAX_KMH = 180f;
    public static final int STEP_KMH = 2;
    private static final float START = 150f, SWEEP = 240f;   // começa embaixo à esquerda, fecha embaixo à direita

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);   // halo sob o arco: traço largo e translúcido (sem blur/sombra)
    private boolean hasGlow;
    private final RectF box = new RectF();
    private int step = -1;   // -1 = sem leitura: só a trilha

    public SpeedArcView(Context c, int trackColor, int arcColor, float strokePx) { this(c, trackColor, arcColor, 0, strokePx); }

    /** @param glowColor cor ARGB do halo atrás do arco (alfa 0 = sem halo). */
    public SpeedArcView(Context c, int trackColor, int arcColor, int glowColor, float strokePx) {
        super(c);
        glow.setStyle(Paint.Style.STROKE);
        glow.setStrokeCap(Paint.Cap.ROUND);
        glow.setStrokeWidth(strokePx * 2.4f);
        glow.setColor(glowColor);
        hasGlow = (glowColor >>> 24) != 0;
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeCap(Paint.Cap.ROUND);
        track.setStrokeWidth(strokePx);
        track.setColor(trackColor);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeCap(Paint.Cap.ROUND);
        arc.setStrokeWidth(strokePx);
        arc.setColor(arcColor);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Degrau do arco para a velocidade (puro): null/NaN = -1 (sem leitura); satura em {@link #MAX_KMH}. */
    public static int stepOf(Float kmh) {
        if (kmh == null || kmh.isNaN() || kmh < 0) return -1;
        return (int) (Math.min(kmh, MAX_KMH) / STEP_KMH);
    }

    public void setSpeed(Float kmh) {
        int s = stepOf(kmh);
        if (s == step) return;
        step = s;
        invalidate();
    }

    public int step() { return step; }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float pad = (hasGlow ? glow.getStrokeWidth() : track.getStrokeWidth()) / 2f + 1f;
        float d = Math.min(w, h) - 2 * pad;
        float l = (w - d) / 2f, t = (h - d) / 2f;
        box.set(l, t, l + d, t + d);
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawArc(box, START, SWEEP, false, track);
        if (step > 0) {
            float sweep = SWEEP * Math.min(1f, step * STEP_KMH / MAX_KMH);
            if (hasGlow) c.drawArc(box, START, sweep, false, glow);
            c.drawArc(box, START, sweep, false, arc);
        }
    }
}
