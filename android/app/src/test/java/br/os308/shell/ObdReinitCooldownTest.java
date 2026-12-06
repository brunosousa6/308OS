package br.os308.shell;

import static org.junit.Assert.assertEquals;

import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.SignalBank;
import org.junit.Test;

/** Campo 2026-12-06: reinit que devolveu dados permite o próximo em 15 s; infrutífero mantém 60 s. */
public class ObdReinitCooldownTest {
    @Test public void primeiroReinitUsaCooldownLongo() {
        assertEquals(Obd2VehicleProvider.REINIT_COOLDOWN_MS,
                Obd2VehicleProvider.reinitCooldownMs(SignalBank.NEVER, 1_000));
    }
    @Test public void reinitAnteriorQueTrouxeDadosUsaCooldownCurto() {
        assertEquals(Obd2VehicleProvider.REINIT_FAST_COOLDOWN_MS,
                Obd2VehicleProvider.reinitCooldownMs(10_000, 25_000));
    }
    @Test public void reinitAnteriorSemDadosDepoisMantemCooldownLongo() {
        assertEquals(Obd2VehicleProvider.REINIT_COOLDOWN_MS,
                Obd2VehicleProvider.reinitCooldownMs(10_000, 9_000));
        assertEquals(Obd2VehicleProvider.REINIT_COOLDOWN_MS,
                Obd2VehicleProvider.reinitCooldownMs(10_000, SignalBank.NEVER));
    }
}
