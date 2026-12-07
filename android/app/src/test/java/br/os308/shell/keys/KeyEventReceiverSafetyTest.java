package br.os308.shell.keys;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import org.junit.Test;

/** Revisão 2026-12-07 (item 4): extras ilegíveis (Parcelable desconhecido) nunca derrubam a thread principal. */
public class KeyEventReceiverSafetyTest {
    private static final class MapExtras implements KeyEventReceiver.Extras {
        final Map<String, Object> m = new HashMap<>();
        final boolean throwOnGet, throwOnKeys;

        MapExtras(boolean throwOnGet, boolean throwOnKeys) { this.throwOnGet = throwOnGet; this.throwOnKeys = throwOnKeys; }

        @Override public Object get(String key) {
            if (throwOnGet) throw new RuntimeException("android.os.BadParcelableException: ClassNotFoundException when unmarshalling: x.Y");
            return m.get(key);
        }

        @Override public Iterable<String> keys() {
            if (throwOnKeys) throw new IllegalStateException("segredo-no-bundle");
            return m.keySet();
        }
    }

    @Test
    public void extrasQueLancamNaLeituraViramResumoSemExcecaoENemConteudo() {
        KeyEventReceiver.Parsed p = KeyEventReceiver.parse(new MapExtras(true, false));
        assertNull(p.code);
        assertNull(p.type);
        assertTrue(p.summary, p.summary.contains("RuntimeException"));
        assertFalse("só o nome da classe, nunca o conteúdo", p.summary.contains("Unmarshalling") || p.summary.contains("x.Y"));
        KeyEventReceiver.Parsed q = KeyEventReceiver.parse(new MapExtras(false, true));
        assertTrue(q.summary, q.summary.contains("IllegalStateException"));
        assertFalse(q.summary.contains("segredo"));
    }

    @Test
    public void extrasNormaisContinuamLidos_enuloEhVazio() {
        MapExtras e = new MapExtras(false, false);
        e.m.put(KeyEventReceiver.EXTRA_VALUE, Integer.valueOf(7));
        e.m.put(KeyEventReceiver.EXTRA_TYPE, Integer.valueOf(1));
        KeyEventReceiver.Parsed p = KeyEventReceiver.parse(e);
        assertEquals(Integer.valueOf(7), p.code);
        assertEquals(Integer.valueOf(1), p.type);
        assertTrue(p.summary.contains("extra_key_value"));
        assertEquals("", KeyEventReceiver.parse(null).summary);
        assertTrue(Arrays.asList(KeyEventReceiver.ACTION).size() == 1);
    }
}
