package br.os308.shell.core;

/** Identidade visual 308 OS — paletas dia (alto contraste sob sol) e noite (baixo brilho). */
public final class Palette {
    public final boolean night;
    public final int bg, surface, surface2, line, text, textDim, accent, accentText, ok, warn, bad, rail, carBody, carGlass, carShadow;

    private Palette(boolean night) {
        this.night = night;
        if (night) {
            bg = 0xFF0A0C10; surface = 0xFF14181F; surface2 = 0xFF1C212A; line = 0xFF262C36;
            text = 0xFFE6E9EE; textDim = 0xFF8A93A3; accent = 0xFF3D8BFF; accentText = 0xFFFFFFFF;
            ok = 0xFF35C98A; warn = 0xFFF2B33D; bad = 0xFFFF5A5A; rail = 0xFF0F1217;
            carBody = 0xFFDCE1E8; carGlass = 0xFF2A3442; carShadow = 0x55000000;
        } else {
            bg = 0xFFEEF1F5; surface = 0xFFFFFFFF; surface2 = 0xFFF5F7FA; line = 0xFFD7DCE3;
            text = 0xFF0E1116; textDim = 0xFF566070; accent = 0xFF0B63F6; accentText = 0xFFFFFFFF;
            ok = 0xFF0E9F62; warn = 0xFFB8770A; bad = 0xFFD62828; rail = 0xFF0E1116;
            carBody = 0xFFFFFFFF; carGlass = 0xFF33404F; carShadow = 0x33000000;
        }
    }

    public static final Palette DAY = new Palette(false);
    public static final Palette NIGHT = new Palette(true);

    public static Palette of(boolean night) { return night ? NIGHT : DAY; }
}
