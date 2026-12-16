package br.os308.shell.audio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.audio.SmartVolumeCoordinator.Mode;
import br.os308.shell.audio.SmartVolumeCoordinator.Source;

/** T10 gap 4: Smart Audio sem velocidade fresca (speedFresh=false) nao ajusta; controle com fresh=true ajusta. */
public class SmartVolumeSpeedFreshNegativeTest {
    private int calls;
    private int last = Integer.MIN_VALUE;

    private SmartVolumeCoordinator mk() {
        SmartVolumeCoordinator c = new SmartVolumeCoordinator(s -> { calls++; last = s; return true; });
        c.setMode(Mode.HIGH);
        return c;
    }

    @Test public void semVelocidadeFresca_naoAjustaNemChamaSaida() {
        SmartVolumeCoordinator c = mk();
        long t = 10_000;
        for (int i = 0; i < 10; i++) { c.tick(t, Source.AA, 80, false, false, false); t += 2000; }
        assertEquals(0, c.offset());
        assertEquals(0, calls);
        assertEquals(Integer.MIN_VALUE, last);
    }

    @Test public void controle_comVelocidadeFresca_ajusta() {
        SmartVolumeCoordinator c = mk();
        long t = 10_000;
        for (int i = 0; i < 10; i++) { c.tick(t, Source.AA, 80, true, false, false); t += 2000; }
        assertTrue(c.offset() > 0);
        assertTrue(calls > 0);
    }
}
