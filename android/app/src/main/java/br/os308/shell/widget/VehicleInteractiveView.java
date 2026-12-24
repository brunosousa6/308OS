package br.os308.shell.widget;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import br.os308.shell.core.Palette;
import br.os308.shell.vehicle.VehicleBodyState;
import br.os308.shell.vehicle.VehicleBodyState.Level;
import br.os308.shell.vehicle.VehicleBodyState.Light;
import br.os308.shell.vehicle.VehicleBodyState.OnOff;
import br.os308.shell.vehicle.VehicleBodyState.Opening;
import br.os308.shell.vehicle.VehicleBodyState.Sector;
import br.os308.shell.vehicle.VehicleBodyState.Status;

import static br.os308.shell.widget.VehicleGeometry.*;

/**
 * Peugeot 308 hatch 5 portas (2015, T7 facelift, branco, aro 16) em vista SUPERIOR, frente para cima, desenhado em
 * código (Canvas/Path/gradientes, API 25). Mesmo renderer para popup (modo compacto) e para Carro/Diagnóstico/
 * Estacionamento (camadas completas). Sem 3D, sem bitmaps, sem WebView. A geometria e o mapeamento estado-ângulo
 * ficam em {@link VehicleGeometry} e {@link VehiclePose} (Java puro, testados em JVM).
 *
 * Honestidade: abertura com estado/qualidade desconhecidos é desenhada fechada mas com contorno tracejado (nunca
 * como fechada confirmada); luzes desconhecidas ficam esmaecidas; setores de sensor desconhecidos são tracejados
 * (nunca "livres"). Portas abertas = destaque âmbar e ângulo INDICATIVO (45-55 graus), não medido.
 *
 * Desempenho: Paths/Paints/gradientes são construídos uma vez (construtor e {@link #setPalette}); onDraw não aloca
 * nem calcula nada além de save/rotate/restore; um único ValueAnimator só roda durante transições; em repouso nada
 * invalida.
 */
public final class VehicleInteractiveView extends View {

    public interface OnOpeningClickListener { void onOpeningClick(Opening o); }

    private static final Opening[] OPS = Opening.values();
    private static final Sector[] SECTORS = Sector.values();
    private static final long ANIM_MS = 360;

    private Palette pal;
    private int layers = LAYERS_FULL;
    private VehicleBodyState state = VehicleBodyState.unknown();
    private final VehiclePose pose = new VehiclePose();
    private OnOpeningClickListener clickListener;

    // transformação view -> espaço do carro
    private float scale, tx, ty;

    private ValueAnimator anim;
    private boolean animEnabled = true;
    private boolean suppressEnd;

    // ---- geometria em cache (espaço do carro)
    private final Path bodyPath = new Path();
    private final Path hoodPath = new Path();
    private final Path windshieldPath = new Path();
    private final Path roofPath = new Path();
    private final Path rearGlassPath = new Path();
    private final Path tailgatePath = new Path();
    private final Path[] doorPath = new Path[OPS.length];
    private final Path[] doorGlass = new Path[OPS.length];
    private final Path[] mirrorPath = new Path[OPS.length];
    private final Path[] headPath = new Path[2];      // 0 = esquerda, 1 = direita
    private final Path[] beamPath = new Path[2];
    private final Path[] reverseBeam = new Path[2];
    private final RectF[] tire = new RectF[4];
    private final RectF[] rimStripe = new RectF[4];
    private final RectF[] frontTurn = new RectF[2];
    private final RectF[] rearTurn = new RectF[2];
    private final RectF[] brake = new RectF[2];
    private final RectF[] reverse = new RectF[2];
    private final RectF[] tailCluster = new RectF[2];
    private final RectF shadowRect = new RectF();
    private final RectF brakeGlow = new RectF();
    private final RectF[][] ring = new RectF[2][RING_RADII.length]; // [0] = frente, [1] = traseira
    private final RectF tmp = new RectF();

    // ---- tintas em cache
    private final Paint shadowP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tireP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bodyP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint doorP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hoodP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint roofP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glassP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cavityP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokeP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint softStrokeP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint amberFillP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint amberStrokeP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint unknownP = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** "?" das aberturas DESCONHECIDAS (pré-alocado; texto constante; sem alocação por quadro). */
    private final Paint unknownMarkP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lampP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint haloP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint beamP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint reverseBeamP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint brakeGlowP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringDashP = new Paint(Paint.ANTI_ALIAS_FLAG);

    public VehicleInteractiveView(Context c, Palette p) {
        super(c);
        pal = p;
        buildGeometry();
        buildPaints();
    }

    // ================================================================= API pública

    /** Troca o tema (reconstrói tintas/gradientes uma única vez). */
    public void setPalette(Palette p) {
        if (p == pal) return;
        pal = p;
        buildPaints();
        invalidate();
    }

    /** Camadas (LAYERS_FULL / LAYERS_COMPACT ou combinação de LAYER_*). Muda a proporção da vista. */
    public void setLayers(int mask) {
        if (mask == layers) return;
        layers = mask;
        updateTransform();
        requestLayout();
        invalidate();
    }

    public int getLayers() { return layers; }

    /** Atalho: compacto (popup) ou completo (Carro/Diagnóstico/Estacionamento). */
    public void setCompact(boolean compact) { setLayers(compact ? LAYERS_COMPACT : LAYERS_FULL); }

    /** Desliga as transições (por exemplo, com animações do sistema desativadas). Pose salta para o alvo. */
    public void setAnimationsEnabled(boolean on) {
        animEnabled = on;
        if (!on) stopAnim();
    }

    /**
     * Novo estado. Só invalida se o resultado visual mudou (timestamp ignorado); só anima quando alguma abertura
     * troca de alvo e a view está anexada e visível.
     */
    public void setBodyState(VehicleBodyState s) {
        if (s == null) s = VehicleBodyState.unknown();
        if (state.sameVisual(s)) {
            state = s;
            return;
        }
        state = s;
        if (pose.wouldChange(s)) {
            stopAnimKeepingPose();
            pose.setTargets(s);
            if (canAnimate()) startAnim();
            else {
                pose.snap();
                invalidate();
            }
        } else {
            invalidate();
        }
    }

    public VehicleBodyState getBodyState() { return state; }

    public void setOnOpeningClickListener(OnOpeningClickListener l) {
        clickListener = l;
        setClickable(l != null);
    }

    // ================================================================= ciclo de vida / medida

    @Override
    protected void onDetachedFromWindow() {
        stopAnim();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        float ar = viewW() / viewH(layers);
        int wm = MeasureSpec.getMode(wSpec), hm = MeasureSpec.getMode(hSpec);
        int ws = MeasureSpec.getSize(wSpec), hs = MeasureSpec.getSize(hSpec);
        int w, h;
        if (hm == MeasureSpec.EXACTLY) {
            h = hs;
            w = wm == MeasureSpec.EXACTLY ? ws : Math.round(h * ar);
            if (wm == MeasureSpec.AT_MOST) w = Math.min(w, ws);
        } else if (wm == MeasureSpec.EXACTLY) {
            w = ws;
            h = Math.round(w / ar);
            if (hm == MeasureSpec.AT_MOST) h = Math.min(h, hs);
        } else {
            h = hm == MeasureSpec.AT_MOST ? hs : Math.round(getResources().getDisplayMetrics().density * 280f);
            w = Math.round(h * ar);
            if (wm == MeasureSpec.AT_MOST) w = Math.min(w, ws);
        }
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        updateTransform();
    }

    private void updateTransform() {
        float vw = viewW(), vh = viewH(layers);
        scale = Math.min(getWidth() / vw, getHeight() / vh);
        tx = (getWidth() - vw * scale) / 2f;
        ty = (getHeight() - vh * scale) / 2f;
    }

    // ================================================================= animação (só durante transições)

    private boolean canAnimate() {
        return animEnabled && isAttachedToWindow() && getVisibility() == VISIBLE && getWidth() > 0 && getHeight() > 0;
    }

    private void startAnim() {
        if (anim == null) {
            anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(ANIM_MS);
            anim.setInterpolator(new DecelerateInterpolator(1.6f));
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator a) {
                    pose.setFraction((Float) a.getAnimatedValue());
                    invalidate();
                }
            });
            anim.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator a) {
                    if (suppressEnd) return;
                    pose.snap();
                    invalidate();
                }
            });
        }
        pose.setFraction(0f);
        anim.start();
        invalidate();
    }

    /** Cancela sem saltar para o alvo (a próxima transição parte da pose atual). */
    private void stopAnimKeepingPose() {
        if (anim != null && anim.isRunning()) {
            suppressEnd = true;
            anim.cancel();
            suppressEnd = false;
        }
    }

    private void stopAnim() {
        if (anim != null && anim.isRunning()) anim.cancel(); // onAnimationEnd faz snap ao alvo
        else if (!pose.settled()) { pose.snap(); invalidate(); }
    }

    // ================================================================= toque

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (clickListener == null || scale <= 0f) return super.onTouchEvent(e);
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) return true;
        if (a == MotionEvent.ACTION_UP) {
            float cx = (e.getX() - tx) / scale - MARGIN_X;
            float cy = (e.getY() - ty) / scale - marginY(layers);
            Opening o = hitTest(cx, cy);
            if (o != null) clickListener.onOpeningClick(o);
            performClick();
            return true;
        }
        return super.onTouchEvent(e);
    }

    @Override
    public boolean performClick() { return super.performClick(); }

    // ================================================================= desenho

    @Override
    protected void onDraw(Canvas c) {
        if (scale <= 0f) return;
        final boolean lightsOn = (layers & LAYER_LIGHTS) != 0;
        c.save();
        c.translate(tx, ty);
        c.scale(scale, scale);
        c.translate(MARGIN_X, marginY(layers));

        if ((layers & LAYER_SHADOW) != 0) c.drawRoundRect(shadowRect, 46f, 46f, shadowP);
        if ((layers & LAYER_SENSORS) != 0) drawSensors(c);
        if (lightsOn) drawBeams(c);

        for (int i = 0; i < 4; i++) {
            c.drawRoundRect(tire[i], 6f, 6f, tireP);
            c.drawRoundRect(rimStripe[i], 2.5f, 2.5f, rimP);
        }
        c.drawPath(bodyPath, bodyP);
        c.drawPath(bodyPath, strokeP);

        drawLid(c, Opening.HOOD);
        c.drawPath(windshieldPath, glassP);
        c.drawPath(windshieldPath, softStrokeP);
        c.drawPath(roofPath, roofP);
        c.drawPath(roofPath, softStrokeP);
        drawLid(c, Opening.TRUNK);
        for (int i = 0; i < 4; i++) drawDoor(c, OPS[i], i);
        drawLamps(c, lightsOn);
        c.restore();
    }

    private void drawLid(Canvas c, Opening o) {
        final boolean hood = o == Opening.HOOD;
        final Path lid = hood ? hoodPath : tailgatePath;
        final Paint fill = hood ? hoodP : roofP;
        final float p = pose.progress(o);
        final float hy = lidHingeY(o);
        if (p > 0.001f) {
            cavityP.setAlpha((int) (255 * Math.min(1f, p * 1.5f)));
            c.drawPath(lid, cavityP);
        }
        c.save();
        final float k = pose.lidScale(o);
        if (k != 1f) {
            c.translate(0f, hy);
            c.scale(1f, k);
            c.translate(0f, -hy);
        }
        c.drawPath(lid, fill);
        if (!hood) c.drawPath(rearGlassPath, glassP);
        c.drawPath(lid, softStrokeP);
        if (p > 0.001f) {
            amberFillP.setColor(Palette.withAlpha(pal.warn, (int) (150 * p)));
            c.drawPath(lid, amberFillP);
            amberStrokeP.setColor(Palette.withAlpha(pal.warn, (int) (255 * p)));
            c.drawPath(lid, amberStrokeP);
        }
        if (state.effective(o) == Status.UNKNOWN) {
            c.drawPath(lid, unknownP);
            // capô que a fonte declara não monitorado (UNAVAILABLE) não ganha "?": é ausência de sensor, não dúvida
            if (state.quality(o) != VehicleBodyState.Quality.UNAVAILABLE) {
                drawUnknownMark(c, VehicleGeometry.CX, hood ? VehicleGeometry.HOOD_HINGE_Y * 0.5f : (VehicleGeometry.TRUNK_HINGE_Y + VehicleGeometry.CAR_L) * 0.5f);
            }
        }
        c.restore();
    }

    /** "?" cinza no centro da abertura desconhecida (só nas camadas completas; o popup compacto segue só com o tracejado). */
    private void drawUnknownMark(Canvas c, float cx, float cy) {
        if ((layers & LAYER_LIGHTS) == 0) return;
        c.drawText("?", cx, cy + unknownMarkP.getTextSize() * 0.35f, unknownMarkP);
    }

    private void drawDoor(Canvas c, Opening o, int i) {
        final float p = pose.progress(o);
        final float hx = hingeX(o), hy = hingeY(o);
        if (p > 0.001f) {
            // vão da porta: cabine escura, aparece conforme a porta gira
            tmp.set(doorX0(o), doorY0(o), doorX1(o), doorY1(o));
            cavityP.setAlpha((int) (255 * Math.min(1f, p * 1.5f)));
            c.drawRoundRect(tmp, 5f, 5f, cavityP);
        }
        c.save();
        final float ang = pose.angleDeg(o);
        if (ang != 0f) c.rotate(ang, hx, hy);
        c.drawPath(doorPath[i], doorP);
        c.drawPath(doorGlass[i], glassP);
        c.drawPath(doorPath[i], softStrokeP);
        if (hasMirror(o)) {
            c.drawPath(mirrorPath[i], doorP);
            c.drawPath(mirrorPath[i], strokeP);
        }
        if (p > 0.001f) {
            amberFillP.setColor(Palette.withAlpha(pal.warn, (int) (150 * p)));
            c.drawPath(doorPath[i], amberFillP);
            amberStrokeP.setColor(Palette.withAlpha(pal.warn, (int) (255 * p)));
            c.drawPath(doorPath[i], amberStrokeP);
        }
        if (state.effective(o) == Status.UNKNOWN) {
            c.drawPath(doorPath[i], unknownP);
            drawUnknownMark(c, (doorX0(o) + doorX1(o)) * 0.5f, (doorY0(o) + doorY1(o)) * 0.5f);
        }
        c.restore();
    }

    private void drawLamps(Canvas c, boolean glow) {
        final OnOff head = state.light(Light.HEADLIGHTS);
        for (int s = 0; s < 2; s++) {
            lampP.setColor(lampColor(head, 0xFFFFF3C4, 0xFFB9C4D2));
            c.drawPath(headPath[s], lampP);
            c.drawPath(headPath[s], softStrokeP);
        }
        drawTurn(c, frontTurn, state.light(Light.TURN_LEFT), state.light(Light.TURN_RIGHT), glow);

        for (int s = 0; s < 2; s++) {
            lampP.setColor(0xFF4A1416);
            c.drawRoundRect(tailCluster[s], 3f, 3f, lampP);
            lampP.setColor(lampColor(state.light(Light.BRAKE), 0xFFFF3B30, 0xFF8E2A2C));
            c.drawRoundRect(brake[s], 2f, 2f, lampP);
            lampP.setColor(lampColor(state.light(Light.REVERSE), 0xFFFFFFFF, 0xFF9AA3AF));
            c.drawRoundRect(reverse[s], 2f, 2f, lampP);
            c.drawRoundRect(tailCluster[s], 3f, 3f, softStrokeP);
        }
        drawTurn(c, rearTurn, state.light(Light.TURN_LEFT), state.light(Light.TURN_RIGHT), glow);
    }

    private void drawTurn(Canvas c, RectF[] r, OnOff left, OnOff right, boolean glow) {
        for (int s = 0; s < 2; s++) {
            OnOff v = s == 0 ? left : right;
            lampP.setColor(lampColor(v, pal.warn, Palette.withAlpha(pal.warn, 0x55)));
            c.drawRoundRect(r[s], 2f, 2f, lampP);
            if (glow && v == OnOff.ON) c.drawRoundRect(r[s], 2f, 2f, haloP);
        }
    }

    /** ON = cor acesa; OFF = cor apagada; UNKNOWN = apagada esmaecida (nunca igual a OFF confirmado). */
    private static int lampColor(OnOff v, int on, int off) {
        if (v == OnOff.ON) return on;
        if (v == OnOff.OFF) return off;
        return Palette.withAlpha(off, 0x66);
    }

    private void drawBeams(Canvas c) {
        if (state.light(Light.HEADLIGHTS) == OnOff.ON) {
            c.drawPath(beamPath[0], beamP);
            c.drawPath(beamPath[1], beamP);
        }
        if (state.light(Light.REVERSE) == OnOff.ON) {
            c.drawPath(reverseBeam[0], reverseBeamP);
            c.drawPath(reverseBeam[1], reverseBeamP);
        }
        if (state.light(Light.BRAKE) == OnOff.ON) c.drawRoundRect(brakeGlow, 8f, 8f, brakeGlowP);
    }

    private void drawSensors(Canvas c) {
        for (int i = 0; i < SECTORS.length; i++) {
            final Sector s = SECTORS[i];
            final Level lv = state.sensor(s);
            final RectF[] rr = ring[s.isFront() ? 0 : 1];
            final float start = sectorStartDeg(s);
            final int lit = litRings(lv);
            final int col = levelColor(pal, lv);
            for (int r = 0; r < rr.length; r++) {
                if (lv == Level.UNKNOWN) {
                    c.drawArc(rr[r], start, SECTOR_SWEEP, false, ringDashP);
                } else if (r < lit) {
                    ringP.setColor(col);
                    c.drawArc(rr[r], start, SECTOR_SWEEP, false, ringP);
                } else {
                    ringP.setColor(Palette.withAlpha(pal.line, 0x55));
                    c.drawArc(rr[r], start, SECTOR_SWEEP, false, ringP);
                }
            }
        }
    }

    /** Cor única por nível, no desenho e nas etiquetas do Estacionamento: longe verde, médio âmbar, perto e crítico vermelho. Sem obstáculo é neutro. */
    public static int levelColor(Palette pal, Level l) {
        switch (l) {
            case FAR: return pal.ok;
            case MID: return pal.warn;
            case NEAR:
            case CRITICAL: return pal.bad;
            default: return Palette.withAlpha(pal.line, 0x55);
        }
    }

    // ================================================================= construção (uma vez / ao trocar tema)

    private void buildGeometry() {
        profilePath(bodyPath, BODY_PROFILE);
        profilePath(hoodPath, HOOD_PROFILE);
        profilePath(windshieldPath, WINDSHIELD_PROFILE);
        profilePath(roofPath, ROOF_PROFILE);
        profilePath(rearGlassPath, REAR_GLASS_PROFILE);
        profilePath(tailgatePath, TAILGATE_PROFILE);

        for (int i = 0; i < OPS.length; i++) {
            Opening o = OPS[i];
            if (!o.isDoor()) continue;
            doorPath[i] = new Path();
            doorGlass[i] = new Path();
            tmp.set(doorX0(o), doorY0(o), doorX1(o), doorY1(o));
            doorPath[i].addRoundRect(tmp, 6f, 6f, Path.Direction.CW);
            float gx0 = o.isLeft() ? doorX0(o) + 14f : doorX0(o) + 2f;
            float gx1 = o.isLeft() ? doorX1(o) - 2f : doorX1(o) - 14f;
            tmp.set(gx0, doorY0(o) + 9f, gx1, doorY1(o) - 7f);
            doorGlass[i].addRoundRect(tmp, 5f, 5f, Path.Direction.CW);
            if (hasMirror(o)) {
                mirrorPath[i] = new Path();
                tmp.set(mirrorX0(o), mirrorY0(o), mirrorX1(o), mirrorY1(o));
                mirrorPath[i].addRoundRect(tmp, 4f, 4f, Path.Direction.CW);
            }
        }

        // rodas: 0 = FE, 1 = FD, 2 = TE, 3 = TD
        for (int i = 0; i < 4; i++) {
            boolean left = (i & 1) == 0;
            float cy = i < 2 ? FRONT_AXLE_Y : REAR_AXLE_Y;
            float x0 = left ? TIRE_OUTER_X : CAR_W - TIRE_OUTER_X - TIRE_W;
            tire[i] = new RectF(x0, cy - TIRE_LEN / 2f, x0 + TIRE_W, cy + TIRE_LEN / 2f);
            float rx0 = left ? x0 : x0 + TIRE_W - RIM_W;
            rimStripe[i] = new RectF(rx0, cy - TIRE_LEN / 2f + 9f, rx0 + RIM_W, cy + TIRE_LEN / 2f - 9f);
        }
        shadowRect.set(6f, 10f, CAR_W - 6f, CAR_L + 12f);

        for (int s = 0; s < 2; s++) {
            boolean right = s == 1;
            headPath[s] = polyHw(HEADLIGHT_POLY, right);
            frontTurn[s] = rectHw(FRONT_TURN_RECT, right);
            tailCluster[s] = rectHw(TAIL_CLUSTER_RECT, right);
            rearTurn[s] = rectHw(REAR_TURN_RECT, right);
            brake[s] = rectHw(BRAKE_RECT, right);
            reverse[s] = rectHw(REVERSE_RECT, right);
            float sgn = right ? 1f : -1f;
            beamPath[s] = new Path();
            beamPath[s].moveTo(CX + sgn * 54f, 28f);
            beamPath[s].lineTo(CX + sgn * 86f, 40f);
            beamPath[s].lineTo(CX + sgn * 104f, -BEAM_LEN);
            beamPath[s].lineTo(CX + sgn * 44f, -BEAM_LEN);
            beamPath[s].close();
            reverseBeam[s] = new Path();
            reverseBeam[s].moveTo(CX + sgn * 48f, 396f);
            reverseBeam[s].lineTo(CX + sgn * 58f, 396f);
            reverseBeam[s].lineTo(CX + sgn * 66f, 396f + REVERSE_GLOW_LEN + 20f);
            reverseBeam[s].lineTo(CX + sgn * 42f, 396f + REVERSE_GLOW_LEN + 20f);
            reverseBeam[s].close();
        }
        brakeGlow.set(CX - 40f, 398f, CX + 40f, 398f + 18f);
        for (int k = 0; k < RING_RADII.length; k++) {
            float r = RING_RADII[k];
            ring[0][k] = new RectF(CX - r, FRONT_ARC_CY - r, CX + r, FRONT_ARC_CY + r);
            ring[1][k] = new RectF(CX - r, REAR_ARC_CY - r, CX + r, REAR_ARC_CY + r);
        }
    }

    private void buildPaints() {
        final int body = pal.carBody, glass = pal.carGlass;
        final int edge = mix(body, 0xFF5C6676, pal.dark ? 0.30f : 0.18f);
        final int sheen = mix(body, 0xFFFFFFFF, 0.55f);
        final int line = pal.dark ? 0xFF6B7585 : 0xFF8C95A3;

        shadowP.setStyle(Paint.Style.FILL);
        shadowP.setColor(pal.carShadow);

        tireP.setColor(0xFF15181D);
        rimP.setColor(pal.dark ? 0xFFAEB7C4 : 0xFFC4CBD6);

        Shader horiz = new LinearGradient(0f, 0f, CAR_W, 0f, new int[]{edge, body, sheen, body, edge},
                new float[]{0f, 0.28f, 0.5f, 0.72f, 1f}, Shader.TileMode.CLAMP);
        bodyP.setShader(horiz);
        doorP.setShader(horiz);
        Shader hood = new LinearGradient(0f, 26f, 0f, HOOD_HINGE_Y, new int[]{mix(body, 0xFF5C6676, 0.08f), sheen, body},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
        hoodP.setShader(hood);
        Shader roof = new LinearGradient(CX - 58f, 0f, CX + 58f, 0f, new int[]{mix(body, 0xFF5C6676, 0.10f), sheen, mix(body, 0xFF5C6676, 0.10f)},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        roofP.setShader(roof);
        glassP.setShader(new LinearGradient(0f, 126f, 0f, 340f, mix(glass, 0xFFFFFFFF, 0.22f), glass, Shader.TileMode.CLAMP));
        cavityP.setColor(mix(glass, 0xFF000000, 0.55f));

        strokeP.setStyle(Paint.Style.STROKE);
        strokeP.setStrokeWidth(1.4f);
        strokeP.setColor(line);
        softStrokeP.setStyle(Paint.Style.STROKE);
        softStrokeP.setStrokeWidth(0.9f);
        softStrokeP.setColor(Palette.withAlpha(line, 0xB0));

        amberFillP.setStyle(Paint.Style.FILL);
        amberStrokeP.setStyle(Paint.Style.STROKE);
        amberStrokeP.setStrokeWidth(2.4f);

        unknownP.setStyle(Paint.Style.STROKE);
        unknownP.setStrokeWidth(1.6f);
        unknownP.setColor(pal.textDim);
        unknownP.setPathEffect(new DashPathEffect(new float[]{5f, 4f}, 0f));
        unknownMarkP.setStyle(Paint.Style.FILL);
        unknownMarkP.setTextAlign(Paint.Align.CENTER);
        unknownMarkP.setTextSize(30f);
        unknownMarkP.setFakeBoldText(true);
        unknownMarkP.setColor(Palette.withAlpha(pal.textDim, 0xCC));

        lampP.setStyle(Paint.Style.FILL);
        haloP.setStyle(Paint.Style.STROKE);
        haloP.setStrokeWidth(3f);
        haloP.setColor(Palette.withAlpha(pal.warn, 0x90));

        beamP.setStyle(Paint.Style.FILL);
        beamP.setShader(new LinearGradient(0f, 30f, 0f, -BEAM_LEN, 0x88FFF3C4, 0x00FFF3C4, Shader.TileMode.CLAMP));
        reverseBeamP.setStyle(Paint.Style.FILL);
        reverseBeamP.setShader(new LinearGradient(0f, 396f, 0f, 396f + REVERSE_GLOW_LEN + 20f, 0x88FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        brakeGlowP.setStyle(Paint.Style.FILL);
        brakeGlowP.setShader(new LinearGradient(0f, 398f, 0f, 416f, Palette.withAlpha(pal.bad, 0x99), Palette.withAlpha(pal.bad, 0x00), Shader.TileMode.CLAMP));

        ringP.setStyle(Paint.Style.STROKE);
        ringP.setStrokeWidth(8f);
        ringP.setStrokeCap(Paint.Cap.BUTT);
        ringDashP.setStyle(Paint.Style.STROKE);
        ringDashP.setStrokeWidth(2f);
        ringDashP.setColor(Palette.withAlpha(pal.textDim, 0x90));
        ringDashP.setPathEffect(new DashPathEffect(new float[]{4f, 4f}, 0f));
    }

    // ----------------------------------------------------------------- utilitários de construção

    /** Perfil simétrico {y, meia-largura}: curvas suaves nas laterais, retas no topo e na base. */
    private static void profilePath(Path p, float[] prof) {
        final int n = prof.length / 2;
        final float[] x = new float[n], y = new float[n];
        for (int i = 0; i < n; i++) { x[i] = CX + prof[2 * i + 1]; y[i] = prof[2 * i]; }
        p.reset();
        curve(p, x, y, n, true);
        for (int i = 0; i < n; i++) { x[i] = CX - prof[2 * (n - 1 - i) + 1]; y[i] = prof[2 * (n - 1 - i)]; }
        curve(p, x, y, n, false);
        p.close();
    }

    private static void curve(Path p, float[] x, float[] y, int n, boolean first) {
        if (first) p.moveTo(x[0], y[0]); else p.lineTo(x[0], y[0]);
        for (int i = 0; i < n - 1; i++) {
            int a = i > 0 ? i - 1 : i;
            int d = i + 2 < n ? i + 2 : i + 1;
            p.cubicTo(x[i] + (x[i + 1] - x[a]) / 6f, y[i] + (y[i + 1] - y[a]) / 6f,
                    x[i + 1] - (x[d] - x[i]) / 6f, y[i + 1] - (y[d] - y[i]) / 6f, x[i + 1], y[i + 1]);
        }
    }

    private static Path polyHw(float[] pts, boolean right) {
        Path p = new Path();
        float sgn = right ? 1f : -1f;
        for (int i = 0; i < pts.length; i += 2) {
            float xx = CX + sgn * pts[i], yy = pts[i + 1];
            if (i == 0) p.moveTo(xx, yy); else p.lineTo(xx, yy);
        }
        p.close();
        return p;
    }

    private static RectF rectHw(float[] r, boolean right) {
        return right ? new RectF(CX + r[0], r[1], CX + r[2], r[3]) : new RectF(CX - r[2], r[1], CX - r[0], r[3]);
    }

    private static int mix(int a, int b, float t) {
        int ar = a >> 16 & 0xFF, ag = a >> 8 & 0xFF, ab = a & 0xFF;
        int br = b >> 16 & 0xFF, bg = b >> 8 & 0xFF, bb = b & 0xFF;
        return 0xFF000000 | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
    }
}
