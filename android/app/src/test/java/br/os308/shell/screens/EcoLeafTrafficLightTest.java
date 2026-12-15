package br.os308.shell.screens;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import br.os308.shell.core.Palette;
import br.os308.shell.widget.EcoPanelPresenter.Tone;
import org.junit.Test;

/** Folha ECO em semáforo (pedido do usuário, 2026-12-15): verde melhor, amarelo na média, vermelho pior. */
public class EcoLeafTrafficLightTest {
    private static int r(int c) { return (c >> 16) & 0xFF; }
    private static int g(int c) { return (c >> 8) & 0xFF; }
    private static int b(int c) { return c & 0xFF; }

    @Test public void mapsTonesToTrafficLight() {
        for (Palette p : new Palette[]{Palette.DAY, Palette.NIGHT}) {
            assertEquals(p.ok, HomeScreen.ecoColor(Tone.GOOD, p));
            assertEquals(p.warn, HomeScreen.ecoColor(Tone.NORMAL, p));
            assertEquals(p.bad, HomeScreen.ecoColor(Tone.WARN, p));
            assertEquals(p.textDim, HomeScreen.ecoColor(Tone.NEUTRAL, p));
            assertEquals(p.textDim, HomeScreen.ecoColor(null, p));
        }
    }

    @Test public void defaultColorsReadAsGreenYellowRed() {
        for (Palette p : new Palette[]{Palette.DAY, Palette.NIGHT}) {
            int green = HomeScreen.ecoColor(Tone.GOOD, p), yellow = HomeScreen.ecoColor(Tone.NORMAL, p), red = HomeScreen.ecoColor(Tone.WARN, p);
            assertNotEquals(green, yellow);
            assertNotEquals(yellow, red);
            assertTrue("verde: G domina", g(green) > r(green) && g(green) > b(green));
            assertTrue("amarelo: R e G altos, B baixo", r(yellow) > b(yellow) && g(yellow) > b(yellow));
            assertTrue("vermelho: R domina", r(red) > g(red) && r(red) > b(red));
        }
    }
}
