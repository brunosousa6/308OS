package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import org.junit.Test;

/**
 * V6 C2 (SINTETICO): sentinelas 0xFFFF e 0x1999 sao invalidas em TODOS os campos dos quadros FD 0x33/0x34/0x35, e o consumo bruto
 * e L/100 km (98 = 9,8 L/100 km; nunca "9,8 km/L"; km/L = 1000/bruto so com bruto > 0). Quadros montados em teste, nao captura.
 */
public class RaiseSentinelV6Test {
    private static String fd(int type, int a, int b, int c) { return RaiseFdTest.fd(type, a, b, c); }

    @Test public void sentinelasFFFFe1999SaoNulasEmTodosOsCamposETipos() {
        for (int type : new int[] {NwdTripFrame.INSTANT, NwdTripFrame.TRIP_A, NwdTripFrame.TRIP_B}) {
            for (int sent : new int[] {0xFFFF, 0x1999}) {
                NwdTripFrame f = NwdTripFrame.parse(fd(type, sent, sent, sent));
                assertNotNull(Integer.toHexString(type), f);
                assertNull("consumo 0x" + Integer.toHexString(sent) + " tipo 0x" + Integer.toHexString(type), f.oil);
                assertNull("2o campo 0x" + Integer.toHexString(sent), f.second);
                assertNull("3o campo 0x" + Integer.toHexString(sent), f.third);
            }
        }
    }

    @Test public void raw98EhNoveVirgulaOitoLitrosPor100kmENuncaNoveVirgulaOitoKmPorLitro() {
        NwdTripFrame a = NwdTripFrame.parse(fd(NwdTripFrame.TRIP_A, 98, 50, 61));
        assertEquals(9.8f, a.oil, 1e-4);
        assertEquals("km/L = 1000/raw", 1000.0 / 98, Consumption.kmPerL(Double.valueOf(a.oil)) * 1.0, 0.05);
        NwdTripStore s = new NwdTripStore();
        s.put(a, 1_000_000);
        RaiseTrip r = RaiseTrip.compute(s, new RaiseTrip.Cfg(false, RaiseTrip.Unit.UNKNOWN), 1_001_000);
        assertEquals(10.2, r.aAvg.value, 0.05);
        assertFalse(r.summaryLine(), r.summaryLine().contains("9,8 km/L"));
        assertTrue(r.summaryLine(), r.summaryLine().contains("A 10,2 km/L"));
    }

    @Test public void formato2eComUnidadeDesconhecidaNuncaMostraOBrutoComoKmPorLitro() {
        // 2E (unidade a confirmar): bruto 98 sem perfil validado nao vira km/L nem 9,8 km/L
        String hex = "2E3406" + "0062" + "000D" + "001B";
        int sum = 0x34 + 6 + 0 + 0x62 + 0 + 0x0D + 0 + 0x1B;
        hex += String.format("%02X", (sum & 255) ^ 255);
        NwdTripFrame f = NwdTripFrame.fromLog("D/CAN     ( 7771): DataHandler.java--distribution--266------" + hex);
        assertNotNull(f);
        assertFalse(f.fd);
        NwdTripStore s = new NwdTripStore();
        s.put(f, 1_000_000);
        RaiseTrip r = RaiseTrip.compute(s, new RaiseTrip.Cfg(false, RaiseTrip.Unit.UNKNOWN), 1_001_000);
        assertNull("unidade desconhecida: sem valor fisico em km/L", r.aAvg.value);
        String line = r.summaryLine();
        assertTrue(line == null || !line.contains("9,8 km/L"));
    }

    @Test public void consumoZeroNuncaDividePorZeroNemVira_kmPorL() {
        NwdTripFrame z = NwdTripFrame.parse(fd(NwdTripFrame.TRIP_A, 0, 50, 61));
        assertNull(z.oil);
        NwdTripStore s = new NwdTripStore();
        s.put(z, 1_000_000);
        RaiseTrip r = RaiseTrip.compute(s, new RaiseTrip.Cfg(false, RaiseTrip.Unit.UNKNOWN), 1_001_000);
        assertNull(r.aAvg.value);
        assertNull(Consumption.kmPerL(Double.valueOf(0.0)));
    }
}
