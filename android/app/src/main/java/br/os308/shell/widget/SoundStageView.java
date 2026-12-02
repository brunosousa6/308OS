package br.os308.shell.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

import br.os308.shell.core.Palette;

/** Posição do som sobre a cabine (balanço × fader). Arrastar move; envia ao soltar. onDraw não aloca. */
public final class SoundStageView extends View {
    public interface Listener { void onRelease(int balance, int fader); }

    private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF car = new RectF(), seat = new RectF();
    private final int max;
    private final float d;
    private final boolean flipX, flipY;
    private int bal, fad;
    private Listener listener;

    public SoundStageView(Context c, Palette p, int max, int balance, int fader, boolean flipX, boolean flipY) {
        super(c);
        this.max = Math.max(1, max);
        this.flipX = flipX;
        this.flipY = flipY;
        d = c.getResources().getDisplayMetrics().density;
        bal = balance;
        fad = fader;
        body.setStyle(Paint.Style.STROKE);
        body.setStrokeWidth(2 * d);
        body.setColor(Palette.withAlpha(p.text, 90));
        glow.setShader(new RadialGradient(0, 0, 62 * d, Palette.withAlpha(p.glow, 170), Palette.withAlpha(p.glow, 0), Shader.TileMode.CLAMP));
        dot.setColor(0xFFFFFFFF);
        setClickable(true);
    }

    public void setListener(Listener l) { listener = l; }

    public void setValues(int balance, int fader) { bal = balance; fad = fader; invalidate(); }

    /** Fração 0..1 → passo 0..max, com inversão opcional. Pura. */
    static int step(float frac, int max, boolean flip) {
        int v = Math.max(0, Math.min(max, Math.round(frac * max)));
        return flip ? max - v : v;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float ch = h - 8 * d, cw = Math.min(w - 8 * d, ch * 0.78f);
        car.set((w - cw) / 2, 4 * d, (w + cw) / 2, 4 * d + ch);
    }

    private float frac(int v, boolean flip) { return (flip ? max - v : v) / (float) max; }

    @Override
    protected void onDraw(Canvas c) {
        c.drawRoundRect(car, 40 * d, 40 * d, body);
        float sw = car.width() * 0.24f, sh = car.height() * 0.2f;
        for (int i = 0; i < 4; i++) {
            float sx = car.left + car.width() * (i % 2 == 0 ? 0.16f : 0.60f), sy = car.top + car.height() * (i < 2 ? 0.24f : 0.60f);
            seat.set(sx, sy, sx + sw, sy + sh);
            c.drawRoundRect(seat, 9 * d, 9 * d, body);
        }
        float m = 14 * d, x = car.left + m + (car.width() - 2 * m) * frac(bal, flipX), y = car.top + m + (car.height() - 2 * m) * frac(fad, flipY);
        c.save();
        c.translate(x, y);
        c.drawCircle(0, 0, 62 * d, glow);
        c.drawCircle(0, 0, 9 * d, dot);
        c.restore();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                // segue
            case MotionEvent.ACTION_MOVE:
                float m = 14 * d;
                setValues(step((e.getX() - car.left - m) / (car.width() - 2 * m), max, flipX), step((e.getY() - car.top - m) / (car.height() - 2 * m), max, flipY));
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (listener != null) listener.onRelease(bal, fad);
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }
}
