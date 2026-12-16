package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Quadros reais do log de 15/12 (CAN_TRIPA_RELOGIO_TENSAO_20261216.md, seção B) e Trip A 0x34. */
public class Frame0x33DecodeTest {

    @Test public void instantaneoIndisponivelAutonomia140() {
        NwdTripFrame f = NwdTripFrame.parse("FD0E33FFFF008C199900000000007D");
        assertNotNull(f);
        assertEquals(NwdTripFrame.INSTANT, f.type);
        assertNull(f.instantaneousLPer100);
        assertEquals(Integer.valueOf(140), f.rangeKm);
    }

    @Test public void instantaneo4_8Autonomia140() {
        NwdTripFrame f = NwdTripFrame.parse("FD0E330030008C19990000000000AF");
        assertNotNull(f);
        assertEquals(4.8, f.instantaneousLPer100, 1e-9);
        assertEquals(Integer.valueOf(140), f.rangeKm);
    }

    @Test public void instantaneo6_0Autonomia130() {
        NwdTripFrame f = NwdTripFrame.parse("FD0E33003C008219990000000000B1");
        assertNotNull(f);
        assertEquals(6.0, f.instantaneousLPer100, 1e-9);
        assertEquals(Integer.valueOf(130), f.rangeKm);
    }

    @Test public void checksumErradoRejeita() {
        assertNull(NwdTripFrame.parse("FD0E330030008C19990000000000AE"));
    }

    @Test public void tripAKmPorLitroComoPainel() {
        NwdTripFrame f = NwdTripFrame.parse("FD093400A3000E0003F1");
        assertNotNull(f);
        assertEquals(NwdTripFrame.TRIP_A, f.type);
        assertEquals(16.3, f.oil, 1e-3);
        assertEquals(14f, f.second, 1e-6);
        assertEquals(3f, f.third, 1e-6);
        assertNull(f.instantaneousLPer100);
        assertEquals(6.13, BoardModel.kmPerL(f.oil.doubleValue()), 0.005);
        assertTrue(BoardModel.kmPerL(null) == null);
    }
}
