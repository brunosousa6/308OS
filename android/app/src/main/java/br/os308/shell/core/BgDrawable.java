package br.os308.shell.core;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * Fundo do Shell: gradiente vertical (bgTop→bgBottom) + faixa diagonal sutil (como nas referências).
 * Tudo é criado em onBoundsChange; draw() não aloca.
 */
public final class BgDrawable extends Drawable {
    private final Paint fill = new Paint();
    private final Paint stripe = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path band = new Path();
    private final int top, bottom, bandColor;

    public BgDrawable(Palette p) {
        top = p.bgTop;
        bottom = p.bgBottom;
        bandColor = Palette.withAlpha(p.night ? 0xFFFFFFFF : 0xFF000000, p.night ? 14 : 10);
    }

    @Override
    protected void onBoundsChange(Rect b) {
        fill.setShader(new LinearGradient(0, b.top, 0, b.bottom, top, bottom, Shader.TileMode.CLAMP));
        float w = b.width(), h = b.height();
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
        c.drawPath(band, stripe);
    }

    @Override public void setAlpha(int a) {}
    @Override public void setColorFilter(ColorFilter f) {}
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
