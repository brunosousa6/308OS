package br.os308.shell.ui;

import static org.junit.Assert.assertTrue;

import br.os308.shell.core.Palette;
import br.os308.shell.core.ThemeSpec;
import org.junit.Test;

/** FE-16: contraste WCAG dos presets (dia/noite). */
public class ThemeContrastTest {
    static double lin(int v) {
        double c = v / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    static double lum(int c) {
        return 0.2126 * lin(c >> 16 & 0xFF) + 0.7152 * lin(c >> 8 & 0xFF) + 0.0722 * lin(c & 0xFF);
    }

    static double ratio(int a, int b) {
        double la = lum(a), lb = lum(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    static int over(int fg, int bg) {
        int a = fg >>> 24, r = 0;
        for (int s = 16; s >= 0; s -= 8) {
            int f = fg >> s & 0xFF, b = bg >> s & 0xFF;
            r |= ((f * a + b * (255 - a) + 127) / 255) << s;
        }
        return 0xFF000000 | r;
    }

    private static double[] measure(String preset, boolean night) {
        Palette p = Palette.of(ThemeSpec.preset(preset), night);
        int surf = over(p.surface, p.bgBottom);
        return new double[] {ratio(p.text, p.bgBottom), ratio(p.text, surf), ratio(p.textDim, p.bgBottom),
                ratio(p.textDim, surf), ratio(p.accentText, p.accent)};
    }

    private static final String[] PAIRS = {"text/bg", "text/surf", "dim/bg", "dim/surf", "accTxt/acc"};
    private static final double[] MIN = {4.5, 4.5, 3.0, 3.0, 3.0};

    @Test
    public void tabelaEContrasteDosPresets() {
        StringBuilder fails = new StringBuilder();
        for (String name : ThemeSpec.PRESETS) {
            for (boolean night : new boolean[] {false, true}) {
                double[] m = measure(name, night);
                StringBuilder sb = new StringBuilder(String.format("%-8s %-5s", name, night ? "noite" : "dia"));
                for (int i = 0; i < m.length; i++) {
                    sb.append(String.format(" %s=%.2f", PAIRS[i], m[i]));
                    if (m[i] < MIN[i] && !known(name, night, i)) fails.append(name).append(night).append(PAIRS[i]).append(' ');
                }
                System.out.println(sb);
            }
        }
        assertTrue("falhas novas: " + fails, fails.length() == 0);
    }

    /** Falhas já registradas em testes @Ignore separados. */
    private static boolean known(String name, boolean night, int pair) {
        return false;
    }
}
