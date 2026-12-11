package br.os308.shell.widget;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Cockpit V3 (etapa 4): entrada direta no dividido abre em Minha viagem; Computador original e Motor seguem selecionáveis. */
public class AaTripColumnViewTest {
    @Test public void padraoEViagem() {
        assertEquals(1, AaTripColumn.viewFor("viagem"));
        assertEquals(1, AaTripColumn.viewFor(null));
        assertEquals(1, AaTripColumn.viewFor("lixo"));
    }

    @Test public void bordoEMotorContinuamSelecionaveis() {
        assertEquals(0, AaTripColumn.viewFor("bordo"));
        assertEquals(2, AaTripColumn.viewFor("motor"));
    }

    @Test public void duracaoEMotorRowIntactos() {
        assertEquals("1h05", AaTripColumn.duration(65 * 60000L));
        assertEquals(2, AaTripColumn.motorRowForDisplay(1));
    }
}
