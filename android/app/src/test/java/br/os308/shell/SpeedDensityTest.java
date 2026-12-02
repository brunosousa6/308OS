package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.SpeedDensity;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.DashGauge;

/** Estimativa de ar por MAP + rotação + admissão (o 308 não responde ao PID 0110) e suavização do mostrador. */
public class SpeedDensityTest {
    private static VehicleSnapshot obd() {
        VehicleSnapshot o = new VehicleSnapshot();
        o.source = "obd2_elm327";
        o.timestampMs = 1_000_000L;
        o.speedKmh = 60f;
        o.mapKpa = 45f;
        o.rpm = 2000f;
        o.intakeTempC = 40f;
        return o;
    }

    @Test public void formulaConhecida() {
        // m = P*V*VE*rpm/120 * M/(R*T)
        double exp = 45 * 1.6 * SpeedDensity.VE * 2000 / 120 * 28.97 / (8.314 * 313.15);
        assertEquals(exp, SpeedDensity.airGs(45.0, 2000.0, 40.0, 1.6), 1e-9);
    }

    @Test public void semDadoOuForaDaFaixaNaoEstima() {
        assertNull(SpeedDensity.airGs(null, 2000.0, 40.0, 1.6));
        assertNull(SpeedDensity.airGs(45.0, null, 40.0, 1.6));
        assertNull(SpeedDensity.airGs(45.0, 0.0, 40.0, 1.6));
        assertNull(SpeedDensity.airGs(45.0, 2000.0, null, 1.6));
        assertNull(SpeedDensity.airGs(45.0, 2000.0, 40.0, null));
        assertNull(SpeedDensity.airGs(Double.NaN, 2000.0, 40.0, 1.6));
        assertNull(SpeedDensity.airGs(45.0, 2000.0, -60.0, 1.6));
        assertNull(SpeedDensity.airGs(45.0, 2000.0, 40.0, 9.0));
    }

    @Test public void modeloUsaMapSoComCilindradaInformada() {
        BoardModel m = new BoardModel();
        m.update(1_000_000L, obd());
        assertEquals("—", m.reading(BoardModel.Metric.INST).display());
        m.setDisplacementL(1.6);
        m.update(1_000_000L, obd());
        BoardModel.Reading r = m.reading(BoardModel.Metric.INST);
        assertEquals(BoardModel.Origin.ESTIMATED, r.origin);
        assertTrue(r.value > 1);
        assertTrue(r.label(), r.label().contains("calculado"));
    }

    @Test public void mafValidoTemPrioridade() {
        BoardModel m = new BoardModel();
        m.setDisplacementL(1.6);
        VehicleSnapshot o = obd();
        o.mafGs = 8f;
        m.update(1_000_000L, o);
        assertEquals(60 / (8.0 / 14.7 / 740 * 3600), m.reading(BoardModel.Metric.INST).value, 0.01);
    }

    @Test public void animacaoTerminaNoAlvo() {
        assertEquals(10f, DashGauge.ease(10f, 50f, 0f), 0f);
        assertEquals(50f, DashGauge.ease(10f, 50f, 1f), 0f);
        assertEquals(50f, DashGauge.ease(10f, 50f, 2f), 0f);
        assertTrue(DashGauge.ease(0f, 100f, 0.5f) > 50f);
    }
}
