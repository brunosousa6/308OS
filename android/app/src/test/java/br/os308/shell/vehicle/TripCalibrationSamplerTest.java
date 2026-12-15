package br.os308.shell.vehicle;

import org.junit.Test;

import java.util.List;
import java.util.Locale;

import br.os308.shell.core.KeyValueStore;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class TripCalibrationSamplerTest {
    // SINTETICO: quadros, tempos e acumulados gerados para estes testes.
    private static final long BEGIN = 100_000, END = 1_900_000;
    private static final double EPS = 1e-10;
    private final MemoryLedger ledger = new MemoryLedger();
    private final TripCalibrationSampler sampler = new TripCalibrationSampler(ledger);

    @Test
    public void zeroNoInicioUsaQuadroFinalELitrosBaseDaJanela() {
        assertTrue(sampler.begin("a", BEGIN, 50, 200, tripA(BEGIN, 0, 0)));
        TripCalibrationMath.Sample sample = sampler.end("a", END, 51.5, 220, tripA(END, 20, 87));

        assertTrue(sample.accepted());
        assertEquals(20, sample.km);
        assertEquals(1.74, sample.oemLiters, EPS);
        assertEquals(1.16, sample.factor, EPS);
    }

    @Test
    public void semResetUsaDiferencaDosLitrosAcumulados() {
        assertTrue(sampler.begin("a", BEGIN, 50, 200, tripA(BEGIN, 30, 80)));
        TripCalibrationMath.Sample sample = sampler.end("a", END, 52, 220, tripA(END, 50, 90));

        assertTrue(sample.accepted());
        assertEquals(20, sample.km);
        assertEquals(2.1, sample.oemLiters, EPS);
        assertEquals(1.05, sample.factor, EPS);
    }

    @Test
    public void quedaDoAcumuladoComCarroEmViagemNaoConfirmaResetNoInicio() {
        assertTrue(sampler.begin("a", BEGIN, 0, 0, tripA(BEGIN, 30, 80)));
        assertNull(sampler.end("a", END, 2, 20, tripA(END, 20, 90)));
        assertEquals(0, sampler.aggregate().n);
    }

    @Test
    public void rejeitaFimSemInicioRelogioRegressivoEIdIncorreto() {
        assertNull(sampler.end("a", END, 2, 20, tripA(END, 20, 100)));
        assertTrue(sampler.begin("a", BEGIN, 0, 0, tripA(BEGIN, 0, 0)));
        assertNull(sampler.end("outro", END, 2, 20, tripA(END, 20, 100)));
        assertNull(sampler.end("a", BEGIN - 1, 2, 20, tripA(BEGIN - 1, 20, 100)));
        assertFalse(sampler.begin("b", BEGIN - 1, 0, 0, null));
        assertTrue(sampler.begin("b", BEGIN, 0, 0, null));
        assertNull(sampler.end("b", END, 2, 20, tripA(END, 20, 100)));
        assertEquals(0, sampler.aggregate().n);
    }

    @Test
    public void rejeitaQuadrosVencidosRestauradosSimuladosEFuturosNasDuasPontas() {
        NwdTripFrame frame = tripA(BEGIN, 0, 0).frame;
        assertFalse(sampler.begin("a", BEGIN, 0, 0, stamped(frame, BEGIN, true, false)));
        assertFalse(sampler.begin("a", BEGIN, 0, 0, stamped(frame, BEGIN, false, true)));
        assertFalse(sampler.begin("a", BEGIN, 0, 0, tripA(BEGIN - NwdTripStore.TTL_MS - 1, 0, 0)));
        assertFalse(sampler.begin("a", BEGIN, 0, 0, tripA(BEGIN + 1, 0, 0)));

        frame = tripA(END, 20, 100).frame;
        assertUnusableEnd(stamped(frame, END, true, false));
        assertUnusableEnd(stamped(frame, END, false, true));
        assertUnusableEnd(tripA(END - NwdTripStore.TTL_MS - 1, 20, 100));
        assertUnusableEnd(tripA(END + 1, 20, 100));
        assertUnusableEnd(null);
    }

    @Test
    public void rejeitaCoberturaInsuficienteMesmoComLitrosBasePositivos() {
        assertTrue(sampler.begin("a", BEGIN, 0, 0, tripA(BEGIN, 0, 0)));
        TripCalibrationMath.Sample sample = sampler.end("a", END, 2, 15, tripA(END, 20, 100));

        assertEquals(TripCalibrationMath.Rejection.COBERTURA_INSUFICIENTE, sample.rejection);
        assertEquals(0, sampler.aggregate().n);
    }

    @Test
    public void agregaCandidatoEAcrescentaVersaoSomenteComApply() {
        CalibrationLedger.append(ledger, 500, 0.9, 4);
        String previous = ledger.value;
        collect(0, 2);
        collect(1, 2);
        assertEquals(TripCalibrationMath.Status.AMOSTRA_INSUFICIENTE, sampler.aggregate(true, 600).status);
        collect(2, 2);
        assertFalse(sampler.begin("2", 3 * END + BEGIN, 0, 0, null));

        assertEquals(TripCalibrationMath.Status.CANDIDATO, sampler.aggregate().status);
        assertEquals(TripCalibrationMath.Status.CANDIDATO, sampler.aggregate(false, 700).status);
        assertEquals(previous, ledger.value);
        assertEquals(3, sampler.aggregate(true, 800).n);

        List<CalibrationLedger.Entry> entries = CalibrationLedger.entries(ledger);
        assertEquals(2, entries.size());
        assertTrue(ledger.value.startsWith(previous + "\n"));
        CalibrationLedger.Entry added = entries.get(1);
        assertEquals(2, added.version);
        assertEquals(800, added.atMs);
        assertEquals(1, added.factor, EPS);
        assertEquals(3, added.intervals);
    }

    @Test
    public void applyNaoGravaFatorQuePrecisaDeRevisao() {
        collect(0, 1);
        collect(1, 1);
        collect(2, 1);

        assertEquals(TripCalibrationMath.Status.PRECISA_REVISAO, sampler.aggregate(true, 800).status);
        assertNull(ledger.value);
    }

    private void assertUnusableEnd(NwdTripStore.Stamped invalid) {
        TripCalibrationSampler fresh = new TripCalibrationSampler(ledger);
        assertTrue(fresh.begin("a", BEGIN, 0, 0, tripA(BEGIN, 0, 0)));
        assertNull(fresh.end("a", END, 2, 20, invalid));
    }

    @Test
    public void boardModelColetaJanelasComTripAEFuelMeter() {
        BoardModel model = new BoardModel();
        NwdTripStore store = new NwdTripStore(() -> 0);
        model.setRaiseStore(store);
        model.setTripCalibration(sampler);
        model.setDisplacementL(1.587);
        model.setFuelEthanolPct(30.0);
        VehicleSnapshot obd = new VehicleSnapshot();
        obd.source = "obd2_elm327";
        obd.speedKmh = 90f;
        obd.rpm = 2500f;
        obd.mapKpa = 55f;
        obd.intakeTempC = 30f;

        obd.timestampMs = 1000;
        model.update(1000, 1000, obd);
        assertEquals(0, model.tripCalibration().n);
        store.put(tripA(2000, 0, 0).frame, 2000);
        obd.timestampMs = 2000;
        model.update(2000, 2000, obd);
        double startFuel = model.fuelMeter().fuelBaseL();
        for (int tick = 1; tick <= 1200; tick++) {
            long now = 2000 + tick * 1000L;
            obd.timestampMs = now;
            if (tick % 400 == 0) {
                int km = tick / 40;
                double liters = model.fuelMeter().fuelBaseL() - startFuel;
                int rawL100 = (int) Math.round(liters * 1000 / km);
                store.put(tripA(now, km, rawL100).frame, now);
            }
            model.update(now, now, obd);
            if (tick < 1200) assertTrue(Double.isNaN(model.tripCalibration().factor));
        }
        TripCalibrationMath.Result result = model.tripCalibration();
        assertEquals(3, result.n);
        assertEquals(TripCalibrationMath.Status.CANDIDATO, result.status);
        assertEquals(1, result.factor, 0.03);
        assertNull(ledger.value);
    }

    private void collect(int index, double fuelBaseL) {
        long begin = index * END + BEGIN, end = (index + 1) * END;
        String id = Integer.toString(index);
        assertTrue(sampler.begin(id, begin, 0, 0, tripA(begin, 0, 0)));
        assertTrue(sampler.end(id, end, fuelBaseL, 20, tripA(end, 20, 100)).accepted());
    }

    private static NwdTripStore.Stamped tripA(long atMs, int km, int rawL100) {
        int checksum = (9 + 0x34 + (rawL100 >> 8) + (rawL100 & 255) + (km >> 8) + (km & 255)) & 255;
        String hex = String.format(Locale.ROOT, "FD0934%04X0000%04X%02X", rawL100, km, checksum);
        NwdTripFrame frame = NwdTripFrame.parse(hex);
        assertNotNull(frame);
        return stamped(frame, atMs, false, false);
    }

    private static NwdTripStore.Stamped stamped(NwdTripFrame frame, long atMs, boolean simulated, boolean restored) {
        return new NwdTripStore.Stamped(frame, atMs, 0, 1, simulated, restored);
    }

    private static final class MemoryLedger implements KeyValueStore.Writable {
        String value;

        @Override public String getString(String key, String def) { return value == null ? def : value; }
        @Override public int getInt(String key, int def) { throw new UnsupportedOperationException(); }
        @Override public boolean getBool(String key, boolean def) { throw new UnsupportedOperationException(); }
        @Override public void putString(String key, String value) { this.value = value; }
        @Override public void putInt(String key, int value) { throw new UnsupportedOperationException(); }
        @Override public void putBool(String key, boolean value) { throw new UnsupportedOperationException(); }
    }
}
