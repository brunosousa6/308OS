package br.os308.shell.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.widget.FrameLayout;

import br.os308.shell.core.BrandPack;
import br.os308.shell.core.Palette;
import br.os308.shell.core.ThemeSpec;

/**
 * Carro do hero: foto realista do pacote de marca local, SOMENTE decorativa (sem animação de portas, soleira,
 * callout, luzes ou sensores; alertas ficam no widget de alerta e no popup). Sombra suave sob o carro, proporção
 * preservada. Sem foto, cai no desenho vetorial neutro (CarView lateral, sem estado de portas).
 * onDraw não aloca; nada é redesenhado em repouso.
 */
public final class CarHero extends FrameLayout {
    private final Palette p;
    private final CarSideView fallback;
    /** Foto real animada (preferida quando carro_3q.png existe; não usada no modo compacto). */
    private final PhotoCarView live;
    /** Algo aberto/aceso: mostra o 308 vetorizado animado por cima da foto; volta à foto 4 s depois de tudo normal. */
    private boolean eventActive;
    private long calmSince;
    private static final long BACK_TO_PHOTO_MS = 4000;
    private final Photo photo;
    private final boolean compact;

    public CarHero(Context c, Palette p, ThemeSpec th) { this(c, p, th, false); }

    /** compact: versão pequena (cartões laterais): usa carro_card. */
    public CarHero(Context c, Palette p, ThemeSpec th, boolean compact) {
        super(c);
        this.p = p;
        this.compact = compact;
        fallback = new CarSideView(c, p);
        addView(fallback, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        photo = new Photo(c);
        addView(photo, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        live = new PhotoCarView(c, p);
        addView(live, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        refreshBrand();
    }

    /** Recarrega a imagem compartilhada do BrandPack (após o carregamento em segundo plano). */
    public void refreshBrand() {
        Bitmap b = compact ? BrandPack.get().card() : BrandPack.get().home();
        photo.setBitmap(b);
        applyVisibility(b != null);
    }

    private void applyVisibility(boolean hasPhoto) {
        Bitmap tq = compact ? null : BrandPack.get().threeQuarter();
        if (tq != live.getTag()) { live.setBitmap(tq); live.setTag(tq); }
        if (tq != null) {                    // a própria foto anima: sempre ela
            live.setVisibility(VISIBLE);
            photo.setVisibility(GONE);
            fallback.setVisibility(GONE);
            return;
        }
        live.setVisibility(GONE);
        boolean vector = !hasPhoto || eventActive;
        photo.setVisibility(vector ? GONE : VISIBLE);
        fallback.setVisibility(vector ? VISIBLE : GONE);
    }

    /**
     * Estado da carroceria (aberturas e luzes). Qualquer abertura aberta ou seta/freio/ré acesos põe o 308 vetorizado
     * animado em cena; com tudo fechado por {@link #BACK_TO_PHOTO_MS} volta a foto real.
     */
    public void setBodyState(br.os308.shell.vehicle.VehicleBodyState s) {
        fallback.setBodyState(s);
        live.setBodyState(s);
        boolean event = s != null && (s.openMask() != 0
                || s.light(br.os308.shell.vehicle.VehicleBodyState.Light.TURN_LEFT) == br.os308.shell.vehicle.VehicleBodyState.OnOff.ON
                || s.light(br.os308.shell.vehicle.VehicleBodyState.Light.TURN_RIGHT) == br.os308.shell.vehicle.VehicleBodyState.OnOff.ON
                || s.light(br.os308.shell.vehicle.VehicleBodyState.Light.REVERSE) == br.os308.shell.vehicle.VehicleBodyState.OnOff.ON);
        long now = android.os.SystemClock.uptimeMillis();
        if (event) { eventActive = true; calmSince = 0; }
        else if (eventActive) {
            if (calmSince == 0) calmSince = now;
            if (now - calmSince >= BACK_TO_PHOTO_MS) eventActive = false;
        }
        Bitmap b = compact ? BrandPack.get().card() : BrandPack.get().home();
        applyVisibility(b != null);
    }

    /** Margem superior reservada (px) para o título sobreposto; o segundo valor é ignorado (compatibilidade). */
    public void setInsets(int reservePx, int unused) { photo.setReserve(reservePx); fallback.setReserve(reservePx); live.setReserve(reservePx); }

    public void onShow() {}

    public void onHide() {}

    private final class Photo extends View {
        private final Paint bmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF dst = new RectF(), sh = new RectF();
        private Bitmap bitmap;
        private float reserve;

        Photo(Context c) {
            super(c);
            reserve = compact ? 0f : 36f * c.getResources().getDisplayMetrics().density;
        }

        void setBitmap(Bitmap b) {
            bitmap = b;
            if (b != null && android.os.Build.VERSION.SDK_INT >= 17) b.setHasMipMap(true);
            fit();
            invalidate();
        }

        void setReserve(int px) {
            reserve = px;
            fit();
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            fit();
        }

        private void fit() {
            if (bitmap == null || getWidth() <= 0) return;
            float w = getWidth(), h = getHeight() - reserve;
            if (h <= 0) return;
            float s = Math.min(w / bitmap.getWidth(), h / bitmap.getHeight());
            float bw = bitmap.getWidth() * s, bh = bitmap.getHeight() * s;
            float x = (w - bw) / 2f, y = reserve + (h - bh) / 2f;
            dst.set(x, y, x + bw, y + bh);
            // sombra suave: elipse achatada sob o carro (gradiente radial, em cache)
            float cx = x + bw / 2f, cy = y + bh * 0.9f, rx = bw * 0.46f, ry = bh * 0.10f;
            sh.set(cx - rx, cy - ry, cx + rx, cy + ry);
            shadow.setShader(new RadialGradient(cx, cy, rx, new int[] {p.carShadow, 0x00000000}, null, Shader.TileMode.CLAMP));
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setScale(1f, ry / rx, cx, cy);
            shadow.getShader().setLocalMatrix(m);
        }

        @Override
        protected void onDraw(Canvas c) {
            if (bitmap == null) return;
            c.drawOval(sh, shadow);
            c.drawBitmap(bitmap, null, dst, bmp);
        }
    }
}
