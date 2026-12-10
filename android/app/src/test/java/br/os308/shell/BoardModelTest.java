package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.BoardModel.Metric;
import br.os308.shell.vehicle.BoardModel.Origin;
import br.os308.shell.vehicle.BoardModel.Reading;
import br.os308.shell.vehicle.BoardModel.State;
import br.os308.shell.vehicle.TripEstimator;
import br.os308.shell.vehicle.VehicleSnapshot;

/** Seleção de fonte por métrica do computador de bordo (CAN primeiro): lógica pura, sem Android. */
public class BoardModelTest {
    private static final long T0 = 1_000_000L;

    private static VehicleSnapshot snap(String source, boolean sim, long ts) {
        VehicleSnapshot s = new VehicleSnapshot();
        s.source = source;
        s.simulated = sim;
        s.timestampMs = ts;
        return s;
    }

    private static VehicleSnapshot can(long ts) { return snap("nwd_can", false, ts); }

    private static VehicleSnapshot obd(long ts) { return snap("obd2_elm327", false, ts); }

    private static Reading r(BoardModel m, Metric k) { return m.reading(k); }

    // ---- CAN primeiro / troca de fonte

    @Test public void canWinsWhenBothValid() {
        VehicleSnapshot c = can(T0), o = obd(T0);
        c.speedKmh = 52f;
        o.speedKmh = 50f;
        BoardModel m = new BoardModel();
        m.update(T0, o, c);                                   // ordem de entrada não importa
        Reading s = r(m, Metric.SPEED);
        assertEquals(State.LIVE, s.state);
        assertEquals(Origin.CAN, s.origin);
        assertEquals("52", s.display());
        assertEquals("CAN • ao vivo", s.label());
    }

    @Test public void perMetricSelection_canLacksRpmSoObdCoversIt() {
        VehicleSnapshot c = can(T0), o = obd(T0);
        c.speedKmh = 52f;                                     // a caixa Raise não entrega rpm/temperatura do motor
        o.rpm = 2160f;
        o.coolantTempC = 92f;
        c.outsideTempC = 18f;
        BoardModel m = new BoardModel();
        m.update(T0, c, o);
        assertEquals(Origin.CAN, r(m, Metric.SPEED).origin);
        assertEquals(Origin.OBD, r(m, Metric.RPM).origin);
        assertEquals("2.160", r(m, Metric.RPM).display());
        assertEquals("OBD-II • ao vivo", r(m, Metric.RPM).label());
        assertEquals(Origin.OBD, r(m, Metric.COOLANT).origin);
        assertEquals("92", r(m, Metric.COOLANT).display());
        assertEquals(Origin.CAN, r(m, Metric.OUTSIDE).origin);
    }

    @Test public void sourceSwitchCanToObdAndBack() {
        BoardModel m = new BoardModel();
        VehicleSnapshot c = can(T0);
        c.speedKmh = 40f;
        m.update(T0, c);
        assertEquals(Origin.CAN, r(m, Metric.SPEED).origin);

        VehicleSnapshot o = obd(T0 + 1000);                   // CAN some, OBD assume
        o.speedKmh = 41f;
        m.update(T0 + 1000, o);
        assertEquals(Origin.OBD, r(m, Metric.SPEED).origin);
        assertEquals("41", r(m, Metric.SPEED).display());

        VehicleSnapshot c2 = can(T0 + 2000);                  // CAN volta e reassume
        c2.speedKmh = 42f;
        m.update(T0 + 2000, c2, o);
        assertEquals(Origin.CAN, r(m, Metric.SPEED).origin);
        assertEquals("42", r(m, Metric.SPEED).display());
    }

    @Test public void canFieldMissingFallsBackToObdWithinSameUpdate() {
        VehicleSnapshot c = can(T0), o = obd(T0);
        c.stale.add("speed_kmh");                             // CAN: velocidade vencida (campo null + id em stale)
        o.speedKmh = 33f;
        BoardModel m = new BoardModel();
        m.update(T0, c, o);
        assertEquals(Origin.OBD, r(m, Metric.SPEED).origin);
    }

    // ---- perda de dados e vencimento

    @Test public void lossOfAllSources_keepsLastValueMarkedStaleThenDashes() {
        BoardModel m = new BoardModel();
        VehicleSnapshot c = can(T0);
        c.speedKmh = 52f;
        c.outsideTempC = 18f;
        m.update(T0, c);
        // mesmo snapshot (velho) reapresentado 10 s depois: perdeu validade
        m.update(T0 + 10_000, c);
        Reading s = r(m, Metric.SPEED);
        assertEquals(State.STALE, s.state);
        assertEquals("52", s.display());
        assertEquals("CAN • vencido há 10 s", s.label());
        // sem snapshot nenhum: continua vencido (até HOLD_MS), depois "—"
        m.update(T0 + 20_000);
        assertEquals(State.STALE, r(m, Metric.OUTSIDE).state);
        assertFalse(m.hasSource());
        m.update(T0 + BoardModel.HOLD_MS + 1000);
        Reading gone = r(m, Metric.SPEED);
        assertEquals(State.MISSING, gone.state);
        assertEquals("—", gone.display());
        assertEquals("", gone.unit());
    }

    @Test public void snapshotOlderThanContractLimitIsNotLive() {
        BoardModel m = new BoardModel();
        VehicleSnapshot o = can(T0);
        o.rpm = 3000f;
        m.update(T0 + BoardModel.SNAPSHOT_MAX_AGE_MS, o);     // exatamente no limite: vale
        assertEquals(State.LIVE, r(m, Metric.RPM).state);
        m.update(T0 + BoardModel.SNAPSHOT_MAX_AGE_MS + 1, o);  // 1 ms além: vencido
        assertEquals(State.STALE, r(m, Metric.RPM).state);
    }

    @Test public void obdSnapshotUsesLongerLimit() {
        BoardModel m = new BoardModel();
        VehicleSnapshot o = obd(T0);
        o.rpm = 3000f;
        m.update(T0 + BoardModel.OBD_SNAPSHOT_MAX_AGE_MS, o);
        assertEquals(State.LIVE, r(m, Metric.RPM).state);
        m.update(T0 + BoardModel.OBD_SNAPSHOT_MAX_AGE_MS + 1, o);
        assertEquals(State.STALE, r(m, Metric.RPM).state);
    }

    @Test public void outOfRangeValuesAreInvalid() {
        BoardModel m = new BoardModel();
        VehicleSnapshot c = can(T0);
        c.rpm = 9000f;
        c.speedKmh = -3f;
        c.outsideTempC = 99f;
        m.update(T0, c);
        assertEquals(State.MISSING, r(m, Metric.RPM).state);
        assertEquals(State.MISSING, r(m, Metric.SPEED).state);
        assertEquals(State.MISSING, r(m, Metric.OUTSIDE).state);
    }

    @Test public void unknownRealSourceIsIgnored() {
        BoardModel m = new BoardModel();
        VehicleSnapshot none = snap("none", false, T0);
        none.speedKmh = 99f;                                  // fonte real desconhecida: nunca vira número na tela
        m.update(T0, none);
        assertEquals(State.MISSING, r(m, Metric.SPEED).state);
        assertEquals("sem fonte", r(m, Metric.SPEED).label());
    }

    // ---- consumo em km/L

    @Test public void l100ConvertedToKmPerLOnlyWhenPositiveAndValid() {
        VehicleSnapshot c = snap("nwd_can", false, T0);
        c.speedKmh = 50f;
        c.instantConsumptionL100 = 8.0f;
        c.avgConsumptionL100 = 8.5f;
        BoardModel m = new BoardModel();
        m.update(T0, c);
        assertEquals("12,5", r(m, Metric.INST).display());
        assertEquals("km/L", r(m, Metric.INST).unit());
        assertEquals("11,8", r(m, Metric.AVG).display());
        assertEquals("CAN • painel", r(m, Metric.AVG).label());

        for (float bad : new float[] {0f, -4f, Float.NaN, Float.POSITIVE_INFINITY, 0.1f}) {
            VehicleSnapshot b = can(T0 + 1000);
            b.speedKmh = 50f;
            b.instantConsumptionL100 = bad;
            b.avgConsumptionL100 = bad;
            BoardModel mb = new BoardModel();
            mb.update(T0 + 1000, b);
            assertEquals("L/100=" + bad, "—", r(mb, Metric.INST).display());
            assertEquals("L/100=" + bad, "—", r(mb, Metric.AVG).display());
        }
    }

    @Test public void idleSuspendsInstantKmPerLAndNeverHoldsIt() {
        BoardModel m = new BoardModel();
        VehicleSnapshot moving = can(T0);
        moving.speedKmh = 50f;
        moving.instantConsumptionL100 = 8f;
        m.update(T0, moving);
        assertEquals("12,5", r(m, Metric.INST).display());

        VehicleSnapshot idle = can(T0 + 1000);                // marcha lenta: 0 km/h com consumo L/100 declarado
        idle.speedKmh = 0f;
        idle.instantConsumptionL100 = 1.2f;
        m.update(T0 + 1000, idle);
        Reading i = r(m, Metric.INST);
        assertEquals(State.MISSING, i.state);                 // nada de valor antigo "vencido"
        assertEquals("—", i.display());
        assertEquals("parado", i.label());
        assertEquals("0", r(m, Metric.SPEED).display());
    }

    @Test public void instantReadingExpiredShowsDashNotOldValue() {
        BoardModel m = new BoardModel();
        VehicleSnapshot c = can(T0);
        c.speedKmh = 60f;
        c.instantConsumptionL100 = 6f;
        m.update(T0, c);
        m.update(T0 + 8000, c);                               // leitura vencida
        assertEquals("—", r(m, Metric.INST).display());
        assertEquals(State.STALE, r(m, Metric.SPEED).state);  // a velocidade, essa sim, aparece vencida
    }

    @Test public void rawNwdValuesNeverBecomeKmPerL() {
        VehicleSnapshot c = can(T0);
        c.speedKmh = 40f;
        c.board.instantOilRaw = 64f;                          // board.*: unidade não declarada
        c.board.avgOilRaw = 71f;
        c.board.rangeRaw = 418f;
        c.board.tripARaw = 164f;
        BoardModel m = new BoardModel();
        m.update(T0, c);
        for (Metric k : new Metric[] {Metric.INST, Metric.AVG, Metric.RANGE, Metric.TRIP}) {
            Reading x = r(m, k);
            assertEquals(k.name(), State.MISSING, x.state);
            assertEquals(k.name(), "—", x.display());
            assertEquals(k.name(), "", x.unit());
            assertTrue(k.name() + ": " + x.label(), x.label().contains("bruto"));
            assertFalse(k.name() + ": " + x.label(), x.label().contains("km/L"));
            assertFalse(k.name() + ": " + x.label(), x.label().contains("km/h"));
        }
        assertEquals("CAN • bruto 64,0 (unidade n/d)", r(m, Metric.INST).label());
    }

    // ---- estimativa por OBD

    @Test public void obdEstimateNeedsSpeedAndMafAndIsLabeledEstimated() {
        BoardModel m = new BoardModel();
        VehicleSnapshot o = obd(T0);
        o.speedKmh = 60f;
        o.mafGs = 8f;
        m.update(T0, o);
        Reading i = r(m, Metric.INST);
        assertEquals(State.LIVE, i.state);
        assertEquals(Origin.ESTIMATED, i.origin);
        assertTrue(i.label(), i.label().startsWith("Estimado"));
        double lh = 8.0 / 14.7 / 740 * 3600;
        assertEquals(60 / lh, i.value, 0.01);                   // km/L = velocidade / (L/h)
        assertEquals("km/L", i.unit());

        VehicleSnapshot noMaf = obd(T0 + 1000);
        noMaf.speedKmh = 60f;
        BoardModel m2 = new BoardModel();
        m2.update(T0 + 1000, noMaf);
        assertEquals("—", r(m2, Metric.INST).display());

        VehicleSnapshot noSpeed = obd(T0 + 1000);
        noSpeed.mafGs = 8f;
        BoardModel m3 = new BoardModel();
        m3.update(T0 + 1000, noSpeed);
        assertEquals("—", r(m3, Metric.INST).display());

        VehicleSnapshot stopped = obd(T0 + 1000);
        stopped.speedKmh = 0f;
        stopped.mafGs = 2f;                                   // marcha lenta
        BoardModel m4 = new BoardModel();
        m4.update(T0 + 1000, stopped);
        assertEquals("—", r(m4, Metric.INST).display());

        for (float badMaf : new float[] {0f, -1f, 301f, Float.NaN}) {
            VehicleSnapshot b = obd(T0 + 1000);
            b.speedKmh = 60f;
            b.mafGs = badMaf;
            BoardModel mb = new BoardModel();
            mb.update(T0 + 1000, b);
            assertEquals("maf=" + badMaf, "—", r(mb, Metric.INST).display());
        }
    }

    @Test public void estimateIsNotUsedWhenCanGivesValidInstantConsumption() {
        VehicleSnapshot c = can(T0), o = obd(T0);
        c.speedKmh = 50f;
        c.instantConsumptionL100 = 10f;
        o.speedKmh = 50f;
        o.mafGs = 8f;
        BoardModel m = new BoardModel();
        m.update(T0, c, o);
        assertEquals(Origin.CAN, r(m, Metric.INST).origin);
        assertEquals("10,0", r(m, Metric.INST).display());
    }

    @Test public void avgEstimateNeedsValidatedBaseDistance() {
        BoardModel m = new BoardModel();
        long t = T0;
        for (int i = 0; i < 100; i++, t += 1000) {            // 100 s a 60 km/h = 1,67 km (< 2 km de base)
            VehicleSnapshot o = obd(t);
            o.speedKmh = 60f;
            o.mafGs = 8f;
            m.update(t, o);
        }
        assertEquals("—", r(m, Metric.AVG).display());
        assertNull(m.localTrip().avgKmPerL());
        for (int i = 0; i < 40; i++, t += 1000) {             // passa de 2 km
            VehicleSnapshot o = obd(t);
            o.speedKmh = 60f;
            o.mafGs = 8f;
            m.update(t, o);
        }
        Reading a = r(m, Metric.AVG);
        assertEquals(State.LIVE, a.state);
        assertEquals(Origin.ESTIMATED, a.origin);
        assertNotNull(a.value);
        assertEquals(r(m, Metric.INST).value, a.value, 0.05);   // velocidade e vazão constantes: média = instantâneo
        assertTrue(a.label(), a.label().startsWith("Estimado"));
        // distância local também é estimada
        Reading trip = r(m, Metric.TRIP);
        assertEquals(Origin.ESTIMATED, trip.origin);
        assertEquals(2.3, trip.value, 0.05);
    }

    @Test public void localTripBecomesStaleWhenDataStopsInsteadOfFreezingAsLive() {
        BoardModel m = new BoardModel();
        long t = T0;
        for (int i = 0; i < 140; i++, t += 1000) {
            VehicleSnapshot o = obd(t);
            o.speedKmh = 60f;
            o.mafGs = 8f;
            m.update(t, o);
        }
        assertEquals(State.LIVE, r(m, Metric.TRIP).state);
        assertEquals(State.LIVE, r(m, Metric.AVG).state);
        long lastGood = t - 1000;
        m.update(lastGood + 10_000);                          // 10 s sem nenhum dado
        Reading trip = r(m, Metric.TRIP);
        assertEquals(State.STALE, trip.state);
        assertTrue(trip.label(), trip.label().contains("vencido há 10 s"));
        assertEquals(State.STALE, r(m, Metric.AVG).state);
        m.update(lastGood + 600_000);                         // muito depois: acumulado continua, sempre marcado vencido
        assertEquals(State.STALE, r(m, Metric.TRIP).state);
        m.resetLocalTrip();
        m.update(lastGood + 600_001);
        assertEquals(State.MISSING, r(m, Metric.TRIP).state);
    }

    // ---- C02 (2026-12-10): base de tempo da viagem local. Na central a hora é CIVIL (~1,8e12 ms em 2026) e o relógio
    // monotônico conta desde o boot (minutos). A foto de 10/12 mostrou "Estimado · vencido há 499126 h" = civil − monotônico.

    private static final long WALL_2026 = 1_796_900_000_000L;   // 2026-12-10 (UTC), hora civil da central
    private static final long MONO_BOOT = 240_000L;              // 4 min desde o boot

    private static BoardModel drive2026(int seconds) {
        BoardModel m = new BoardModel();
        for (int i = 0; i < seconds; i++) {
            VehicleSnapshot o = obd(WALL_2026 + i * 1000L);
            o.speedKmh = 60f;
            o.mafGs = 8f;
            m.update(WALL_2026 + i * 1000L, MONO_BOOT + i * 1000L, o);
        }
        return m;
    }

    @Test public void localTripAgeUsesMonotonicClockNotCivilMinusMonotonic() {
        BoardModel m = drive2026(140);
        assertEquals(State.LIVE, r(m, Metric.TRIP).state);
        assertEquals(State.LIVE, r(m, Metric.AVG).state);
        long lastWall = WALL_2026 + 139_000L, lastMono = MONO_BOOT + 139_000L;
        m.update(lastWall + 10_000, lastMono + 10_000);         // 10 s sem dado
        Reading trip = r(m, Metric.TRIP);
        assertEquals(State.STALE, trip.state);
        assertEquals(10_000, trip.ageMs);
        assertTrue(trip.label(), trip.label().contains("vencido há 10 s"));
        assertFalse(trip.label(), trip.label().matches(".*\\d+ h$"));
        assertTrue(r(m, Metric.AVG).ageMs < 60_000);
    }

    @Test public void civilClockJumpDoesNotChangeLocalTripAge() {
        BoardModel m = drive2026(140);
        long lastWall = WALL_2026 + 139_000L, lastMono = MONO_BOOT + 139_000L;
        m.update(lastWall + 3_600_000L, lastMono + 1000);       // NTP/GPS adianta a hora civil em 1 h; passou 1 s de verdade
        assertEquals(State.LIVE, r(m, Metric.TRIP).state);
        m.update(lastWall - 86_400_000L, lastMono + 2000);      // RTC volta um dia
        assertEquals(State.LIVE, r(m, Metric.TRIP).state);
        assertTrue(r(m, Metric.TRIP).ageMs >= 0 && r(m, Metric.TRIP).ageMs <= 3000);
    }

    @Test public void restoredTripAfterRebootIsNeverLiveAndHasNoFakeAge() {
        BoardModel m = new BoardModel();
        assertTrue(m.localTrip().restore("1;12.0;2100000;2.0;12.0"));
        m.update(WALL_2026, 5_000L);                            // logo após o boot, sem nenhum dado
        Reading trip = r(m, Metric.TRIP);
        assertEquals(State.STALE, trip.state);
        assertEquals(-1, trip.ageMs);
        assertTrue(trip.label(), trip.label().contains("sem dado novo"));
        assertFalse(trip.label(), trip.label().contains("vencido há"));
        Reading avg = r(m, Metric.AVG);
        assertEquals(State.STALE, avg.state);
        assertFalse(avg.label(), avg.label().contains("vencido há"));
    }

    @Test public void renderedTripTextsUnder2026ClocksShowRealAge() {
        BoardModel m = drive2026(140);
        m.update(WALL_2026 + 149_000L, MONO_BOOT + 149_000L);   // 10 s sem dado
        Reading avg = r(m, Metric.AVG);
        String card = avg.label(), tag = br.os308.shell.widget.TripPresenter.sourceTag(avg, null);
        String[] split = br.os308.shell.widget.TripPresenter.splitAvg(avg, null);
        for (String s : new String[] {card, tag, split[2], br.os308.shell.widget.TripPresenter.board(avg, null).tag}) {
            assertTrue(s, s.contains("vencido há 10 s"));
            assertFalse(s, s.contains("499"));
        }
        BoardModel restored = new BoardModel();
        assertTrue(restored.localTrip().restore("1;12.0;2100000;2.0;12.0"));
        restored.update(WALL_2026, 5_000L);
        String t = br.os308.shell.widget.TripPresenter.sourceTag(r(restored, Metric.TRIP), null);
        assertTrue(t, t.startsWith("restaurado, sem dado novo"));
    }

    @Test public void implausibleAgeIsNeverPrintedAsHours() {
        assertEquals("idade desconhecida", BoardModel.staleText(499_126L * 3_600_000L));
        assertEquals("idade desconhecida", BoardModel.staleText(-5));
        assertEquals("vencido há 10 s", BoardModel.staleText(10_000));
        assertEquals("vencido há 2 h", BoardModel.staleText(2 * 3_600_000L));
    }

    @Test public void gapsInDataAreNotIntegrated() {
        TripEstimator e = new TripEstimator();
        e.feed(T0, 60.0, 8.0, false);
        e.feed(T0 + 1000, 60.0, 8.0, false);
        double before = e.baseKm();
        e.feed(T0 + 1000 + TripEstimator.MAX_GAP_MS + 1, 60.0, 8.0, false);   // buraco: não inventa distância
        assertEquals(before, e.baseKm(), 1e-9);
        e.feed(T0 + 2000 + TripEstimator.MAX_GAP_MS + 1, null, 8.0, false);   // sem velocidade: sem distância
        assertEquals(before, e.baseKm(), 1e-9);
        e.reset();
        assertNull(e.tripKm());
    }

    @Test public void avgSpeedCountsStopsLikeThePanelAndNeedsAMinute() {
        TripEstimator e = new TripEstimator();
        e.feed(T0, 40.0, null, false);
        long t = T0;
        for (int i = 0; i < 30; i++) { t += 1000; e.feed(t, 40.0, null, false); }   // 30 s a 40 km/h
        assertNull(e.avgSpeedKmh());                                              // menos de 1 min: "—"
        for (int i = 0; i < 30; i++) { t += 1000; e.feed(t, 0.0, null, false); }    // 30 s parado (semáforo)
        assertEquals(20.0, e.avgSpeedKmh(), 1e-6);                                // parada conta, como no painel
        e.feed(t + TripEstimator.MAX_GAP_MS + 1, 40.0, null, false);              // buraco: nem tempo nem distância
        assertEquals(20.0, e.avgSpeedKmh(), 1e-6);
        e.reset();
        assertNull(e.avgSpeedKmh());
    }

    @Test public void rangeHasNoEstimateWithoutValidatedBase() {
        VehicleSnapshot o = obd(T0);
        o.fuelLevelPct = 60f;
        o.speedKmh = 60f;
        o.mafGs = 8f;
        BoardModel m = new BoardModel();
        m.update(T0, o);
        assertEquals("—", r(m, Metric.RANGE).display());      // tanque/nível não validados: nada de autonomia inventada

        VehicleSnapshot c = can(T0 + 1000);
        c.rangeKm = 418f;
        m.update(T0 + 1000, c, o);
        assertEquals("418", r(m, Metric.RANGE).display());
        assertEquals("CAN • painel", r(m, Metric.RANGE).label());
    }

    // ---- simulado sempre rotulado

    @Test public void simulatedIsAlwaysLabeledSimulatedWhateverTheTransport() {
        VehicleSnapshot c = snap("nwd_can", true, T0);        // emulador: provider NWD marca simulated
        c.speedKmh = 43f;
        c.rpm = 2321f;
        c.coolantTempC = 73f;
        c.outsideTempC = 20f;
        c.instantConsumptionL100 = 7f;
        c.avgConsumptionL100 = 7.5f;
        c.rangeKm = 400f;
        c.tripKm = 12.3f;
        BoardModel m = new BoardModel();
        m.update(T0, c);
        for (Metric k : Metric.values()) {
            if (k.derived) continue;   // consumo parado / autonomia estimada: só existem com ar e nível de combustível
            Reading x = r(m, k);
            assertEquals(k.name(), State.LIVE, x.state);
            assertEquals(k.name(), Origin.SIMULATED, x.origin);
            assertTrue(k.name() + ": " + x.label(), x.label().startsWith("SIMULADO"));
            assertTrue(x.isSimulated());
        }
        assertEquals("SIMULADO CAN • ao vivo", r(m, Metric.SPEED).label());

        VehicleSnapshot replay = snap("obd2_elm327_replay", true, T0 + 1000);
        replay.speedKmh = 60f;
        replay.mafGs = 8f;
        replay.rpm = 2000f;
        BoardModel m2 = new BoardModel();
        m2.update(T0 + 1000, replay);
        assertEquals("SIMULADO OBD-II • ao vivo", r(m2, Metric.RPM).label());
        Reading est = r(m2, Metric.INST);
        assertEquals(Origin.SIMULATED, est.origin);           // estimativa de fonte simulada continua SIMULADO
        assertTrue(est.label(), est.label().startsWith("SIMULADO Estimado"));
    }

    @Test public void simulatedStaleStaysLabeledSimulated() {
        VehicleSnapshot s = snap("simulated", true, T0);
        s.speedKmh = 30f;
        BoardModel m = new BoardModel();
        m.update(T0, s);
        m.update(T0 + 12_000, s);
        Reading x = r(m, Metric.SPEED);
        assertEquals(State.STALE, x.state);
        assertEquals("SIMULADO • vencido há 12 s", x.label());
    }

    @Test public void rawNoteOfSimulatedCanIsAlsoLabeledSimulated() {
        VehicleSnapshot c = snap("nwd_can", true, T0);
        c.board.instantOilRaw = 64f;
        BoardModel m = new BoardModel();
        m.update(T0, c);
        assertTrue(r(m, Metric.INST).label(), r(m, Metric.INST).label().startsWith("SIMULADO"));
    }

    // ---- formatação

    @Test public void formatsPtBr() {
        assertEquals("2.160", BoardModel.formatDec(2160, 0));
        assertEquals("11,8", BoardModel.formatDec(11.8, 1));
        assertEquals("164", BoardModel.format(Metric.TRIP, 164.2));
        assertEquals("12,3", BoardModel.format(Metric.TRIP, 12.34));
        assertEquals("0,0", BoardModel.formatDec(0.004, 1));
        assertEquals("-5", BoardModel.formatDec(-5, 0));
        assertEquals("—", BoardModel.formatDec(Double.NaN, 1));
    }

    @Test public void noSourceAllDashes() {
        BoardModel m = new BoardModel();
        for (Metric k : Metric.values()) {
            assertEquals("—", r(m, k).display());
            assertEquals("sem fonte", r(m, k).label());
        }
        m.update(T0);
        assertFalse(m.hasSource());
    }

    // ---- fusão CAN + OBD (campo 2026-12-04: OBD com ciclo de ~5 s precisa entrar com a CAN ativa)

    @Test public void fusion_canFreshWins_obdFillsGaps_originPerField() {
        VehicleSnapshot c = can(T0), o = obd(T0 - 5_000);     // OBD: fim da última coleta há 5 s (ainda vale)
        c.speedKmh = 60f;
        c.outsideTempC = 21f;
        o.speedKmh = 58f;
        o.rpm = 2100f;
        o.coolantTempC = 81f;
        BoardModel m = new BoardModel();
        m.update(T0, c, o);
        assertEquals(Origin.CAN, r(m, Metric.SPEED).origin);
        assertEquals("CAN • ao vivo", r(m, Metric.SPEED).label());
        assertEquals(Origin.OBD, r(m, Metric.RPM).origin);
        assertEquals("OBD-II • ao vivo", r(m, Metric.COOLANT).label());
        assertEquals("81", r(m, Metric.COOLANT).display());
        assertEquals(Origin.CAN, r(m, Metric.OUTSIDE).origin);
    }

    @Test public void fusion_canStaleFallsToObd() {
        VehicleSnapshot c = can(T0), o = obd(T0 - 4_000);
        c.stale.add("speed_kmh");
        o.speedKmh = 44f;
        BoardModel m = new BoardModel();
        m.update(T0, c, o);
        assertEquals(Origin.OBD, r(m, Metric.SPEED).origin);
        assertEquals("44", r(m, Metric.SPEED).display());
    }

    @Test public void fusion_bothExpired_isVencido() {
        VehicleSnapshot c = can(T0 - 5_000), o = obd(T0 - 12_000);
        c.speedKmh = 60f;
        o.rpm = 2000f;
        BoardModel m = new BoardModel();
        m.update(T0, c, o);
        m.update(T0, c, o);
        assertFalse(r(m, Metric.RPM).state == State.LIVE);
        assertFalse(r(m, Metric.SPEED).state == State.LIVE);
        assertEquals("vencido", r(m, Metric.RPM).why);
    }

    @Test public void fusion_obdHeldValueIsNotLive() {
        VehicleSnapshot c = can(T0), o = obd(T0);
        o.coolantTempC = 81f;
        o.stale.add("coolant_temp_c");                        // segurado pelo provedor (>3 s)
        BoardModel m = new BoardModel();
        m.update(T0, c, o);
        assertFalse(r(m, Metric.COOLANT).state == State.LIVE);
    }

    @Test public void fusion_obdEstimatesConsumptionWhileCanIsActive() {
        VehicleSnapshot c = can(T0), o = obd(T0 - 4_000);
        c.speedKmh = 60f;
        o.speedKmh = 60f;
        o.mapKpa = 60f;
        o.rpm = 2200f;
        o.intakeTempC = 30f;
        BoardModel m = new BoardModel();
        m.setDisplacementL(1.587);
        m.update(T0, c, o);
        Reading inst = r(m, Metric.INST);
        assertEquals(State.LIVE, inst.state);
        assertEquals(Origin.ESTIMATED, inst.origin);
        assertTrue(inst.estimated);
    }

    @Test public void fusion_simulatedObdNeverLooksReal() {
        VehicleSnapshot c = can(T0), o = snap("obd2_elm327_replay", true, T0);
        o.rpm = 2000f;
        BoardModel m = new BoardModel();
        m.update(T0, c, o);
        assertEquals(Origin.SIMULATED, r(m, Metric.RPM).origin);
    }

    @Test public void obdSinalAlemDoLimiteDoNivelViraVencidoMesmoComSnapshotLive() {
        VehicleSnapshot o = obd(T0);
        o.speedKmh = 50f;
        o.signals.put("speed_kmh", new VehicleSnapshot.Signal("speed_kmh", 50f, T0, T0, 0, 5000L, "OBD", "ok",
                br.os308.shell.vehicle.SignalBank.State.LIVE));
        BoardModel m = new BoardModel();
        m.update(T0 + 4000, o);                                // dentro do limite do nivel (5 s): ao vivo
        assertEquals(State.LIVE, r(m, Metric.SPEED).state);
        m.update(T0 + 6000, o);                                // snapshot envelheceu alem do limite do sinal
        assertEquals(State.STALE, r(m, Metric.SPEED).state);   // segurado, nunca LIVE
    }
}
