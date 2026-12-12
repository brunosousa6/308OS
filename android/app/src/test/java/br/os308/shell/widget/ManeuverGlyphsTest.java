package br.os308.shell.widget;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.navigation.NavigationSnapshot.Maneuver;

/** Geometria das setas de manobra: espelho exato, limites da grade, sem direção para desconhecida. */
public class ManeuverGlyphsTest {
    private static final Maneuver[][] PAIRS = {
            {Maneuver.LEFT, Maneuver.RIGHT}, {Maneuver.SLIGHT_LEFT, Maneuver.SLIGHT_RIGHT}, {Maneuver.SHARP_LEFT, Maneuver.SHARP_RIGHT},
            {Maneuver.UTURN_LEFT, Maneuver.UTURN_RIGHT}, {Maneuver.EXIT_LEFT, Maneuver.EXIT_RIGHT}};

    @Test public void direitaEEspelhoExatoDaEsquerda() {
        for (Maneuver[] p : PAIRS) {
            float[] l = ManeuverGlyphs.body(p[0]), r = ManeuverGlyphs.body(p[1]);
            assertNotNull(p[0].name(), l);
            assertEquals(l.length, r.length);
            for (int i = 0; i < l.length; i += 2) {
                assertEquals(p[1] + " x[" + i + "]", 100f - l[i], r[i], 1e-4f);
                assertEquals(p[1] + " y[" + i + "]", l[i + 1], r[i + 1], 1e-4f);
            }
            assertArrayEquals(ManeuverGlyphs.mirror(l), r, 0f);
        }
    }

    @Test public void espelhoEInvolutivoEMapeiaOsPares() {
        float[] l = ManeuverGlyphs.body(Maneuver.LEFT);
        assertArrayEquals(l, ManeuverGlyphs.mirror(ManeuverGlyphs.mirror(l)), 1e-4f);
        for (Maneuver[] p : PAIRS) {
            assertEquals(p[1], ManeuverGlyphs.mirrorOf(p[0]));
            assertEquals(p[0], ManeuverGlyphs.mirrorOf(p[1]));
        }
        assertEquals(Maneuver.STRAIGHT, ManeuverGlyphs.mirrorOf(Maneuver.STRAIGHT));
    }

    @Test public void tudoCabeNaGradeECentrado() {
        for (Maneuver m : Maneuver.values()) {
            float[] b = ManeuverGlyphs.body(m);
            if (m == Maneuver.UNKNOWN) continue;
            assertNotNull(m.name(), b);
            assertTrue(m.name(), b.length >= 8 && b.length % 2 == 0);
            float minX = 1e9f, maxX = -1e9f, minY = 1e9f, maxY = -1e9f;
            for (int i = 0; i < b.length; i += 2) {
                minX = Math.min(minX, b[i]);
                maxX = Math.max(maxX, b[i]);
                minY = Math.min(minY, b[i + 1]);
                maxY = Math.max(maxY, b[i + 1]);
                assertFalse(Float.isNaN(b[i]) || Float.isNaN(b[i + 1]));
            }
            assertTrue(m + " dentro da grade", minX >= 0f && maxX <= ManeuverGlyphs.GRID && minY >= 0f && maxY <= ManeuverGlyphs.GRID);
            if (m != Maneuver.ROUNDABOUT) {   // a rotatória tem anel à parte
                assertTrue(m + " ocupa a grade", Math.max(maxX - minX, maxY - minY) > 80f);
                float g[] = ManeuverGlyphs.ghost(m);
                if (g == null) {
                    assertEquals(m + " centro x", 50f, (minX + maxX) / 2f, 0.5f);
                }
            }
        }
    }

    @Test public void retoESimetricoEDesconhecidaNaoTemDirecao() {
        float[] s = ManeuverGlyphs.body(Maneuver.STRAIGHT);
        float[] m = ManeuverGlyphs.mirror(s);
        for (int i = 0; i < s.length; i += 2) {   // cada ponto tem o espelho no conjunto
            boolean found = false;
            for (int j = 0; j < s.length; j += 2) if (Math.abs(m[i] - s[j]) < 1e-3f && Math.abs(m[i + 1] - s[j + 1]) < 1e-3f) found = true;
            assertTrue("ponto " + i, found);
        }
        assertNull(ManeuverGlyphs.body(Maneuver.UNKNOWN));
        assertNull(ManeuverGlyphs.ghost(Maneuver.LEFT));
        assertNotNull(ManeuverGlyphs.ghost(Maneuver.EXIT_LEFT));
        assertNotNull(ManeuverGlyphs.ghost(Maneuver.EXIT_RIGHT));
    }

    @Test public void rotatoriaTemAnelEHasteSimetricaSemPonta() {
        assertTrue(ManeuverGlyphs.hasRing(Maneuver.ROUNDABOUT));
        assertFalse(ManeuverGlyphs.hasRing(Maneuver.LEFT));
        float[] h = ManeuverGlyphs.body(Maneuver.ROUNDABOUT);
        assertEquals(8, h.length);   // só a haste de entrada (retângulo): nenhuma ponta de seta
        assertArrayEquals(h, ManeuverGlyphs.mirror(new float[] {h[6], h[7], h[4], h[5], h[2], h[3], h[0], h[1]}), 1e-4f);
    }
}
