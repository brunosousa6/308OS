package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.audio.EqPresets;
import br.os308.shell.vehicle.NwdVehicleProvider;
import br.os308.shell.vehicle.Obd2Decoder;
import br.os308.shell.vehicle.SimulatedVehicleProvider;
import br.os308.shell.vehicle.VehicleProvider;
import br.os308.shell.vehicle.VehicleSnapshot;

public class VehicleTest {

    @Test
    public void simulatedRespectsContractRanges() {
        SimulatedVehicleProvider p = new SimulatedVehicleProvider(0);
        VehicleSnapshot s = null;
        for (long t = 0; t < 480_000; t += 7_000) {
            s = p.read(t);
            assertTrue(s.simulated);
            assertTrue(s.speedKmh >= 0 && s.speedKmh <= 250);
            assertTrue(s.rpm >= 0 && s.rpm <= 7000);
            assertTrue(s.coolantTempC >= -40 && s.coolantTempC <= 150);
            assertTrue(s.fuelLevelPct >= 0 && s.fuelLevelPct <= 100);
            assertTrue(s.rangeKm >= 0);
            assertNotNull(s.gear);
        }
        assertTrue("viagem acumulada", s.tripKm > 1f);
    }

    @Test
    public void simulatedMatchesPythonModelAtFixedTimes() {
        // mesmos pontos verificados em tests/test_toolkit.py (modelo compartilhado)
        SimulatedVehicleProvider p = new SimulatedVehicleProvider(0);
        assertEquals(0f, p.read(10_000).speedKmh, 0.01f);          // fase parada
        VehicleSnapshot hw = p.read(130_000);                      // estrada
        assertTrue(hw.speedKmh > 85 && hw.speedKmh < 105);
        assertTrue(hw.gear.equals("5") || hw.gear.equals("6"));
        assertEquals(89.4f, hw.speedKmh, 0.2f);                  // mesmo valor do modelo Python
    }

    @Test
    public void doorOpenWhileStoppedIsInfo() {
        VehicleSnapshot s = new SimulatedVehicleProvider(0).read(2_000);
        assertTrue(s.doors.trunk);
        assertEquals("DOOR_OPEN", s.alerts.get(0).code);
        assertEquals(VehicleSnapshot.Alert.Level.INFO, s.alerts.get(0).level);
    }

    @Test
    public void obdDecoder() {
        Obd2Decoder.Value v = Obd2Decoder.decode("41 0D 3C\r\r>");
        assertEquals("speed_kmh", v.signal);
        assertEquals(60f, v.value, 0.01f);
        assertEquals(1726f, Obd2Decoder.decode("41 0C 1A F8").value, 0.01f);
        assertEquals(83f, Obd2Decoder.decode("41 05 7B").value, 0.01f);
        assertNull(Obd2Decoder.decode("NO DATA"));
        assertNull(Obd2Decoder.decode("41 99 00"));
    }

    @Test
    public void obdDecoderTruncadoECompacto() {
        // mesma tabela de casos que tests/test_toolkit.py (paridade)
        for (String r : new String[] {"41 0D", "41 0C", "41 0C 1A", "41 42 30"}) assertNull(r, Obd2Decoder.decode(r));
        assertEquals(60f, Obd2Decoder.decode("410D3C").value, 0.01f);
        assertEquals(1726f, Obd2Decoder.decode("410C1AF8\r>").value, 0.01f);
    }

    @Test
    public void nwdProviderIsBlockedAndInventsNothing() {
        VehicleProvider p = new NwdVehicleProvider();
        assertEquals(VehicleProvider.Status.BLOCKED, p.status());
        assertNull(p.read(0));
    }

    @Test
    public void eqPresetInterpolationAndClamp() {
        float[] bass = EqPresets.PRESETS.get("Graves+");
        assertEquals(6f, EqPresets.gainAt(bass, 20), 0.001f);
        assertEquals(0f, EqPresets.gainAt(bass, 1000), 0.001f);
        float mid = EqPresets.gainAt(bass, 44);   // entre 31 (6) e 62 (5)
        assertTrue(mid < 6 && mid > 5);
        short[] lv = EqPresets.toDeviceLevels(bass, new int[]{60_000, 230_000, 910_000, 3_600_000, 14_000_000}, (short) -300, (short) 300);
        assertEquals(5, lv.length);
        assertEquals(300, lv[0]);   // 5 dB limitado a +3 dB
        assertEquals(0, lv[2]);
    }

    @Test
    public void balanceFader() {
        float[] g = EqPresets.speakerGains(10, 0);    // tudo à direita
        assertEquals(0f, g[0], 0.001f);
        assertEquals(1f, g[1], 0.001f);
        g = EqPresets.speakerGains(0, -10);           // tudo atrás
        assertEquals(0f, g[0], 0.001f);
        assertEquals(1f, g[2], 0.001f);
        g = EqPresets.speakerGains(0, 0);
        for (float x : g) assertEquals(1f, x, 0.001f);
    }
}
