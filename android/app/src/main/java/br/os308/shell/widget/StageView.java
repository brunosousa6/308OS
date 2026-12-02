package br.os308.shell.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import br.os308.shell.core.Motion;
import br.os308.shell.core.Palette;

/**
 * Palco do carro (Início): anel de luz no piso e linhas de pista que andam SÓ com velocidade válida (~20 qps).
 * Sem leitura nova por {@link #STALE_MS}, parado, em modo leve ou fora da tela: nenhum redesenho. onDraw não aloca.
 */
public final class StageView extends View {
    static final long STALE_MS = 3000, FRAME_MS = 50;
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG), floor = new Paint(Paint.ANTI_ALIAS_FLAG), lane = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final Matrix squash = new Matrix();
    private final int glow;
    private float speed, offset;
    private long speedAt, lastFrame;

    public StageView(Context c, Palette p) {
        super(c);
        glow = p.glow;
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(2f * c.getResources().getDisplayMetrics().density);
        ring.setColor(Palette.withAlpha(glow, (int) (70 + 120 * p.glowK)));
        lane.setStyle(Paint.Style.STROKE);
        lane.setStrokeCap(Paint.Cap.ROUND);
    }

    /** null = sem leitura válida. */
    public void setSpeed(Float kmh) {
        boolean was = running(speed, age());
        speed = kmh == null ? 0f : kmh;
        speedAt = SystemClock.uptimeMillis();
        if (was != running(speed, 0)) { lastFrame = 0; invalidate(); }
    }

    private long age() { return SystemClock.uptimeMillis() - speedAt; }

    /** Pista em movimento? (puro) */
    static boolean running(float kmh, long ageMs) { return kmh >= 2f && ageMs < STALE_MS; }

    /** Avanço da pista 0..1 por quadro (puro); limita saltos após pausa. */
    static float advance(float off, float kmh, long dtMs) {
        return (off + Math.min(dtMs, 100) / 1000f * Math.min(kmh, 140f) * 0.011f) % 1f;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float cx = w * 0.5f, cy = h * 0.83f, rx = w * 0.48f, ry = h * 0.155f;
        oval.set(cx - rx, cy - ry, cx + rx, cy + ry);
        RadialGradient g = new RadialGradient(cx, cy, Math.max(1f, rx), Palette.withAlpha(glow, 0x55), Palette.withAlpha(glow, 0), Shader.TileMode.CLAMP);
        squash.setScale(1f, ry / Math.max(1f, rx), cx, cy);
        g.setLocalMatrix(squash);
        floor.setShader(g);
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawOval(oval, floor);
        c.drawOval(oval, ring);
        if (Motion.light() || !running(speed, age())) return;
        long t = SystemClock.uptimeMillis();
        offset = advance(offset, speed, lastFrame == 0 ? 16 : t - lastFrame);
        lastFrame = t;
        float vx = getWidth() * 0.5f, vy = getHeight() * 0.5f, dy = getHeight() * 0.62f, dx = getWidth() * 0.56f;
        float fade = Math.min(1f, speed / 40f);
        for (int l = -2; l <= 2; l++) {
            for (int k = 0; k < 5; k++) {
                float z = (k + offset) / 5f, z2 = Math.min(1f, z + 0.07f);
                lane.setColor(Palette.withAlpha(glow, (int) (130 * fade * z)));
                lane.setStrokeWidth(1f + 5f * z);
                c.drawLine(vx + l * dx * z * z, vy + dy * z * z, vx + l * dx * z2 * z2, vy + dy * z2 * z2, lane);
            }
        }
        if (isShown()) postInvalidateDelayed(FRAME_MS);
    }
}
