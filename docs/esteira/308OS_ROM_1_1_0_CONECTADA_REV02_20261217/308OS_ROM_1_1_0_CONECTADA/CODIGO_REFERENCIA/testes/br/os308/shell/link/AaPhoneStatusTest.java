package br.os308.shell.link;

import static org.junit.Assert.*;

import org.junit.Test;

/** Exemplos gerados pelo protoc com o esquema do open-android-auto (não são captura do telefone). */
public class AaPhoneStatusTest {
    private static byte[] b(String h) {
        byte[] o = new byte[h.length() / 2];
        for (int i = 0; i < o.length; i++) o[i] = (byte) Integer.parseInt(h.substring(2 * i, 2 * i + 2), 16);
        return o;
    }
    private static final String RING = "0a24080410001a112b35352034312039393939392d3030303022054a6fc3a36f320489504e471003", TWO = "0a0c0801104b2203416e612a01370a09080410001a03313930";

    @Test public void chamadaRecebidaComNomeNumeroEFoto() {
        AaPhoneStatus s = AaPhoneStatus.parse(b(RING));
        assertEquals(3, s.signal);
        AaPhoneStatus.Call c = s.current();
        assertEquals(AaPhoneStatus.State.INCOMING, c.state);
        assertEquals("João", c.label()); assertEquals("+55 41 99999-0000", c.number); assertEquals(4, c.photo.length);
    }

    @Test public void recebidaTemPrioridadeSobreEmCurso() {
        AaPhoneStatus s = AaPhoneStatus.parse(b(TWO));
        assertEquals(2, s.calls.size()); assertEquals(75, s.calls.get(0).seconds); assertEquals("190", s.current().label());
    }

    @Test public void vazioESemChamadaEMalformadoEDesconhecido() {
        assertNull(AaPhoneStatus.parse(new byte[0]).current());
        assertNull(AaPhoneStatus.parse(null));
        assertNull("chamada sem estado", AaPhoneStatus.parse(b("0a021000")));
        assertEquals("enum futuro", AaPhoneStatus.State.UNKNOWN, AaPhoneStatus.parse(b("0a0408091000")).calls.get(0).state);
    }

    @Test public void cortadoNuncaEstoura() {
        byte[] all = b(RING);
        for (int n = 1; n < all.length; n++) AaPhoneStatus.parse(java.util.Arrays.copyOf(all, n));
        java.util.Random r = new java.util.Random(308);
        for (int i = 0; i < 20000; i++) { byte[] x = all.clone(); x[r.nextInt(x.length)] = (byte) r.nextInt(); AaPhoneStatus.parse(x); }
    }
}
