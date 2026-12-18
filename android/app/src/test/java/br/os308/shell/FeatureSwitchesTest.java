package br.os308.shell;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.core.Prefs;

/**
 * T01 (contrato 1.1.0 REV02): as funções novas C36 (Tanque calculado) e C39 (Caixa CAN) nascem DESLIGADAS de fábrica,
 * com chave visível em Ajustes; ligar/desligar persiste. Prefs precisa de Context (indisponível na JVM), então o teste
 * vai no núcleo estático sobre KeyValueStore — a MESMA lógica que os métodos de instância usam.
 */
public class FeatureSwitchesTest {
    @Test public void instalacaoNovaNasceComAsDuasChavesDesligadas() {
        Onda4aTestStore s = new Onda4aTestStore();   // Prefs vazias
        assertFalse("tanque calculado (C36) desligado de fábrica", Prefs.tankEnabled(s));
        assertFalse("caixa CAN (C39) desligada de fábrica", Prefs.canBoxEnabled(s));
    }

    @Test public void ligarEDesligarOTanqueCalculadoPersiste() {
        Onda4aTestStore s = new Onda4aTestStore();
        Prefs.setTankEnabled(s, true);
        assertTrue(Prefs.tankEnabled(s));
        Prefs.setTankEnabled(s, false);
        assertFalse(Prefs.tankEnabled(s));
    }

    @Test public void ligarEDesligarACaixaCanPersiste() {
        Onda4aTestStore s = new Onda4aTestStore();
        Prefs.setCanBoxEnabled(s, true);
        assertTrue("a chave gravada é a documentada (canbox_enabled)", s.getBool("canbox_enabled", false));
        assertTrue(Prefs.canBoxEnabled(s));
        Prefs.setCanBoxEnabled(s, false);
        assertFalse(Prefs.canBoxEnabled(s));
    }

    @Test public void chavesIndependentesENomesDeFabrica() {
        Onda4aTestStore s = new Onda4aTestStore();
        Prefs.setTankEnabled(s, true);
        assertFalse("ligar o tanque não liga a caixa", Prefs.canBoxEnabled(s));
        assertTrue("a chave gravada é a documentada (tank_enabled)", s.getBool("tank_enabled", false));
        assertFalse("a chave da caixa segue desligada (canbox_enabled)", s.getBool("canbox_enabled", false));
    }
}
