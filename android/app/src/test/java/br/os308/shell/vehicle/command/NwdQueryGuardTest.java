package br.os308.shell.vehicle.command;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class NwdQueryGuardTest {
    private static byte[] b(int... v) {
        byte[] o = new byte[v.length];
        for (int i = 0; i < v.length; i++) o[i] = (byte) v[i];
        return o;
    }

    private static void refused(NwdQueryGuard.Reason why, int code, byte[] p) {
        NwdQueryGuard.Verdict v = NwdQueryGuard.check(code, p);
        assertFalse(why.name(), v.allowed);
        assertEquals(why, v.reason);
    }

    @Test public void aceitaSomenteOsTresPayloadsExatosNaTx5() {
        for (RaiseTripQuery q : RaiseTripQuery.trio()) {
            NwdQueryGuard.Verdict v = NwdQueryGuard.check(5, RaiseTripQueryFrames.binderPayload(q));
            assertTrue(q.name(), v.allowed);
            assertEquals(q, v.query);
        }
    }

    @Test public void recusaQualquerOutraTransacao() {
        for (int c = -2; c < 60; c++) {
            if (c == 5) continue;
            refused(NwdQueryGuard.Reason.NOT_TX5, c, b(0xFD, 0x04, 0x8F, 0x33, 0x00));
        }
    }

    @Test public void recusaNuloVazioZerosETamanhos() {
        refused(NwdQueryGuard.Reason.NULL_PAYLOAD, 5, null);
        refused(NwdQueryGuard.Reason.LENGTH, 5, new byte[0]);
        refused(NwdQueryGuard.Reason.ALL_ZEROS, 5, new byte[5]);
        refused(NwdQueryGuard.Reason.ALL_ZEROS, 5, new byte[1]);
        refused(NwdQueryGuard.Reason.LENGTH, 5, b(0xFD, 0x04, 0x8F, 0x33));
        refused(NwdQueryGuard.Reason.LENGTH, 5, b(0xFD, 0x04, 0x8F, 0x33, 0x00, 0x00));
    }

    @Test public void recusaConcatenados() {
        refused(NwdQueryGuard.Reason.CONCATENATED, 5, b(0xFD, 0x04, 0x8F, 0x33, 0x00, 0xFD, 0x04, 0x8F, 0x34, 0x00));
        refused(NwdQueryGuard.Reason.CONCATENATED, 5, b(0xFD, 0x04, 0x8F, 0x33, 0xC6, 0xFD, 0x04, 0x8F, 0x34, 0xC7, 0xFD, 0x04, 0x8F, 0x35, 0xC8));
    }

    @Test public void recusaTiposProibidosEPrefixoErrado() {
        refused(NwdQueryGuard.Reason.FORBIDDEN_TYPE, 5, b(0xFD, 0x04, 0x8F, 0x38, 0x00));    // portas
        refused(NwdQueryGuard.Reason.FORBIDDEN_TYPE, 5, b(0xFD, 0x04, 0x8F, 0x7D, 0x00));
        refused(NwdQueryGuard.Reason.BAD_PREFIX, 5, b(0xFD, 0x04, 0x8E, 0x33, 0x00));
        refused(NwdQueryGuard.Reason.BAD_PREFIX, 5, b(0xFD, 0x05, 0x8F, 0x33, 0x00));
        refused(NwdQueryGuard.Reason.BAD_PREFIX, 5, b(0xFE, 0x04, 0x8F, 0x33, 0x00));
        refused(NwdQueryGuard.Reason.BAD_PREFIX, 5, b(0x2E, 0x04, 0x8F, 0x33, 0x00));
        refused(NwdQueryGuard.Reason.UNKNOWN_QUERY, 5, b(0xFD, 0x04, 0x8F, 0x32, 0x00));
        refused(NwdQueryGuard.Reason.UNKNOWN_QUERY, 5, b(0xFD, 0x04, 0x8F, 0x36, 0x00));
        refused(NwdQueryGuard.Reason.UNKNOWN_QUERY, 5, b(0xFD, 0x04, 0x8F, 0x00, 0x00));
        refused(NwdQueryGuard.Reason.UNKNOWN_QUERY, 5, b(0xFD, 0x04, 0x8F, 0xFF, 0x00));
    }

    @Test public void recusaUltimoByteNaoReservado_inclusiveOQuadroDaUartEOChecksumErrado() {
        refused(NwdQueryGuard.Reason.LAST_BYTE_NOT_RESERVED, 5, b(0xFD, 0x04, 0x8F, 0x33, 0xC6));
        refused(NwdQueryGuard.Reason.LAST_BYTE_NOT_RESERVED, 5, b(0xFD, 0x04, 0x8F, 0x34, 0xC7));
        refused(NwdQueryGuard.Reason.LAST_BYTE_NOT_RESERVED, 5, b(0xFD, 0x04, 0x8F, 0x35, 0x01));
        refused(NwdQueryGuard.Reason.LAST_BYTE_NOT_RESERVED, 5, b(0xFD, 0x04, 0x8F, 0x33, 0xFF));
    }

    /** Mutação de 1 byte em cada posição de cada payload válido: nenhuma pode passar. */
    @Test public void nenhumaMutacaoDeUmByteEhAceita() {
        for (RaiseTripQuery q : RaiseTripQuery.trio()) {
            for (int pos = 0; pos < 5; pos++) {
                for (int delta = 1; delta < 256; delta++) {
                    byte[] p = RaiseTripQueryFrames.binderPayload(q);
                    p[pos] = (byte) (p[pos] + delta);
                    NwdQueryGuard.Verdict v = NwdQueryGuard.check(5, p);
                    if (v.allowed) {
                        // única forma legítima: virar OUTRA consulta do trio (troca do id)
                        assertEquals("posição " + pos, 3, pos);
                        assertTrue(v.query != q);
                    }
                }
            }
        }
    }
}
