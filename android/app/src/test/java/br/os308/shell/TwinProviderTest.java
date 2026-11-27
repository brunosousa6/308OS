package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.vehicle.DataHealth;
import br.os308.shell.vehicle.NwdVehicleProvider;
import br.os308.shell.vehicle.TwinReplayProvider;
import br.os308.shell.vehicle.VehicleProvider;
import br.os308.shell.vehicle.VehicleSnapshot;

/** Provider de replay do Digital Twin: o que a tela de veículo do Shell recebe (somente leitura, sempre simulado). */
public class TwinProviderTest {
    private static final long T0 = 1_700_000_000_000L;

    private static TwinReplayProvider provider() throws Exception {
        return new TwinReplayProvider(TwinParityTest.scenario("short_trip"));
    }

    /** Lê a 1 Hz (como o VehicleApi) de from (exclusive) até to (inclusive); devolve o último snapshot. */
    private static VehicleSnapshot advance(TwinReplayProvider p, long from, long to) {
        VehicleSnapshot s = null;
        for (long t = from + 1000; t <= to; t += 1000) s = p.read(T0 + t);
        return s;
    }

    @Test
    public void cenarioEmpacotadoComoRecursoCarrega() {
        TwinReplayProvider p = new TwinReplayProvider("short_trip");
        assertEquals(p.description(), VehicleProvider.Status.AVAILABLE, p.status());
        assertTrue(p.isSimulated());
        assertFalse(p.description(), p.description().contains("SIMULADO — SIMULADO"));   // prefixo não duplica
        assertEquals("twin_replay", p.id());
        TwinReplayProvider missing = new TwinReplayProvider("nao_existe");
        assertEquals(VehicleProvider.Status.UNAVAILABLE, missing.status());   // indisponível honesto, sem dados falsos
        assertNull(missing.read(T0));
    }

    @Test
    public void cenarioCurtoNoSnapshot() throws Exception {
        TwinReplayProvider p = provider();
        VehicleSnapshot s = p.read(T0);                       // t = 0: nada recebido
        assertTrue(s.simulated);
        assertEquals("twin_replay", s.source);
        assertNull(s.speedKmh);
        assertTrue(s.noData.contains("speed_kmh"));
        assertTrue(DataHealth.describe(s).startsWith("SEM DADOS"));

        s = p.read(T0 + 1000);                                // ZERO válido ≠ indisponível
        assertEquals(0f, s.speedKmh, 0f);
        assertEquals(0f, s.rpm, 0f);
        assertNull(s.instantConsumptionL100);
        assertTrue(s.unavailable.contains("instant_consumption_l100"));
        assertEquals(Boolean.TRUE, s.accOn);
        assertEquals(Boolean.FALSE, s.doors.trunk);

        s = advance(p, 1000, 14000);                          // movimento
        assertEquals(45f, s.speedKmh, 0.01f);
        assertEquals(2550f, s.rpm, 0.01f);
        assertTrue(s.stale.isEmpty());
        assertTrue(p.eventsLine().contains("volante: NEXT"));
        assertTrue(p.eventsLine().contains("volume: 15"));
    }

    @Test
    public void perdaDeComunicacaoViraStaleERetomada() throws Exception {
        TwinReplayProvider p = provider();
        p.read(T0);
        advance(p, 0, 31000);                                        // leituras a 1 Hz (sem pausa > 5 s)
        VehicleSnapshot s = p.read(T0 + 32000);                      // 6 s sem eventos: rápidos stale, lentos ainda válidos
        assertNull(s.speedKmh);
        assertTrue(s.stale.contains("speed_kmh"));
        assertTrue(s.stale.contains("rpm"));
        assertFalse(s.stale.contains("doors.trunk"));
        assertEquals(Boolean.FALSE, s.doors.trunk);
        assertTrue(s.simulated);
        boolean alert = false;
        for (VehicleSnapshot.Alert a : s.alerts) alert |= "STALE".equals(a.code);
        assertTrue(alert);
        assertTrue(DataHealth.describe(s).startsWith("DESATUALIZADO"));
        assertTrue(p.eventsLine().contains("projeção: disconnected"));
        s = advance(p, 32000, 40000);                                      // retomada
        assertEquals(30f, s.speedKmh, 0.01f);
        assertTrue(s.stale.isEmpty());
        assertEquals("", DataHealth.describe(s));
    }

    @Test
    public void reiniciaAposPausaELaco() throws Exception {
        TwinReplayProvider p = provider();
        p.read(T0);
        assertEquals(0f, p.read(T0 + 1000).speedKmh, 0f);
        VehicleSnapshot s = p.read(T0 + 3_600_000);                  // pausa longa (app parado): recomeça em t = 0
        assertNull(s.speedKmh);
        assertTrue(s.noData.contains("speed_kmh"));
        long dur = 48000;
        s = advance(p, 3_600_000, 3_600_000 + dur);                  // até o fim do cenário
        assertEquals(50f, s.speedKmh, 0.01f);
        s = p.read(T0 + 3_600_000 + dur + 1000);                          // laço: volta ao início do cenário (t = 0)
        assertNull(s.speedKmh);
    }

    @Test
    public void nwdContinuaBloqueado() {
        assertEquals(VehicleProvider.Status.BLOCKED, new NwdVehicleProvider().status());
    }
}
