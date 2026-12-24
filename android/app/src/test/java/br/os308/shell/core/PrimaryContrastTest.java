package br.os308.shell.core;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** O texto do botão de destaque tem de ser legível nas duas pontas do degradê, de dia e de noite, nos dois temas de fábrica. */
public class PrimaryContrastTest {
    @Test public void textoDoDestaqueTemContraste() {
        for (ThemeSpec t : new ThemeSpec[] {ThemeSpec.defaults(), ThemeSpec.cockpitV2()}) for (boolean night : new boolean[] {false, true}) {
            Palette p = Palette.of(t, night);
            int fg = Ui.onPrimary(p);
            int top = p.dark ? Ui.primaryTop(p) : p.accent;
            int low = p.dark ? Ui.primaryLow(p) : p.accent;
            String who = t.layout + " noite=" + night + " ";
            assertTrue(who + ThemeSpec.contrast(fg, top), ThemeSpec.contrast(fg, top) >= 4.5);
            assertTrue(who + ThemeSpec.contrast(fg, low), ThemeSpec.contrast(fg, low) >= 4.5);
        }
    }
}
