package br.os308.shell.core;

import java.util.Map;

/**
 * Identidade visual 308 OS, derivada do ThemeSpec (editável). Dia = alto contraste sob sol; noite = baixo brilho.
 * Os campos antigos (bg, surface, surface2, line, ...) foram mantidos para as telas existentes.
 */
public final class Palette {
    public final boolean night;
    /** Fundo escuro de fato (noite OU tema escuro também de dia, ex.: Cockpit V2): decide halo, vidro e cores de desenho; {@link #night} segue só o modo dia/noite. */
    public final boolean dark;
    public final int bg, bgTop, bgBottom, surface, surface2, line, text, textDim, accent, accentText, ok, warn, bad, rail, glow;
    public final int carBody, carGlass, carShadow;
    public final int radiusDp;
    public final float borderDp, glowK, fontScale;

    private Palette(ThemeSpec t, boolean night) {
        this.night = night;
        Map<String, Integer> c = t.colors(night);
        bgTop = opaque(c.get("bg_top"));
        bgBottom = opaque(c.get("bg_bottom"));
        dark = night || ThemeSpec.contrast(bgBottom, 0xFFFFFFFF) > ThemeSpec.contrast(bgBottom, 0xFF000000);
        bg = bgBottom;
        surface = c.get("card");
        line = c.get("border");
        text = opaque(c.get("text"));
        textDim = opaque(c.get("text_dim"));
        accent = opaque(c.get("accent"));
        accentText = opaque(c.get("accent_text"));
        warn = opaque(c.get("warn"));
        ok = opaque(c.get("ok"));
        bad = opaque(c.get("bad"));
        glow = c.get("glow");
        rail = c.get("bar");
        // botão/superfície secundária: o cartão levemente clareado na direção do texto
        surface2 = mix(surface, text, 0.10f, Math.min(255, alpha(surface) + 0x20));
        radiusDp = t.radiusDp;
        borderDp = t.borderDp;
        glowK = t.glow;
        fontScale = t.fontScale;
        if (dark) { carBody = 0xFFDCE1E8; carGlass = 0xFF2A3442; carShadow = 0x55000000; }
        else { carBody = 0xFFFFFFFF; carGlass = 0xFF33404F; carShadow = 0x33000000; }
    }

    public static final Palette DAY = new Palette(ThemeSpec.defaults(), false);
    public static final Palette NIGHT = new Palette(ThemeSpec.defaults(), true);

    public static Palette of(boolean night) { return night ? NIGHT : DAY; }

    public static Palette of(ThemeSpec t, boolean night) { return new Palette(t, night); }

    public static int alpha(int c) { return c >>> 24; }

    public static int opaque(int c) { return 0xFF000000 | c; }

    public static int withAlpha(int c, int a) { return (Math.max(0, Math.min(255, a)) << 24) | (c & 0xFFFFFF); }

    /** Composição "fg sobre bg" (alfa de fg; resultado opaco): cor sólida equivalente a um cartão translúcido sobre o fundo. */
    public static int over(int fg, int bg) {
        int a = fg >>> 24;
        int r = ((fg >> 16 & 0xFF) * a + (bg >> 16 & 0xFF) * (255 - a) + 127) / 255;
        int g = ((fg >> 8 & 0xFF) * a + (bg >> 8 & 0xFF) * (255 - a) + 127) / 255;
        int b = ((fg & 0xFF) * a + (bg & 0xFF) * (255 - a) + 127) / 255;
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    private static int mix(int base, int toward, float k, int a) {
        int r = (int) ((base >> 16 & 0xFF) * (1 - k) + (toward >> 16 & 0xFF) * k);
        int g = (int) ((base >> 8 & 0xFF) * (1 - k) + (toward >> 8 & 0xFF) * k);
        int b = (int) ((base & 0xFF) * (1 - k) + (toward & 0xFF) * k);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
