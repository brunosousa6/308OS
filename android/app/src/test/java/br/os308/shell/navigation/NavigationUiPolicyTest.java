package br.os308.shell.navigation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.navigation.NavigationSnapshot.Maneuver;
import br.os308.shell.navigation.NavigationSnapshot.Status;
import br.os308.shell.navigation.NavigationUiPolicy.Model;
import br.os308.shell.navigation.NavigationUiPolicy.Visibility;

/** Matriz N (vc48): seta só de evento tipado, vivo e recente. */
public class NavigationUiPolicyTest {
    private static final long T = 1_000_000L, S = 7L;

    private static NavigationSnapshot snap(Status st, Maneuver m, int dist, String action, String road, int exit) {
        return new NavigationSnapshot(NavigationSnapshot.Source.ANDROID_AUTO, st, m, dist, action, road, exit, T, S, false);
    }

    private static Model live(NavigationSnapshot s) { return NavigationUiPolicy.render(s, T + 500, S, true, false); }

    @Test public void n01SemRotaNadaAparece() {
        assertFalse(live(NavigationSnapshot.NONE).visible());
        assertFalse(live(null).visible());
    }

    @Test public void n02EsquerdaComDistanciaERua() {
        Model m = live(snap(Status.CONFIRMED, Maneuver.LEFT, 320, "Curva", "Av. República", 0));
        assertEquals(Visibility.GUIDANCE, m.visibility);
        assertEquals(Maneuver.LEFT, m.maneuver);
        assertEquals("Em 320 m", m.distanceText);
        assertEquals("Vire à esquerda", m.title);
        assertEquals("Em 320 m, Vire à esquerda, Av. República", m.contentDescription());
    }

    @Test public void n03a05DireitaRetoERotatoria() {
        assertEquals(Maneuver.RIGHT, live(snap(Status.ACTIVE, Maneuver.RIGHT, 150, "", "", 0)).maneuver);
        assertEquals("Siga em frente", live(snap(Status.ACTIVE, Maneuver.STRAIGHT, 150, "", "", 0)).title);
        assertEquals("Rotatória · 2ª saída", live(snap(Status.ACTIVE, Maneuver.ROUNDABOUT, 150, "", "", 2)).title);
        assertEquals("Rotatória", live(snap(Status.ACTIVE, Maneuver.ROUNDABOUT, 150, "", "", 0)).title);
    }

    @Test public void n06ManobraDesconhecidaFicaNeutraMesmoComTextoDeDirecao() {
        Model m = live(snap(Status.CONFIRMED, Maneuver.UNKNOWN, 80, "Vire à direita", "", 0));
        assertEquals(Visibility.ACTIVE_NO_TURN, m.visibility);
        assertFalse(m.showArrow());
        assertEquals(Maneuver.UNKNOWN, m.maneuver);
        assertEquals("Navegação ativa", live(snap(Status.CONFIRMED, Maneuver.UNKNOWN, -1, "", "", 0)).title);
    }

    @Test public void n07DistanciaInvalidaNaoViraNumero() {
        assertEquals("", NavigationUiPolicy.distanceText(-1));
        assertEquals("", NavigationUiPolicy.distanceText(100_001));
        assertEquals("Agora", NavigationUiPolicy.distanceText(0));
        assertEquals("Em 999 m", NavigationUiPolicy.distanceText(999));
        assertEquals("Em 1,0 km", NavigationUiPolicy.distanceText(1_000));
        assertEquals("Em 1,2 km", NavigationUiPolicy.distanceText(1_240));
        assertEquals("Em 10 km", NavigationUiPolicy.distanceText(9_999 + 1));
    }

    @Test public void n08n09n10EncerradaSemSessaoOuDeOutraSessaoSome() {
        NavigationSnapshot s = snap(Status.CONFIRMED, Maneuver.LEFT, 320, "", "", 0);
        assertFalse(live(snap(Status.ENDED, Maneuver.LEFT, 320, "", "", 0)).visible());
        assertFalse(NavigationUiPolicy.render(s, T, S, false, false).visible());
        assertFalse(NavigationUiPolicy.render(s, T, S + 1, true, false).visible());
    }

    @Test public void n11VelhaPerdeSetaDistanciaERua() {
        long old = T + NavigationUiPolicy.MAX_AGE_MS + 1;
        assertFalse("sem confirmação de rota ativa", NavigationUiPolicy.render(snap(Status.ACTIVE, Maneuver.LEFT, 320, "", "Rua", 0), old, S, true, false).visible());
        Model m = NavigationUiPolicy.render(snap(Status.CONFIRMED, Maneuver.LEFT, 320, "", "Rua", 0), old, S, true, false);
        assertEquals(Visibility.ACTIVE_NO_TURN, m.visibility);
        assertTrue(m.stale);
        assertEquals("", m.distanceText);
        assertEquals("", m.road);
        assertFalse("relógio voltou", NavigationUiPolicy.render(snap(Status.CONFIRMED, Maneuver.LEFT, 320, "", "", 0), T - 1, S, true, false).visible());
    }

    @Test public void n12n13ReOuChamadaEscondem() {
        assertFalse(NavigationUiPolicy.render(snap(Status.CONFIRMED, Maneuver.LEFT, 320, "", "", 0), T, S, true, true).visible());
    }

    @Test public void recalculandoNaoMostraAManobraAntiga() {
        Model m = live(snap(Status.REROUTING, Maneuver.LEFT, 320, "", "Rua", 0));
        assertFalse(m.showArrow());
        assertEquals("Recalculando rota", m.title);
        assertEquals("", m.distanceText);
    }

    @Test public void soAManobraMudaAChaveDeAnimacao() {
        Model a = live(snap(Status.CONFIRMED, Maneuver.LEFT, 320, "", "Rua", 0));
        Model b = live(snap(Status.CONFIRMED, Maneuver.LEFT, 300, "", "Rua", 0));
        Model c = live(snap(Status.CONFIRMED, Maneuver.RIGHT, 300, "", "Rua", 0));
        assertEquals(a.eventKey(), b.eventKey());
        assertNotEquals(a, b);
        assertNotEquals(b.eventKey(), c.eventKey());
        assertEquals(a, live(snap(Status.CONFIRMED, Maneuver.LEFT, 320, "", "Rua", 0)));
    }

    @Test public void codigoDesconhecidoNuncaViraDirecao() {
        assertEquals(Maneuver.UNKNOWN, Maneuver.ofCode(99));
        assertEquals(Maneuver.UNKNOWN, Maneuver.ofCode(-1));
        assertEquals(Status.ENDED, NavigationSnapshot.statusOfCode(42));
    }
}
