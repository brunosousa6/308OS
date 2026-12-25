package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import br.os308.shell.core.DriveMode;

import org.junit.Test;

/** Onda 4b: modo condução (histerese, dado ausente, bloqueios). */
public class Onda4bDriveModeTest {
    @Test public void automaticoLigaAcimaDeOitoEMantemNaFaixaIntermediaria() {
        DriveMode d = new DriveMode();
        assertFalse(d.update(DriveMode.AUTO, 7.9f, true, 0));
        assertTrue(d.update(DriveMode.AUTO, 8.1f, true, 1000));
        assertTrue(d.update(DriveMode.AUTO, 5f, true, 2000));   // entre 3 e 8: mantém
    }

    @Test public void desligaSoDepoisDeQuatroSegundosParado() {
        DriveMode d = new DriveMode();
        d.update(DriveMode.AUTO, 50f, true, 0);
        assertTrue(d.update(DriveMode.AUTO, 0f, true, 1000));    // começa a contar
        assertTrue(d.update(DriveMode.AUTO, 0f, true, 4900));    // 3,9 s
        assertFalse(d.update(DriveMode.AUTO, 0f, true, 5000));   // 4,0 s
    }

    @Test public void andarDeNovoZeraAContagemDeParada() {
        DriveMode d = new DriveMode();
        d.update(DriveMode.AUTO, 50f, true, 0);
        d.update(DriveMode.AUTO, 0f, true, 1000);
        d.update(DriveMode.AUTO, 20f, true, 3000);               // voltou a andar
        assertTrue(d.update(DriveMode.AUTO, 0f, true, 5500));    // nova contagem desde 5500
        assertTrue(d.update(DriveMode.AUTO, 0f, true, 9000));
        assertFalse(d.update(DriveMode.AUTO, 0f, true, 9500));
    }

    @Test public void velocidadeDesconhecidaOuAntigaMantemEstadoSemInventarParada() {
        DriveMode d = new DriveMode();
        d.update(DriveMode.AUTO, 60f, true, 0);
        assertTrue(d.update(DriveMode.AUTO, null, false, 100_000));
        assertTrue(d.update(DriveMode.AUTO, 0f, false, 200_000));   // dado velho com valor 0 não vale
        assertTrue(d.active());
        DriveMode e = new DriveMode();
        assertFalse(e.update(DriveMode.AUTO, null, false, 0));      // nunca liga sem dado
    }

    @Test public void ligadoEDesligadoIgnoramVelocidade() {
        DriveMode d = new DriveMode();
        assertTrue(d.update(DriveMode.ON, 0f, true, 0));
        assertFalse(d.update(DriveMode.OFF, 120f, true, 10));
        assertFalse(d.active());
    }

    @Test public void modosInvalidosViramAutomaticoECicla() {
        assertEquals(DriveMode.AUTO, DriveMode.sanitizeMode(99));
        assertEquals(DriveMode.AUTO, DriveMode.sanitizeMode(-1));
        assertEquals(DriveMode.ON, DriveMode.nextMode(DriveMode.AUTO));
        assertEquals(DriveMode.OFF, DriveMode.nextMode(DriveMode.ON));
        assertEquals(DriveMode.AUTO, DriveMode.nextMode(DriveMode.OFF));
    }

    @Test public void bloqueiaSoConfiguracaoComModoAtivoEOpcaoLigada() {
        assertTrue(DriveMode.screenBlocked(true, true, "settings"));
        assertTrue(DriveMode.screenBlocked(true, true, "theme"));
        for (String key : new String[] {"settings_appearance", "settings_connections", "settings_trips", "settings_sound", "settings_original", "settings_advanced", "sound_advanced", "maint", "profiles", "calib"})
            assertTrue(key, DriveMode.screenBlocked(true, true, key));
        assertFalse(DriveMode.screenBlocked(true, false, "settings"));
        assertFalse(DriveMode.screenBlocked(false, true, "settings"));
        for (String k : new String[] {"home", "nav", "music", "auto", "trip", "apps", "bluetooth", "parking", "radio", "diag", "obd", "phone", "tyres"})
            assertFalse(k, DriveMode.screenBlocked(true, true, k));   // nada essencial é bloqueado
        assertTrue(DriveMode.screenBlocked(true, true, "eq"));      // Audio Studio é edição; resumo segue no card da Home
        assertFalse(DriveMode.allowEntryAnimation(true));
        assertTrue(DriveMode.allowEntryAnimation(false));
    }

    @Test public void silencioDepoisDoZeroTerminaAContagemDeParada() {
        DriveMode d = new DriveMode();
        assertTrue(d.update(DriveMode.AUTO, 50f, true, 0));
        assertTrue(d.update(DriveMode.AUTO, 0f, true, 1000));
        assertTrue(d.update(DriveMode.AUTO, null, false, 4900));    // o CAN só avisa mudança: calou no zero
        assertFalse(d.update(DriveMode.AUTO, null, false, 5000));
    }

    @Test public void silencioEmBaixaVelocidadeNaoViraParada() {
        DriveMode d = new DriveMode();
        assertTrue(d.update(DriveMode.AUTO, 50f, true, 0));
        assertTrue(d.update(DriveMode.AUTO, 2f, true, 1000));
        assertTrue(d.update(DriveMode.AUTO, null, false, 60_000));
    }
}
