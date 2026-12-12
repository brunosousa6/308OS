package br.os308.shell.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import br.os308.shell.core.Palette;
import br.os308.shell.core.ThemeSpec;

import org.junit.Test;

/** A faixa de orientação precisa ser legível em todos os temas prontos, de dia e de noite (regressão: faixa branca com texto branco). */
public class NavStripContrastTest {
    @Test public void textoDaFaixaLegivelEmTodosOsTemas() {
        for (String name : ThemeSpec.PRESETS) {
            for (boolean night : new boolean[] {true, false}) {
                Palette p = Palette.of(ThemeSpec.preset(name), night);
                int bg = CockpitVehicleStage.navFill(p);
                String id = name + (night ? " noite" : " dia");
                assertEquals(id + ": fundo opaco", 0xFF, bg >>> 24);
                assertTrue(id + " distância " + ThemeSpec.contrast(p.text, bg), ThemeSpec.contrast(p.text, bg) >= 7);
                assertTrue(id + " título/rua " + ThemeSpec.contrast(p.textDim, bg), ThemeSpec.contrast(p.textDim, bg) >= 4.5);
            }
        }
    }
}
