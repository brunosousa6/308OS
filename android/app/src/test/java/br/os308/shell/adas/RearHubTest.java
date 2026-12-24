package br.os308.shell.adas;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.Collections;
import java.util.List;

import br.os308.shell.kit.KitPacket;

/** K15: um som por episódio, pisca que oscila, ré e radar mudo. Dados sintéticos. */
public class RearHubTest {
    private final RearHub.Logic logic = new RearHub.Logic();
    private long now = 1_000;

    private static List<KitPacket.Target> car(char side) {
        String t = "{\"v\":4,\"no\":\"radar_t\",\"id\":\"a1b2c3\",\"fw\":\"t\",\"boot\":1,\"seq\":1,\"alvos\":[[\"" + side + "\",7,30,0]]}";
        return KitPacket.parse(t).targets;
    }

    private RearHub.State step(List<KitPacket.Target> t, Boolean left, Boolean right, Boolean reverse) {
        now += 100;
        return logic.step(t, now, false, 60.0, left, right, reverse, now);
    }

    @Test public void desligadoDeFabrica() {
        assertFalse(RearHub.enabled(new br.os308.shell.core.KeyValueStore() {
            @Override public String getString(String k, String d) { return d; }
            @Override public int getInt(String k, int d) { return d; }
            @Override public boolean getBool(String k, boolean d) { return d; }
        }));
    }

    @Test public void cadaLadoAcendeEApagaSozinho() {
        step(car('e'), null, null, null);
        RearHub.State s = step(car('e'), null, null, null);
        assertEquals(RearWatch.Level.PRESENT, s.left);
        assertEquals(RearWatch.Level.CLEAR, s.right);
        assertFalse("sem pisca, sem som", s.beep);
        for (int i = 0; i < 13; i++) s = step(car('d'), null, null, null);
        assertEquals(RearWatch.Level.CLEAR, s.left);
        assertEquals(RearWatch.Level.PRESENT, s.right);
    }

    @Test public void piscaOscilandoTocaUmaVezPorEpisodio() {
        int beeps = 0;
        RearHub.State s = null;
        for (int i = 0; i < 60; i++) {
            s = step(car('e'), i / 4 % 2 == 0, false, false);       // 0,4 s aceso, 0,4 s apagado
            if (s.beep) beeps++;
        }
        assertEquals(1, beeps);
        assertEquals("a cor também não oscila", RearWatch.Level.WARN, s.left);
        for (int i = 0; i < 20; i++) step(Collections.<KitPacket.Target>emptyList(), true, false, false);
        for (int i = 0; i < 5; i++) if (step(car('e'), true, false, false).beep) beeps++;
        assertEquals("episódio novo", 2, beeps);
    }

    @Test public void piscaDoOutroLadoNaoToca() {
        for (int i = 0; i < 10; i++) {
            RearHub.State s = step(car('e'), false, true, false);
            assertFalse(s.beep);
            assertNotEquals(RearWatch.Level.WARN, s.left);
        }
    }

    @Test public void reSomeComTudo() {
        for (int i = 0; i < 3; i++) step(car('e'), true, false, false);
        RearHub.State s = step(car('e'), true, false, true);
        assertFalse(s.active);
        assertFalse(s.beep);
        assertFalse(s.noData());
    }

    @Test public void mudoNuncaPareceLivre() {
        for (int i = 0; i < 3; i++) step(car('e'), null, null, null);
        RearHub.State s = step(null, true, true, null);
        assertTrue(s.noData());
        assertEquals(RearWatch.Level.NO_DATA, s.left);
        assertEquals(RearWatch.Level.NO_DATA, s.right);
        assertFalse(s.sameLook(step(Collections.<KitPacket.Target>emptyList(), null, null, null)));
    }
}
