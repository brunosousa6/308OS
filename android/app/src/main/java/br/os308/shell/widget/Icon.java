package br.os308.shell.widget;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** Ícones geométricos próprios do 308 OS, desenhados em código (sem assets, escalam em qualquer dpi). */
public final class Icon extends Drawable {
    public enum Kind { HOME, CAR, NAV, MUSIC, APPS, AUTO, SETTINGS, SPLIT, EQ, DIAG, BELL, QUICK, PLAY, PAUSE, NEXT, PREV, WIFI, BT, MOON, SUN, GAUGE, PROJECTION }

    private final Kind kind;
    private final Paint s = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path p = new Path();
    private final RectF r = new RectF();

    public Icon(Kind kind, int color) {
        this.kind = kind;
        s.setStyle(Paint.Style.STROKE);
        s.setStrokeCap(Paint.Cap.ROUND);
        s.setStrokeJoin(Paint.Join.ROUND);
        s.setColor(color);
        f.setColor(color);
    }

    public void setColor(int c) { s.setColor(c); f.setColor(c); invalidateSelf(); }

    @Override
    public void draw(Canvas c) {
        float w = getBounds().width(), h = getBounds().height();
        float u = Math.min(w, h) / 24f;
        c.save();
        c.translate(getBounds().left + (w - 24 * u) / 2, getBounds().top + (h - 24 * u) / 2);
        c.scale(u, u);
        s.setStrokeWidth(2f);
        p.reset();
        switch (kind) {
            case HOME:
                p.moveTo(3, 11); p.lineTo(12, 3.5f); p.lineTo(21, 11); c.drawPath(p, s);
                p.reset(); p.moveTo(5.5f, 9.5f); p.lineTo(5.5f, 20); p.lineTo(18.5f, 20); p.lineTo(18.5f, 9.5f); c.drawPath(p, s);
                r.set(10, 14, 14, 20); c.drawRect(r, s); break;
            case CAR:
                p.moveTo(3, 15); p.lineTo(3, 12); p.lineTo(6, 11); p.lineTo(9, 7.5f); p.lineTo(16, 7.5f); p.lineTo(19, 11); p.lineTo(21, 12); p.lineTo(21, 15); p.close();
                c.drawPath(p, s); c.drawCircle(7, 16, 2, f); c.drawCircle(17, 16, 2, f); break;
            case NAV:
                p.moveTo(12, 2.5f); p.lineTo(19.5f, 21); p.lineTo(12, 16.5f); p.lineTo(4.5f, 21); p.close(); c.drawPath(p, s); break;
            case MUSIC:
                c.drawLine(9, 18, 9, 5, s); c.drawLine(9, 5, 19, 3, s); c.drawLine(19, 3, 19, 16, s);
                c.drawCircle(6.5f, 18, 2.6f, f); c.drawCircle(16.5f, 16, 2.6f, f); break;
            case APPS:
                for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) c.drawCircle(5 + i * 7, 5 + j * 7, 1.9f, f);
                break;
            case AUTO:
                r.set(7, 2.5f, 17, 21.5f); c.drawRoundRect(r, 2, 2, s); c.drawLine(10.5f, 18.5f, 13.5f, 18.5f, s);
                p.moveTo(9.5f, 12); p.lineTo(12, 7.5f); p.lineTo(14.5f, 12); c.drawPath(p, s); break;
            case PROJECTION:   // carro + celular (projeção do telefone no carro); genérico, sem marca
                p.moveTo(2.5f, 19); p.lineTo(2.5f, 16); p.lineTo(5, 15); p.lineTo(7.5f, 11.5f); p.lineTo(13, 11.5f); p.lineTo(15.5f, 15);
                p.lineTo(17, 16); p.lineTo(17, 19); p.close(); c.drawPath(p, s);
                c.drawCircle(6.5f, 19.5f, 1.7f, f); c.drawCircle(13, 19.5f, 1.7f, f);
                r.set(15.5f, 2.5f, 21.5f, 12.5f); c.drawRoundRect(r, 1.5f, 1.5f, s); c.drawLine(17.7f, 10.3f, 19.3f, 10.3f, s); break;
            case SETTINGS:
                c.drawCircle(12, 12, 3.2f, s);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI / 4 * i;
                    c.drawLine((float) (12 + 6.2 * Math.cos(a)), (float) (12 + 6.2 * Math.sin(a)), (float) (12 + 9 * Math.cos(a)), (float) (12 + 9 * Math.sin(a)), s);
                }
                c.drawCircle(12, 12, 6.2f, s); break;
            case SPLIT:
                r.set(3, 4, 21, 20); c.drawRoundRect(r, 2, 2, s); c.drawLine(12, 4, 12, 20, s); c.drawLine(12, 12, 21, 12, s); break;
            case EQ:
                float[] xs = {5, 10, 15, 20}, ys = {14, 8, 16, 10};
                for (int i = 0; i < 4; i++) { c.drawLine(xs[i] - 0.5f, 4, xs[i] - 0.5f, 20, s); c.drawCircle(xs[i] - 0.5f, ys[i], 2.2f, f); }
                break;
            case DIAG:
                p.moveTo(2.5f, 12); p.lineTo(7, 12); p.lineTo(9.5f, 6); p.lineTo(14, 18); p.lineTo(16.5f, 12); p.lineTo(21.5f, 12); c.drawPath(p, s); break;
            case GAUGE:
                r.set(3, 3, 21, 21); c.drawArc(r, 150, 240, false, s);
                c.drawLine(12, 13, 16.5f, 8.5f, s); c.drawCircle(12, 13, 1.6f, f); break;
            case BELL:
                p.moveTo(6, 17); p.lineTo(6, 11); p.cubicTo(6, 7, 8.5f, 5, 12, 5); p.cubicTo(15.5f, 5, 18, 7, 18, 11); p.lineTo(18, 17); p.close();
                c.drawPath(p, s); c.drawLine(4, 17, 20, 17, s); c.drawCircle(12, 20, 1.6f, f); break;
            case QUICK:
                c.drawLine(4, 7, 20, 7, s); c.drawLine(4, 17, 20, 17, s); c.drawCircle(9, 7, 2.4f, f); c.drawCircle(15, 17, 2.4f, f); break;
            case PLAY:
                p.moveTo(7, 4); p.lineTo(20, 12); p.lineTo(7, 20); p.close(); c.drawPath(p, f); break;
            case PAUSE:
                r.set(6, 4, 10, 20); c.drawRect(r, f); r.set(14, 4, 18, 20); c.drawRect(r, f); break;
            case NEXT:
                p.moveTo(4, 5); p.lineTo(15, 12); p.lineTo(4, 19); p.close(); c.drawPath(p, f); r.set(16, 5, 19, 19); c.drawRect(r, f); break;
            case PREV:
                p.moveTo(20, 5); p.lineTo(9, 12); p.lineTo(20, 19); p.close(); c.drawPath(p, f); r.set(5, 5, 8, 19); c.drawRect(r, f); break;
            case WIFI:
                r.set(2, 5, 22, 25); c.drawArc(r, 225, 90, false, s);
                r.set(6, 9, 18, 21); c.drawArc(r, 225, 90, false, s); c.drawCircle(12, 18, 1.8f, f); break;
            case BT:
                p.moveTo(7, 7.5f); p.lineTo(17, 16.5f); p.lineTo(12, 21); p.lineTo(12, 3); p.lineTo(17, 7.5f); p.lineTo(7, 16.5f); c.drawPath(p, s); break;
            case MOON:
                p.addCircle(12, 12, 8, Path.Direction.CW); c.drawPath(p, s);
                p.reset(); r.set(9, 2, 25, 18); c.drawArc(r, 100, 160, false, s); break;
            case SUN:
                c.drawCircle(12, 12, 4, s);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI / 4 * i;
                    c.drawLine((float) (12 + 7 * Math.cos(a)), (float) (12 + 7 * Math.sin(a)), (float) (12 + 9.5 * Math.cos(a)), (float) (12 + 9.5 * Math.sin(a)), s);
                }
                break;
        }
        c.restore();
    }

    @Override public void setAlpha(int a) { s.setAlpha(a); f.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter cf) { s.setColorFilter(cf); f.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
