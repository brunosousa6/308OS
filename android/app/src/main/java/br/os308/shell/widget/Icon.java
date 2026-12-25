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
    public enum Kind { HOME, CAR, NAV, MUSIC, APPS, AUTO, SETTINGS, SPLIT, EQ, DIAG, BELL, QUICK, PLAY, PAUSE, NEXT, PREV, WIFI, BT, MOON, SUN, GAUGE, PROJECTION,
        ENGINE, TYRE, BRAKE, FAN, CHIP, WHEEL, BATTERY, TIMER, PARK, FUEL, ROUTE, RADAR, BOX, WRENCH, DOOR, CHART,
        DOWN, VOLUME, BRIGHTNESS, PHONE, RADIO, ALERT, CHECK, TRASH, USER }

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
            case ENGINE:
                r.set(6, 8.5f, 17, 18); c.drawRoundRect(r, 1.5f, 1.5f, s); c.drawLine(9, 5, 14, 5, s); c.drawLine(11.5f, 5, 11.5f, 8.5f, s);
                c.drawLine(3, 11, 3, 16, s); c.drawLine(3, 13.5f, 6, 13.5f, s); c.drawLine(17, 13.5f, 20.5f, 13.5f, s); c.drawLine(20.5f, 11, 20.5f, 16, s); break;
            case TYRE:
                c.drawCircle(12, 12, 9, s); c.drawCircle(12, 12, 4.5f, s); c.drawCircle(12, 12, 1.2f, f); break;
            case BRAKE:
                c.drawCircle(12, 12, 6, s); r.set(1.5f, 1.5f, 22.5f, 22.5f); c.drawArc(r, 145, 70, false, s); c.drawArc(r, -35, 70, false, s);
                c.drawLine(12, 8.8f, 12, 12.6f, s); c.drawCircle(12, 15.2f, 1.1f, f); break;
            case FAN:
                c.drawLine(12, 3, 12, 21, s); c.drawLine(4.2f, 7.5f, 19.8f, 16.5f, s); c.drawLine(4.2f, 16.5f, 19.8f, 7.5f, s);
                c.drawCircle(12, 12, 1.8f, f); break;
            case CHIP:
                r.set(6, 6, 18, 18); c.drawRoundRect(r, 2, 2, s);
                for (float x = 9; x <= 15; x += 3) { c.drawLine(x, 2.5f, x, 6, s); c.drawLine(x, 18, x, 21.5f, s); c.drawLine(2.5f, x, 6, x, s); c.drawLine(18, x, 21.5f, x, s); }
                break;
            case WHEEL:
                c.drawCircle(12, 12, 9, s); c.drawCircle(12, 12, 2.4f, s); c.drawLine(3.2f, 11, 9.6f, 12, s); c.drawLine(20.8f, 11, 14.4f, 12, s); c.drawLine(12, 14.4f, 12, 21, s); break;
            case BATTERY:
                r.set(3, 7, 21, 19); c.drawRoundRect(r, 2, 2, s); c.drawLine(7, 4.5f, 7, 7, s); c.drawLine(17, 4.5f, 17, 7, s);
                c.drawLine(6.2f, 13, 9.8f, 13, s); c.drawLine(14.2f, 13, 17.8f, 13, s); c.drawLine(16, 11.2f, 16, 14.8f, s); break;
            case TIMER:
                c.drawCircle(12, 13.5f, 8, s); c.drawLine(12, 13.5f, 15, 10, s); c.drawLine(9.5f, 2.5f, 14.5f, 2.5f, s); c.drawLine(12, 2.5f, 12, 5.5f, s); break;
            case PARK:
                r.set(3, 3, 21, 21); c.drawRoundRect(r, 4, 4, s); p.moveTo(9.5f, 17); p.lineTo(9.5f, 7); p.lineTo(12.5f, 7);
                p.cubicTo(16, 7, 16, 13, 12.5f, 13); p.lineTo(9.5f, 13); c.drawPath(p, s); break;
            case FUEL:
                r.set(4, 3, 14, 21); c.drawRoundRect(r, 2, 2, s); c.drawLine(4, 10, 14, 10, s);
                p.moveTo(14, 13); p.lineTo(17, 13); p.lineTo(17, 18); p.lineTo(20, 18); p.lineTo(20, 8); p.lineTo(17, 5); c.drawPath(p, s); break;
            case ROUTE:
                c.drawCircle(6, 18.5f, 2.5f, s); c.drawCircle(18, 5.5f, 2.5f, s);
                p.moveTo(8.5f, 18.5f); p.lineTo(16, 18.5f); p.cubicTo(20, 18.5f, 20, 12, 16, 12); p.lineTo(8, 12); p.cubicTo(4, 12, 4, 5.5f, 8, 5.5f); p.lineTo(15.5f, 5.5f); c.drawPath(p, s); break;
            case RADAR:
                c.drawCircle(12, 19, 1.8f, f); r.set(6, 13, 18, 25); c.drawArc(r, 215, 110, false, s); r.set(2, 9, 22, 29); c.drawArc(r, 225, 90, false, s);
                r.set(-2, 5, 26, 33); c.drawArc(r, 232, 76, false, s); break;
            case BOX:
                r.set(3.5f, 7, 20.5f, 20); c.drawRoundRect(r, 2, 2, s); c.drawLine(3.5f, 12, 20.5f, 12, s); c.drawLine(8.5f, 7, 8.5f, 4, s); c.drawLine(8.5f, 4, 15.5f, 4, s);
                c.drawLine(15.5f, 4, 15.5f, 7, s); break;
            case WRENCH:
                c.drawLine(5, 19, 13.5f, 10.5f, s); r.set(11.5f, 3.5f, 20.5f, 12.5f); c.drawArc(r, 0, 270, false, s); break;
            case CHART:
                c.drawLine(4, 4, 4, 20, s); c.drawLine(4, 20, 20.5f, 20, s); p.moveTo(7.5f, 15.5f); p.lineTo(11, 11); p.lineTo(14.5f, 13.5f); p.lineTo(20, 6.5f); c.drawPath(p, s); break;
            case DOWN:
                p.moveTo(5, 8.5f); p.lineTo(12, 15.5f); p.lineTo(19, 8.5f); c.drawPath(p, s); c.drawLine(5, 20, 19, 20, s); break;
            case VOLUME:
                p.moveTo(3.5f, 9.5f); p.lineTo(7, 9.5f); p.lineTo(12, 5); p.lineTo(12, 19); p.lineTo(7, 14.5f); p.lineTo(3.5f, 14.5f); p.close(); c.drawPath(p, s);
                r.set(11, 8, 18, 16); c.drawArc(r, -50, 100, false, s); r.set(10, 4.5f, 22, 19.5f); c.drawArc(r, -45, 90, false, s); break;
            case BRIGHTNESS:
                c.drawCircle(12, 12, 4.2f, s);
                for (int i = 0; i < 8; i++) { c.save(); c.rotate(45 * i, 12, 12); c.drawLine(12, 2.5f, 12, 4.8f, s); c.restore(); }
                break;
            case PHONE:
                r.set(6.5f, 2.5f, 17.5f, 21.5f); c.drawRoundRect(r, 2.5f, 2.5f, s); c.drawLine(10.5f, 18.2f, 13.5f, 18.2f, s); break;
            case RADIO:
                r.set(3, 8.5f, 21, 20); c.drawRoundRect(r, 2.5f, 2.5f, s); c.drawLine(7, 8.5f, 17.5f, 3.5f, s); c.drawCircle(8.2f, 14.2f, 2.4f, s); c.drawLine(14, 12.5f, 18, 12.5f, s); c.drawLine(14, 16, 18, 16, s); break;
            case ALERT:
                p.moveTo(12, 3.8f); p.lineTo(21.3f, 20); p.lineTo(2.7f, 20); p.close(); c.drawPath(p, s); c.drawLine(12, 10, 12, 14.3f, s); c.drawCircle(12, 17.2f, 0.5f, f); break;
            case CHECK:
                p.moveTo(4.5f, 12.5f); p.lineTo(10, 18); p.lineTo(20, 7); c.drawPath(p, s); break;
            case TRASH:
                c.drawLine(4, 6.5f, 20, 6.5f, s); c.drawLine(9, 3.5f, 15, 3.5f, s); p.moveTo(6, 6.5f); p.lineTo(7, 20.5f); p.lineTo(17, 20.5f); p.lineTo(18, 6.5f); c.drawPath(p, s); c.drawLine(10, 10.5f, 10, 16.5f, s); c.drawLine(14, 10.5f, 14, 16.5f, s); break;
            case USER:
                c.drawCircle(12, 8, 4, s); r.set(4.5f, 14, 19.5f, 28); c.drawArc(r, 180, 180, false, s); break;
            case DOOR:
                p.moveTo(5, 21); p.lineTo(5, 11); p.lineTo(11, 3.5f); p.lineTo(19, 3.5f); p.lineTo(19, 21); p.close(); c.drawPath(p, s);
                c.drawLine(5, 12, 19, 12, s); c.drawLine(14, 15.5f, 16.5f, 15.5f, s); break;
        }
        c.restore();
    }

    @Override public void setAlpha(int a) { s.setAlpha(a); f.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter cf) { s.setColorFilter(cf); f.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
