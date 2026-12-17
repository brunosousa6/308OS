package br.os308.shell.fuel;

import static org.junit.Assert.*;

import org.junit.Test;

public class TankEstimatorTest {
    @Test public void semPontoDePartidaNaoHaNivel() {
        TankEstimator t = new TankEstimator(60);
        assertNull(t.level());
        assertFalse(t.added(20));
        t.consumed(5, true);
        assertNull(t.level());
    }

    @Test public void faixaCresceEUmTanqueCheioRecomeca() {
        TankEstimator t = new TankEstimator(60);
        t.full();
        t.consumed(30, true);
        TankEstimator.Level l = t.level();
        assertEquals(30, l.liters, 0.01); assertEquals(4.4, l.high - l.liters, 0.01);
        assertTrue(l.label(), l.label().endsWith("calculado"));
        TankEstimator raw = new TankEstimator(60);
        raw.full(); raw.consumed(30, false);
        assertTrue(raw.level().high > l.high);
        for (int i = 0; i < 30; i++) { raw.added(20); raw.consumed(20, false); }
        assertNull("erro acumulado demais some", raw.level());
        raw.full();
        assertEquals(58, raw.level().low, 0.01);
    }

    @Test public void autonomiaSoConfere() {
        TankEstimator t = new TankEstimator(60);
        t.full(); t.consumed(30, true);
        assertEquals(TankEstimator.Check.COERENTE, t.check(300.0, 10.0));
        assertEquals(TankEstimator.Check.DIVERGE, t.check(50.0, 10.0));
        assertEquals(30, t.level().liters, 0.01);
        assertEquals(TankEstimator.Check.SEM_DADO, t.check(null, 10.0));
        assertTrue(TankEstimator.refuelSuspected(90.0, 400.0, true));
        assertFalse(TankEstimator.refuelSuspected(90.0, 400.0, false));
        assertFalse(TankEstimator.refuelSuspected(130.0, 140.0, true));
    }

    @Test public void salvarRestaurarELixo() {
        TankEstimator t = new TankEstimator(60), u = new TankEstimator(60);
        assertTrue(t.measured(22.5));
        assertEquals("22 L · lido do carro", new TankEstimator.Level(21, 23, 22.4, 60, true).label());
        assertTrue(u.load(t.save()));
        assertFalse("restaurado não é leitura", u.level().measured);
        for (String s : new String[] {"", "x", "1;50.000;10;1", "1;60.000;NaN;1", "1;60.000;99;1", "1;60.000;10"}) assertFalse(s, u.load(s));
        assertNull(u.level());
        assertFalse(t.measured(90)); assertFalse(t.measured(Double.NaN));
    }
}
