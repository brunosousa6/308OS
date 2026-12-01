package br.os308.shell.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import br.os308.shell.core.Palette;
import br.os308.shell.vehicle.VehicleBodyState;

/**
 * Peugeot 308 hatch 5 portas (2015, geração T7 do Brasil, branco, aro 16) em vista LATERAL esquerda (lado do
 * motorista, frente para a esquerda), vetorizado a partir da foto do carro e das medidas reais: comprimento 4276 mm,
 * entre-eixos 2608, altura 1498, balanço dianteiro ~893, pneus 205/55 R16 (Ø ~632 mm). Peças separadas e animadas:
 * porta dianteira/traseira esquerdas (giram para fora: encolhem a partir da dobradiça e mostram o vão), tampa traseira e
 * capô (abrem em torno da dobradiça), faróis + DRL, setas (piscam), freio, ré.
 * As aberturas do lado direito (não visíveis nesta vista) aparecem como selos sobre o teto.
 * Desenho em milímetros (x da frente para trás, y do chão para cima) mapeado para a View. Paths montados uma vez;
 * onDraw não aloca. Anima só durante transições (abrir/fechar) e enquanto uma seta pisca.
 */
public final class CarSideView extends View {
    // ---- geometria (mm)
    static final float L = 4276f, H = 1498f, WB = 2608f, FO = 893f, TIRE_R = 316f, RIM_R = 205f;
    static final float FX = FO, RX = FO + WB;

    private final Path body = new Path(), glassFront = new Path(), glassRear = new Path(), glassQuarter = new Path();
    private final Path doorF = new Path(), doorR = new Path(), hood = new Path(), hatch = new Path(), sill = new Path();
    private final Path hatchGlass = new Path(), seatF = new Path(), seatR = new Path();
    private final Path headlamp = new Path(), drl = new Path(), taillamp = new Path(), mirror = new Path(), bumperBlack = new Path();
    private final Path tmp = new Path();
    private final Matrix toView = new Matrix(), part = new Matrix();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glass = new Paint(Paint.ANTI_ALIAS_FLAG), shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gap = new Paint(Paint.ANTI_ALIAS_FLAG), badge = new Paint(Paint.ANTI_ALIAS_FLAG), badgeText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final float[] pt = new float[2];
    private int bodyTop, bodyBottom, accent, warn, bad, glassTop, glassBottom, plastic, lineColor, textColor;

    // ---- estado (0 = fechado, 1 = aberto) e animação
    private final float[] target = new float[VehicleBodyState.N_OPEN], now = new float[VehicleBodyState.N_OPEN];
    private boolean headlights, turnL, turnR, brake, reverse;
    private long lastFrame;
    private boolean shadersFor;
    private float reserve;

    /** Margem superior (px) reservada ao título sobreposto. */
    public void setReserve(float px) { reserve = px; shadersFor = false; invalidate(); }
    private int lastW, lastH;

    public CarSideView(Context c, Palette p) {
        super(c);
        setPalette(p);
        buildPaths();
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setStrokeCap(Paint.Cap.ROUND);
        badgeText.setTextAlign(Paint.Align.CENTER);
        badgeText.setFakeBoldText(true);
    }

    public void setPalette(Palette p) {
        bodyTop = 0xFFFBFBFA;
        bodyBottom = 0xFFD9DCE0;
        plastic = 0xFF23262B;
        glassTop = 0xFF2E3A47;
        glassBottom = 0xFF10161D;
        lineColor = Color.luminance(p.surface) > 0.5f ? 0x55313A44 : 0x66A8B3BF;
        accent = p.accent;
        warn = p.warn;
        bad = p.bad;
        textColor = 0xFF101418;
        shadersFor = false;
        invalidate();
    }

    // ------------------------------------------------------------------ geometria

    private void buildPaths() {
        // silhueta completa (sentido horário a partir da base do para-choque dianteiro)
        body.moveTo(70, 260);
        body.cubicTo(20, 300, 0, 420, 8, 560);                 // face do para-choque
        body.cubicTo(14, 640, 40, 700, 110, 735);              // bico do capô
        body.cubicTo(500, 820, 950, 900, 1290, 965);           // capô
        body.cubicTo(1560, 1180, 1760, 1360, 1960, 1445);      // para-brisa / coluna A
        body.cubicTo(2350, 1505, 3100, 1500, 3640, 1450);      // teto
        body.cubicTo(3820, 1430, 3930, 1400, 3985, 1370);      // aerofólio
        body.cubicTo(4090, 1250, 4170, 1130, 4205, 1010);      // vidro traseiro
        body.cubicTo(4240, 900, 4262, 760, 4270, 620);         // tampa / lanterna
        body.cubicTo(4276, 460, 4262, 330, 4190, 255);         // para-choque traseiro
        body.lineTo(RX + 370, 255);
        arch(body, RX, 370, false);                            // caixa de roda traseira
        body.lineTo(FX + 370, 215);
        arch(body, FX, 370, false);                            // caixa de roda dianteira
        body.close();

        // soleira/saias em plástico escuro e parte baixa do para-choque
        sill.moveTo(FX + 372, 215);
        sill.lineTo(RX - 372, 215);
        sill.lineTo(RX - 380, 285);
        sill.cubicTo(2600, 300, 1700, 300, FX + 380, 280);
        sill.close();
        bumperBlack.moveTo(90, 330);
        bumperBlack.cubicTo(200, 300, 420, 280, 560, 300);
        bumperBlack.lineTo(540, 360);
        bumperBlack.cubicTo(400, 350, 200, 370, 70, 400);
        bumperBlack.close();

        // vidros (DLO): linha de cintura subindo para trás
        glassFront.moveTo(1400, 1000);
        glassFront.cubicTo(1600, 1170, 1790, 1330, 1985, 1395);
        glassFront.lineTo(2430, 1425);
        glassFront.lineTo(2440, 1045);
        glassFront.close();
        glassRear.moveTo(2500, 1050);
        glassRear.lineTo(2495, 1428);
        glassRear.cubicTo(2800, 1432, 3050, 1420, 3230, 1395);
        glassRear.lineTo(3240, 1080);
        glassRear.close();
        glassQuarter.moveTo(3300, 1090);
        glassQuarter.lineTo(3292, 1385);
        glassQuarter.cubicTo(3420, 1378, 3540, 1352, 3625, 1312);
        glassQuarter.cubicTo(3545, 1215, 3430, 1125, 3300, 1090);
        glassQuarter.close();
        hatchGlass.moveTo(3735, 1428);
        hatchGlass.cubicTo(3880, 1400, 3960, 1360, 4000, 1325);
        hatchGlass.cubicTo(4080, 1230, 4140, 1140, 4168, 1060);
        hatchGlass.lineTo(4105, 1060);
        hatchGlass.cubicTo(4060, 1170, 3960, 1290, 3720, 1400);
        hatchGlass.close();
        // interior visto pelo vão de porta aberta: bancos (encosto + assento)
        seatF.addRoundRect(new RectF(1780, 520, 2180, 1180), 70, 70, Path.Direction.CW);
        seatR.addRoundRect(new RectF(2850, 520, 3200, 1150), 70, 70, Path.Direction.CW);

        // portas (contorno de corte) — da dobradiça (borda dianteira) para trás
        doorF.moveTo(1340, 985);
        doorF.lineTo(1985, 1410);
        doorF.lineTo(2465, 1432);
        doorF.lineTo(2470, 300);
        doorF.cubicTo(2000, 300, 1600, 300, 1330, 330);
        doorF.cubicTo(1300, 600, 1310, 820, 1340, 985);
        doorF.close();
        doorR.moveTo(2475, 1432);
        doorR.cubicTo(2800, 1436, 3050, 1424, 3250, 1398);
        doorR.lineTo(3270, 1060);
        doorR.cubicTo(3200, 820, RX - 300, 600, RX - 365, 420);
        doorR.lineTo(RX - 372, 300);
        doorR.lineTo(2475, 300);
        doorR.close();

        // capô (dobradiça junto ao para-brisa) e tampa traseira (dobradiça no teto)
        hood.moveTo(110, 735);
        hood.cubicTo(500, 820, 950, 900, 1290, 965);
        hood.lineTo(1250, 845);
        hood.cubicTo(900, 790, 450, 700, 175, 640);
        hood.close();
        hatch.moveTo(3640, 1450);
        hatch.cubicTo(3820, 1430, 3930, 1400, 3985, 1370);
        hatch.cubicTo(4090, 1250, 4170, 1130, 4205, 1010);
        hatch.cubicTo(4240, 900, 4262, 760, 4268, 640);
        hatch.lineTo(4140, 640);
        hatch.cubicTo(4100, 900, 3900, 1250, 3640, 1440);
        hatch.close();

        // faróis, DRL, lanterna, retrovisor
        headlamp.moveTo(40, 660);
        headlamp.cubicTo(200, 720, 420, 770, 640, 805);
        headlamp.cubicTo(560, 740, 420, 690, 300, 655);
        headlamp.cubicTo(180, 625, 90, 620, 40, 660);
        headlamp.close();
        drl.moveTo(120, 420);
        drl.cubicTo(250, 405, 380, 395, 500, 392);
        drl.lineTo(495, 412);
        drl.cubicTo(370, 418, 250, 428, 125, 442);
        drl.close();
        taillamp.moveTo(4150, 1000);
        taillamp.cubicTo(4210, 980, 4250, 920, 4262, 820);
        taillamp.lineTo(4266, 700);
        taillamp.cubicTo(4210, 760, 4160, 860, 4150, 1000);
        taillamp.close();
        mirror.moveTo(1420, 990);
        mirror.cubicTo(1450, 1080, 1560, 1110, 1640, 1080);
        mirror.cubicTo(1650, 1020, 1600, 985, 1520, 975);
        mirror.close();
    }

    /** Arco da caixa de roda (semicírculo superior), da direita para a esquerda. */
    private static void arch(Path p, float cx, float rad, boolean unused) {
        RectF o = new RectF(cx - rad, TIRE_R - rad, cx + rad, TIRE_R + rad);
        p.arcTo(o, 0, 180, false);   // y para cima (mm): +180 passa pelo topo da roda
    }

    // ------------------------------------------------------------------ estado

    public void setBodyState(VehicleBodyState s) {
        boolean anim = false;
        for (VehicleBodyState.Opening o : VehicleBodyState.Opening.values()) {
            float t = s != null && s.effective(o) == VehicleBodyState.Status.OPEN ? 1f : 0f;
            if (t != target[o.ordinal()]) { target[o.ordinal()] = t; anim = true; }
        }
        boolean hl = s != null && s.light(VehicleBodyState.Light.HEADLIGHTS) == VehicleBodyState.OnOff.ON;
        boolean tl = s != null && s.light(VehicleBodyState.Light.TURN_LEFT) == VehicleBodyState.OnOff.ON;
        boolean tr = s != null && s.light(VehicleBodyState.Light.TURN_RIGHT) == VehicleBodyState.OnOff.ON;
        boolean br = s != null && s.light(VehicleBodyState.Light.BRAKE) == VehicleBodyState.OnOff.ON;
        boolean rv = s != null && s.light(VehicleBodyState.Light.REVERSE) == VehicleBodyState.OnOff.ON;
        if (hl != headlights || tl != turnL || tr != turnR || br != brake || rv != reverse) anim = true;
        headlights = hl; turnL = tl; turnR = tr; brake = br; reverse = rv;
        if (anim) { lastFrame = 0; postInvalidateOnAnimation(); }
    }

    /** Progresso 0..1 de uma abertura (testes/diagnóstico). */
    public float progress(VehicleBodyState.Opening o) { return now[o.ordinal()]; }

    /** Passo da animação (puro): aproxima {@code cur} de {@code tgt} a ~2,5 unidades/s. */
    static float step(float cur, float tgt, long dtMs) {
        float d = Math.min(1f, dtMs / 400f);
        if (Math.abs(tgt - cur) <= d) return tgt;
        return cur + Math.signum(tgt - cur) * d;
    }

    // ------------------------------------------------------------------ desenho

    private void layout() {
        float pad = getWidth() * 0.05f;
        float s = Math.min((getWidth() - 2 * pad) / L, (getHeight() - reserve) * 0.86f / (H + 520f));
        float ox = (getWidth() - L * s) / 2f, base = getHeight() * 0.92f;
        toView.reset();
        toView.setScale(s, -s);
        toView.postTranslate(ox, base);
        paint.setShader(new LinearGradient(0, base - H * s, 0, base, bodyTop, bodyBottom, Shader.TileMode.CLAMP));
        glass.setShader(new LinearGradient(0, base - 1450 * s, 0, base - 1000 * s, glassTop, glassBottom, Shader.TileMode.CLAMP));
        shadow.setShader(new RadialGradient(getWidth() / 2f, base, L * s * 0.55f, 0x66000000, 0x00000000, Shader.TileMode.CLAMP));
        line.setStrokeWidth(Math.max(1f, 9f * s));
        badgeText.setTextSize(Math.max(11f, 95f * s));
        lastW = getWidth();
        lastH = getHeight();
        shadersFor = true;
    }

    private float sx() { return toView.mapRadius(1f); }

    private void fill(Canvas c, Path p, int color) {
        tmp.set(p);
        tmp.transform(toView);
        Paint q = gap;
        q.setShader(null);
        q.setStyle(Paint.Style.FILL);
        q.setColor(color);
        c.drawPath(tmp, q);
    }

    private void drawPath(Canvas c, Path p, Matrix extra, Paint fillPaint, boolean outline) {
        tmp.set(p);
        if (extra != null) tmp.transform(extra);
        tmp.transform(toView);
        c.drawPath(tmp, fillPaint);
        if (outline) {
            line.setColor(lineColor);
            c.drawPath(tmp, line);
        }
    }

    /** Porta girando para fora: encolhe em x a partir da dobradiça (borda dianteira) e escurece. */
    private void openDoorMatrix(float hingeX, float t) {
        part.reset();
        part.setScale(1f - 0.32f * t, 1f, hingeX, 0);
    }

    @Override
    protected void onDraw(Canvas c) {
        if (getWidth() == 0) return;
        if (!shadersFor || lastW != getWidth() || lastH != getHeight()) layout();
        long t = SystemClock.uptimeMillis();
        long dt = lastFrame == 0 ? 16 : t - lastFrame;
        lastFrame = t;
        boolean moving = false;
        for (int i = 0; i < now.length; i++) {
            float n = step(now[i], target[i], dt);
            moving |= n != target[i];
            now[i] = n;
        }
        float s = sx();

        // sombra no chão
        pt[0] = 0; pt[1] = 0;
        toView.mapPoints(pt);
        c.drawOval(getWidth() * 0.08f, pt[1] - 60 * s, getWidth() * 0.92f, pt[1] + 50 * s, shadow);

        float fl = now[VehicleBodyState.Opening.FRONT_LEFT.ordinal()], rl = now[VehicleBodyState.Opening.REAR_LEFT.ordinal()];
        float hd = now[VehicleBodyState.Opening.HOOD.ordinal()], tk = now[VehicleBodyState.Opening.TRUNK.ordinal()];

        // carroceria + vidros + soleira
        drawPath(c, body, null, paint, true);
        drawPath(c, glassFront, null, glass, false);
        drawPath(c, glassRear, null, glass, false);
        drawPath(c, glassQuarter, null, glass, false);
        if (tk == 0) drawPath(c, hatchGlass, null, glass, false);
        fill(c, sill, plastic);
        fill(c, bumperBlack, plastic);

        // vão das portas abertas (interior escuro) e portas
        if (fl > 0) { fill(c, doorF, 0xFF2B3037); fill(c, seatF, 0xFF3D434B); }
        if (rl > 0) { fill(c, doorR, 0xFF2B3037); fill(c, seatR, 0xFF3D434B); }
        doorPart(c, doorF, glassFront, 1330, fl);
        doorPart(c, doorR, glassRear, 2475, rl);

        // capô e tampa traseira (giram em torno das dobradiças)
        if (hd > 0) {
            part.reset();
            part.setRotate(-hd * 38f, 1290, 965);       // sobe a frente do capô
            fill(c, hood, 0xFF2B3037);
            drawPath(c, hood, part, paint, true);
        } else {
            tmp.set(hood); tmp.transform(toView); line.setColor(lineColor); c.drawPath(tmp, line);
        }
        if (tk > 0) {
            part.reset();
            part.setRotate(tk * 48f, 3640, 1450);       // tampa sobe girando no teto
            fill(c, hatch, 0xFF2B3037);
            drawPath(c, hatch, part, paint, true);
            drawPath(c, hatchGlass, part, glass, false);
        }

        // retrovisor (acompanha a porta dianteira)
        openDoorMatrix(1330, fl);
        drawPath(c, mirror, fl > 0 ? part : null, paint, true);

        // luzes
        boolean blinkOn = (t / 400) % 2 == 0;
        int head = headlights ? 0xFFFFF6D8 : 0xFFE9EEF2;
        drawLamp(c, headlamp, hd > 0 ? null : null, head, headlights);
        drawLamp(c, drl, null, 0xFFF4FAFF, true);
        if (turnL && blinkOn) {                          // seta no farol e no retrovisor (lado esquerdo)
            drawLamp(c, drl, null, 0xFFFFA726, true);
            drawLamp(c, mirror, fl > 0 ? part : null, 0xFFFFA726, true);
        }
        int tail = brake ? 0xFFFF2B2B : headlights ? 0xFFD32F2F : 0xFF9E1B1B;
        if (tk == 0) {
            drawLamp(c, taillamp, null, tail, brake || headlights);
            if (reverse) drawLampPart(c, 4235, 760, 22, 0xFFFFFFFF);
            if (turnL && blinkOn) drawLampPart(c, 4240, 900, 26, 0xFFFFA726);
        }

        // rodas
        wheel(c, FX);
        wheel(c, RX);

        // selos das aberturas do lado direito (não visíveis nesta vista)
        float bx = getWidth() * 0.5f;
        pt[0] = 2700; pt[1] = 1560;
        toView.mapPoints(pt);
        int nBadges = 0;
        if (target[VehicleBodyState.Opening.FRONT_RIGHT.ordinal()] > 0) nBadges++;
        if (target[VehicleBodyState.Opening.REAR_RIGHT.ordinal()] > 0) nBadges++;
        if (nBadges > 0) {
            String txt = nBadges == 2 ? "Portas direitas abertas" : target[VehicleBodyState.Opening.FRONT_RIGHT.ordinal()] > 0
                    ? "Porta do passageiro aberta" : "Porta traseira direita aberta";
            float tw = badgeText.measureText(txt) + 40 * s * 3;
            r.set(bx - tw / 2, pt[1] - badgeText.getTextSize() * 1.1f, bx + tw / 2, pt[1] + badgeText.getTextSize() * 0.5f);
            badge.setColor(warn);
            c.drawRoundRect(r, r.height() / 2, r.height() / 2, badge);
            badgeText.setColor(textColor);
            c.drawText(txt, bx, pt[1], badgeText);
        }

        if (moving || ((turnL || turnR) && isShown())) postInvalidateOnAnimation();
    }

    private void doorPart(Canvas c, Path door, Path win, float hinge, float t) {
        if (t <= 0f) {
            tmp.set(door); tmp.transform(toView); line.setColor(lineColor); c.drawPath(tmp, line);
            return;
        }
        openDoorMatrix(hinge, t);
        drawPath(c, door, part, paint, true);
        drawPath(c, win, part, glass, false);
        gap.setShader(null);
        gap.setColor(warn);
        gap.setStyle(Paint.Style.STROKE);
        gap.setStrokeWidth(Math.max(2f, 14f * sx()));
        tmp.set(door); tmp.transform(part); tmp.transform(toView);
        c.drawPath(tmp, gap);
        gap.setStyle(Paint.Style.FILL);
    }

    private void drawLamp(Canvas c, Path p, Matrix extra, int color, boolean glow) {
        tmp.set(p);
        if (extra != null) tmp.transform(extra);
        tmp.transform(toView);
        gap.setShader(null);
        gap.setStyle(Paint.Style.FILL);
        gap.setColor(color);
        if (glow) gap.setShadowLayer(18f * sx() * 3, 0, 0, color);
        c.drawPath(tmp, gap);
        gap.clearShadowLayer();
    }

    private void drawLampPart(Canvas c, float x, float y, float rad, int color) {
        pt[0] = x; pt[1] = y;
        toView.mapPoints(pt);
        gap.setShader(null);
        gap.setStyle(Paint.Style.FILL);
        gap.setColor(color);
        c.drawCircle(pt[0], pt[1], rad * sx() * 2, gap);
    }

    private void wheel(Canvas c, float cx) {
        float s = sx();
        pt[0] = cx; pt[1] = TIRE_R;
        toView.mapPoints(pt);
        float x = pt[0], y = pt[1];
        gap.setShader(null);
        gap.setStyle(Paint.Style.FILL);
        gap.setColor(0xFF15171A);
        c.drawCircle(x, y, TIRE_R * s, gap);                       // pneu
        gap.setColor(0xFF2A2D31);
        c.drawCircle(x, y, (RIM_R + 25) * s, gap);                 // flange
        gap.setColor(0xFFC9CED4);
        c.drawCircle(x, y, RIM_R * s, gap);                        // aro
        gap.setColor(0xFF3B4046);
        c.drawCircle(x, y, (RIM_R - 22) * s, gap);                 // fundo entre raios
        gap.setColor(0xFFDCE1E6);
        gap.setStrokeCap(Paint.Cap.ROUND);
        for (int k = 0; k < 7; k++) {                              // 7 raios (roda de liga do 308 Allure)
            double a = Math.toRadians(k * 360.0 / 7 - 90);
            float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
            gap.setStyle(Paint.Style.STROKE);
            gap.setStrokeWidth(38 * s);
            c.drawLine(x + cos * 45 * s, y + sin * 45 * s, x + cos * (RIM_R - 28) * s, y + sin * (RIM_R - 28) * s, gap);
        }
        gap.setStyle(Paint.Style.FILL);
        gap.setColor(0xFFB8BEC5);
        c.drawCircle(x, y, 52 * s, gap);                           // cubo
        gap.setColor(0xFF6B7178);
        c.drawCircle(x, y, 22 * s, gap);
    }
}
