package br.os308.shell.widget;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.provider.Settings;
import android.view.View;
import android.widget.FrameLayout;

import br.os308.shell.core.BrandPack;
import br.os308.shell.core.Palette;
import br.os308.shell.core.ThemeSpec;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * Carro do hero: fotos do pacote de marca local (carro fechado / porta aberta, crossfade ~400 ms), soleira laranja
 * pulsando e callout "Porta ... aberta" com linha até o ponto configurado no tema. Sem fotos, cai no desenho vetorial
 * neutro (CarView). Estado desconhecido (porta null) NUNCA é apresentado como "fechada": mostra "Portas: sem dados".
 * onDraw não aloca; animadores param em onHide()/onDetachedFromWindow().
 */
public final class CarHero extends FrameLayout {
    private static final String[] TEXTS = {"Porta do motorista aberta", "Porta do passageiro aberta", "Porta traseira esquerda aberta",
            "Porta traseira direita aberta", "Porta-malas aberto", "Capô aberto"};

    private final Palette p;
    private final ThemeSpec th;
    private final CarView fallback;
    private final Photo photo;
    private final boolean compact;

    public CarHero(Context c, Palette p, ThemeSpec th) { this(c, p, th, false); }

    /** compact: versão pequena (cartões laterais): sem callout, só a foto/desenho e a soleira. */
    public CarHero(Context c, Palette p, ThemeSpec th, boolean compact) {
        super(c);
        this.p = p;
        this.th = th;
        this.compact = compact;
        fallback = new CarView(c, p);
        fallback.setMode(CarView.Mode.SIDE);
        addView(fallback, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        photo = new Photo(c);
        addView(photo, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        refreshBrand();
    }

    /** Recarrega as imagens compartilhadas do BrandPack (após o carregamento em segundo plano). */
    public void refreshBrand() {
        boolean has = BrandPack.get().hasPhotos();
        photo.setVisibility(has ? VISIBLE : GONE);
        fallback.setVisibility(has ? GONE : VISIBLE);
        photo.reload();
    }

    public void setDoors(VehicleSnapshot.Doors d) {
        fallback.setDoors(d);
        photo.setDoors(d);
    }

    /** Margem superior reservada (px) e linha de base do texto do callout (px); padrão: 36dp / 20dp. */
    public void setInsets(int reservePx, int textBaselinePx) { photo.setInsets(reservePx, textBaselinePx); }

    public void onShow() { photo.resume(); }

    public void onHide() { photo.stopAnims(); }

    /** Índice (ThemeSpec.DOORS) da porta aberta de maior prioridade, -1 se nenhuma; `known`: algum valor não-nulo. */
    public static int firstOpen(VehicleSnapshot.Doors d, boolean[] out) {
        Boolean[] v = {d.frontLeft, d.frontRight, d.rearLeft, d.rearRight, d.trunk, d.hood};
        int first = -1, n = 0;
        boolean known = false;
        for (int i = 0; i < v.length; i++) {
            if (v[i] != null) known = true;
            if (Boolean.TRUE.equals(v[i])) { n++; if (first < 0) first = i; }
        }
        out[0] = known;
        out[1] = n > 1;
        return first;
    }

    /** Texto do callout (null = nada a mostrar). */
    public static String calloutText(int open, boolean known, boolean several) {
        if (open >= 0) return TEXTS[open] + (several ? " +" : "");
        return known ? null : "Portas: sem dados";
    }

    private final class Photo extends View {
        private final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Paint openP = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Paint scrim = new Paint();
        private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path callout = new Path();
        private final RectF car = new RectF(), closedDst = new RectF(), openDst = new RectF();
        private final LinearGradient[] scrA = new LinearGradient[4], scrB = new LinearGradient[4];
        private final boolean[] flags = new boolean[2];
        private Bitmap closed, openBmp;
        private int shownDoor = -1, openIdx = -1;
        private boolean known;
        private String text;
        private float fade, pulse = 1f, callA, dotX, dotY, sx1, sy1, sx2, sy2;
        private boolean hasSill;
        private ValueAnimator fadeAnim, pulseAnim, callAnim;
        private float reserve, textY;
        private final float density;

        Photo(Context c) {
            super(c);
            float d = c.getResources().getDisplayMetrics().density;
            density = d;
            reserve = compact ? 0 : 36 * d;
            textY = reserve - 16 * d;
            glow.setStyle(Paint.Style.STROKE);
            glow.setStrokeCap(Paint.Cap.ROUND);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(1.5f * d);
            txt.setTextSize(17 * d * p.fontScale);
            txt.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        }

        void setInsets(int reservePx, int textBaselinePx) {
            reserve = reservePx;
            textY = textBaselinePx;
            layout();
            invalidate();
        }

        void reload() {
            BrandPack b = BrandPack.get();
            closed = b.closed();
            openBmp = shownDoor >= 0 ? b.open(shownDoor) : null;
            layout();
            invalidate();
        }

        void setDoors(VehicleSnapshot.Doors d) {
            int o = firstOpen(d, flags);
            known = flags[0];
            text = calloutText(o, known, flags[1]);
            if (o != openIdx) {
                openIdx = o;
                if (o >= 0) {
                    shownDoor = o;
                    openBmp = BrandPack.get().open(o);
                    layout();
                }
                animateTo(o >= 0 ? 1f : 0f);
            }
            txt.setColor(openIdx >= 0 ? p.warn : p.textDim);
            invalidate();
        }

        private boolean animationsOn() {
            try {
                return Settings.Global.getFloat(getContext().getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f;
            } catch (RuntimeException e) {
                return true;
            }
        }

        private void animateTo(float target) {
            if (fadeAnim != null) fadeAnim.cancel();
            if (callAnim != null) callAnim.cancel();
            float openTarget = openBmp != null || seq() != null ? target : 0f;   // sem foto aberta: só callout/soleira
            if (!animationsOn() || getWidth() == 0) {
                fade = openTarget;
                callA = target;
            } else {
                fadeAnim = ValueAnimator.ofFloat(fade, openTarget).setDuration(400);
                fadeAnim.addUpdateListener(a -> { fade = (float) a.getAnimatedValue(); invalidate(); });
                fadeAnim.start();
                callAnim = ValueAnimator.ofFloat(callA, target).setDuration(target > callA ? 450 : 250);
                callAnim.addUpdateListener(a -> { callA = (float) a.getAnimatedValue(); invalidate(); });
                callAnim.start();
            }
            if (target > 0 && animationsOn()) startPulse(); else stopPulse();
            invalidate();
        }

        private Bitmap[] seq() {
            Bitmap[] s = BrandPack.get().sequence();
            return shownDoor == 0 && s.length > 1 ? s : null;
        }

        private void startPulse() {
            if (pulseAnim != null && pulseAnim.isRunning()) return;
            pulseAnim = ValueAnimator.ofFloat(0.45f, 1f).setDuration(900);
            pulseAnim.setRepeatCount(ValueAnimator.INFINITE);
            pulseAnim.setRepeatMode(ValueAnimator.REVERSE);
            pulseAnim.addUpdateListener(a -> { pulse = (float) a.getAnimatedValue(); invalidate(); });
            pulseAnim.start();
        }

        private void stopPulse() {
            if (pulseAnim != null) pulseAnim.cancel();
            pulse = 1f;
        }

        void resume() {
            if (openIdx >= 0 && animationsOn()) startPulse();
        }

        void stopAnims() {
            if (fadeAnim != null) fadeAnim.cancel();
            if (callAnim != null) callAnim.cancel();
            stopPulse();
        }

        @Override protected void onDetachedFromWindow() {
            stopAnims();
            super.onDetachedFromWindow();
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) { layout(); }

        /** Esmaecimento nas bordas DA FOTO (o estúdio escuro da foto some no fundo do tema). */
        private void buildScrims(RectF d, LinearGradient[] out) {
            int mid = Palette.opaque(blend(p.bgTop, p.bgBottom));
            int clear = mid & 0xFFFFFF;
            float ex = d.width() * (p.night ? 0.09f : 0.17f), ey = d.height() * (p.night ? 0.12f : 0.22f);
            out[0] = new LinearGradient(d.left, 0, d.left + ex, 0, mid, clear, Shader.TileMode.CLAMP);
            out[1] = new LinearGradient(d.right, 0, d.right - ex, 0, mid, clear, Shader.TileMode.CLAMP);
            out[2] = new LinearGradient(0, d.top, 0, d.top + ey, mid, clear, Shader.TileMode.CLAMP);
            out[3] = new LinearGradient(0, d.bottom, 0, d.bottom - ey, mid, clear, Shader.TileMode.CLAMP);
        }

        private int blend(int a, int b) {
            int r = ((a >> 16 & 0xFF) + (b >> 16 & 0xFF)) / 2, g = ((a >> 8 & 0xFF) + (b >> 8 & 0xFF)) / 2, bl = ((a & 0xFF) + (b & 0xFF)) / 2;
            return (r << 16) | (g << 8) | bl;
        }

        private void drawScrims(Canvas c, RectF d, LinearGradient[] s) {
            if (s[0] == null) return;
            float ex = d.width() * (p.night ? 0.09f : 0.17f), ey = d.height() * (p.night ? 0.12f : 0.22f);
            scrim.setShader(s[0]); c.drawRect(d.left, d.top, d.left + ex, d.bottom, scrim);
            scrim.setShader(s[1]); c.drawRect(d.right - ex, d.top, d.right, d.bottom, scrim);
            scrim.setShader(s[2]); c.drawRect(d.left, d.top, d.right, d.top + ey, scrim);
            scrim.setShader(s[3]); c.drawRect(d.left, d.bottom - ey, d.right, d.bottom, scrim);
        }

        /** Alinha as duas fotos pela caixa do carro (tema) e calcula callout/soleira — fora do onDraw. */
        private void layout() {
            int w = getWidth(), h = getHeight();
            if (w == 0 || closed == null) return;
            float[] cb = th.closedBox;
            float bw = (cb[2] - cb[0]) * closed.getWidth(), bh = (cb[3] - cb[1]) * closed.getHeight();
            float availH = h - reserve;
            float s = Math.min(w / bw, availH / bh);
            float cw = bw * s, ch = bh * s;
            car.set((w - cw) / 2f, reserve + (availH - ch) / 2f, (w + cw) / 2f, reserve + (availH + ch) / 2f);
            place(closed, cb, closedDst);
            Bitmap ob = seq() != null ? BrandPack.get().sequence()[0] : openBmp;
            if (ob != null) place(ob, th.openBox, openDst);
            buildScrims(closedDst, scrA);
            if (ob != null) buildScrims(openDst, scrB);
            int d = shownDoor >= 0 ? shownDoor : 0;
            float[] pt = th.points.get(ThemeSpec.DOORS[d]);
            if (pt != null) {
                dotX = car.left + pt[0] * car.width();
                dotY = car.top + pt[1] * car.height();
            }
            float[] sl = th.sill.get(ThemeSpec.DOORS[d]);
            hasSill = sl != null;
            if (hasSill) {
                sx1 = car.left + sl[0] * car.width(); sy1 = car.top + sl[1] * car.height();
                sx2 = car.left + sl[2] * car.width(); sy2 = car.top + sl[3] * car.height();
                glow.setStrokeWidth(Math.max(3f, car.height() * 0.014f));
            }
            // callout: texto no canto, linha horizontal e diagonal a 45° até o ponto
            float lineY = textY + 8f * density;
            callout.reset();
            float x0 = 2f;
            float diag = Math.max(0, dotY - lineY);
            float kneeX = Math.max(x0 + 20, dotX - diag);
            callout.moveTo(x0, lineY);
            callout.lineTo(kneeX, lineY);
            callout.lineTo(dotX, dotY);
        }

        private void place(Bitmap b, float[] box, RectF dst) {
            float sx = car.width() / ((box[2] - box[0]) * b.getWidth());
            float sy = car.height() / ((box[3] - box[1]) * b.getHeight());
            float l = car.left - box[0] * b.getWidth() * sx;
            float t = car.top - box[1] * b.getHeight() * sy;
            dst.set(l, t, l + b.getWidth() * sx, t + b.getHeight() * sy);
        }

        @Override protected void onDraw(Canvas c) {
            if (closed == null) return;
            Bitmap[] sq = seq();
            if (sq != null && fade > 0f) {
                int i = Math.min(sq.length - 1, (int) (fade * (sq.length - 1) + 0.5f));
                c.drawBitmap(sq[i], null, openDst, bmp);
            } else {
                c.drawBitmap(closed, null, closedDst, bmp);
                drawScrims(c, closedDst, scrA);
                if (fade > 0f && openBmp != null) {
                    openP.setAlpha((int) (fade * 255));
                    c.drawBitmap(openBmp, null, openDst, openP);
                    // as bordas da foto aberta também esmaecem, com a mesma opacidade da foto
                    scrim.setAlpha((int) (fade * 255));
                    drawScrims(c, openDst, scrB);
                    scrim.setAlpha(255);
                }
            }
            if (openIdx >= 0 && hasSill && callA > 0f) {
                int a = (int) (255 * callA * pulse * (0.35f + 0.65f * p.glowK));
                glow.setColor(Palette.withAlpha(p.warn, a / 2));
                glow.setStrokeWidth(Math.max(3f, car.height() * 0.014f) * 2.6f);
                c.drawLine(sx1, sy1, sx2, sy2, glow);
                glow.setColor(Palette.withAlpha(p.warn, a));
                glow.setStrokeWidth(Math.max(3f, car.height() * 0.014f));
                c.drawLine(sx1, sy1, sx2, sy2, glow);
            }
            if (text != null && !compact) {
                float a = openIdx >= 0 ? callA : 1f;
                txt.setAlpha((int) (255 * a));
                c.drawText(text, 2f, textY, txt);
                if (openIdx >= 0 && callA > 0f) {
                    line.setColor(Palette.withAlpha(p.warn, (int) (200 * callA)));
                    c.drawPath(callout, line);
                    dot.setStyle(Paint.Style.FILL);
                    dot.setColor(Palette.withAlpha(p.warn, (int) (255 * callA)));
                    c.drawCircle(dotX, dotY, 5f * density, dot);
                }
            }
        }
    }
}
