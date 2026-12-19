package br.os308.shell;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.core.Prefs;

/** C22: a chave "Radares" nasce DESLIGADA de fábrica (contrato 1.1.0 REV02), independente das outras; ligar/desligar persiste. */
public class RadarSwitchTest {
    @Test public void nasceDesligada() {
        assertFalse(Prefs.radarEnabled(new Onda4aTestStore()));
    }

    @Test public void ligarEDesligarPersisteComChaveDocumentada() {
        Onda4aTestStore s = new Onda4aTestStore();
        Prefs.setRadarEnabled(s, true);
        assertTrue(s.getBool("radar_enabled", false));
        assertTrue(Prefs.radarEnabled(s));
        Prefs.setRadarEnabled(s, false);
        assertFalse(Prefs.radarEnabled(s));
    }

    @Test public void chavesIndependentes() {
        Onda4aTestStore s = new Onda4aTestStore();
        Prefs.setRadarEnabled(s, true);
        assertFalse(Prefs.tankEnabled(s));
        assertFalse(Prefs.canBoxEnabled(s));
        assertFalse(Prefs.diaryHomeEnabled(s));
    }
}
