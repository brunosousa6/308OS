package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import br.os308.shell.media.BtDevicePrefs;
import br.os308.shell.media.ReconnectBackoff;

import org.junit.Test;

public class BtReconnectTest {
    @Test public void recuoExponencialComTeto() {
        ReconnectBackoff b = new ReconnectBackoff(20);
        assertEquals(5000, b.delayMs());
        assertEquals(10000, b.failed());
        assertEquals(20000, b.failed());
        assertEquals(40000, b.failed());
        assertEquals(80000, b.failed());
        assertEquals(160000, b.failed());
        assertEquals(300000, b.failed());   // teto de 5 min
        assertEquals(300000, b.failed());
    }

    @Test public void desisteAposNFalhasEResetReinicia() {
        ReconnectBackoff b = new ReconnectBackoff(3);
        assertTrue(b.failed() > 0);
        assertTrue(b.failed() > 0);
        assertEquals(-1, b.failed());
        assertTrue(b.exhausted());
        assertEquals(-1, b.deferred());
        b.reset();
        assertFalse(b.exhausted());
        assertEquals(5000, b.delayMs());
    }

    @Test public void recusaDaGuardaNaoContaComoFalha() {
        ReconnectBackoff b = new ReconnectBackoff(3);
        for (int i = 0; i < 10; i++) assertEquals(5000, b.deferred());
        assertEquals(0, b.failures());
        b.failed();
        assertEquals(10000, b.deferred());
        assertEquals(1, b.failures());
    }

    @Test public void ultimoAparelhoEAlvo() {
        Onda4aTestStore kv = new Onda4aTestStore();
        BtDevicePrefs p = new BtDevicePrefs(kv);
        assertNull(p.reconnectTarget());
        p.remember("1c:a1:35:69:8d:c5", "Celular");
        assertEquals("1CA135698DC5", p.reconnectTarget());
        assertEquals("Celular", p.lastName());
        p.remember("lixo", "x");   // MAC inválido é ignorado
        assertEquals("1CA135698DC5", p.lastMac());
        p.setAutoReconnect(false);
        assertNull(p.reconnectTarget());
    }

    @Test public void esquecerLimpaUltimoEVoltaAoConectarDeNovo() {
        Onda4aTestStore kv = new Onda4aTestStore();
        BtDevicePrefs p = new BtDevicePrefs(kv);
        p.remember("1CA135698DC5", "Celular");
        p.forget("1C:A1:35:69:8D:C5");
        assertTrue(p.isForgotten("1CA135698DC5"));
        assertNull(p.lastMac());
        assertNull(p.reconnectTarget());
        p.remember("1CA135698DC5", "Celular");   // conectou manualmente: deixa de ser esquecido
        assertFalse(p.isForgotten("1CA135698DC5"));
        assertEquals("1CA135698DC5", p.reconnectTarget());
        p.forget("AABBCCDDEEFF");
        p.forget("lixo");
        assertEquals(1, p.forgotten().size());
        p.restoreAll();
        assertEquals(0, p.forgotten().size());
    }
}
