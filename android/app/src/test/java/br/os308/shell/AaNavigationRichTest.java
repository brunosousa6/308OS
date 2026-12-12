package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.Surface;

import org.junit.Test;

import br.os308.aaengine.EngineState;
import br.os308.shell.navigation.NavigationSnapshot.Maneuver;
import br.os308.shell.navigation.NavigationUiPolicy;
import br.os308.shell.projection.EmbeddedAaProjection;

/** vc48: manobra tipada do motor até a Home, com limpeza por sessão, ré, chamada e idade. */
public class AaNavigationRichTest {
    private static final class Eng implements EmbeddedAaProjection.Engine {
        boolean bound;
        @Override public boolean present() { return true; }
        @Override public boolean bind(EmbeddedAaProjection t) { bound = true; return true; }
        @Override public void unbind() { bound = false; }
        @Override public boolean bound() { return bound; }
        @Override public void connectUsb() { }
        @Override public void releaseUpdateHold() { }
        @Override public void disconnect() { }
        @Override public void suspendForReverse(boolean on) { }
        @Override public void suspendForCall(boolean on) { }
        @Override public void setNightMode(String m) { }
        @Override public void sendKey(int code) { }
        @Override public void attachSurface(Surface s, int w, int h, int dpi) { }
        @Override public void detachSurface() { }
        @Override public void sendTouches(int a, int i, int[] ids, float[] xs, float[] ys, int n) { }
    }

    private static final class Time implements EmbeddedAaProjection.Timing {
        long now = 500_000L;
        @Override public long now() { return now; }
        @Override public void postDelayed(Runnable r, long d) { }
        @Override public void cancel(Runnable r) { }
    }

    private final Eng e = new Eng();
    private final Time t = new Time();
    private final EmbeddedAaProjection p = new EmbeddedAaProjection(e, t);

    private void connect() {
        p.onSelected();
        p.connect();
        p.onBound();
        p.onEngineState(EngineState.RUNNING, "");
    }

    private void left() {
        p.onEngineNavigationRich("Curva", 320, "Av. Exemplo", EngineState.NAV_LEFT, EngineState.NAV_STATUS_CONFIRMED, 0);
    }

    @Test public void codigosDoMotorBatemComOShell() {
        assertEquals(Maneuver.STRAIGHT, Maneuver.ofCode(EngineState.NAV_STRAIGHT));
        assertEquals(Maneuver.LEFT, Maneuver.ofCode(EngineState.NAV_LEFT));
        assertEquals(Maneuver.RIGHT, Maneuver.ofCode(EngineState.NAV_RIGHT));
        assertEquals(Maneuver.SLIGHT_LEFT, Maneuver.ofCode(EngineState.NAV_SLIGHT_LEFT));
        assertEquals(Maneuver.SLIGHT_RIGHT, Maneuver.ofCode(EngineState.NAV_SLIGHT_RIGHT));
        assertEquals(Maneuver.SHARP_LEFT, Maneuver.ofCode(EngineState.NAV_SHARP_LEFT));
        assertEquals(Maneuver.SHARP_RIGHT, Maneuver.ofCode(EngineState.NAV_SHARP_RIGHT));
        assertEquals(Maneuver.UTURN_LEFT, Maneuver.ofCode(EngineState.NAV_UTURN_LEFT));
        assertEquals(Maneuver.UTURN_RIGHT, Maneuver.ofCode(EngineState.NAV_UTURN_RIGHT));
        assertEquals(Maneuver.EXIT_LEFT, Maneuver.ofCode(EngineState.NAV_EXIT_LEFT));
        assertEquals(Maneuver.EXIT_RIGHT, Maneuver.ofCode(EngineState.NAV_EXIT_RIGHT));
        assertEquals(Maneuver.ROUNDABOUT, Maneuver.ofCode(EngineState.NAV_ROUNDABOUT));
    }

    @Test public void manobraChegaAvisaEEncerra() {
        connect();
        int[] pings = {0};
        p.addInfoListener(() -> pings[0]++);
        left();
        assertEquals(1, pings[0]);
        assertEquals(Maneuver.LEFT, p.navigationUi().maneuver);
        assertEquals("Em 320 m", p.navigationUi().distanceText);
        p.onEngineNavigationEnded();
        assertFalse(p.navigationUi().visible());
        left();
        p.onEngineNavigationRich("", -1, "", 0, EngineState.NAV_STATUS_ENDED, 0);
        assertFalse(p.navigationUi().visible());
    }

    @Test public void reEChamadaEscondemEDevolvemAMesmaManobra() {
        connect();
        left();
        p.onReverse(true);
        assertFalse(p.navigationUi().visible());
        p.onReverse(false);
        p.onCall(true);
        assertFalse(p.navigationUi().visible());
        p.onCall(false);
        assertTrue(p.navigationUi().showArrow());
    }

    @Test public void reEChamadaAvisamAHomeNaHora() {
        connect();
        left();
        int[] pings = {0};
        p.addInfoListener(() -> pings[0]++);
        p.onReverse(true);
        assertEquals(1, pings[0]);
        p.onReverse(true);
        assertEquals("repetição não avisa", 1, pings[0]);
        p.onCall(true);
        assertEquals(2, pings[0]);
        p.onCall(false);
        assertEquals(3, pings[0]);
    }

    @Test public void quedaEReconexaoNaoRessuscitamAManobraAntiga() {
        connect();
        left();
        p.onEngineState(EngineState.IDLE, "Sessão terminou");
        assertFalse(p.navigationUi().visible());
        p.connect();
        p.onEngineState(EngineState.RUNNING, "");
        assertFalse("n18: contexto anterior limpo", p.navigationUi().visible());
        left();
        assertTrue(p.navigationUi().showArrow());
        p.onEngineDied();
        left();                                   // callback tardio do :aa morto
        assertFalse(p.navigationUi().visible());
    }

    @Test public void envelheceSemEvento() {
        connect();
        left();
        t.now += NavigationUiPolicy.MAX_AGE_MS + 1;
        assertFalse(p.navigationUi().showArrow());
        assertTrue(p.navigationUi().stale);
    }
}
