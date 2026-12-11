package br.os308.shell.widget;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.provider.Settings;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import br.os308.shell.core.Motion;
import br.os308.shell.core.Palette;

/**
 * Folha do selo ECO (Cockpit V3): contorno vetorial orgânico e simétrico em Canvas/Path (sem bitmap), com nervura central e ramos discretos.
 * A geometria é pura ({@link EcoLeafGeometry}): UMA escala pela MENOR dimensão, folha centralizada, nunca esticada pela proporção do card.
 *
 * <p>O ESTADO sai pela FORMA, não só pela cor: cheia = MELHOR, meia folha = NA MÉDIA, contorno com preenchimento suave âmbar = PIOR (sem
 * "!" nem alarme), só contorno = SEM REFERÊNCIA (tracejado) / AGUARDANDO (liso).
 *
 * <p>Animação ({@link #ANIM_MS} = 300 ms: alpha, escala, preenchimento, cor) só quando o ESTADO muda ou a chave do valor apresentado
 * ({@code Model.valueKey}, quantizada) muda (então um pulso curto). Nenhum loop: com o mesmo estado e a mesma chave nada anima nem invalida.
 * Desligada com {@link Motion#light()} ou {@code ANIMATOR_DURATION_SCALE} = 0 (troca direta). Paths, paints e dash são montados em
 * {@link #onSizeChanged}; {@link #onDraw} não aloca.
 */
public final class EcoLeafView extends View {
    /** FULL = melhor, HALF = na média, ALERT = pior, NEUTRAL = sem referência (tracejado), WAITING = aguardando viagem/distância. */
    public enum Mode { FULL, HALF, ALERT, NEUTRAL, WAITING }

    /** Duração da transição de estado (faixa 250-350 ms). */
    public static final long ANIM_MS = 300L;
    /** Duração do pulso de valor (mesmo estado, valor apresentado mudou). */
    public static final long PULSE_MS = 260L;
    private static final int DISC_ALPHA = 0x2B;
    private static final float HALF_FILL_ALPHA = 0.55f;
    private static final float STATE_SCALE = 0.86f, STATE_ALPHA = 0.35f;
    private static final float PULSE_SCALE = 0.93f, PULSE_ALPHA = 0.70f;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillHalf = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint soft = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint vein = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);   // disco translúcido na cor do estado atrás da folha
    private final int veinBase;
    private final Path leaf = new Path();
    private final Path half = new Path();
    private final Path veinPath = new Path();
    private final Path branches = new Path();
    private DashPathEffect dash;
    private final ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
    private Mode mode = Mode.NEUTRAL;
    private EcoLeafGeometry.Style style = EcoLeafGeometry.style(EcoPanelPresenter.Shape.NEUTRAL);
    private int color, fromColor, valueKey;
    /** Níveis mostrados (0..1) e de partida/destino da transição. */
    private float curFull, curHalf, curSoft, fromFull, fromHalf, fromSoft;
    /** 1 = repouso; na transição vai de 0 a 1 (escala, alpha e níveis derivam dele). */
    private float t = 1f;
    private float startScale = STATE_SCALE, startAlpha = STATE_ALPHA;
    private float cx, cy, radius;
    private boolean everSet;

    /** @param veinColor cor do fundo sob a folha (o veio da folha cheia é "recortado" com ela). */
    public EcoLeafView(Context c, int color, int veinColor) {
        super(c);
        this.color = color;
        this.fromColor = color;
        this.veinBase = veinColor;
        fill.setStyle(Paint.Style.FILL);
        fillHalf.setStyle(Paint.Style.FILL);
        soft.setStyle(Paint.Style.FILL);
        disc.setStyle(Paint.Style.FILL);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        vein.setStyle(Paint.Style.STROKE);
        vein.setStrokeCap(Paint.Cap.ROUND);
        vein.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeWidth(2f);
        vein.setStrokeWidth(1.6f);
        anim.setInterpolator(new DecelerateInterpolator(1.6f));
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                t = (Float) a.getAnimatedValue();
                applyFrame();
                invalidate();
            }
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                t = 1f;
                applyFrame();
                invalidate();
            }
        });
        applyStyleLevels();
        applyFrame();
        setContentDescription(describe(mode));
        // o texto/painel ao lado já descreve o estado: a folha não é um segundo foco do TalkBack (a descrição fica para ferramentas/testes)
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Muda a folha; mesma chave de valor da última chamada. Sem mudança real não invalida (veja {@link #set(Mode, int, int)}). */
    public void set(Mode m, int newColor) {
        set(m, newColor, valueKey);
    }

    /**
     * @param newKey chave quantizada do valor apresentado ({@code EcoPanelPresenter.Model.valueKey}); mudou com o mesmo estado = pulso curto
     * <p>Estado/cor mudou: anima {@link #ANIM_MS} ms (alpha + escala + preenchimento + cor). Nada mudou: não invalida. Sem layout, com
     * {@link Motion#light()} ou animações do sistema desligadas: troca direta.
     */
    public void set(Mode m, int newColor, int newKey) {
        boolean stateChange = !everSet || m != mode || newColor != color;
        boolean valueChange = newKey != valueKey;
        if (!stateChange && !valueChange) return;
        boolean animate = everSet && isLaidOut() && !Motion.light() && animationsEnabled();
        everSet = true;
        valueKey = newKey;
        if (!stateChange) {
            if (animate) {
                anim.cancel();   // se havia transição em curso, assenta no estado final antes do pulso
                applyStyleLevels();
                fromColor = color;
                startTransition(PULSE_MS, PULSE_SCALE, PULSE_ALPHA);
            }
            return;
        }
        // estado mostrado agora (antes do cancel: o fim do animador assenta t=1 no estado antigo)
        float shown = t;
        fromFull = curFull;
        fromHalf = curHalf;
        fromSoft = curSoft;
        int shownColor = blend(fromColor, color, shown);
        anim.cancel();
        mode = m;
        color = newColor;
        style = EcoLeafGeometry.style(EcoPanelPresenter.Shape.valueOf(m.name()));
        setContentDescription(describe(m));
        configureDash();
        if (animate) {
            fromColor = shownColor;
            startTransition(ANIM_MS, STATE_SCALE, STATE_ALPHA);
        } else {
            fromColor = newColor;
            t = 1f;
            applyStyleLevels();
            applyFrame();
            invalidate();
        }
    }

    private void startTransition(long ms, float sScale, float sAlpha) {
        anim.cancel();
        startScale = sScale;
        startAlpha = sAlpha;
        anim.setDuration(ms);
        t = 0f;
        applyFrame();
        anim.start();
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

    private void applyStyleLevels() {
        curFull = style.full;
        curHalf = style.half;
        curSoft = style.soft;
        fromFull = curFull;
        fromHalf = curHalf;
        fromSoft = curSoft;
    }

    private static float lerp(float a, float b, float f) { return a + (b - a) * f; }

    private static int blend(int a, int b, float f) {
        if (f >= 1f) return b;
        if (f <= 0f) return a;
        int ar = (a >>> 24), rr = (a >> 16) & 0xFF, gr = (a >> 8) & 0xFF, br = a & 0xFF;
        int ab = (b >>> 24), rb = (b >> 16) & 0xFF, gb = (b >> 8) & 0xFF, bb = b & 0xFF;
        return ((int) (ar + (ab - ar) * f) << 24) | ((int) (rr + (rb - rr) * f) << 16) | ((int) (gr + (gb - gr) * f) << 8) | (int) (br + (bb - br) * f);
    }

    /** Alpha do canal de cor multiplicado por f (0..1). */
    private static int scaleAlpha(int c, float f) {
        return ((int) ((c >>> 24) * Math.max(0f, Math.min(1f, f))) << 24) | (c & 0xFFFFFF);
    }

    /** Níveis, cor e alpha do quadro atual (derivados de t). Sem alocação: só inteiros/floats e setColor. */
    private void applyFrame() {
        float f = t >= 1f ? 1f : t;
        if (t >= 1f) {
            curFull = style.full;
            curHalf = style.half;
            curSoft = style.soft;
        } else {
            curFull = lerp(fromFull, style.full, f);
            curHalf = lerp(fromHalf, style.half, f);
            curSoft = lerp(fromSoft, style.soft, f);
        }
        float g = t >= 1f ? 1f : lerp(startAlpha, 1f, f);   // alpha global
        int c = blend(fromColor, color, t);
        int cut = Palette.over(Palette.withAlpha(c, DISC_ALPHA), veinBase);   // o veio "recortado" acompanha o disco do estado
        fill.setColor(scaleAlpha(c, g * curFull));
        fillHalf.setColor(scaleAlpha(c, g * curHalf * HALF_FILL_ALPHA));
        soft.setColor(scaleAlpha(c, g * curSoft));
        stroke.setColor(scaleAlpha(c, g));
        vein.setColor(scaleAlpha(blend(c, cut, Math.min(1f, curFull)), g));
        disc.setColor(scaleAlpha(Palette.withAlpha(c, DISC_ALPHA), g));
    }

    private void configureDash() {
        stroke.setPathEffect(style.dashed ? dash : null);
    }

    static String describe(Mode m) {
        switch (m) {
            case FULL: return "Folha ECO cheia: consumo melhor que a média da semana";
            case HALF: return "Meia folha: consumo na média da semana";
            case ALERT: return "Folha com preenchimento suave: consumo pior que a média da semana";
            case WAITING: return "Folha só com contorno: aguardando dados da viagem";
            default: return "Folha tracejada: formando a média semanal";
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        cx = w / 2f;
        cy = h / 2f;
        radius = Math.min(w, h) / 2f;
        float s = EcoLeafGeometry.scale(w, h);   // uniforme: menor dimensão
        build(leaf, EcoLeafGeometry.LEAF, EcoLeafGeometry.LEAF.length, true, s);
        build(half, EcoLeafGeometry.LEAF, EcoLeafGeometry.HALF_LEN, true, s);
        veinPath.reset();
        veinPath.moveTo(cx + EcoLeafGeometry.VEIN[0] * s, cy + EcoLeafGeometry.VEIN[1] * s);
        veinPath.lineTo(cx + EcoLeafGeometry.VEIN[2] * s, cy + EcoLeafGeometry.VEIN[3] * s);
        branches.reset();
        float[] b = EcoLeafGeometry.BRANCHES;
        for (int i = 0; i + 5 < b.length; i += 6) {
            branches.moveTo(cx + b[i] * s, cy + b[i + 1] * s);
            branches.quadTo(cx + b[i + 2] * s, cy + b[i + 3] * s, cx + b[i + 4] * s, cy + b[i + 5] * s);
        }
        float leafPx = 2f * s;
        float sw = Math.max(1.5f, leafPx * 0.06f);
        stroke.setStrokeWidth(sw);
        vein.setStrokeWidth(Math.max(1.2f, sw * 0.8f));
        dash = new DashPathEffect(new float[] {sw * 2.2f, sw * 1.7f}, 0f);   // só aqui: nunca em onDraw
        configureDash();
    }

    /** moveTo + cúbicas (6 floats cada) até {@code len}; fecha. Coordenadas unitárias -> pixels (cx,cy,s). */
    private void build(Path p, float[] pts, int len, boolean close, float s) {
        p.reset();
        p.moveTo(cx + pts[0] * s, cy + pts[1] * s);
        for (int i = 2; i + 5 < len; i += 6) {
            p.cubicTo(cx + pts[i] * s, cy + pts[i + 1] * s, cx + pts[i + 2] * s, cy + pts[i + 3] * s, cx + pts[i + 4] * s, cy + pts[i + 5] * s);
        }
        if (close) p.close();
    }

    @Override
    protected void onDetachedFromWindow() {
        anim.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        float k = t >= 1f ? 1f : lerp(startScale, 1f, t);
        c.drawCircle(cx, cy, radius, disc);
        c.save();
        c.scale(k, k, cx, cy);
        if (curSoft > 0f) c.drawPath(leaf, soft);
        if (curHalf > 0f) c.drawPath(half, fillHalf);
        if (curFull > 0f) c.drawPath(leaf, fill);
        c.drawPath(leaf, stroke);
        c.drawPath(veinPath, vein);
        c.drawPath(branches, vein);
        c.restore();
    }
}
