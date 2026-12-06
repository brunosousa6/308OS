package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import br.os308.shell.core.Shortcuts;

import java.util.Arrays;
import java.util.List;

import org.junit.Test;

/** Onda 4b: atalhos configuráveis da Início. */
public class Onda4bShortcutsTest {
    @Test public void semPreferenciaUsaPadraoSeguro() {
        Onda4aTestStore s = new Onda4aTestStore();
        List<String> l = Shortcuts.load(s);
        assertEquals(Shortcuts.defaults(), l);
        assertTrue(l.size() <= Shortcuts.MAX);
        for (String id : l) assertTrue(id, Shortcuts.valid(id));
    }

    @Test public void listaVaziaGravadaFicaVaziaSemVoltarAoPadrao() {
        Onda4aTestStore s = new Onda4aTestStore();
        Shortcuts.save(s, Arrays.<String>asList());
        assertTrue(Shortcuts.load(s).isEmpty());
    }

    @Test public void descartaInvalidosDuplicadosEExcessoPreservandoOrdem() {
        List<String> l = Shortcuts.parse("s:nav, s:nav,s:inexistente,x:foo,a:,a:semponto,a:com.waze,s:settings,s:radio,s:eq,s:apps,s:trip");
        assertEquals(Arrays.asList("s:nav", "a:com.waze", "s:radio", "s:eq"), l);   // settings/inexistente fora; máx. 4
        assertEquals(Shortcuts.MAX, l.size());
    }

    @Test public void roundTripEPreferenciaCorrompidaNaoQuebra() {
        Onda4aTestStore s = new Onda4aTestStore();
        Shortcuts.save(s, Arrays.asList("a:com.spotify.music", "s:parking"));
        assertEquals(Arrays.asList("a:com.spotify.music", "s:parking"), Shortcuts.load(s));
        s.putString(Shortcuts.KEY, ",,;;<script>,a:com.x y,s:");
        assertTrue(Shortcuts.load(s).isEmpty());
    }

    @Test public void adicionarRemoverMoverRespeitamLimites() {
        List<String> l = Arrays.asList("s:nav", "s:radio");
        assertEquals(Arrays.asList("s:nav", "s:radio", "s:eq"), Shortcuts.add(l, "s:eq"));
        assertEquals(l, Shortcuts.add(l, "s:nav"));          // duplicado
        assertEquals(l, Shortcuts.add(l, "s:settings"));     // não permitido
        List<String> full = Arrays.asList("s:nav", "s:radio", "s:eq", "s:apps");
        assertEquals(full, Shortcuts.add(full, "s:trip"));   // cheio
        assertEquals(Arrays.asList("s:radio"), Shortcuts.remove(l, "s:nav"));
        assertEquals(Arrays.asList("s:radio", "s:nav"), Shortcuts.move(l, "s:nav", 1));
        assertEquals(l, Shortcuts.move(l, "s:nav", -1));     // já no topo
        assertEquals(l, Shortcuts.move(l, "s:radio", 1));    // já no fim
        assertEquals(l, Shortcuts.move(l, "s:xx", 1));
    }

    @Test public void alvoETipoDosIds() {
        assertTrue(Shortcuts.isApp("a:com.waze"));
        assertFalse(Shortcuts.isScreen("a:com.waze"));
        assertEquals("com.waze", Shortcuts.target("a:com.waze"));
        assertEquals("Carro", Shortcuts.screenLabel("trip"));
        assertFalse(Shortcuts.screenKeys().contains("settings"));
        assertFalse(Shortcuts.screenKeys().contains("theme"));
    }
}
