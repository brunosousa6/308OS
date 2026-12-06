package br.os308.shell;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.List;

import br.os308.shell.vehicle.ObdMetrics;
import br.os308.shell.vehicle.VehicleSnapshot;

public class ObdMetricsTest {
    private static ObdMetrics.Row find(List<ObdMetrics.Row> rows, String label) {
        for (ObdMetrics.Row r : rows) if (r.label.equals(label)) return r;
        throw new AssertionError(label);
    }

    @Test public void semLeituraViraTracoSemCor() {
        List<ObdMetrics.Row> rows = ObdMetrics.rows(new VehicleSnapshot());
        assertEquals(19, rows.size());
        for (ObdMetrics.Row r : rows) {
            assertEquals(r.label, "—", r.value);
            assertEquals(ObdMetrics.Tone.NONE, r.tone);
        }
        assertEquals("Luz de injeção: sem leitura", ObdMetrics.milText(new VehicleSnapshot()));
    }

    @Test public void valoresEAvisos() {
        VehicleSnapshot s = new VehicleSnapshot();
        s.coolantTempC = 112f;
        s.fuelTrimLongPct = -12.5f;
        s.batteryV = 14.2f;
        s.ethanolPct = 74.9f;
        s.engineRuntimeS = 3900f;
        s.milOn = true;
        s.dtcCount = 2;
        List<ObdMetrics.Row> rows = ObdMetrics.rows(s);
        assertEquals(ObdMetrics.Tone.WARN, find(rows, "Temp. do motor").tone);
        assertEquals("-12,5", find(rows, "Correção longa").value);
        assertEquals(ObdMetrics.Tone.WARN, find(rows, "Correção longa").tone);
        assertEquals("14,2", find(rows, "Bateria").value);
        assertEquals(ObdMetrics.Tone.NORMAL, find(rows, "Bateria").tone);
        assertEquals("75", find(rows, "Etanol no tanque").value);
        assertEquals("1 h 05 min", find(rows, "Motor ligado há").value);
        assertEquals("Luz de injeção ACESA · 2 códigos", ObdMetrics.milText(s));
    }
}
