package br.os308.shell.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

import br.os308.shell.core.Motion;

/**
 * Arco do velocímetro da Home Cockpit V3: trilha de 240 graus (abertura embaixo) e arco preenchido proporcional à velocidade. Só decora e dá
 * leitura de relance; o NÚMERO (dominante) fica em TextView (setTextIfChanged) por cima. Sem sombra e sem blur.
 *
 * <p>Alvo em degraus de {@link #STEP_KMH} km/h (só invalida quando o degrau muda). O arco chega ao alvo com amortecimento exponencial curto
 * ({@link #TAU_MS}: ~150 ms para 90% do salto, sem atraso perceptível) e só reinvalida enquanto não convergiu; parado, fora de tela ou em modo
 * leve ({@link Motion#light()}) não anima. Dado vencido: {@link #setStale(boolean) setStale(true)} congela o último arco e o esmaece (nunca vira
 * zero); sem leitura nenhuma ({@code setSpeed(null)}) só a trilha. Paint/RectF alocados uma vez (nenhuma alocação em onDraw).
 */
public final class SpeedArcView extends View {
    public static final float MAX_KMH = 180f;
    public static final int STEP_KMH = 2;
    /** Constante de tempo do amortecimento (ms). */
    public static final float TAU_MS = 65f;
    private static final float START = 150f, SWEEP = 240f;   // começa embaixo à esquerda, fecha embaixo à direita
    private static final float EPS = 0.002f;

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);   // halo sob o arco: traço largo e translúcido (sem blur/sombra)
    private final int arcColor;
    private final int staleColor;
    private boolean hasGlow;
    private final RectF box = new RectF();
    private int step = -1;      // -1 = sem leitura: só a trilha
    private float shown;        // fração (0..1) desenhada agora; converge para o alvo
    private boolean stale;
    private long lastFrame;

    public SpeedArcView(Context c, int trackColor, int arcColor, float strokePx) { this(c, trackColor, arcColor, 0, strokePx); }

    /** @param glowColor cor ARGB do halo atrás do arco (alfa 0 = sem halo). */
    public SpeedArcView(Context c, int trackColor, int arcColor, int glowColor, float strokePx) {
        super(c);
        this.arcColor = arcColor;
        this.staleColor = (arcColor & 0x00FFFFFF) | 0x66000000;
        glow.setStyle(Paint.Style.STROKE);
        glow.setStrokeCap(Paint.Cap.ROUND);
        glow.setStrokeWidth(strokePx * 2.0f);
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

    private android.graphics.Shader fade;

    private static int lighter(int c) {
        int r = c >> 16 & 0xFF, g = c >> 8 & 0xFF, b = c & 0xFF;
        return (c & 0xFF000000) | (r + (255 - r) * 45 / 100) << 16 | (g + (255 - g) * 45 / 100) << 8 | (b + (255 - b) * 45 / 100);
    }

    /** Degrau do arco para a velocidade (puro): null/NaN = -1 (sem leitura); satura em {@link #MAX_KMH}. */
    public static int stepOf(Float kmh) {
        if (kmh == null || kmh.isNaN() || kmh < 0) return -1;
        return (int) (Math.min(kmh, MAX_KMH) / STEP_KMH);
    }

    /** Fração do arco (0..1) para um degrau; -1 (sem leitura) = 0. Puro. */
    public static float fractionOf(int step) {
        return step <= 0 ? 0f : Math.min(1f, step * STEP_KMH / MAX_KMH);
    }

    /** Passo do amortecimento (puro): aproxima {@code cur} de {@code tgt} em {@code dtMs}; converge exato (sem cauda infinita). */
    public static float ease(float cur, float tgt, float dtMs) {
        float next = cur + (tgt - cur) * (1f - (float) Math.exp(-Math.max(0f, dtMs) / TAU_MS));
        return Math.abs(tgt - next) < EPS ? tgt : next;
    }

    /** Leitura ao vivo (volta a cor cheia); null = sem leitura (só a trilha, sem animar). */
    public void setSpeed(Float kmh) {
        int s = stepOf(kmh);
        if (s == step && !stale) return;
        step = s;
        stale = false;
        if (s < 0) shown = 0f;   // sem leitura: não há o que animar
        else lastFrame = 0;
        invalidate();
    }

    /** Dado vencido/retido: congela o último arco esmaecido. Sem valor anterior não faz nada (não inventa arco). */
    public void setStale(boolean s) {
        if (s == stale || (s && step < 0)) return;
        stale = s;
        invalidate();
    }

    public int step() { return step; }
    public boolean stale() { return stale; }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float pad = (hasGlow ? glow.getStrokeWidth() : track.getStrokeWidth()) / 2f + 1f;
        float d = Math.min(w, h) - 2 * pad;
        float l = (w - d) / 2f, t = (h - d) / 2f;
        box.set(l, t, l + d, t + d);
        // do destaque ao claro, no sentido do ponteiro: dá profundidade sem custo por quadro
        fade = new android.graphics.LinearGradient(l, t + d, l + d, t, arcColor, lighter(arcColor), android.graphics.Shader.TileMode.CLAMP);
        arc.setShader(fade);
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawArc(box, START, SWEEP, false, track);
        if (step <= 0 && shown <= 0f) return;
        float tgt = fractionOf(step);
        if (shown != tgt) {
            long now = SystemClock.uptimeMillis();
            if (Motion.light() || !isShown()) shown = tgt;
            else shown = ease(shown, tgt, lastFrame == 0 ? 16f : Math.min(64, now - lastFrame));
            lastFrame = now;
            if (shown != tgt) postInvalidateOnAnimation();
            else lastFrame = 0;
        }
        if (shown <= 0f) return;
        float sweep = SWEEP * shown;
        if (stale) {
            arc.setShader(null);
            arc.setColor(staleColor);
            c.drawArc(box, START, sweep, false, arc);
            arc.setColor(arcColor);
            arc.setShader(fade);
            return;
        }
        if (hasGlow) c.drawArc(box, START, sweep, false, glow);
        c.drawArc(box, START, sweep, false, arc);
    }
}
