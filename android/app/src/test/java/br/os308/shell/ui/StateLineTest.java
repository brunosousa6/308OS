package br.os308.shell.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import br.os308.shell.widget.StateLine;
import br.os308.shell.widget.StateLine.Variant;
import org.junit.Test;

public class StateLineTest {
    @Test public void headlinePorVariante() {
        assertEquals("Sem dados", StateLine.headline(Variant.EMPTY));
        assertEquals("Indisponível", StateLine.headline(Variant.UNAVAILABLE));
        assertEquals("Carregando…", StateLine.headline(Variant.LOADING));
        assertEquals("Simulado", StateLine.headline(Variant.SIMULATED));
    }

    @Test public void tituloPersonalizadoEMotivo() {
        assertEquals("Sem viagem em andamento", StateLine.headline(Variant.EMPTY, "Sem viagem em andamento"));
        assertEquals("Sem dados", StateLine.headline(Variant.EMPTY, "  "));
        assertEquals("Sem dados", StateLine.headline(Variant.EMPTY, null));
        assertNull(StateLine.reason(null));
        assertNull(StateLine.reason("  "));
        assertEquals("x", StateLine.reason(" x "));
    }
}
