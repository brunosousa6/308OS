package br.os308.shell.adas;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import br.os308.shell.core.KeyValueStore;
import br.os308.shell.kit.KitPacket;

/** K16: o ensaio só conta, soma entre sessões e não mistura simulado. Dados sintéticos. */
public class FrontTrialTextTest {
    private static final class Mem implements KeyValueStore.Writable {
        final Map<String, Object> m = new HashMap<>();
        @Override public String getString(String k, String d) { return m.containsKey(k) ? (String) m.get(k) : d; }
        @Override public int getInt(String k, int d) { return m.containsKey(k) ? (Integer) m.get(k) : d; }
        @Override public boolean getBool(String k, boolean d) { return m.containsKey(k) ? (Boolean) m.get(k) : d; }
        @Override public void putString(String k, String v) { m.put(k, v); }
        @Override public void putInt(String k, int v) { m.put(k, v); }
        @Override public void putBool(String k, boolean v) { m.put(k, v); }
    }

    private final Mem prefs = new Mem();

    private static List<KitPacket.Target> front(double m, double kmh) {
        return KitPacket.parse("{\"v\":4,\"no\":\"radar_f\",\"id\":\"a1b2c3\",\"fw\":\"t\",\"boot\":1,\"seq\":1,\"alvos\":[[\"f\"," + m
                + "," + kmh + ",0]]}").targets;
    }

    private static void hour(RearHub.FrontLog l, boolean sim) {
        for (long t = 0; t <= 3_600_000; t += 1000) l.update(front(t < 1000 ? 10 : 40, t < 1000 ? 60 : 5), sim, 60.0, t);
    }

    @Test public void semLeituraNaoViraZero() {
        String t = new RearHub.FrontLog(prefs).text();
        assertEquals("Ainda sem leitura do radar da frente.", t);
    }

    @Test public void somaEntreSessoes() {
        for (int i = 1; i <= 2; i++) {
            RearHub.FrontLog l = new RearHub.FrontLog(prefs);
            hour(l, false);
            l.save(3_700_000);
            assertEquals(i + ",0 h rodadas · com alvo em movimento: 0 · com coisa parada: " + i + " · mais longe: 40 m", l.text());
        }
        assertTrue(new RearHub.FrontLog(prefs).text().startsWith("2,0 h"));
    }

    @Test public void simuladoNaoGravaEMostraOSelo() {
        RearHub.FrontLog l = new RearHub.FrontLog(prefs);
        hour(l, true);
        l.save(3_700_000);
        assertTrue(l.text().endsWith("(SIMULADO)"));
        assertTrue(prefs.m.isEmpty());
    }

    @Test public void gravacaoEstragadaRecomeca() {
        prefs.putString(RearHub.FrontLog.KEY, "x;1;2");
        assertEquals("Ainda sem leitura do radar da frente.", new RearHub.FrontLog(prefs).text());
    }
}
