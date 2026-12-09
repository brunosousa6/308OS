package br.os308.shell.screens;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import br.os308.shell.vehicle.ObdCause;
import br.os308.shell.vehicle.ObdLinkState;

/** O-08: a tela mostra "OBD em uso por outra instância", não erro genérico; os outros casos seguem iguais. */
public class ObdPauseOwnerTest {
    @Test public void outraInstanciaTemTextoPropio() {
        assertEquals("OBD em uso por outra instância", ObdPause.note(ObdLinkState.OTHER_INSTANCE, ObdCause.OTHER_INSTANCE));
        assertEquals(ObdPause.PAUSED, ObdPause.note(ObdLinkState.CALL_ACTIVE, ObdCause.CALL_ACTIVE));
        assertNull(ObdPause.note(ObdLinkState.CONNECTED, ObdCause.UNKNOWN));
    }

    @Test public void falhaDaTravaELegadoNaoViramOutraInstancia() {
        assertEquals(ObdPause.LOCK_UNAVAILABLE, ObdPause.note(ObdLinkState.OTHER_INSTANCE, ObdCause.OWNER_LOCK_UNAVAILABLE));
        assertEquals(ObdPause.LEGACY, ObdPause.note(ObdLinkState.OTHER_INSTANCE, ObdCause.LEGACY_PROCESS));
    }
}
