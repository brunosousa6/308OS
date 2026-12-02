package br.os308.shell.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

import br.os308.shell.core.Palette;
import br.os308.shell.media.RadioMath;

/**
 * Dial FM 87,5–108 MHz: marcações a cada 1 MHz (números a cada 2), favoritas como pontos e o ponteiro na frequência
 * atual. Toque/arraste escolhe a frequência; ao soltar chama {@link Listener#onTune} (uma vez por gesto).
 * Nada alocado em onDraw.
 */
public final class RadioDial extends View {
    public interface Listener { void onTune(int freq10khz); }

    private static final int IDLE = 9800;       // sem leitura: escala centrada em 98, sem ponteiro aceso
    private static final float SPAN = 800f;     // largura visível: 8 MHz
    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG), num = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint needle = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String[] labels = new String[21];
    private final int accent, dim, halo;
    private Integer freq, dragging;
    private Integer[] presets = new Integer[RadioMath.PRESETS];
    private Listener listener;
    private float shown = IDLE, downX;
    private int downFreq;
    private long last;

    public RadioDial(Context c, Palette p) {
        super(c);
        accent = p.accent;
        dim = p.textDim;
        halo = p.glow;
        tick.setColor(p.textDim);
        num.setColor(p.textDim);
        num.setTextAlign(Paint.Align.CENTER);
        needle.setStrokeCap(Paint.Cap.ROUND);
        dot.setColor(p.warn);
        for (int i = 0; i < labels.length; i++) labels[i] = String.valueOf(88 + i);
    }

    public void setListener(Listener l) { listener = l; }

    public void setState(Integer f, Integer[] favs) {
        freq = f;
        presets = favs == null ? new Integer[RadioMath.PRESETS] : favs;
        last = 0;
        invalidate();
    }

    private float px() { return getWidth() / SPAN; }

    /** Frequência sob x com a escala centrada em `center` (passo 0,1 MHz, limitada ao FM). Pura. */
    static int freqAt(float center, float dxPx, float pxPerUnit) {
        int f = Math.round((center + dxPx / Math.max(0.01f, pxPerUnit)) / 10f) * 10;
        return Math.max(8750, Math.min(10800, f));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        glow.setShader(new android.graphics.RadialGradient(w / 2f, h * 0.42f, Math.max(1f, h * 0.6f), Palette.withAlpha(halo, 130),
                Palette.withAlpha(halo, 0), android.graphics.Shader.TileMode.CLAMP));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float slop = getHeight() * 0.12f;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downFreq = freq == null ? IDLE : freq;
                return true;
            case MotionEvent.ACTION_MOVE:   // arrastar rola a escala
                if (dragging == null && Math.abs(e.getX() - downX) < slop) return true;
                dragging = freqAt(downFreq, downX - e.getX(), px());
                shown = dragging;
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:     // toque simples: vai para a frequência tocada
                int f = dragging != null ? dragging : freqAt(shown, e.getX() - getWidth() / 2f, px());
                dragging = null;
                last = 0;
                invalidate();
                if (listener != null) listener.onTune(f);
                return true;
            case MotionEvent.ACTION_CANCEL:
                dragging = null;
                last = 0;
                invalidate();
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), base = h * 0.68f, cx = w / 2f, k = px();
        boolean moving = false;
        if (dragging == null) {
            float target = freq == null ? IDLE : freq;
            long t = android.os.SystemClock.uptimeMillis();
            float s = br.os308.shell.core.Motion.light() ? 1f : Math.min(1f, (last == 0 ? 16 : Math.min(100, t - last)) / 110f);
            last = t;
            float d = target - shown;
            if (Math.abs(d) < 1f) shown = target;
            else { shown += d * s; moving = true; }
        }
        boolean lit = freq != null || dragging != null;
        if (lit) c.drawRect(cx - h * 0.6f, 0, cx + h * 0.6f, h, glow);
        num.setTextSize(h * 0.19f);
        for (int f = 8750; f <= 10800; f += 10) {
            float x = cx + (f - shown) * k;
            if (x < -20 || x > w + 20) continue;
            int a = (int) (255 * Math.max(0f, 1f - Math.abs(x - cx) / (w * 0.54f)));
            boolean major = f % 100 == 0, half = f % 50 == 0;
            tick.setStrokeWidth(major ? 3f : 2f);
            tick.setAlpha(major ? a : a / 2);
            c.drawLine(x, base, x, base - h * (major ? 0.42f : half ? 0.3f : 0.2f), tick);
            if (major) { num.setAlpha(a); c.drawText(labels[f / 100 - 88], x, h * 0.95f, num); }
        }
        float r = h * 0.045f;
        for (Integer pf : presets) {
            if (pf == null) continue;
            float x = cx + (pf - shown) * k;
            if (x > 0 && x < w) c.drawCircle(x, h * 0.12f, r, dot);
        }
        needle.setColor(lit ? accent : dim);
        needle.setStrokeWidth(Math.max(4f, h * 0.045f));
        c.drawLine(cx, h * 0.06f, cx, base + r, needle);
        if (moving) postInvalidateOnAnimation();
    }
}
