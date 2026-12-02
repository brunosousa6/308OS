package br.os308.shell.core;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * Fundo do Shell: gradiente vertical (bgTop→bgBottom) + halo do destaque à noite (ou faixa diagonal sutil de dia).
 * Tudo é criado em onBoundsChange; draw() não aloca.
 */
public final class BgDrawable extends Drawable {
    private final Paint fill = new Paint();
    private final Paint stripe = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path band = new Path();
    private final Paint halo = new Paint();
    private final int top, bottom, bandColor, haloColor;

    public BgDrawable(Palette p) {
        top = p.bgTop;
        bottom = p.bgBottom;
        haloColor = Palette.withAlpha(p.glow, p.night ? (int) (70 * p.glowK) : 0);
        bandColor = Palette.withAlpha(p.night ? 0xFFFFFFFF : 0xFF000000, p.night ? 14 : 10);
    }

    @Override
    protected void onBoundsChange(Rect b) {
        fill.setShader(new LinearGradient(0, b.top, 0, b.bottom, top, bottom, Shader.TileMode.CLAMP));
        float w = b.width(), h = b.height();
        halo.setShader(new RadialGradient(w * 0.33f, h * 0.62f, Math.max(1f, w * 0.5f), haloColor, haloColor & 0xFFFFFF, Shader.TileMode.CLAMP));
        band.reset();   // faixa diagonal: do canto superior esquerdo para o centro
        band.moveTo(0, h * 0.05f);
        band.lineTo(w * 0.62f, 0);
        band.lineTo(w * 0.78f, 0);
        band.lineTo(0, h * 0.42f);
        band.close();
        stripe.setColor(bandColor);
    }

    @Override
    public void draw(Canvas c) {
        c.drawRect(getBounds(), fill);
        if (haloColor >>> 24 != 0) c.drawRect(getBounds(), halo);   // noite: profundidade azul, sem a faixa
        else c.drawPath(band, stripe);
    }

    @Override public void setAlpha(int a) {}
    @Override public void setColorFilter(ColorFilter f) {}
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
