package br.os308.shell.widget;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.provider.Settings;
import android.view.View;

import br.os308.shell.core.Palette;

/**
 * Folha do selo ECO (Home Cockpit V2): glifo desenhado em Canvas/Path numa grade normalizada de 24 unidades (sem bitmap; o traço escala com a
 * folha). O ESTADO sai pela GEOMETRIA, não só pela cor: cheia = ECO+, meia folha = NORMAL, contorno com "!" = ALTO CONSUMO, contorno tracejado =
 * SEM REFERÊNCIA, preenchimento suave com contorno liso = AGUARDANDO. Nervura discreta (curva + um ramo). Sem sombra e sem blur.
 *
 * <p>Animação só na TRANSIÇÃO de estado ({@link #ANIM_MS}: alpha + escala + cor); com o mesmo estado nada anima nem invalida (nenhum redesenho a
 * 1 Hz). Desligada se a escala de animações do sistema ({@code ANIMATOR_DURATION_SCALE}) for 0. Paint/Path/animador alocados uma vez; onDraw não
 * aloca.
 */
public final class EcoLeafView extends View {
    /** FULL = ECO+, HALF = NORMAL, ALERT = ALTO CONSUMO, NEUTRAL = SEM REFERÊNCIA, WAITING = AGUARDANDO (viagem/distância). */
    public enum Mode { FULL, HALF, ALERT, NEUTRAL, WAITING }

    /** Duração da transição de estado (faixa 250-350 ms). */
    public static final long ANIM_MS = 300L;
    private static final int SOFT_ALPHA = 70, DISC_ALPHA = 0x2B;
    private static final float START_SCALE = 0.86f, START_ALPHA = 0.35f;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint soft = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cut = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);   // disco translúcido na cor do estado atrás da folha
    private final int veinBase;
    private final Path leaf = new Path();
    private final Path vein = new Path();
    private final Path branch = new Path();
    private final DashPathEffect dash = new DashPathEffect(new float[] {2.2f, 1.6f}, 0f);
    private final ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
    private Mode mode = Mode.NEUTRAL;
    private int color, fromColor;
    /** 1 = repouso; durante a transição vai de 0 a 1 (escala e alpha derivam dele). */
    private float t = 1f;
    private boolean everSet;

    /** @param veinColor cor do fundo sob a folha (o veio da folha cheia é "recortado" com ela). */
    public EcoLeafView(Context c, int color, int veinColor) {
        super(c);
        this.color = color;
        this.fromColor = color;
        this.veinBase = veinColor;
        fill.setStyle(Paint.Style.FILL);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeWidth(2.0f);   // unidades de 24: o traço é proporcional à folha (a folha ocupa 64% do disco)
        soft.setStyle(Paint.Style.FILL);
        cut.setStyle(Paint.Style.STROKE);
        cut.setStrokeCap(Paint.Cap.ROUND);
        cut.setStrokeWidth(1.4f);
        disc.setStyle(Paint.Style.FILL);
        applyColor(color);
        // folha: ponta no canto superior direito, base no inferior esquerdo; duas curvas cúbicas suaves e fechamento
        leaf.moveTo(4f, 21f);
        leaf.cubicTo(2.5f, 10f, 9f, 3f, 21f, 3f);
        leaf.cubicTo(21f, 14.5f, 14f, 21f, 4f, 21f);
        leaf.close();
        // nervura central levemente curva + um ramo curto (discretos)
        vein.moveTo(4f, 21f);
        vein.quadTo(9f, 15.5f, 15f, 10f);
        branch.moveTo(9.6f, 15.1f);
        branch.quadTo(10.4f, 12.6f, 12.4f, 11.4f);
        anim.setDuration(ANIM_MS);
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                t = (Float) a.getAnimatedValue();
                applyColor(blend(fromColor, color, t));
                invalidate();
            }
        });
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) {
                t = 1f;
                applyColor(color);
                invalidate();
            }
        });
        setContentDescription(describe(mode));
        // o texto/painel ao lado já descreve o estado: a folha não é um segundo foco do TalkBack (a descrição fica para ferramentas/testes)
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /**
     * Muda a folha; sem mudança real não invalida. Com mudança de estado/cor e animações do sistema ligadas, anima {@link #ANIM_MS} ms
     * (alpha + escala + cor); com animações desligadas ou ainda sem layout, troca direto.
     */
    public void set(Mode m, int newColor) {
        if (everSet && m == mode && newColor == color) return;
        boolean animate = everSet && isLaidOut() && animationsEnabled();
        everSet = true;
        int shown = currentColor();   // antes do cancel (o fim do animador zera t)
        anim.cancel();
        fromColor = animate ? shown : newColor;
        mode = m;
        color = newColor;
        setContentDescription(describe(m));
        if (animate) {
            t = 0f;
            applyColor(fromColor);
            anim.start();
        } else {
            t = 1f;
            applyColor(newColor);
            invalidate();
        }
    }

    public Mode mode() { return mode; }

    /** Animações do sistema ligadas? ({@code ANIMATOR_DURATION_SCALE} = 0 as desliga; leitura barata, só na transição). */
    private boolean animationsEnabled() {
        try {
            return Settings.Global.getFloat(getContext().getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private int currentColor() { return blend(fromColor, color, t); }

    private static int blend(int a, int b, float f) {
        if (f >= 1f) return b;
        if (f <= 0f) return a;
        int ar = (a >>> 24), rr = (a >> 16) & 0xFF, gr = (a >> 8) & 0xFF, br = a & 0xFF;
        int ab = (b >>> 24), rb = (b >> 16) & 0xFF, gb = (b >> 8) & 0xFF, bb = b & 0xFF;
        return ((int) (ar + (ab - ar) * f) << 24) | ((int) (rr + (rb - rr) * f) << 16) | ((int) (gr + (gb - gr) * f) << 8) | (int) (br + (bb - br) * f);
    }

    private void applyColor(int c) {
        fill.setColor(c);
        stroke.setColor(c);
        soft.setColor(c);
        soft.setAlpha(SOFT_ALPHA);
        disc.setColor(Palette.withAlpha(c, DISC_ALPHA));
        cut.setColor(Palette.over(Palette.withAlpha(c, DISC_ALPHA), veinBase));   // o veio "recortado" acompanha o disco do estado
    }

    static String describe(Mode m) {
        switch (m) {
            case FULL: return "Folha ECO cheia: consumo melhor que a referência";
            case HALF: return "Meia folha: consumo na referência";
            case ALERT: return "Folha com alerta: consumo acima da referência";
            case WAITING: return "Folha suave: aguardando dados da viagem";
            default: return "Folha tracejada: sem referência semanal";
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        anim.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float u = Math.min(w, h) / 24f;
        float k = t >= 1f ? 1f : START_SCALE + (1f - START_SCALE) * t;
        int layerAlpha = t >= 1f ? 255 : (int) (255 * (START_ALPHA + (1f - START_ALPHA) * t));
        int save = layerAlpha >= 255 ? -1 : c.saveLayerAlpha(0f, 0f, w, h, layerAlpha, Canvas.ALL_SAVE_FLAG);
        c.drawCircle(w / 2f, h / 2f, 12f * u, disc);
        c.save();
        c.translate(w / 2f, h / 2f);   // folha a 64% dentro do disco (o disco ocupa a caixa toda)
        c.scale(u * 0.64f * k, u * 0.64f * k);
        c.translate(-12f, -12f);
        switch (mode) {
            case FULL:
                c.drawPath(leaf, fill);
                c.drawPath(vein, cut);
                c.drawPath(branch, cut);
                break;
            case HALF:
                stroke.setPathEffect(null);
                c.drawPath(leaf, stroke);
                c.save();
                c.clipRect(0f, 0f, 12f, 24f);
                c.drawPath(leaf, fill);
                c.restore();
                c.drawPath(vein, stroke);
                break;
            case ALERT:
                stroke.setPathEffect(null);
                c.drawPath(leaf, stroke);
                c.drawLine(12.5f, 7.5f, 12.5f, 13f, stroke);
                c.drawPoint(12.5f, 16f, stroke);
                break;
            case WAITING:
                c.drawPath(leaf, soft);   // aguardando: preenchimento suave + contorno liso + nervura leve
                stroke.setPathEffect(null);
                c.drawPath(leaf, stroke);
                c.drawPath(vein, cut);
                break;
            default:
                c.drawPath(leaf, soft);   // sem referência: preenchimento suave + contorno tracejado
                stroke.setPathEffect(dash);
                c.drawPath(leaf, stroke);
                stroke.setPathEffect(null);
                break;
        }
        c.restore();
        if (save >= 0) c.restoreToCount(save);
    }
}
