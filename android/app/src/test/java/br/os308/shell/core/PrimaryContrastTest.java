package br.os308.shell.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** O texto do botão de destaque tem de ser legível nas duas pontas do degradê, de dia e de noite, nos dois temas de fábrica. */
public class PrimaryContrastTest {
    @Test public void textoDoDestaqueTemContraste() {
        for (ThemeSpec t : new ThemeSpec[] {ThemeSpec.defaults(), ThemeSpec.cockpitV2()}) for (boolean night : new boolean[] {false, true}) {
            check(t, night, t.layout);
        }
    }

    /** As quatro cores do cockpit: o texto é o claro do tema (igual ao dock e às abas) e tem 4,5:1 nas duas pontas. */
    @Test public void coresDoCockpitUsamTextoClaroLegivel() {
        for (String color : ThemeSpec.COCKPIT_COLORS) {
            ThemeSpec t = ThemeSpec.cockpitV2();
            t.tintCockpit(color);
            check(t, true, color);
            Palette p = Palette.of(t, true);
            assertEquals(color, p.text, Ui.onPrimary(p));
            assertTrue(color, ThemeSpec.contrast(Ui.dimOnChip(p), Palette.over(p.surface2, Palette.over(p.surface, p.bgTop))) >= 4.5);
            assertFalse(color, t.hasDayLook());
        }
        assertTrue(ThemeSpec.defaults().hasDayLook());
    }

    private static void check(ThemeSpec t, boolean night, String name) {
        Palette p = Palette.of(t, night);
        int fg = Ui.onPrimary(p);
        int top = p.dark ? Ui.primaryTop(p) : p.accent;
        int low = p.dark ? Ui.primaryLow(p) : p.accent;
        String who = name + " noite=" + night + " ";
        assertTrue(who + ThemeSpec.contrast(fg, top), ThemeSpec.contrast(fg, top) >= 4.5);
        assertTrue(who + ThemeSpec.contrast(fg, low), ThemeSpec.contrast(fg, low) >= 4.5);
    }
}
