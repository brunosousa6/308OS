package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class NwdSystemStateTest {
    @Test public void ausenteNuncaViraZero() {
        String t = NwdSystemState.text(k -> null);
        assertTrue(t.contains("Volume: sem dado"));
        assertTrue(t.contains("Fonte: sem dado"));
        assertTrue(t.contains("Energia (MCU): sem dado"));
        assertFalse(t.contains("0 de 40"));
    }

    @Test public void lixoEForaDaFaixaNaoViramVolume() {
        assertEquals(null, NwdSystemState.num("abc"));
        assertEquals(null, NwdSystemState.num(""));
        assertTrue(NwdSystemState.volume(-1).contains("fora da faixa"));
        assertTrue(NwdSystemState.volume(41).contains("fora da faixa"));
        assertEquals("40 de 40", NwdSystemState.volume(40));
    }

    @Test public void fonteEhByteComSinal() {
        assertEquals("Rádio", NwdSystemState.source(4));
        assertEquals("Música NWD", NwdSystemState.source(-128));
        assertEquals("Bluetooth NWD", NwdSystemState.source(-125));
        assertEquals("código 99", NwdSystemState.source(99));
    }

    @Test public void chamadaEnergiaERe() {
        for (int v = 0; v <= 2; v++) assertEquals("sem chamada", NwdSystemState.call(v));
        for (int v = 3; v <= 5; v++) assertEquals("em chamada", NwdSystemState.call(v));
        assertEquals("ativo", NwdSystemState.mcu(1));
        Map<String, String> m = new HashMap<>();
        m.put(NwdSystemState.REVERSE, "1");
        assertTrue(NwdSystemState.text(m::get).contains("Ré: engatada"));
    }

    /** Só as chaves revisadas: nenhuma com número, contato ou endereço. */
    @Test public void leSoAListaFechada() {
        List<String> lidas = new ArrayList<>();
        NwdSystemState.text(k -> { lidas.add(k); return null; });
        assertEquals(9, lidas.size());
        for (String k : lidas) assertFalse(k, k.contains("number") || k.contains("name") || k.contains("addr") || k.contains("mac"));
    }
}
