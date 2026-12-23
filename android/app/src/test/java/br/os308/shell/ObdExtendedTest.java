package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import br.os308.shell.vehicle.ElmSession;
import br.os308.shell.vehicle.Obd2Decoder;
import br.os308.shell.vehicle.ObdException;
import br.os308.shell.vehicle.ObdGuard;
import br.os308.shell.vehicle.TripEstimator;

/** OBD-II completo (2026-12-01): PIDs novos, PIDs suportados, DTC (modo 03) e consumo flex. Fórmulas SAE J1979. */
public class ObdExtendedTest {
    private static float v(String resp) { return Obd2Decoder.decode(resp).value; }

    private static String sig(String resp) { return Obd2Decoder.decode(resp).signal; }

    @Test public void pidsNovos() {
        assertEquals("fuel_trim_short_pct", sig("41 06 90"));
        assertEquals(12.5f, v("41 06 90"), 0.01f);          // (144-128)*100/128
        assertEquals(-6.25f, v("41 07 78"), 0.01f);
        assertEquals("map_kpa", sig("41 0B 23"));
        assertEquals(35f, v("41 0B 23"), 0f);
        assertEquals(10f, v("41 0E 94"), 0f);                // 148/2 - 64
        assertEquals(3600f, v("41 1F 0E 10"), 0f);           // tempo de motor (s)
        assertEquals(258f, v("41 21 01 02"), 0f);            // km com MIL
        assertEquals(1000f, v("41 31 03 E8"), 0f);           // km desde limpeza
        assertEquals(94f, v("41 33 5E"), 0f);
        assertEquals("ethanol_pct", sig("41 52 BF"));
        assertEquals(74.9f, v("41 52 BF"), 0.1f);
        assertEquals(95f, v("41 5C 87"), 0f);                // óleo
        assertEquals("monitor_status", sig("41 01 83 07 65 04"));
        assertEquals(0x83, (int) v("41 01 83 07 65 04"));
    }

    @Test public void statusDoMonitorSeparaLuzEContagem() {
        assertTrue(Obd2Decoder.milOn(0x83));
        assertEquals(3, Obd2Decoder.dtcCount(0x83));
        assertFalse(Obd2Decoder.milOn(0x00));
        assertEquals(0, Obd2Decoder.dtcCount(0x00));
    }

    /** Linha real do carro (23/12 17:44:08, após reconectar): o clone põe um "OK" entre SEARCHING... e o dado. */
    @Test public void mapaComOkDaBuscaDeProtocoloEhLido() {
        ElmSession.Reply r = ElmSession.parseReply("SEARCHING...\rOK\r4100BE3EB811\r\r>", "0100");
        assertEquals("DATA", r.status);
        Set<Integer> s = Obd2Decoder.supported(0x00, String.join(" ", r.lines));
        assertTrue(s.contains(0x0C));
        assertTrue(s.contains(0x20));
        assertFalse(s.contains(0x10));
    }

    @Test public void pidsSuportadosPeloBitmap() {
        // 0100 -> BE 1F A8 13: bits do PID 01 a 20
        Set<Integer> s = Obd2Decoder.supported(0x00, "41 00 BE 1F A8 13");
        assertTrue(s.contains(0x01));
        assertTrue(s.contains(0x04));
        assertTrue(s.contains(0x05));
        assertFalse(s.contains(0x02));
        assertTrue(s.contains(0x0C));
        assertTrue(s.contains(0x20));                        // último bit = há mais PIDs
        assertTrue(Obd2Decoder.supported(0x00, "NO DATA").isEmpty());
        assertTrue(Obd2Decoder.supported(0x20, "41 20 80 00 00 00").contains(0x21));
    }

    @Test public void dtcNaoCanECan() {
        List<String> a = Obd2Decoder.parseDtcs(Arrays.asList("43 01 33 00 00 00 00"));
        assertEquals(Arrays.asList("P0133"), a);
        List<String> b = Obd2Decoder.parseDtcs(Arrays.asList("43 02 01 33 C1 23"));   // CAN: contagem + 2 códigos
        assertEquals(Arrays.asList("P0133", "U0123"), b);
        List<String> c = Obd2Decoder.parseDtcs(Arrays.asList("0: 43 03 01 33 41", "1: 23 92 10"));   // multi-quadro
        assertEquals(Arrays.asList("P0133", "C0123", "B1210"), c);
        assertTrue(Obd2Decoder.parseDtcs(Arrays.asList("43 00")).isEmpty());
        assertTrue(Obd2Decoder.parseDtcs(Arrays.asList("NO DATA")).isEmpty());
    }

    @Test public void guardaAceitaLeituraNovaERecusaApagar() {
        for (String c : new String[] {"0100", "0120", "0140", "03", "0152", "015C", "0101", "0106"}) ObdGuard.check(c);
        for (String c : new String[] {"04", "0902", "2F", "0150", "0160"}) {
            try { ObdGuard.check(c); throw new AssertionError("deveria recusar " + c); } catch (ObdException.Blocked ok) { /* esperado */ }
        }
    }

    @Test public void consumoFlexUsaMisturaReal() {
        double gas = TripEstimator.litersPerHour(10.0);
        double e0 = TripEstimator.litersPerHour(10.0, 0.0);
        double e100 = TripEstimator.litersPerHour(10.0, 100.0);
        assertEquals(gas, e0, 1e-9);
        assertTrue(e100 > gas * 1.5);                        // etanol: AFR ~9, gasta bem mais volume
        assertEquals(e100, TripEstimator.litersPerHour(10.0, 150.0), 1e-9);   // limitado a 100 %
        assertEquals(e0, TripEstimator.litersPerHour(10.0, null), 1e-9);
    }
}
