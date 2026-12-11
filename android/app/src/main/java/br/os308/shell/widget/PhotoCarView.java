package br.os308.shell.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import br.os308.shell.core.Palette;
import br.os308.shell.vehicle.VehicleBodyState;

/**
 * O 308 REAL (foto 3/4 dianteira esquerda, branco, teto preto, rodas de 7 raios — carro_3q.png do pacote de marca
 * local) animado em camadas recortadas da própria foto: porta do motorista e traseira esquerda e capô são recortados
 * por contornos marcados sobre a foto e redesenhados em perspectiva (setPolyToPoly) ao abrir, com o vão escuro atrás e
 * contorno de alerta. Faróis, setas e lanterna acendem por cima (mistura SCREEN). Aberturas não visíveis nesta vista
 * (portas direitas, tampa traseira) aparecem como selo. Contornos em coordenadas NORMALIZADAS da foto recortada
 * (1027×666 px de referência), então valem para qualquer resolução. onDraw não aloca; anima só durante transições e
 * enquanto uma seta pisca.
 */
public final class PhotoCarView extends View {
    private static final float RW = 1027f, RH = 666f;

    // contornos (px da foto de referência)
    static final float[] DOOR_FL = {582, 282, 612, 215, 650, 152, 700, 120, 748, 112, 774, 245, 790, 325, 790, 410, 785, 470, 620, 530, 605, 420, 592, 330};
    static final float[] DOOR_RL = {778, 112, 860, 104, 902, 188, 930, 230, 940, 268, 925, 340, 900, 400, 878, 442, 785, 470, 790, 410, 790, 325, 775, 245};
    static final float[] HOOD = {205, 255, 330, 270, 450, 285, 540, 296, 560, 305, 520, 330, 470, 360, 420, 385, 330, 402, 220, 385, 120, 368, 78, 362, 95, 320, 140, 290};
    static final float[] HEAD_L = {258, 455, 300, 425, 380, 395, 440, 375, 475, 368, 470, 385, 440, 410, 380, 440, 300, 460};
    static final float[] HEAD_R = {22, 400, 45, 350, 80, 325, 60, 370, 45, 420};
    static final float[] DRL_L = {312, 578, 330, 550, 370, 520, 410, 500, 422, 505, 380, 532, 340, 560, 322, 582};
    static final float[] DRL_R = {4, 455, 14, 470, 16, 520, 8, 530};
    static final float[] TAIL = {968, 190, 990, 185, 1012, 205, 1015, 245, 1000, 240, 975, 215};
    /** Quadriláteros de perspectiva {dobradiça-topo, dobradiça-base, livre-base, livre-topo}. */
    static final float[] Q_FL = {600, 230, 620, 530, 785, 470, 775, 112};
    static final float[] Q_RL = {778, 112, 785, 470, 878, 442, 920, 200};
    static final float[] Q_HOOD = {205, 255, 540, 296, 420, 385, 78, 362};

    private Bitmap bmp;
    private final CarTopIcon icon = new CarTopIcon();
    private final RectF iconBox = new RectF();
    private long frameT;
    private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint hole = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint light = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG), badge = new Paint(Paint.ANTI_ALIAS_FLAG), badgeText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path pFL = new Path(), pRL = new Path(), pHood = new Path(), pHeadL = new Path(), pHeadR = new Path();
    private final Path pDrlL = new Path(), pDrlR = new Path(), pTail = new Path(), tmp = new Path();
    private final Matrix toView = new Matrix(), part = new Matrix();
    private final float[] src = new float[8], dst = new float[8], pt = new float[2];
    private final RectF dstRect = new RectF(), r = new RectF();
    private final float[] target = new float[VehicleBodyState.N_OPEN], now = new float[VehicleBodyState.N_OPEN];
    private boolean headlights, turnL, turnR, brake, reverse;
    private long lastFrame;
    private float reserve, scale;
    private int warn;

    public PhotoCarView(Context c, Palette p) {
        super(c);
        warn = p.warn;
        hole.setColor(0xFF1B1F25);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeJoin(Paint.Join.ROUND);
        light.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SCREEN));
        glow.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SCREEN));
        badgeText.setTextAlign(Paint.Align.CENTER);
        badgeText.setFakeBoldText(true);
        badgeText.setColor(0xFF101418);
        poly(pFL, DOOR_FL); poly(pRL, DOOR_RL); poly(pHood, HOOD); poly(pHeadL, HEAD_L); poly(pHeadR, HEAD_R);
        poly(pDrlL, DRL_L); poly(pDrlR, DRL_R); poly(pTail, TAIL);
    }

    /** Contorno em px de referência → Path em coordenadas normalizadas (0..1). */
    private static void poly(Path p, float[] xy) {
        p.reset();
        for (int i = 0; i < xy.length; i += 2) {
            if (i == 0) p.moveTo(xy[i] / RW, xy[i + 1] / RH);
            else p.lineTo(xy[i] / RW, xy[i + 1] / RH);
        }
        p.close();
    }

    public void setPalette(Palette p) { warn = p.warn; invalidate(); }

    public void setBitmap(Bitmap b) {
        bmp = b;
        if (b != null && android.os.Build.VERSION.SDK_INT >= 17) b.setHasMipMap(true);   // reduzida na tela: mipmap evita serrilhado/borrão
        fit(); invalidate(); }

    public boolean hasBitmap() { return bmp != null; }

    public void setReserve(float px) { reserve = px; fit(); invalidate(); }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { super.onSizeChanged(w, h, ow, oh); fit(); }

    private void fit() {
        if (bmp == null || getWidth() <= 0) return;
        float w = getWidth(), h = getHeight() - reserve;
        if (h <= 0) return;
        float s = Math.min(w * 0.96f / bmp.getWidth(), h * 0.96f / bmp.getHeight());
        float bw = bmp.getWidth() * s, bh = bmp.getHeight() * s;
        float x = (w - bw) / 2f, y = reserve + (h - bh) / 2f;
        dstRect.set(x, y, x + bw, y + bh);
        toView.reset();
        toView.setScale(bw, bh);            // normalizado (0..1) → view
        toView.postTranslate(x, y);
        scale = bw / RW;                    // px de referência → px da view
        float cx = x + bw * 0.52f, cy = y + bh * 0.93f;
        shadow.setShader(new RadialGradient(cx, cy, bw * 0.5f, 0x55000000, 0x00000000, Shader.TileMode.CLAMP));
        edge.setStrokeWidth(Math.max(2f, 3.2f * scale));
        // vão aberto: cabine/cofre escuros com leve degradê (mais claro em cima, onde entra luz pelos vidros)
        hole.setShader(new android.graphics.LinearGradient(0, y + bh * 0.15f, 0, y + bh * 0.85f,
                0xFF3A4049, 0xFF15181C, Shader.TileMode.CLAMP));
        badgeText.setTextSize(Math.max(12f, 20f * scale));
    }

    // ------------------------------------------------------------------ estado

    public void setBodyState(VehicleBodyState s) {
        boolean anim = false;
        for (VehicleBodyState.Opening o : VehicleBodyState.Opening.values()) {
            float t = s != null && s.effective(o) == VehicleBodyState.Status.OPEN ? 1f : 0f;
            if (t != target[o.ordinal()]) { target[o.ordinal()] = t; anim = true; }
        }
        boolean hl = on(s, VehicleBodyState.Light.HEADLIGHTS), tl = on(s, VehicleBodyState.Light.TURN_LEFT);
        boolean tr = on(s, VehicleBodyState.Light.TURN_RIGHT), br = on(s, VehicleBodyState.Light.BRAKE), rv = on(s, VehicleBodyState.Light.REVERSE);
        if (hl != headlights || tl != turnL || tr != turnR || br != brake || rv != reverse) anim = true;
        headlights = hl; turnL = tl; turnR = tr; brake = br; reverse = rv;
        if (anim) { lastFrame = 0; postInvalidateOnAnimation(); }
    }

    private static boolean on(VehicleBodyState s, VehicleBodyState.Light l) {
        return s != null && s.light(l) == VehicleBodyState.OnOff.ON;
    }

    /** Passo da animação (puro): ~0,45 s de fechado a aberto. */
    static float step(float cur, float tgt, long dtMs) {
        float d = Math.min(1f, dtMs / 450f);
        if (Math.abs(tgt - cur) <= d) return tgt;
        return cur + Math.signum(tgt - cur) * d;
    }

    /** Suavização (ease in-out) do progresso linear. */
    static float ease(float t) { return t * t * (3f - 2f * t); }

    /**
     * Destino do quadrilátero ao abrir (puro, px de referência): a borda da dobradiça fica; a borda livre vem para fora
     * (porta: para a esquerda/baixo e maior, como quem abre em direção à câmera; capô: a frente sobe).
     */
    static void openQuad(float[] q, boolean isHood, float t, float[] out) {
        System.arraycopy(q, 0, out, 0, 8);
        if (isHood) {
            out[4] += 30 * t; out[5] -= 265 * t;   // frente (lado do motorista) sobe alto: cobre parte do para-brisa
            out[6] += 45 * t; out[7] -= 245 * t;   // frente (lado do passageiro)
        } else {
            float w = q[4] - q[2];
            out[4] -= 0.50f * w * t; out[5] += 70 * t;    // livre-base: vem para a câmera (mais baixa e maior)
            out[6] -= 0.50f * w * t; out[7] -= 40 * t;    // livre-topo: idem (mais alta)
        }
    }

    // ------------------------------------------------------------------ desenho

    @Override
    protected void onDraw(Canvas c) {
        if (bmp == null) return;
        long t = SystemClock.uptimeMillis();
        frameT = t;
        long dt = lastFrame == 0 ? 16 : t - lastFrame;
        lastFrame = t;
        boolean moving = false;
        for (int i = 0; i < now.length; i++) {
            float n = step(now[i], target[i], dt);
            moving |= n != target[i];
            now[i] = n;
        }
        c.drawOval(dstRect.left + dstRect.width() * 0.04f, dstRect.bottom - dstRect.height() * 0.07f,
                dstRect.right - dstRect.width() * 0.02f, dstRect.bottom + dstRect.height() * 0.03f, shadow);
        c.drawBitmap(bmp, null, dstRect, bmpPaint);

        // 2026-12-01 (pedido do usuário): portas/capô NÃO abrem na foto; as aberturas viram só aviso (selo abaixo).

        // luzes
        boolean blink = (t / 400) % 2 == 0;
        if (headlights) { lamp(c, pHeadL, 0xCCFFF3C4, 0.5f); lamp(c, pHeadR, 0xCCFFF3C4, 0.5f); }
        if (turnL && blink) { lamp(c, pHeadL, 0xFFFF9800, 0.35f); lamp(c, pTail, 0xFFFF9800, 0.4f); lamp(c, pDrlL, 0xFFFFA726, 0.2f); }
        if (turnR && blink) { lamp(c, pHeadR, 0xFFFF9800, 0.35f); lamp(c, pDrlR, 0xFFFFA726, 0.2f); }
        if (brake) lamp(c, pTail, 0xFFFF1A1A, 0.55f);
        else if (headlights) lamp(c, pTail, 0x99FF3030, 0.3f);
        if (reverse) lamp(c, pTail, 0xCCFFFFFF, 0.3f);

        // aviso: aberturas abertas (a foto continua fechada)
        int open = 0;
        VehicleBodyState.Opening first = null;
        for (VehicleBodyState.Opening o : VehicleBodyState.Opening.values()) {
            if (target[o.ordinal()] > 0) { open++; if (first == null) first = o; }
        }
        for (VehicleBodyState.Opening o : VehicleBodyState.Opening.values()) {
            float k = now[o.ordinal()];
            float[] at = calloutPoint(o);
            if (k <= 0f || at == null) continue;
            float bx = dstRect.centerX() + dstRect.width() * 0.08f, by = dstRect.top + dstRect.height() * 0.1f;
            float ex = dstRect.left + dstRect.width() * at[0] / RW, ey = dstRect.top + dstRect.height() * at[1] / RH;
            float e = ease(k), tx = bx + (ex - bx) * e, ty = by + (ey - by) * e;
            edge.setColor(warn);
            c.drawLine(bx, by, tx, ty, edge);
            badge.setColor(warn);
            c.drawCircle(tx, ty, Math.max(5f, 9f * scale), badge);
        }
        if (open == 1) drawBadge(c, first.openTitle(), dstRect.top + dstRect.height() * 0.02f);
        else if (open > 1) drawBadge(c, open + " aberturas abertas", dstRect.top + dstRect.height() * 0.02f);
        boolean anyOpen = false;
        for (float v : target) anyOpen |= v > 0;
        if (moving || ((turnL || turnR || anyOpen) && isShown())) postInvalidateOnAnimation();
    }

    private void openPart(Canvas c, Path p, float[] quad, boolean isHood, float t) {
        if (t <= 0f) return;
        // vão escuro (interior / cofre) no lugar original
        tmp.set(p);
        tmp.transform(toView);
        c.drawPath(tmp, hole);
        // peça recortada da foto, redesenhada em perspectiva
        openQuad(quad, isHood, t, dst);
        for (int i = 0; i < 8; i += 2) {
            src[i] = quad[i] / RW; src[i + 1] = quad[i + 1] / RH;
            dst[i] = dst[i] / RW; dst[i + 1] = dst[i + 1] / RH;
        }
        part.setPolyToPoly(src, 0, dst, 0, 4);
        part.postConcat(toView);
        c.save();
        c.concat(part);
        c.clipPath(p);
        c.scale(1f / bmp.getWidth(), 1f / bmp.getHeight());   // bitmap em coordenadas normalizadas
        c.drawBitmap(bmp, 0, 0, bmpPaint);
        c.restore();
        tmp.set(p);
        tmp.transform(part);
        edge.setColor(warn);
        c.drawPath(tmp, edge);
    }

    private void lamp(Canvas c, Path p, int color, float glowR) {
        tmp.set(p);
        tmp.transform(toView);
        light.setColor(color);
        c.drawPath(tmp, light);
        // halo sem alocar: o mesmo contorno em traço largo e translúcido, duas passadas
        glow.setStyle(Paint.Style.STROKE);
        glow.setStrokeJoin(Paint.Join.ROUND);
        glow.setColor((color & 0x00FFFFFF) | 0x40000000);
        glow.setStrokeWidth(Math.max(4f, 26f * glowR * scale * 2f));
        c.drawPath(tmp, glow);
        glow.setColor((color & 0x00FFFFFF) | 0x26000000);
        glow.setStrokeWidth(Math.max(8f, 52f * glowR * scale * 2f));
        c.drawPath(tmp, glow);
    }

    /** Ponto da foto (px de referência) para a linha do aviso; null = abertura não visível nesta vista. */
    static float[] calloutPoint(VehicleBodyState.Opening o) {
        switch (o) {
            case FRONT_LEFT: return P_FL;
            case REAR_LEFT: return P_RL;
            case HOOD: return P_HOOD;
            default: return null;
        }
    }

    private static final float[] P_FL = {690, 340}, P_RL = {850, 310}, P_HOOD = {330, 330};

    private void edgeOf(Canvas c, Path p) {
        tmp.set(p);
        tmp.transform(toView);
        edge.setColor(warn);
        c.drawPath(tmp, edge);
    }

    /** Selo do aviso: ícone animado do carro visto de cima (abas = aberturas) + texto. */
    private void drawBadge(Canvas c, String txt, float top) {
        float ts = badgeText.getTextSize(), h = ts * 3.4f, iw = h * 2.1f;
        float tw = badgeText.measureText(txt) + iw + ts * 1.4f;
        float cx = dstRect.centerX() + dstRect.width() * 0.08f;
        r.set(cx - tw / 2, top, cx + tw / 2, top + h);
        badge.setColor(warn);
        c.drawRoundRect(r, h / 2, h / 2, badge);
        iconBox.set(r.left + ts * 0.5f, r.top, r.left + ts * 0.5f + iw, r.bottom);
        icon.draw(c, iconBox, now, frameT, 0xFF13294B, warn);
        badgeText.setTextAlign(Paint.Align.LEFT);
        c.drawText(txt, iconBox.right + ts * 0.3f, r.centerY() + ts * 0.36f, badgeText);
        badgeText.setTextAlign(Paint.Align.CENTER);
    }
}
