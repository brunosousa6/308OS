package br.os308.shell.screens;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** A vc119 fechava ao abrir Viagens: o Diário é -1 e o código lia a posição -1 do vetor. */
public class HistoryChartChoiceTest {
    private static final int DAILY = -1;

    @Test public void diarioPadraoNaoLeOVetor() {
        assertEquals(DAILY, HistoryScreen.resolveChart(DAILY, new boolean[6]));
        assertEquals(DAILY, HistoryScreen.resolveChart(DAILY, new boolean[] {true, true, true, true, true, true}));
    }

    @Test public void semDadoCaiNoPrimeiroComDadoNaOrdemDaTela() {
        assertEquals(DAILY, HistoryScreen.resolveChart(3, new boolean[6]));
        assertEquals("ordem 0, 2, 1", 2, HistoryScreen.resolveChart(3, new boolean[] {false, true, true, false, false, false}));
    }

    @Test public void valorForaDaFaixaViraDiario() {
        assertEquals(DAILY, HistoryScreen.resolveChart(9, new boolean[6]));
        assertEquals(DAILY, HistoryScreen.resolveChart(-5, new boolean[6]));
        assertEquals(1, HistoryScreen.resolveChart(1, new boolean[] {false, true, false, false, false, false}));
    }
}
