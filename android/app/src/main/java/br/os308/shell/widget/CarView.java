package br.os308.shell.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

import br.os308.shell.core.Palette;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * Representação estilizada de um hatch compacto branco (Peugeot 308 2015), desenhada em código
 * (sem logotipos/marcas). Modo lateral (SIDE) ou superior (TOP) com indicação de portas abertas.
 */
public final class CarView extends View {
    public enum Mode { SIDE, TOP }

    private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glass = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tire = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint light = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint alert = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF r = new RectF();
    private final int strokeColor;
    private Mode mode = Mode.SIDE;
    private VehicleSnapshot.Doors doors;

    public CarView(Context c, Palette p) {
        super(c);
        body.setColor(p.carBody);
        glass.setColor(p.carGlass);
        strokeColor = p.night ? 0xFF6B7585 : 0xFF9AA3B0;
        stroke.setColor(strokeColor);
        stroke.setStyle(Paint.Style.STROKE);
        tire.setColor(0xFF15181D);
        rim.setColor(0xFF8D96A3);
        shadow.setColor(p.carShadow);
        light.setColor(0xFFE23A3A);
        alert.setColor(p.bad);
        alert.setStyle(Paint.Style.STROKE);
    }

    public void setMode(Mode m) { mode = m; invalidate(); }

    public void setDoors(VehicleSnapshot.Doors d) { doors = d; invalidate(); }

    @Override
    protected void onDraw(Canvas c) {
        if (mode == Mode.SIDE) drawSide(c); else drawTop(c);
    }

    /** Proporção ~ 4,25 m × 1,46 m; unidade = largura disponível. */
    private void drawSide(Canvas c) {
        float w = getWidth(), h = getHeight();
        float L = Math.min(w * 0.94f, h * 2.9f);
        float x0 = (w - L) / 2f, base = h * 0.78f, H = L * 0.34f;
        stroke.setStrokeWidth(L * 0.006f);
        r.set(x0 + L * 0.04f, base + L * 0.015f, x0 + L * 0.96f, base + L * 0.055f);
        c.drawOval(r, shadow);

        // carroceria: capô baixo, para-brisa inclinado, teto curto e traseira hatch quase vertical
        path.reset();
        path.moveTo(x0 + L * 0.015f, base - H * 0.30f);                                   // para-choque dianteiro
        path.cubicTo(x0 + L * 0.02f, base - H * 0.52f, x0 + L * 0.08f, base - H * 0.56f, x0 + L * 0.20f, base - H * 0.60f); // capô
        path.lineTo(x0 + L * 0.37f, base - H * 0.66f);                                    // base do para-brisa
        path.cubicTo(x0 + L * 0.46f, base - H * 0.93f, x0 + L * 0.52f, base - H * 0.99f, x0 + L * 0.60f, base - H);       // teto
        path.lineTo(x0 + L * 0.82f, base - H * 0.97f);
        path.cubicTo(x0 + L * 0.90f, base - H * 0.94f, x0 + L * 0.94f, base - H * 0.80f, x0 + L * 0.965f, base - H * 0.62f); // tampa traseira
        path.lineTo(x0 + L * 0.985f, base - H * 0.30f);
        path.cubicTo(x0 + L * 0.99f, base - H * 0.14f, x0 + L * 0.97f, base - H * 0.08f, x0 + L * 0.94f, base - H * 0.08f);
        path.lineTo(x0 + L * 0.06f, base - H * 0.08f);
        path.cubicTo(x0 + L * 0.03f, base - H * 0.08f, x0 + L * 0.01f, base - H * 0.14f, x0 + L * 0.015f, base - H * 0.30f);
        path.close();
        c.drawPath(path, body);
        c.drawPath(path, stroke);

        // vidros laterais (duas janelas + vigia)
        path.reset();
        path.moveTo(x0 + L * 0.40f, base - H * 0.68f);
        path.cubicTo(x0 + L * 0.47f, base - H * 0.88f, x0 + L * 0.52f, base - H * 0.92f, x0 + L * 0.60f, base - H * 0.93f);
        path.lineTo(x0 + L * 0.80f, base - H * 0.91f);
        path.cubicTo(x0 + L * 0.86f, base - H * 0.89f, x0 + L * 0.89f, base - H * 0.80f, x0 + L * 0.905f, base - H * 0.68f);
        path.close();
        c.drawPath(path, glass);
        stroke.setStrokeWidth(L * 0.008f);
        stroke.setColor(body.getColor());
        c.drawLine(x0 + L * 0.64f, base - H * 0.93f, x0 + L * 0.62f, base - H * 0.68f, stroke);   // coluna B
        stroke.setColor(strokeColor);
        stroke.setStrokeWidth(L * 0.004f);
        c.drawLine(x0 + L * 0.37f, base - H * 0.62f, x0 + L * 0.95f, base - H * 0.58f, stroke);  // vinco lateral
        c.drawLine(x0 + L * 0.625f, base - H * 0.66f, x0 + L * 0.615f, base - H * 0.12f, stroke); // porta
        c.drawLine(x0 + L * 0.36f, base - H * 0.64f, x0 + L * 0.355f, base - H * 0.12f, stroke);

        // lanterna e farol
        r.set(x0 + L * 0.935f, base - H * 0.62f, x0 + L * 0.975f, base - H * 0.48f);
        c.drawRoundRect(r, L * 0.01f, L * 0.01f, light);
        r.set(x0 + L * 0.03f, base - H * 0.50f, x0 + L * 0.10f, base - H * 0.42f);
        c.drawRoundRect(r, L * 0.01f, L * 0.01f, glass);

        drawWheel(c, x0 + L * 0.19f, base - H * 0.08f, L * 0.085f);
        drawWheel(c, x0 + L * 0.80f, base - H * 0.08f, L * 0.085f);

        if (doors != null && doors.anyOpen()) {
            alert.setStrokeWidth(L * 0.01f);
            if (Boolean.TRUE.equals(doors.trunk)) c.drawLine(x0 + L * 0.975f, base - H * 0.95f, x0 + L * 0.99f, base - H * 0.35f, alert);
            if (Boolean.TRUE.equals(doors.frontLeft) || Boolean.TRUE.equals(doors.frontRight))
                c.drawLine(x0 + L * 0.37f, base - H * 0.6f, x0 + L * 0.62f, base - H * 0.6f, alert);
            if (Boolean.TRUE.equals(doors.rearLeft) || Boolean.TRUE.equals(doors.rearRight))
                c.drawLine(x0 + L * 0.63f, base - H * 0.6f, x0 + L * 0.90f, base - H * 0.6f, alert);
        }
    }

    private void drawWheel(Canvas c, float cx, float cy, float rad) {
        c.drawCircle(cx, cy, rad, tire);
        c.drawCircle(cx, cy, rad * 0.62f, rim);
        c.drawCircle(cx, cy, rad * 0.18f, tire);
    }

    /** Vista superior para o diagnóstico de portas. */
    private void drawTop(Canvas c) {
        float w = getWidth(), h = getHeight();
        float L = Math.min(h * 0.92f, w * 2.2f), W = L * 0.42f;
        float cx = w / 2f, top = (h - L) / 2f;
        stroke.setStrokeWidth(Math.max(2f, L * 0.006f));
        stroke.setColor(strokeColor);
        r.set(cx - W / 2, top, cx + W / 2, top + L);
        c.drawRoundRect(r, W * 0.35f, W * 0.30f, body);
        c.drawRoundRect(r, W * 0.35f, W * 0.30f, stroke);
        r.set(cx - W * 0.40f, top + L * 0.28f, cx + W * 0.40f, top + L * 0.42f);
        c.drawRoundRect(r, W * 0.1f, W * 0.1f, glass);              // para-brisa
        r.set(cx - W * 0.38f, top + L * 0.80f, cx + W * 0.38f, top + L * 0.88f);
        c.drawRoundRect(r, W * 0.1f, W * 0.1f, glass);              // vigia
        if (doors == null) return;
        alert.setStrokeWidth(Math.max(3f, L * 0.012f));
        float dl = L * 0.16f;
        if (Boolean.TRUE.equals(doors.frontLeft)) c.drawLine(cx - W / 2, top + L * 0.42f, cx - W / 2 - dl * 0.7f, top + L * 0.42f + dl * 0.7f, alert);
        if (Boolean.TRUE.equals(doors.frontRight)) c.drawLine(cx + W / 2, top + L * 0.42f, cx + W / 2 + dl * 0.7f, top + L * 0.42f + dl * 0.7f, alert);
        if (Boolean.TRUE.equals(doors.rearLeft)) c.drawLine(cx - W / 2, top + L * 0.62f, cx - W / 2 - dl * 0.7f, top + L * 0.62f + dl * 0.7f, alert);
        if (Boolean.TRUE.equals(doors.rearRight)) c.drawLine(cx + W / 2, top + L * 0.62f, cx + W / 2 + dl * 0.7f, top + L * 0.62f + dl * 0.7f, alert);
        if (Boolean.TRUE.equals(doors.trunk)) c.drawLine(cx - W * 0.4f, top + L, cx + W * 0.4f, top + L + dl * 0.5f, alert);
        if (Boolean.TRUE.equals(doors.hood)) c.drawLine(cx - W * 0.4f, top, cx + W * 0.4f, top - dl * 0.5f, alert);
    }
}
