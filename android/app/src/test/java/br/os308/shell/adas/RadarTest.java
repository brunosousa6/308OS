package br.os308.shell.adas;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

import br.os308.shell.adas.RearWatch.Level;
import br.os308.shell.kit.KitPacket.Target;

/** Cenários SIMULADOS. O radar de verdade ainda não foi visto. */
public class RadarTest {
    private final RearWatch w = new RearWatch();
    private long t = 0;

    private static List<Target> one(char side, double m, double kmh) { return Collections.singletonList(new Target(side, m, kmh, 0)); }

    private Level[] step(List<Target> l, Double own, Boolean left, Boolean right) { t += 100; return w.update(l, t, own, left, right, t); }

    @Test public void motoChegandoPelaEsquerdaAcendeSoAEsquerda() {
        assertEquals("uma leitura só não basta", Level.CLEAR, step(one('e', 20, 30), 60.0, false, false)[0]);
        Level[] l = step(one('e', 19, 30), 60.0, false, false);
        assertEquals(Level.PRESENT, l[0]);
        assertEquals(Level.CLEAR, l[1]);
    }

    @Test public void comPiscaDaqueleLadoAvisa() {
        step(one('d', 12, 25), 60.0, false, true);
        assertEquals(Level.WARN, step(one('d', 11, 25), 60.0, false, true)[1]);
        w.reset();
        step(one('d', 12, 25), 60.0, true, false);
        assertEquals("pisca do outro lado", Level.PRESENT, step(one('d', 11, 25), 60.0, true, false)[1]);
        w.reset();
        step(one('d', 12, 25), 60.0, null, null);
        assertEquals("pisca desconhecido nunca vira som", Level.PRESENT, step(one('d', 11, 25), 60.0, null, null)[1]);
    }

    @Test public void radarMudoNuncaEhLivre() {
        assertArrayEquals(new Level[] {Level.NO_DATA, Level.NO_DATA}, step(null, 60.0, true, true));
        assertArrayEquals(new Level[] {Level.CLEAR, Level.CLEAR}, step(Collections.<Target>emptyList(), 60.0, true, true));
    }

    @Test public void quemFicaParaTrasOuLongeNaoAvisa() {
        for (int i = 0; i < 5; i++) assertEquals(Level.CLEAR, step(one('e', 10, -20), 60.0, true, false)[0]);
        for (int i = 0; i < 5; i++) assertEquals("80 m a 20 km/h: 14 s", Level.CLEAR, step(one('e', 80, 20), 60.0, true, false)[0]);
    }

    @Test public void transitoParadoCalaMasVelocidadeDesconhecidaNao() {
        for (int i = 0; i < 5; i++) assertEquals(Level.CLEAR, step(one('e', 6, 10), 5.0, true, false)[0]);
        w.reset();
        step(one('e', 6, 10), null, true, false);
        assertEquals(Level.WARN, step(one('e', 6, 10), null, true, false)[0]);
    }

    @Test public void seguraUmSegundoENaoPisca() {
        step(one('e', 10, 20), 60.0, false, false);
        step(one('e', 10, 20), 60.0, false, false);
        for (int i = 0; i < 11; i++) assertEquals(Level.PRESENT, step(Collections.<Target>emptyList(), 60.0, false, false)[0]);
        assertEquals(Level.CLEAR, step(Collections.<Target>emptyList(), 60.0, false, false)[0]);
    }

    @Test public void redesenharATelaNaoConfirma() {
        w.update(one('e', 10, 20), 100, 60.0, false, false, 100);
        assertEquals(Level.CLEAR, w.update(one('e', 10, 20), 100, 60.0, false, false, 150)[0]);
    }

    @Test public void frenteSoContaENuncaAvisa() {
        FrontTrial f = new FrontTrial();
        long n = 0;
        for (int i = 0; i < 20; i++) assertEquals(FrontTrial.Kind.MOVING, f.update(one('f', 15, 30), 60.0, n += 100));
        assertEquals("um episódio só", 1, f.movingEpisodes());
        assertEquals("placa: chega na nossa velocidade", FrontTrial.Kind.STATIONARY, f.update(one('f', 30, 60), 60.0, n += 100));
        assertEquals(1, f.stationaryEpisodes());
        n += 4000;
        f.update(one('f', 15, 30), 60.0, n);
        assertEquals(2, f.movingEpisodes());
        assertEquals(30, f.farthestMeters(), 0);
        assertEquals("sem velocidade não classifica", FrontTrial.Kind.NONE, f.update(one('f', 5, 60), null, n + 100));
        assertEquals("devagar não conta", FrontTrial.Kind.NONE, f.update(one('f', 2, 15), 10.0, n + 200));
        f.update(Arrays.asList(new Target('f', 20, -30, 0)), 60.0, n + 300);
        assertEquals(2, f.movingEpisodes());
    }
}
