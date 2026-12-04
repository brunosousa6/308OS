package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import br.os308.shell.media.RadioFavorites;

import org.junit.Test;

public class RadioFavoritesTest {
    @Test public void salvarRenomearRemoverOrdenar() {
        RadioFavorites f = new RadioFavorites();
        assertTrue(f.add(9850, "Rádio A"));
        assertTrue(f.add(10230, ""));
        assertTrue(f.add(8950, "C"));
        assertFalse(f.add(9850, "dup"));
        assertFalse(f.add(5000, "fora da faixa"));
        assertTrue(f.rename(1, "  Nova\n|;Estação  "));
        assertEquals("Nova Estação", f.get(1).name);
        assertEquals(2, f.move(1, 1));
        assertEquals(10230, f.get(2).freq);
        assertEquals(0, f.move(0, -1));   // já na ponta: não move
        assertEquals(2, f.move(2, 1));
        assertTrue(f.remove(0));
        assertFalse(f.remove(9));
        assertEquals(2, f.size());
        assertEquals(8950, f.get(0).freq);
    }

    @Test public void toggleAlterna() {
        RadioFavorites f = new RadioFavorites();
        assertTrue(f.toggle(9410));
        assertTrue(f.contains(9410));
        assertFalse(f.toggle(9410));
        assertEquals(0, f.size());
    }

    @Test public void persistenciaIdaEVolta() {
        Onda4aTestStore kv = new Onda4aTestStore();
        RadioFavorites f = new RadioFavorites();
        f.add(9850, "Rádio A");
        f.add(10230, "");
        f.save(kv);
        assertEquals("9850|Rádio A;10230|", kv.getString(RadioFavorites.KEY, null));
        RadioFavorites g = RadioFavorites.load(kv);
        assertEquals(f.all(), g.all());
    }

    @Test public void parseInvalidoDescartaItensRuins() {
        RadioFavorites f = RadioFavorites.parse("abc;9850|Ok;;99999|x;9850|dup;|;10230");
        assertEquals(2, f.size());
        assertEquals("9850|Ok;10230|", f.format());
        assertEquals(0, RadioFavorites.parse(null).size());
        assertEquals(0, RadioFavorites.parse("").size());
        assertEquals(0, RadioFavorites.parse("lixo|||;;").size());
    }

    @Test public void migraFormatoAntigoSoSemChaveNova() {
        Onda4aTestStore kv = new Onda4aTestStore();
        kv.putString(RadioFavorites.LEGACY_KEY, "9850,,10230,abc,99999,8750");
        RadioFavorites f = RadioFavorites.load(kv);
        assertEquals("9850|;10230|;8750|", f.format());
        kv.putString(RadioFavorites.KEY, "");   // usuário apagou tudo: não reimporta o antigo
        assertEquals(0, RadioFavorites.load(kv).size());
    }

    @Test public void limiteENomeLongo() {
        RadioFavorites f = new RadioFavorites();
        for (int i = 0; i < RadioFavorites.MAX + 5; i++) f.add(8750 + i * 10, "");
        assertEquals(RadioFavorites.MAX, f.size());
        f.rename(0, "123456789012345678901234567890");
        assertEquals(RadioFavorites.NAME_MAX, f.get(0).name.length());
    }
}
