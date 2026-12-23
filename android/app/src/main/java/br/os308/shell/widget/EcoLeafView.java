package br.os308.shell.widget;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;

import br.os308.shell.core.Motion;
import br.os308.shell.core.Palette;

/**
 * Folha do selo ECO (Cockpit V3): contorno vetorial orgânico e simétrico em Canvas/Path (sem bitmap), com nervura central e ramos discretos.
 * A geometria é pura ({@link EcoLeafGeometry}): UMA escala pela MENOR dimensão, folha centralizada, nunca esticada pela proporção do card.
 *
 * <p>O ESTADO sai pela FORMA, não só pela cor: cheia = MELHOR, meia folha = NA MÉDIA, contorno com preenchimento suave âmbar = PIOR (sem
 * "!" nem alarme), só contorno = SEM REFERÊNCIA (tracejado) / AGUARDANDO (liso).
 *
 * <p>Movimento (vc49, curvas em {@link EcoLeafMotion}): na troca de estado a folha CRESCE (contorno traçado, preenchimento subindo do cabo
 * à ponta, nervuras por último); valor novo com o mesmo estado = pulso curto; a cada {@link EcoLeafMotion#BREEZE_EVERY_MS} passa uma brisa
 * (balanço amortecido + brilho). Entre brisas nada invalida. Tudo para fora da tela, com {@link Motion#light()} ou com
 * {@code ANIMATOR_DURATION_SCALE} = 0 (troca direta). Paths, shaders e dash são montados em {@link #onSizeChanged} e na troca de cor;
 * {@link #onDraw} não aloca.
 */
public final class EcoLeafView extends View {
    /** FULL = melhor, HALF = na média, ALERT = pior, NEUTRAL = sem referência (tracejado), WAITING = aguardando viagem/distância. */
    public enum Mode { FULL, HALF, ALERT, NEUTRAL, WAITING }

    /** Duração do pulso de valor (mesmo estado, valor apresentado mudou). */
    public static final long PULSE_MS = 260L;
    private static final int DISC_ALPHA = 0x2B, HALO_ALPHA = 0x4D, RING_ALPHA = 0x59;
    private static final float HALF_FILL_ALPHA = 0.55f;
    /** Contorno ainda não traçado durante o crescimento. */
    private static final float GHOST_ALPHA = 0.28f;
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
    private final Path traced = new Path();
    private final PathMeasure measure = new PathMeasure();
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ghost = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Volume: luz na ponta, sombra no cabo (branco/preto translúcidos sobre a cor do estado). */
    private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gloss = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix glossMove = new Matrix();
    private LinearGradient glossShader;
    private float scale, pivotX, pivotY, leafLen;
    private DashPathEffect dash;
    private final ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
    private Mode mode = Mode.NEUTRAL;
    private EcoLeafGeometry.Style style = EcoLeafGeometry.style(EcoPanelPresenter.Shape.NEUTRAL);
    private int color, fromColor, valueKey;
    /** Níveis mostrados (0..1) e de partida/destino da transição. */
    private float curFull, curHalf, curSoft, fromFull, fromHalf, fromSoft;
    /** 1 = repouso; na transição vai de 0 a 1 (escala, alpha e níveis derivam dele). */
    private float t = 1f;
    private float startScale = 1f, startAlpha = 1f;
    private float cx, cy, radius;
    private boolean everSet, pendingGrow, growing, shown;
    /** Brisa: 0 = parada; em curso vai de 0 a 1. */
    private float breeze;
    private long lastBreezeFrame;
    private final ValueAnimator wind = ValueAnimator.ofFloat(0f, 1f);
    private final Runnable nextBreeze = new Runnable() {
        @Override public void run() {
            if (!shown) return;
            if (anim.isRunning()) {   // crescendo ou em pulso: tenta logo depois, em vez de perder a vez
                postDelayed(this, EcoLeafMotion.BREEZE_RETRY_MS);
                return;
            }
            if (!Motion.light() && animationsEnabled()) wind.start();
            postDelayed(this, EcoLeafMotion.BREEZE_EVERY_MS);
        }
    };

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
        ghost.setStyle(Paint.Style.STROKE);
        ghost.setStrokeJoin(Paint.Join.ROUND);
        ring.setStyle(Paint.Style.STROKE);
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
                growing = false;
                t = 1f;
                applyFrame();
                invalidate();
            }
        });
        wind.setDuration(EcoLeafMotion.BREEZE_MS);
        wind.setInterpolator(new LinearInterpolator());
        wind.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                breeze = (Float) a.getAnimatedValue();
                long now = SystemClock.uptimeMillis();
                if (now - lastBreezeFrame < EcoLeafMotion.BREEZE_FRAME_MS) return;
                lastBreezeFrame = now;
                invalidate();
            }
        });
        wind.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                breeze = 0f;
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
     * <p>Estado/cor mudou: a folha cresce em {@link EcoLeafMotion#GROW_MS} ms. Nada mudou: não invalida. Sem layout, com
     * {@link Motion#light()} ou animações do sistema desligadas: troca direta.
     */
    public void set(Mode m, int newColor, int newKey) {
        boolean stateChange = !everSet || m != mode || newColor != color;
        boolean valueChange = newKey != valueKey;
        if (!stateChange && !valueChange) return;
        boolean allowed = !Motion.light() && animationsEnabled();
        boolean animate = allowed && shown && isLaidOut();
        if (stateChange && allowed && !animate) pendingGrow = true;   // ainda sem tamanho ou fora da tela: cresce ao aparecer
        everSet = true;
        valueKey = newKey;
        if (!stateChange) {
            if (animate) {
                anim.cancel();   // se havia transição em curso, assenta no estado final antes do pulso
                applyStyleLevels();
                fromColor = color;
                startTransition(PULSE_MS, PULSE_SCALE, PULSE_ALPHA, false);
            }
            return;
        }
        // estado mostrado agora (antes do cancel: o fim do animador assenta t=1 no estado antigo)
        float at = t;
        fromFull = curFull;
        fromHalf = curHalf;
        fromSoft = curSoft;
        int shownColor = blend(fromColor, color, at);
        anim.cancel();
        mode = m;
        color = newColor;
        style = EcoLeafGeometry.style(EcoPanelPresenter.Shape.valueOf(m.name()));
        setContentDescription(describe(m));
        configureDash();
        buildHalo();
        if (animate) {
            fromColor = shownColor;
            startGrow();
        } else {
            fromColor = newColor;
            t = 1f;
            applyStyleLevels();
            applyFrame();
            invalidate();
        }
    }

    private void startGrow() {
        wind.cancel();
        startTransition(EcoLeafMotion.GROW_MS, 1f, 1f, true);
    }

    private void startTransition(long ms, float sScale, float sAlpha, boolean grow) {
        anim.cancel();
        growing = grow;   // depois do cancel: o fim do animador anterior zera a marca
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
        if (t >= 1f || growing) {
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
        ring.setColor(scaleAlpha(Palette.withAlpha(c, RING_ALPHA), g));
        ghost.setColor(scaleAlpha(c, g * GHOST_ALPHA));
        shade.setAlpha((int) (255 * g * Math.max(curFull, Math.max(curHalf * HALF_FILL_ALPHA, curSoft))));
    }

    /** Halo na cor do estado: some antes da borda do disco. */
    private void buildHalo() {
        if (radius <= 0f) return;
        halo.setShader(new RadialGradient(cx, cy, radius, new int[] {Palette.withAlpha(color, HALO_ALPHA), Palette.withAlpha(color, HALO_ALPHA / 3),
                Palette.withAlpha(color, 0)}, new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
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
        if (radius <= 0f) return;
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
        ghost.setStrokeWidth(sw);
        ring.setStrokeWidth(Math.max(1f, radius * 0.03f));
        configureDash();
        measure.setPath(leaf, true);
        leafLen = measure.getLength();
        scale = s;
        pivotX = cx + EcoLeafGeometry.VEIN[0] * s;   // o balanço gira em torno do cabo
        pivotY = cy + EcoLeafGeometry.VEIN[1] * s;
        // eixo cabo (embaixo à esquerda) -> ponta (em cima à direita)
        shade.setShader(new LinearGradient(cx + s, cy - s, cx - s, cy + s, new int[] {0x59FFFFFF, 0x14FFFFFF, 0x40000000},
                new float[] {0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        float band = s * 0.45f;
        glossShader = new LinearGradient(cx - band, cy + band, cx + band, cy - band, new int[] {0x00FFFFFF, 0x66FFFFFF, 0x00FFFFFF}, null,
                Shader.TileMode.CLAMP);
        gloss.setShader(glossShader);
        buildHalo();
        applyFrame();
        growIfPending();
    }

    private void growIfPending() {
        if (!pendingGrow || !shown || radius <= 0f) return;
        pendingGrow = false;
        fromColor = color;
        applyStyleLevels();
        fromFull = fromHalf = fromSoft = 0f;   // nada do estado anterior estava à vista
        startGrow();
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

    /** Só há movimento com a folha de fato na tela (aba, janela e cartão visíveis). */
    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (visible == shown) return;
        shown = visible;
        removeCallbacks(nextBreeze);
        if (visible) {
            growIfPending();
            postDelayed(nextBreeze, EcoLeafMotion.BREEZE_FIRST_MS);
        } else {
            wind.cancel();
            anim.cancel();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        shown = false;
        removeCallbacks(nextBreeze);
        wind.cancel();
        anim.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (radius <= 0f) return;
        c.drawCircle(cx, cy, radius, disc);
        c.drawCircle(cx, cy, radius, halo);
        c.drawCircle(cx, cy, radius - ring.getStrokeWidth() / 2f, ring);
        c.save();
        if (growing) {
            drawGrowing(c);
        } else {
            float k = t >= 1f ? 1f : lerp(startScale, 1f, t);
            c.scale(k, k, cx, cy);
            if (breeze > 0f) c.rotate(EcoLeafMotion.sway(breeze), pivotX, pivotY);
            drawFill(c);
            if (breeze > 0f) drawGloss(c);
            c.drawPath(leaf, stroke);
            c.drawPath(veinPath, vein);
            c.drawPath(branches, vein);
        }
        c.restore();
    }

    private void drawFill(Canvas c) {
        if (curSoft > 0f) c.drawPath(leaf, soft);
        if (curHalf > 0f) { c.drawPath(half, fillHalf); c.drawPath(half, shade); }
        if (curFull > 0f) c.drawPath(leaf, fill);
        if (curFull > 0f || curSoft > 0f) c.drawPath(leaf, shade);
    }

    private void drawGloss(Canvas c) {
        float d = EcoLeafMotion.sheen(breeze) * scale * 1.5f;
        glossMove.setTranslate(d, -d);
        glossShader.setLocalMatrix(glossMove);
        c.drawPath(leaf, gloss);
    }

    private void drawGrowing(Canvas c) {
        float leave = EcoLeafMotion.leaving(t), old = Math.max(fromFull, Math.max(fromHalf * HALF_FILL_ALPHA, fromSoft));
        if (leave > 0f && old > 0f) {   // preenchimento do estado anterior saindo
            int keep = ghost.getColor();
            ghost.setStyle(Paint.Style.FILL);
            ghost.setColor(scaleAlpha(fromColor, old * leave));
            c.drawPath(fromHalf > 0f ? half : leaf, ghost);
            ghost.setStyle(Paint.Style.STROKE);
            ghost.setColor(keep);
        }
        c.drawPath(leaf, ghost);
        float rise = EcoLeafMotion.rise(t);
        if (rise > 0f) {
            float r = scale * 1.5f;
            c.save();
            c.rotate(EcoLeafGeometry.TILT_DEG, cx, cy);      // no quadro da folha o eixo é vertical: o corte sobe do cabo à ponta
            c.clipRect(cx - r, cy + r - 2f * r * rise, cx + r, cy + r);
            c.rotate(-EcoLeafGeometry.TILT_DEG, cx, cy);
            drawFill(c);
            c.restore();
        }
        traced.rewind();
        float end = leafLen * EcoLeafMotion.trace(t);
        if (end >= leafLen) c.drawPath(leaf, stroke);
        else if (end > 0f && measure.getSegment(0f, end, traced, true)) c.drawPath(traced, stroke);
        float v = EcoLeafMotion.veins(t);
        if (v > 0f) {
            int a = vein.getAlpha();
            vein.setAlpha((int) (a * v));
            c.drawPath(veinPath, vein);
            c.drawPath(branches, vein);
            vein.setAlpha(a);
        }
    }
}
