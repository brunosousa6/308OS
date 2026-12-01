package br.os308.shell.widget;

import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import br.os308.shell.vehicle.VehicleBodyState;

/**
 * Ícone chapado de carro visto de cima (frente para a DIREITA), desenho próprio: carroceria de uma cor, para-brisa e
 * vidro traseiro vazados, e as aberturas como "abas" que giram para fora a partir da dobradiça. Lado esquerdo do carro
 * (motorista, LHD) = parte de CIMA do ícone. Enquanto houver abertura aberta, as abas balançam de leve (aviso).
 * Não é uma View: desenha num retângulo dado; paths montados uma vez; draw() não aloca.
 */
public final class CarTopIcon {
    private final Path body = new Path(), glassF = new Path(), glassR = new Path(), tmp = new Path();
    private final Matrix m = new Matrix();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), cut = new Paint(Paint.ANTI_ALIAS_FLAG), door = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] p = new float[4];

    public CarTopIcon() {
        // unidade: x 0 (traseira) .. 1 (frente), y 0 (lado esquerdo/motorista) .. 1 (lado direito)
        body.moveTo(0.06f, 0.18f);
        body.cubicTo(0.02f, 0.30f, 0.02f, 0.70f, 0.06f, 0.82f);          // traseira
        body.cubicTo(0.20f, 0.94f, 0.55f, 0.95f, 0.78f, 0.92f);          // lado direito
        body.cubicTo(0.93f, 0.88f, 0.99f, 0.72f, 0.99f, 0.50f);          // frente
        body.cubicTo(0.99f, 0.28f, 0.93f, 0.12f, 0.78f, 0.08f);
        body.cubicTo(0.55f, 0.05f, 0.20f, 0.06f, 0.06f, 0.18f);          // lado esquerdo
        body.close();
        glassF.moveTo(0.60f, 0.22f);                                      // para-brisa
        glassF.cubicTo(0.68f, 0.30f, 0.70f, 0.70f, 0.60f, 0.78f);
        glassF.lineTo(0.52f, 0.72f);
        glassF.cubicTo(0.56f, 0.60f, 0.56f, 0.40f, 0.52f, 0.28f);
        glassF.close();
        glassR.moveTo(0.20f, 0.26f);                                      // vidro traseiro
        glassR.cubicTo(0.24f, 0.40f, 0.24f, 0.60f, 0.20f, 0.74f);
        glassR.lineTo(0.13f, 0.70f);
        glassR.cubicTo(0.11f, 0.58f, 0.11f, 0.42f, 0.13f, 0.30f);
        glassR.close();
        door.setStyle(Paint.Style.STROKE);
        door.setStrokeCap(Paint.Cap.ROUND);
    }

    /**
     * Ângulo (graus) de uma aba: 0 fechada, até 42° aberta, com balanço de ±6° (período ~1,3 s) enquanto aberta.
     * Puro (testado).
     */
    public static float angle(float progress, long tMs) {
        if (progress <= 0f) return 0f;
        float e = progress * progress * (3f - 2f * progress);
        return 42f * e + (progress >= 1f ? 6f * (float) Math.sin(tMs / 210.0) : 0f);
    }

    /**
     * Desenha em {@code box}. {@code progress}: progresso 0..1 por abertura (índice = ordinal de Opening).
     * {@code color}: carroceria/abas; {@code hole}: vidros vazados (cor do fundo do selo).
     */
    public void draw(Canvas c, RectF box, float[] progress, long tMs, int color, int hole) {
        // carroceria ocupa o centro; sobra margem para as abas abertas
        float bw = box.width() * 0.66f, bh = bw * 0.46f;
        float x0 = box.centerX() - bw / 2f, y0 = box.centerY() - bh / 2f;
        m.setScale(bw, bh);
        m.postTranslate(x0, y0);
        fill.setColor(color);
        cut.setColor(hole);
        tmp.set(body); tmp.transform(m); c.drawPath(tmp, fill);
        tmp.set(glassF); tmp.transform(m); c.drawPath(tmp, cut);
        tmp.set(glassR); tmp.transform(m); c.drawPath(tmp, cut);

        door.setColor(color);
        door.setStrokeWidth(Math.max(2f, bh * 0.14f));
        // portas: dobradiça na borda dianteira de cada porta; lado esquerdo (y=0) gira para cima, direito para baixo
        flap(c, progress, VehicleBodyState.Opening.FRONT_LEFT, 0.70f, 0.07f, 0.20f, bw, bh, x0, y0, tMs, -1, false);
        flap(c, progress, VehicleBodyState.Opening.REAR_LEFT, 0.49f, 0.06f, 0.19f, bw, bh, x0, y0, tMs, -1, false);
        flap(c, progress, VehicleBodyState.Opening.FRONT_RIGHT, 0.70f, 0.93f, 0.20f, bw, bh, x0, y0, tMs, 1, false);
        flap(c, progress, VehicleBodyState.Opening.REAR_RIGHT, 0.49f, 0.94f, 0.19f, bw, bh, x0, y0, tMs, 1, false);
        // capô (dobradiça junto ao para-brisa) e tampa traseira (dobradiça no teto): abas no eixo do carro
        flap(c, progress, VehicleBodyState.Opening.HOOD, 0.62f, 0.50f, 0.30f, bw, bh, x0, y0, tMs, 1, true);
        flap(c, progress, VehicleBodyState.Opening.TRUNK, 0.16f, 0.50f, 0.14f, bw, bh, x0, y0, tMs, -1, true);
    }

    private void flap(Canvas c, float[] progress, VehicleBodyState.Opening o, float hx, float hy, float len,
                      float bw, float bh, float x0, float y0, long tMs, int dir, boolean axial) {
        float pr = progress == null || o.ordinal() >= progress.length ? 0f : progress[o.ordinal()];
        if (pr <= 0f) return;
        float a = (float) Math.toRadians(angle(pr, tMs));
        float hxp = x0 + hx * bw, hyp = y0 + hy * bh, l = len * bw;
        float ex, ey;
        if (!axial) {                       // porta: aponta para trás e gira para fora
            ex = hxp - l * (float) Math.cos(a);
            ey = hyp + dir * l * (float) Math.sin(a);
        } else {                            // capô/tampa: aba ao longo do eixo que "levanta" (encurta e afasta)
            ex = hxp + dir * l * (float) Math.cos(a);
            ey = hyp - l * 0.55f * (float) Math.sin(a);
        }
        c.drawLine(hxp, hyp, ex, ey, door);
    }
}
