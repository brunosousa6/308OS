package br.os308.shell.vehicle;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static br.os308.shell.vehicle.ElectricHistory.Source.OBD_PID_0142;
import static br.os308.shell.vehicle.ElectricHistory.Source.RAISE;
import static br.os308.shell.vehicle.ElectricHistory.Source.SEM_FONTE;
import static org.junit.Assert.*;

public final class ElectricHistoryTest {
    private static final class Memory implements ElectricHistory.Persistence {
        String json;
        boolean fail;
        @Override public String load() { return json; }
        @Override public void save(String value) {
            if (fail) throw new IllegalStateException("falha de gravação");
            json = value;
        }
    }

    private final Memory storage = new Memory();
    private final List<Double> events = new ArrayList<>();
    private final ElectricHistory history = new ElectricHistory(storage, (source, volts) -> {
        assertEquals(OBD_PID_0142, source);
        events.add(volts);
    });

    @Test public void agregaERecuperaCicloSemTransformarLacunaEmTensao() {
        history.observe(OBD_PID_0142, 12.0);
        assertNull(history.currentVolts());
        history.onIgnition(true, 100);
        history.onIgnition(true, 200);
        history.observe(OBD_PID_0142, 12.0);
        history.observe(OBD_PID_0142, 14.0);
        assertEquals(14.0, history.currentVolts(), 0);
        history.onIgnition(null, 300);
        history.observe(SEM_FONTE, null);
        assertNull(history.currentVolts());
        assertEquals(SEM_FONTE, history.currentSource());
        history.observe(RAISE, 13.0);
        history.onIgnition(false, 400);
        history.onIgnition(false, 500);
        assertNull(history.currentCycle());
        ElectricHistory restored = new ElectricHistory(storage, (source, volts) -> fail());
        assertEquals(1, restored.completedCycles().size());
        ElectricHistory.Cycle cycle = restored.completedCycles().get(0);
        assertEquals(100, cycle.startedAtMs);
        assertEquals(2, cycle.samples);
        assertEquals(12.0, cycle.min, 0);
        assertEquals(14.0, cycle.max, 0);
        assertEquals(13.0, cycle.mean, 0);
        assertEquals(OBD_PID_0142, cycle.source);
    }

    @Test public void registraSomenteAmostrasValidasForaDosLimitesEstritos() {
        history.onIgnition(true, 100);
        history.observe(OBD_PID_0142, 11.8);
        history.observe(OBD_PID_0142, 15.0);
        history.observe(OBD_PID_0142, 11.79);
        history.observe(OBD_PID_0142, 15.01);
        history.observe(OBD_PID_0142, Double.NaN);
        history.observe(OBD_PID_0142, Double.POSITIVE_INFINITY);
        history.observe(OBD_PID_0142, 0.0);
        history.observe(SEM_FONTE, 10.0);
        assertEquals(4, history.currentCycle().samples);
        assertEquals(Arrays.asList(11.79, 15.01), events);
        assertNull(history.currentVolts());
    }

    @Test public void retencaoIncluiCiclosSemFonte() {
        for (int i = 1; i <= 35; i++) {
            history.onIgnition(true, i);
            history.onIgnition(false, i);
        }
        ElectricHistory restored = new ElectricHistory(storage, (source, volts) -> fail());
        List<ElectricHistory.Cycle> cycles = restored.completedCycles();
        assertEquals(30, cycles.size());
        assertEquals(6, cycles.get(0).startedAtMs);
        ElectricHistory.Cycle last = cycles.get(29);
        assertEquals(35, last.startedAtMs);
        assertEquals(SEM_FONTE, last.source);
        assertEquals(0, last.samples);
        assertNull(last.min);
        assertNull(last.max);
        assertNull(last.mean);
        assertTrue(events.isEmpty());
    }

    @Test public void jsonInvalidoEGravacaoRepetidaAposFalha() {
        storage.json = "[{";
        ElectricHistory restored = new ElectricHistory(storage, (source, volts) -> fail());
        assertTrue(restored.completedCycles().isEmpty());
        restored.onIgnition(true, 1);
        storage.fail = true;
        try {
            restored.onIgnition(false, 2);
            fail();
        } catch (IllegalStateException expected) {
            assertNotNull(restored.currentCycle());
            assertTrue(restored.completedCycles().isEmpty());
        }
        storage.fail = false;
        restored.onIgnition(false, 3);
        assertEquals(1, restored.completedCycles().size());
    }
}
