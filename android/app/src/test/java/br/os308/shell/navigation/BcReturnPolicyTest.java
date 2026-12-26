package br.os308.shell.navigation;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * C12 — botão do computador de bordo: o Shell volta à tela atual quando com.nwd.can.setting sobe sozinho (tecla 56).
 * Relógio injetado e instâncias frescas (a compartilhada por {@code get()} fica intocada). Implementado, aguardando
 * homologação física; o visor do painel não é afetado (a tecla segue para a NWD normalmente).
 */
public class BcReturnPolicyTest {
    private static final long T = 1_000_000L;

    /** Decisão padrão: app do BC subindo com o Shell no topo e pref ligada. */
    private static boolean decide(BcReturnPolicy p, long nowMs) {
        return p.shouldReturn(BcReturnPolicy.BC_PACKAGE, 0, true, nowMs);
    }

    @Test public void c01SubiuSozinhoRetorna() {
        assertTrue(decide(new BcReturnPolicy(), T));
        BcReturnPolicy noLimite = new BcReturnPolicy();   // saiu do primeiro plano há exatamente 1500 ms: ainda vale
        assertTrue(noLimite.shouldReturn(BcReturnPolicy.BC_PACKAGE, BcReturnPolicy.MAX_FOREGROUND_AGE_MS, true, T));
    }

    @Test public void c02ShellLancouNaoRetorna() {
        BcReturnPolicy p = new BcReturnPolicy();
        p.recordShellLaunch(BcReturnPolicy.BC_PACKAGE, T);   // usuário abriu o menu do carro pelo 308 OS
        assertFalse(decide(p, T + 500));
        assertTrue(decide(p, T + BcReturnPolicy.SHELL_LAUNCH_GRACE_MS));   // carência de 5 s vencida: volta a devolver
    }

    @Test public void c03ShellNaoEstavaNoTopoNaoRetorna() {
        BcReturnPolicy p = new BcReturnPolicy();
        assertFalse(p.shouldReturn(BcReturnPolicy.BC_PACKAGE, BcReturnPolicy.MAX_FOREGROUND_AGE_MS + 1, true, T));
        assertFalse(p.shouldReturn(BcReturnPolicy.BC_PACKAGE, 60_000, true, T));
    }

    @Test public void c04OutroPacoteNaoDevolveENaoArmaCarencia() {
        BcReturnPolicy p = new BcReturnPolicy();
        assertFalse(p.shouldReturn("com.nwd.radio", 0, true, T));   // só o app do BC (com.nwd.can.setting) conta
        assertFalse(p.shouldReturn(null, 0, true, T));              // extras ilegíveis: falha fechada
        p.recordShellLaunch("com.nwd.radio", T);                   // abrir OUTRO app pelo Shell não arma a carência do BC
        assertTrue(decide(p, T + 100));
    }

    @Test public void c05ToqueDuploRapidoDevolveNasDuasVezes() {
        BcReturnPolicy p = new BcReturnPolicy();
        assertTrue(decide(p, T));
        assertTrue(decide(p, T + 200));
        assertTrue(decide(p, T + 700));
    }

    @Test public void c05AntiLoopParaDepoisDoTetoEVoltaQuandoAJanelaVence() {
        BcReturnPolicy p = new BcReturnPolicy();
        for (int i = 0; i < BcReturnPolicy.MAX_RETURNS; i++) assertTrue(decide(p, T + i * 100));
        assertFalse(decide(p, T + BcReturnPolicy.RETURN_WINDOW_MS - 1));   // 5º na janela: para
        assertTrue(decide(p, T + BcReturnPolicy.RETURN_WINDOW_MS));        // o 1º saiu da janela: devolve de novo
    }

    @Test public void c06PrefDesligadaNaoRetornaNemConsomeTeto() {
        BcReturnPolicy p = new BcReturnPolicy();
        assertFalse(p.shouldReturn(BcReturnPolicy.BC_PACKAGE, 0, false, T));   // bc_keep_shell = false
        assertTrue(decide(p, T + 1));                                          // e não consumiu o anti-loop
    }
}
