package br.os308.shell.screens;

import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

/**
 * Ícones da grade de Apps: pega a maior densidade que o APK oferece (muitos apps da NWD só têm mdpi/hdpi), rasteriza num
 * bitmap de tamanho fixo com filtro bilinear e, se o ícone for claro demais para o cartão claro, põe um disco neutro escuro atrás.
 * Roda fora da thread principal (aloca); a UI só recebe o Drawable pronto.
 */
final class AppIcons {
    private static final int DISC = 0xFF3A4150;
    private static final float LIGHT = 0.72f;

    private AppIcons() {}

    static Drawable load(PackageManager pm, ResolveInfo ri, int px) {
        Drawable d = best(pm, ri);
        if (d == null) d = ri.loadIcon(pm);
        if (d == null) return null;
        try {
            Bitmap bm = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bm);
            Bitmap src = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
            d.setBounds(0, 0, px, px);
            d.draw(new Canvas(src));
            boolean light = luminance(src) > LIGHT;
            Paint f = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
            if (light) {
                f.setColor(DISC);
                c.drawCircle(px / 2f, px / 2f, px / 2f, f);
                f.setColor(0xFFFFFFFF);
                int in = Math.round(px * 0.16f);
                c.drawBitmap(src, null, new android.graphics.Rect(in, in, px - in, px - in), f);
            } else {
                c.drawBitmap(src, 0, 0, f);
            }
            src.recycle();
            return new BitmapDrawable(Resources.getSystem(), bm);
        } catch (RuntimeException | OutOfMemoryError e) {
            return d;
        }
    }

    /** Média de luminância dos pixels visíveis (0..1); 0 se o ícone for transparente. */
    private static float luminance(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        double sum = 0;
        int n = 0;
        for (int p : px) {
            if ((p >>> 24) < 128) continue;
            sum += (0.299 * ((p >> 16) & 255) + 0.587 * ((p >> 8) & 255) + 0.114 * (p & 255)) / 255.0;
            n++;
        }
        return n < 20 ? 0f : (float) (sum / n);
    }

    private static Drawable best(PackageManager pm, ResolveInfo ri) {
        try {
            int res = ri.getIconResource();
            if (res == 0) return null;
            Resources r = pm.getResourcesForApplication(ri.activityInfo.applicationInfo);
            int[] dens = {480, 320};   // xxhdpi, xhdpi
            for (int dn : dens) {
                try {
                    Drawable d = r.getDrawableForDensity(res, dn);
                    if (d != null) return d;
                } catch (Resources.NotFoundException e) {
                    // próxima densidade
                }
            }
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            // cai no loadIcon
        }
        return null;
    }
}
