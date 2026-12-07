package br.os308.shell;

import static org.junit.Assert.*;

import org.junit.Test;

import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.SignalBank;

/**
 * Campo 2026-12-07 (0.6.2, carro rodando, ELM em KWP "A5"): 5 de 5 reinits deram UNABLE TO CONNECT na 1ª busca e
 * voltaram na seguinte, mas a seguinte só vinha ~9 s depois (recuo de carro desligado). Com DATA recente, reprova rápido.
 */
public class ObdNoEcuWaitTest {
    @Test public void recentDataRetriesFast() {
        assertEquals(Obd2VehicleProvider.NO_ECU_FAST_RETRY_MS, Obd2VehicleProvider.noEcuWaitMs(5, 100_000, 80_000));
        assertEquals(Obd2VehicleProvider.NO_ECU_FAST_RETRY_MS, Obd2VehicleProvider.noEcuWaitMs(5, 100_000, 100_000 - Obd2VehicleProvider.NO_ECU_RECENT_DATA_MS));
    }

    @Test public void silentCarKeepsExponentialBackoff() {
        assertEquals(1000, Obd2VehicleProvider.noEcuWaitMs(1, 100_000, SignalBank.NEVER));
        assertEquals(8000, Obd2VehicleProvider.noEcuWaitMs(4, 100_000, SignalBank.NEVER));
        assertEquals(10_000, Obd2VehicleProvider.noEcuWaitMs(9, 100_000, SignalBank.NEVER));
        assertEquals("DATA antigo: carro desligado", 10_000, Obd2VehicleProvider.noEcuWaitMs(9, 200_000, 100_000));
    }

    @Test public void fastRetryNeverLongerThanBackoff() {
        assertEquals(1000, Obd2VehicleProvider.noEcuWaitMs(1, 100_000, 99_000));
    }
}
