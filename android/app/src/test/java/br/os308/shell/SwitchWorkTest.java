package br.os308.shell;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;

import br.os308.shell.core.Motion;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** F18: o que a reexibição de uma aba já montada deixa de fazer. */
public class SwitchWorkTest {
    @Test public void entradaAnimaSoNaPrimeiraExibicao() {
        Motion.FirstShow f = new Motion.FirstShow();
        assertTrue(f.take(false));
        assertFalse(f.take(false));
        f.reset();   // tela remontada (tema)
        assertTrue(f.take(false));
    }

    @Test public void dirigindoNuncaAnima() {
        Motion.FirstShow f = new Motion.FirstShow();
        assertFalse(f.take(true));
        assertFalse(f.take(false));   // a primeira exibição já passou
    }

    @Test public void semMudancaNaoRedesenha() {
        Motion.Unchanged u = new Motion.Unchanged();
        assertTrue(u.changed(new ArrayList<>(Arrays.asList("a", "b"))));
        assertFalse(u.changed(new ArrayList<>(Arrays.asList("a", "b"))));
        assertTrue(u.changed(new ArrayList<>(Arrays.asList("b", "a"))));
        u.reset();
        assertTrue(u.changed(new ArrayList<>(Arrays.asList("b", "a"))));
    }

    @Test public void alturaDoConteudoSegueABarraDeAbas() {
        assertEquals(400, Motion.heightAfterBar(400, true, true, 68));
        assertEquals(332, Motion.heightAfterBar(400, false, true, 68));
        assertEquals(468, Motion.heightAfterBar(400, true, false, 68));
    }
}
