package br.os308.shell;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.core.Prefs;

/**
 * T02 (C24, item 2): o aviso do diário do carro na Home nasce DESLIGADO de fábrica, com chave visível em Ajustes;
 * ligar/desligar persiste e não mexe nas outras chaves do contrato 1.1.0 REV02. Prefs precisa de Context
 * (indisponível na JVM), então o teste vai no núcleo estático sobre KeyValueStore — a MESMA lógica que os
 * métodos de instância usam.
 */
public class CarDiaryHomeSwitchTest {
    @Test public void instalacaoNovaNasceDesligada() {
        Onda4aTestStore s = new Onda4aTestStore();   // Prefs vazias
        assertFalse("aviso do diário na Home desligado de fábrica", Prefs.diaryHomeEnabled(s));
    }

    @Test public void ligarEDesligarPersiste() {
        Onda4aTestStore s = new Onda4aTestStore();
        Prefs.setDiaryHomeEnabled(s, true);
        assertTrue("a chave gravada é a documentada (diary_home_enabled)", s.getBool("diary_home_enabled", false));
        assertTrue(Prefs.diaryHomeEnabled(s));
        Prefs.setDiaryHomeEnabled(s, false);
        assertFalse(Prefs.diaryHomeEnabled(s));
    }

    @Test public void independenteDasOutrasChavesDoContrato() {
        Onda4aTestStore s = new Onda4aTestStore();
        Prefs.setDiaryHomeEnabled(s, true);
        assertFalse("ligar o aviso não liga o tanque (C36)", Prefs.tankEnabled(s));
        assertFalse("ligar o aviso não liga a caixa CAN (C39)", Prefs.canBoxEnabled(s));
    }
}
