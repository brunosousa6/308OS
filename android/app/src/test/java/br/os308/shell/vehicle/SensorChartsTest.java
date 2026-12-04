package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import org.junit.Test;

/** Gráficos de sensores: só dado real e atual; simulado nunca é gravado nem se mistura com o real. */
public class SensorChartsTest {
    private static final long T0 = 1_000_000_000L;

    private static VehicleSnapshot obd(long t, float speed, float rpm) {
        VehicleSnapshot s = new VehicleSnapshot();
        s.source = "obd2_elm327";
        s.timestampMs = t;
        s.speedKmh = speed;
        s.rpm = rpm;
        s.coolantTempC = 88f;
        return s;
    }

    private static float last(SensorCharts c, SensorCharts.Kind k, long now) { return c.series(k).latest(now, 3); }

    @Test public void dadoRealEAtualEhGravado() {
        SensorCharts c = new SensorCharts();
        BoardModel m = new BoardModel();
        VehicleSnapshot s = obd(T0, 60f, 2000f);
        s.mapKpa = 55f;
        s.batteryV = 14.1f;
        m.update(T0, s);
        c.feed(T0, m, s);
        assertEquals(60f, last(c, SensorCharts.Kind.SPEED, T0), 0f);
        assertEquals(2000f, last(c, SensorCharts.Kind.RPM, T0), 0f);
        assertEquals(55f, last(c, SensorCharts.Kind.MAP, T0), 0f);
        assertEquals(14.1f, last(c, SensorCharts.Kind.VOLT, T0), 0.001f);
        assertFalse(c.simulatedSeen());
    }

    @Test public void sinalAusenteFicaLacunaNaoZero() {
        SensorCharts c = new SensorCharts();
        BoardModel m = new BoardModel();
        VehicleSnapshot s = obd(T0, 60f, 2000f);   // sem MAP, admissão e tensão
        m.update(T0, s);
        c.feed(T0, m, s);
        assertTrue(Float.isNaN(last(c, SensorCharts.Kind.MAP, T0)));
        assertTrue(Float.isNaN(last(c, SensorCharts.Kind.INTAKE, T0)));
        assertTrue(Float.isNaN(last(c, SensorCharts.Kind.VOLT, T0)));
    }

    @Test public void snapshotVelhoNaoEntraNasSeriesDoSnapshot() {
        SensorCharts c = new SensorCharts();
        BoardModel m = new BoardModel();
        long now = T0 + BoardModel.SNAPSHOT_MAX_AGE_MS + 5000;
        VehicleSnapshot s = obd(T0, 60f, 2000f);
        s.mapKpa = 55f;
        m.update(now, s);
        c.feed(now, m, s);
        assertTrue(Float.isNaN(last(c, SensorCharts.Kind.MAP, now)));
    }

    @Test public void simuladoNuncaEhGravadoEAvisa() {
        SensorCharts c = new SensorCharts();
        BoardModel m = new BoardModel();
        VehicleSnapshot s = obd(T0, 60f, 2000f);
        s.source = "obd2_elm327_replay";
        s.simulated = true;
        m.update(T0, s);
        c.feed(T0, m, s);
        assertTrue(c.simulatedSeen());
        assertTrue(Float.isNaN(last(c, SensorCharts.Kind.SPEED, T0)));
        assertTrue(Float.isNaN(last(c, SensorCharts.Kind.RPM, T0)));
    }

    @Test public void trocaDeRealParaSimuladoLimpaAsSeries() {
        SensorCharts c = new SensorCharts();
        BoardModel m = new BoardModel();
        VehicleSnapshot real = obd(T0, 60f, 2000f);
        m.update(T0, real);
        c.feed(T0, m, real);
        assertEquals(60f, last(c, SensorCharts.Kind.SPEED, T0), 0f);
        VehicleSnapshot sim = obd(T0 + 1000, 90f, 3000f);
        sim.source = "obd2_elm327_replay";
        sim.simulated = true;
        m.update(T0 + 1000, sim);
        c.feed(T0 + 1000, m, sim);
        assertTrue("nunca junta real com simulado", Float.isNaN(c.series(SensorCharts.Kind.SPEED).latest(T0 + 1000, 10)));
    }

    @Test public void clearLimpaTudo() {
        SensorCharts c = new SensorCharts();
        BoardModel m = new BoardModel();
        VehicleSnapshot s = obd(T0, 60f, 2000f);
        m.update(T0, s);
        c.feed(T0, m, s);
        c.clear();
        assertTrue(Float.isNaN(last(c, SensorCharts.Kind.SPEED, T0)));
    }

    @Test public void semSnapshotsNaoQuebra() {
        SensorCharts c = new SensorCharts();
        BoardModel m = new BoardModel();
        m.update(T0, (VehicleSnapshot) null);
        c.feed(T0, m, (VehicleSnapshot[]) null);
        c.feed(T0, m, (VehicleSnapshot) null, (VehicleSnapshot) null);
        assertTrue(Float.isNaN(last(c, SensorCharts.Kind.SPEED, T0)));
    }
}
