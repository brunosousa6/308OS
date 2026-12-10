package br.os308.shell.vehicle.command;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import br.os308.shell.core.RomFeatures;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

/** A permissão local só existe com a flag da ROM em "pilot" E o consentimento do usuário; o build continua fechando tudo. */
public class RealModeGateTest {
    private static RomFeatures rom(String v) {
        String j = "{\"schema\":1,\"rom\":\"7.1-0.6-integrado\",\"features\":{\"raise_trip_query\":\"" + v + "\"}}";
        return RomFeatures.parse(j.getBytes(StandardCharsets.UTF_8));
    }

    private static final RealModeGate.LocalPermission YES = new RealModeGate.LocalPermission() {
        @Override public boolean explicitlyGranted() { return true; }
    };

    @Test public void romDesligadaNegaMesmoComConsentimento() {
        assertFalse(RealModeGate.tripQueryPermission(rom("off"), YES).explicitlyGranted());
    }

    @Test public void semRomOuSemConsentimentoNega() {
        assertFalse(RealModeGate.tripQueryPermission(null, YES).explicitlyGranted());
        assertFalse(RealModeGate.tripQueryPermission(rom("pilot"), null).explicitlyGranted());
        assertFalse(RealModeGate.tripQueryPermission(rom("pilot"), RealModeGate.DENIED).explicitlyGranted());
    }

    @Test public void romPilotoMaisConsentimentoConcedeMasBuildSegueFechado() {
        RealModeGate.LocalPermission p = RealModeGate.tripQueryPermission(rom("pilot"), YES);
        assertTrue(p.explicitlyGranted());
        assertFalse("BUILD_ALLOWS_REAL=false fecha o modo real", RealModeGate.open(RealModeGate.BUILD_ALLOWS_REAL, p));
    }

    @Test public void consentimentoRevogadoFechaNaHora() {
        final boolean[] grant = {true};
        RealModeGate.LocalPermission user = new RealModeGate.LocalPermission() {
            @Override public boolean explicitlyGranted() { return grant[0]; }
        };
        RealModeGate.LocalPermission p = RealModeGate.tripQueryPermission(rom("pilot"), user);
        assertTrue(p.explicitlyGranted());
        grant[0] = false;
        assertFalse(p.explicitlyGranted());
    }
}
