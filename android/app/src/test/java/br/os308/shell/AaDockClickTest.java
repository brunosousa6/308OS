package br.os308.shell;

import static org.junit.Assert.assertEquals;

import br.os308.shell.projection.AaDockClick;

import org.junit.Test;

/** Dock V2/V3: o botão Android Auto nunca abre o mapa. */
public class AaDockClickTest {
    @Test public void liveSession_opensProjectionFull() {
        assertEquals(AaDockClick.Action.OPEN_PROJECTION_FULL, AaDockClick.decide(true));
    }

    @Test public void noSession_showsAutoScreen_neverMap() {
        assertEquals(AaDockClick.Action.SHOW_AUTO_SCREEN, AaDockClick.decide(false));
        for (AaDockClick.Action a : AaDockClick.Action.values()) assertEquals(false, a.name().contains("MAP"));
    }
}
