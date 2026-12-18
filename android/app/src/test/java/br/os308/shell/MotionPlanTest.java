package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.core.Motion;

/**
 * C31: plano de movimento puro — qual animação, em que modo (normal, dirigindo, leve) — e o padrão único de tempos
 * (toque 110, entrada 160, cartão 220, saída 90, condução 100, deslize 24 dp). Sem android.*: roda na JVM.
 */
public class MotionPlanTest {
    @Test
    public void padraoUnicoDeTempos() {
        assertEquals(110, Motion.Time.TOUCH);
        assertEquals(160, Motion.Time.ENTER);
        assertEquals(220, Motion.Time.CARD);
        assertEquals(90, Motion.Time.EXIT);
        assertEquals(100, Motion.Time.DRIVE);
        assertEquals(24, Motion.Time.SLIDE_DP);
    }

    @Test
    public void entradaNormalDeslizaEm160() {
        Motion.Plan p = Motion.Plan.enter(false, false);
        assertTrue(p.animated);
        assertTrue(p.slide);
        assertEquals(Motion.Time.ENTER, p.duration);
    }

    @Test
    public void dirigindoSoTransparenciaEm100() {
        Motion.Plan p = Motion.Plan.enter(true, false);
        assertTrue(p.animated);
        assertFalse(p.slide);
        assertEquals(Motion.Time.DRIVE, p.duration);
    }

    @Test
    public void modoLeveNadaAnima() {
        assertFalse(Motion.Plan.enter(false, true).animated);
        assertFalse(Motion.Plan.enter(true, true).animated);   // leve ganha de dirigindo
        assertFalse(Motion.Plan.exit(true).animated);
        assertFalse(Motion.Plan.touch(true).animated);
        assertFalse(Motion.Plan.card(true).animated);
    }

    @Test
    public void saidaSempreSoTransparenciaEm90() {
        Motion.Plan p = Motion.Plan.exit(false);
        assertTrue(p.animated);
        assertFalse(p.slide);
        assertEquals(Motion.Time.EXIT, p.duration);
    }

    @Test
    public void toqueEm110ECartaoEm220() {
        Motion.Plan t = Motion.Plan.touch(false);
        assertTrue(t.animated);
        assertTrue(t.slide);
        assertEquals(Motion.Time.TOUCH, t.duration);
        Motion.Plan c = Motion.Plan.card(false);
        assertTrue(c.animated);
        assertTrue(c.slide);
        assertEquals(Motion.Time.CARD, c.duration);
    }

    @Test
    public void nadaDuraMaisQueUmCartao() {   // troca rápida: tudo termina logo, opaco e na posição zero
        long max = Math.max(Math.max(Motion.Time.ENTER, Motion.Time.CARD),
                Math.max(Motion.Time.TOUCH, Math.max(Motion.Time.EXIT, Motion.Time.DRIVE)));
        assertEquals(220, max);
        assertTrue("a antiga sai antes de a nova terminar de entrar", Motion.Time.EXIT < Motion.Time.ENTER);
    }
}
