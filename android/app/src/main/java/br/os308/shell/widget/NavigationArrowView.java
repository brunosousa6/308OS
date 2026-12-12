package br.os308.shell.widget;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import br.os308.shell.core.Motion;
import br.os308.shell.core.Palette;
import br.os308.shell.navigation.NavigationSnapshot.Maneuver;
import br.os308.shell.navigation.NavigationUiPolicy;

/**
 * Seta de próxima manobra (vetorial, sem bitmap). Geometria em {@link ManeuverGlyphs}; aqui só Canvas/Path pré-alocados: os caminhos são
 * montados em onSizeChanged (escala uniforme, nada distorce) e onDraw não aloca. Transição de 280 ms (fade + leve escala) SÓ quando a
 * manobra (eventKey) muda; sem loop. Modo leve, fora de tela ou detach: cancela e assenta no estado final. Manobra desconhecida = ponto
 * neutro (nunca uma direção). Rotatória: anel sem ponta, com o número da saída só se conhecido.
 */
public final class NavigationArrowView extends View {
    private static final int ANIM_MS = 280;
    private static final int N = Maneuver.values().length;

    private final Path[] body = new Path[N], ghost = new Path[N];
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG),
            glow = new Paint(Paint.ANTI_ALIAS_FLAG), ghostPaint = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG),
            digit = new Paint(Paint.ANTI_ALIAS_FLAG), ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int cFill, cLine, cGlow, cGhost, cDot;
    private final float outlinePx, glowPx;
    private final ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
    private float u, ox, oy;          // px por unidade da grade e origem
    private float frac = 1f;          // 0..1 da transição (1 = assentado)
    private Maneuver cur = Maneuver.UNKNOWN, prev;
    private int curExit, prevExit;
    private String curDigit = "", prevDigit = "";
    private String key = "";
    private boolean has;              // há algo a desenhar

    public NavigationArrowView(Context c, Palette p) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        outlinePx = 3.5f * d;
        glowPx = 9f * d;
        cFill = p.text;
        cLine = p.accent;
        cGlow = Palette.withAlpha(p.glow, 0x46);
        cGhost = Palette.withAlpha(p.text, 0x4A);
        cDot = p.textDim;
        for (int i = 0; i < N; i++) { body[i] = new Path(); ghost[i] = new Path(); }
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeJoin(Paint.Join.ROUND);
        glow.setStyle(Paint.Style.STROKE);
        glow.setStrokeJoin(Paint.Join.ROUND);
        ringPaint.setStyle(Paint.Style.STROKE);
        digit.setTextAlign(Paint.Align.CENTER);
        digit.setFakeBoldText(true);
        anim.setDuration(ANIM_MS);
        anim.addUpdateListener(a -> { frac = a.getAnimatedFraction(); invalidate(); });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) { finish(); }
            @Override public void onAnimationCancel(Animator a) { finish(); }
        });
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);   // a faixa do palco carrega a descrição
    }

    @Override public boolean hasOverlappingRendering() { return false; }

    /** Aplica o modelo. Só anima quando o eventKey muda; animate=false (ou modo leve/fora de tela) assenta direto. */
    public void setModel(NavigationUiPolicy.Model m, boolean animate) {
        if (m == null || !m.showArrow()) {
            // sem manobra utilizável: ponto neutro se a rota está ativa; nada se oculto
            settle();
            has = m != null && m.visible();
            cur = Maneuver.UNKNOWN;
            curExit = 0;
            curDigit = "";
            key = m == null ? "" : m.eventKey();
            invalidate();
            return;
        }
        String k = m.eventKey();
        if (has && k.equals(key)) return;
        boolean change = has;
        Maneuver oldM = cur;
        int oldExit = curExit;
        String oldDigit = curDigit;
        settle();
        key = k;
        has = true;
        cur = m.maneuver;
        curExit = m.roundaboutExit;
        curDigit = curExit > 0 && cur == Maneuver.ROUNDABOUT ? String.valueOf(curExit) : "";
        if (change && animate && !Motion.light() && isShown()) {
            prev = oldM;
            prevExit = oldExit;
            prevDigit = oldDigit;
            frac = 0f;
            anim.start();
        }
        invalidate();
    }

    /** Fora de primeiro plano / modo leve / detach: cancela a transição e fica no estado final. */
    public void settle() {
        if (anim != null && anim.isRunning()) anim.cancel();
        finish();
    }

    private void finish() {
        frac = 1f;
        prev = null;
        invalidate();
    }

    @Override protected void onDetachedFromWindow() { settle(); super.onDetachedFromWindow(); }

    @Override protected void onVisibilityChanged(View v, int visibility) {
        super.onVisibilityChanged(v, visibility);
        if (visibility != VISIBLE) settle();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        float s = Math.min(w, h);
        u = s / ManeuverGlyphs.GRID;
        ox = (w - s) / 2f;
        oy = (h - s) / 2f;
        for (Maneuver m : Maneuver.values()) {
            int i = m.ordinal();
            build(body[i], ManeuverGlyphs.body(m));
            build(ghost[i], ManeuverGlyphs.ghost(m));
        }
        line.setStrokeWidth(outlinePx);
        glow.setStrokeWidth(glowPx);
        digit.setTextSize(RING_DIGIT * u);
    }

    private static final float RING_DIGIT = 22f;

    private void build(Path path, float[] pts) {
        path.reset();
        if (pts == null) return;
        for (int i = 0; i < pts.length; i += 2) {
            float x = ox + pts[i] * u, y = oy + pts[i + 1] * u;
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (!has) return;
        if (prev != null && frac < 1f) glyph(c, prev, prevDigit, 1f - frac, 1f + 0.12f * frac);
        glyph(c, cur, curDigit, prev != null ? frac : 1f, prev != null ? 0.88f + 0.12f * frac : 1f);
    }

    /** Desenha uma seta com opacidade [a] (0..1) e escala [sc] em torno do centro. Sem alocação. */
    private void glyph(Canvas c, Maneuver m, String digitText, float a, float sc) {
        float cx = ox + 50f * u, cy = oy + 50f * u;
        c.save();
        c.scale(sc, sc, cx, cy);
        if (m == Maneuver.UNKNOWN) {
            dot.setColor(fade(cDot, a));
            c.drawCircle(cx, cy, 9f * u, dot);
        } else {
            int i = m.ordinal();
            if (ManeuverGlyphs.hasRing(m)) ring(c, i, digitText, a);
            else {
                if (!ghost[i].isEmpty()) {
                    ghostPaint.setColor(fade(cGhost, a));
                    c.drawPath(ghost[i], ghostPaint);
                }
                glow.setColor(fade(cGlow, a));
                c.drawPath(body[i], glow);
                fill.setColor(fade(cFill, a));
                c.drawPath(body[i], fill);
                line.setColor(fade(cLine, a));
                c.drawPath(body[i], line);
            }
        }
        c.restore();
    }

    private void ring(Canvas c, int i, String digitText, float a) {
        float cx = ox + ManeuverGlyphs.RING_CX * u, cy = oy + ManeuverGlyphs.RING_CY * u, r = ManeuverGlyphs.RING_R * u;
        float w = ManeuverGlyphs.RING_W * u;
        int fc = fade(cFill, a), lc = fade(cLine, a);
        // brilho, contorno (haste e anel) e só então os preenchimentos: a emenda haste/anel fica limpa
        glow.setColor(fade(cGlow, a));
        c.drawPath(body[i], glow);
        glow.setStrokeWidth(glowPx + w);
        c.drawCircle(cx, cy, r, glow);
        glow.setStrokeWidth(glowPx);
        line.setColor(lc);
        fill.setColor(fc);
        c.drawPath(body[i], fill);
        c.drawPath(body[i], line);
        ringPaint.setStrokeWidth(w + 2f * outlinePx);
        ringPaint.setColor(lc);
        c.drawCircle(cx, cy, r, ringPaint);
        c.drawPath(body[i], fill);
        ringPaint.setStrokeWidth(w);
        ringPaint.setColor(fc);
        c.drawCircle(cx, cy, r, ringPaint);
        if (!digitText.isEmpty()) {
            digit.setColor(fc);
            c.drawText(digitText, cx, cy + digit.getTextSize() * 0.35f, digit);
        }
    }

    private static int fade(int color, float a) {
        return (color & 0x00FFFFFF) | ((int) ((color >>> 24) * a) << 24);
    }
}
