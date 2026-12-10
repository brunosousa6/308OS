package br.os308.shell.vehicle.command;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.vehicle.NwdTxGuard;

public class RaiseTripQueryFramesTest {
    private static byte[] b(int... v) {
        byte[] o = new byte[v.length];
        for (int i = 0; i < v.length; i++) o[i] = (byte) v[i];
        return o;
    }

    @Test public void binderRecebeCincoBytesComUltimoReservado() {
        assertArrayEquals(b(0xFD, 0x04, 0x8F, 0x33, 0x00), RaiseTripQueryFrames.binderPayload(RaiseTripQuery.TRIP_INSTANT));
        assertArrayEquals(b(0xFD, 0x04, 0x8F, 0x34, 0x00), RaiseTripQueryFrames.binderPayload(RaiseTripQuery.TRIP_A));
        assertArrayEquals(b(0xFD, 0x04, 0x8F, 0x35, 0x00), RaiseTripQueryFrames.binderPayload(RaiseTripQuery.TRIP_B));
    }

    /** Valores LITERAIS capturados do carro (ADR-018 §1.2): não derivados da fórmula. */
    @Test public void quadroNaUartBateByteAByteComACapturaDoCarro() {
        assertArrayEquals(b(0xFD, 0x04, 0x8F, 0x33, 0xC6), RaiseTripQueryFrames.wire(RaiseTripQuery.TRIP_INSTANT));
        assertArrayEquals(b(0xFD, 0x04, 0x8F, 0x34, 0xC7), RaiseTripQueryFrames.wire(RaiseTripQuery.TRIP_A));
        assertArrayEquals(b(0xFD, 0x04, 0x8F, 0x35, 0xC8), RaiseTripQueryFrames.wire(RaiseTripQuery.TRIP_B));
        assertEquals("FD048F33C6", RaiseTripQueryFrames.wireHex(RaiseTripQuery.TRIP_INSTANT));
        assertEquals("FD048F34C7", RaiseTripQueryFrames.wireHex(RaiseTripQuery.TRIP_A));
        assertEquals("FD048F35C8", RaiseTripQueryFrames.wireHex(RaiseTripQuery.TRIP_B));
    }

    @Test public void reescritaDaNwdDaOQuadroCapturado() {
        for (RaiseTripQuery q : RaiseTripQuery.trio()) {
            assertArrayEquals(q.name(), RaiseTripQueryFrames.wire(q), RaiseTripQueryFrames.nwdRewrite(RaiseTripQueryFrames.binderPayload(q)));
        }
    }

    @Test public void arrayDeQuatroBytesDestroiOIdEPorIssoEhRecusadoPelaGuarda() {
        byte[] quatro = b(0xFD, 0x04, 0x8F, 0x33);
        // a NWD sobrescreveria o último byte (o id 0x33): sairia FD 04 8F 93
        assertArrayEquals(b(0xFD, 0x04, 0x8F, 0x93), RaiseTripQueryFrames.nwdRewrite(quatro));
        assertFalse(NwdQueryGuard.check(5, quatro).allowed);
    }

    @Test public void tabelaValida() { assertTrue(RaiseTripQueryFrames.TABLE_OK); }

    @Test public void divergenciaNaTabelaRecusaTudo() {
        byte[][] binder = {b(0xFD, 0x04, 0x8F, 0x33, 0), b(0xFD, 0x04, 0x8F, 0x34, 0), b(0xFD, 0x04, 0x8F, 0x35, 0)};
        byte[][] ok = {b(0xFD, 0x04, 0x8F, 0x33, 0xC6), b(0xFD, 0x04, 0x8F, 0x34, 0xC7), b(0xFD, 0x04, 0x8F, 0x35, 0xC8)};
        assertTrue(RaiseTripQueryFrames.verifyTable(binder, ok));
        byte[][] ck = {ok[0], b(0xFD, 0x04, 0x8F, 0x34, 0xC8), ok[2]};
        assertFalse("checksum divergente do literal", RaiseTripQueryFrames.verifyTable(binder, ck));
        byte[][] reservado = {b(0xFD, 0x04, 0x8F, 0x33, 0x01), binder[1], binder[2]};
        assertFalse("último byte não reservado", RaiseTripQueryFrames.verifyTable(reservado, ok));
        byte[][] id = {binder[0], b(0xFD, 0x04, 0x8F, 0x38, 0), binder[2]};
        assertFalse("id fora de 33/34/35", RaiseTripQueryFrames.verifyTable(id, ok));
        assertFalse(RaiseTripQueryFrames.verifyTable(null, ok));
        assertFalse(RaiseTripQueryFrames.verifyTable(new byte[][] {binder[0]}, ok));
    }

    @Test public void copiasDefensivas() {
        byte[] p = RaiseTripQueryFrames.binderPayload(RaiseTripQuery.TRIP_A);
        p[3] = 0x38;
        assertEquals(0x34, RaiseTripQueryFrames.binderPayload(RaiseTripQuery.TRIP_A)[3]);
    }

    @Test public void nwdTxGuardContinuaRecusandoATransacao5() {
        assertFalse(NwdTxGuard.isAllowed(5));
        int[] a = NwdTxGuard.allowedCodes().clone();
        java.util.Arrays.sort(a);
        assertArrayEquals(new int[] {11, 12, 17, 18, 27, 28}, a);
        for (int c = 0; c < 80; c++) if (c != 11 && c != 12 && c != 17 && c != 18 && c != 27 && c != 28) assertFalse("tx " + c, NwdTxGuard.isAllowed(c));
    }
}
