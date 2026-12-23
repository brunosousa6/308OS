package br.os308.shell.kit;

import static org.junit.Assert.*;

import org.junit.Test;

import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.VehicleBodyState;
import br.os308.shell.vehicle.VehicleSnapshot;

/** O kit dentro do app de verdade: BoardModel e VehicleBodyState do repositório, sem mudança neles. */
public class KitOverlayTest {
    private final KitStore store = KitStoreTest.store();
    private final KitGate gate = new KitGate(store);

    private static VehicleSnapshot can(long wall) {
        VehicleSnapshot s = new VehicleSnapshot();
        s.source = "nwd_can";
        s.timestampMs = wall;
        s.stale.add("speed_kmh");
        s.unavailable.add("fuel_level_pct");
        s.outsideTempC = 20f;
        return s;
    }

    private static String dump(VehicleSnapshot s) {
        return s.speedKmh + "|" + s.rpm + "|" + s.fuelLevelPct + "|" + s.reverse + "|" + s.outsideTempC + "|" + s.stale + "|" + s.unavailable + "|" + s.noData
                + "|" + s.evidence.keySet() + "|" + s.carSignals.keySet() + "|" + s.doors.anyOpen() + "|" + java.util.Arrays.toString(s.parking.rear);
    }

    @Test public void emSombraOSnapshotSaiIgual() {
        store.accept(KitStoreTest.can(1, 1, "\"kmh\":50,\"rpm\":2000,\"tanque_pct\":40,\"re\":1,\"porta_de\":1,\"re_1_cm\":30"), "", 1000);
        VehicleSnapshot s = can(5000);
        String before = dump(s);
        assertEquals(0, KitOverlay.apply(s, gate, store, 1000));
        assertEquals(before, dump(s));
    }

    @Test public void velocidadeETanqueChegamAoComputadorDeBordo() {
        gate.restore(KitSignal.KMH, "ON");
        gate.restore(KitSignal.TANQUE_PCT, "ON");
        store.accept(KitStoreTest.can(1, 1, "\"kmh\":63.2,\"tanque_pct\":40"), "", 1000);
        VehicleSnapshot s = can(5000);
        assertEquals(2, KitOverlay.apply(s, gate, store, 1100));
        assertFalse(s.unavailable.contains("fuel_level_pct"));
        BoardModel m = new BoardModel();
        m.update(5000, 1100, s);
        BoardModel.Reading v = m.reading(BoardModel.Metric.SPEED);
        assertEquals(BoardModel.State.LIVE, v.state);
        assertEquals(63.2, v.value, 0.01);
        assertEquals("CAN", v.origin.label);
        assertEquals(40, s.fuelLevelPct, 0);
    }

    @Test public void kitCaiuVoltaAFonteDeSempre() {
        gate.restore(KitSignal.EXTERNA, "ON");
        store.accept(KitStoreTest.can(1, 1, "\"externa_c\":25"), "", 1000);
        VehicleSnapshot s = can(5000);
        KitOverlay.apply(s, gate, store, 1500);
        assertEquals(25, s.outsideTempC, 0);
        s = can(9000);
        KitOverlay.apply(s, gate, store, 5000);
        assertEquals(20, s.outsideTempC, 0);
    }

    @Test public void sensoresDeReAparecemNaTelaQueJaExiste() {
        for (KitSignal k : new KitSignal[] {KitSignal.RE, KitSignal.RE_1, KitSignal.RE_2, KitSignal.RE_3, KitSignal.RE_4}) gate.restore(k, "ON");
        store.accept(KitStoreTest.can(1, 1, "\"re\":1,\"re_1_cm\":30,\"re_2_cm\":60,\"re_3_cm\":255,\"re_4_cm\":null"), "", 1000);
        VehicleSnapshot s = can(5000);
        KitOverlay.apply(s, gate, store, 1000);
        VehicleBodyState b = VehicleBodyState.fromSnapshot(s);
        VehicleBodyState.Sector[] sec = VehicleBodyState.Sector.values();
        assertEquals(VehicleBodyState.Level.CRITICAL, b.sensor(sec[4]));
        assertEquals(VehicleBodyState.Level.NEAR, b.sensor(sec[5]));
        assertEquals(VehicleBodyState.Level.NONE, b.sensor(sec[6]));
        assertEquals("sem dado não é livre", VehicleBodyState.Level.UNKNOWN, b.sensor(sec[7]));
    }

    @Test public void snapshotSimuladoNuncaRecebeDadoReal() {
        gate.restore(KitSignal.KMH, "ON");
        store.accept(KitStoreTest.can(1, 1, "\"kmh\":63.2"), "", 1000);
        VehicleSnapshot s = can(5000);
        s.simulated = true;
        assertEquals(0, KitOverlay.apply(s, gate, store, 1000));
    }
}
