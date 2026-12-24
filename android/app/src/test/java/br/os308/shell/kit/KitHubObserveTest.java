package br.os308.shell.kit;

import static org.junit.Assert.*;

import org.junit.Before;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import br.os308.shell.core.KeyValueStore;
import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.vehicle.SignalBank;
import br.os308.shell.vehicle.VehicleSnapshot;

/** K09: comparar antes de sobrepor, ligar um por vez e voltar sozinho. Dados sintéticos. */
public class KitHubObserveTest {
    /** Relógios do kit e do OBD de propósito em bases diferentes. */
    private static final long OBD_SHIFT = 5_000_000;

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
    private KitLink.Sink sink;
    private KitHub hub;
    private long now = 1_000, seq;

    @Before public void setUp() {
        prefs.putBool(KitHub.KEY_ENABLED, true);
        prefs.putString(KitHub.KEY_ID_PREFIX + "can", "a1b2c3");
        hub = make();
        hub.refresh();
    }

    private KitHub make() {
        return new KitHub(prefs, new KitHub.LinkFactory() {
            @Override public KitHub.Link create(String host, KitLink.Sink s, KitLink.Clock c) {
                sink = s;
                return new KitHub.Link() {
                    @Override public void run() { }
                    @Override public void close() { }
                    @Override public String lastError() { return ""; }
                };
            }
        }, new MonoClock() { @Override public long nowMs() { return now; } }, false);
    }

    private void kit(KitSignal s, double v) { sink.onPacket(KitStoreTest.can(1, ++seq, "\"" + s.key + "\":" + v), "", now); }

    private VehicleSnapshot can() { VehicleSnapshot s = new VehicleSnapshot(); s.timestampMs = 1; return s; }

    private VehicleSnapshot canKmh(float v, long age) {
        VehicleSnapshot s = can();
        s.speedKmh = v;
        s.carSignals.put("speed_kmh", new VehicleSnapshot.Signal("speed_kmh", v, now - age, now - age, age, 3000, "NWD", "ok", SignalBank.State.LIVE));
        return s;
    }

    private VehicleSnapshot obdKmh(float v, long age) {
        VehicleSnapshot s = can();
        s.speedKmh = v;
        long at = now + OBD_SHIFT - age;
        s.signals.put("speed_kmh", new VehicleSnapshot.Signal("speed_kmh", v, at, at, 0, 6000, "OBD", "ok", SignalBank.State.LIVE));   // idade gravada = 0
        return s;
    }

    private VehicleSnapshot merge(VehicleSnapshot c, VehicleSnapshot o) { return hub.merge(c, o, now, now + OBD_SHIFT); }

    private Double ref(VehicleSnapshot c, VehicleSnapshot o) { return KitHub.reference(KitSignal.KMH, c, o, now + OBD_SHIFT); }

    private void drive() {
        for (int v = 0; v <= 80; v += 10) for (int i = 0; i < 12; i++) {
            now += 1000;
            kit(KitSignal.KMH, v);
            merge(can(), obdKmh(v, 100));
        }
    }

    @Test public void desligadoDevolveIntocadoMesmoComSinalLigado() {
        drive();
        assertEquals(KitGate.Answer.OK, hub.turnOn(KitSignal.KMH, false, now));
        int pairs = hub.gate().compare(KitSignal.KMH).pairs();
        prefs.putBool(KitHub.KEY_ENABLED, false);
        hub.refresh();
        now += 1000;
        VehicleSnapshot c = canKmh(33, 0);
        c.noData.add("rpm");
        assertSame(c, merge(c, obdKmh(33, 0)));
        assertEquals(33f, c.speedKmh, 0);
        assertTrue(c.evidence.isEmpty());
        assertTrue(c.noData.contains("rpm"));
        assertEquals("nem compara", pairs, hub.gate().compare(KitSignal.KMH).pairs());
        assertEquals(KitGate.Answer.NEEDS_MORE_DATA, hub.turnOn(KitSignal.KMH, true, now));
    }

    @Test public void emSombraNaoMudaNada() {
        kit(KitSignal.KMH, 70);
        assertEquals(20f, merge(canKmh(20, 0), null).speedKmh, 0);
    }

    @Test public void semSnapshotDoCanAindaComparaComOObd() {
        for (int i = 0; i < 5; i++) { now += 1000; kit(KitSignal.KMH, 40); assertNull(merge(null, obdKmh(40, 100))); }
        assertEquals(4, hub.gate().compare(KitSignal.KMH).pairs());
    }

    @Test public void comparaUmaVezPorSegundo() {
        for (int i = 0; i < 40; i++) { now += 250; kit(KitSignal.KMH, 40); merge(can(), obdKmh(40, 100)); }
        assertEquals("10 s, menos o primeiro par", 9, hub.gate().compare(KitSignal.KMH).pairs());
    }

    @Test public void ligaGravaESobrepoeEmTodaLeitura() {
        drive();
        assertEquals(KitGate.Answer.OK, hub.turnOn(KitSignal.KMH, false, now));
        assertEquals("ON", prefs.getString(KitHub.KEY_ON_PREFIX + "kmh", ""));
        for (int i = 0; i < 3; i++) { now += 100; kit(KitSignal.KMH, 81); assertEquals(81f, merge(can(), null).speedKmh, 0); }
        assertEquals("sobrevive ao reinício", KitGate.Mode.ON, make().gate().mode(KitSignal.KMH));
        hub.turnOff(KitSignal.KMH);
        assertEquals("", prefs.getString(KitHub.KEY_ON_PREFIX + "kmh", "x"));
        assertNull(merge(can(), null).speedKmh);
    }

    @Test public void moduloForaDoArVoltaAFonteDeHojeSemZero() {
        drive();
        hub.turnOn(KitSignal.KMH, false, now);
        long silent = now;
        while (now - silent < 3000) {
            now += 250;
            Float v = merge(canKmh(80, 0), null).speedKmh;
            assertNotNull(v);
            assertEquals("nunca zero", 80f, v, 0.01);
        }
        VehicleSnapshot c = merge(canKmh(55, 0), null);
        assertEquals(55f, c.speedKmh, 0);
        assertFalse(c.evidence.containsKey("speed_kmh"));
        assertNull("sem fonte de hoje: sem dado", merge(can(), null).speedKmh);
    }

    @Test public void divergiuDezSegundosCaiGravaEGuardaOsValores() {
        drive();
        hub.turnOn(KitSignal.KMH, false, now);
        assertNull(hub.lastDrop());
        for (int i = 0; i < 12; i++) { now += 1000; kit(KitSignal.KMH, 30); merge(can(), obdKmh(80, 100)); }
        assertEquals(KitGate.Mode.SHADOW, hub.gate().mode(KitSignal.KMH));
        assertEquals("", prefs.getString(KitHub.KEY_ON_PREFIX + "kmh", "x"));
        assertEquals(KitSignal.KMH, hub.lastDrop().signal);
        assertEquals(30, hub.lastDrop().kit, 0);
        assertEquals(80, hub.lastDrop().reference, 0);
    }

    @Test public void referenciaDeVelocidadeSoDeAgora() {
        assertEquals("OBD novo ganha do CAN", 50, ref(canKmh(48, 0), obdKmh(50, 1900)), 0);
        assertEquals("OBD de 2 s cai para o CAN", 48, ref(canKmh(48, 100), obdKmh(50, 2000)), 0);
        assertNull(ref(canKmh(48, 2000), obdKmh(50, 2000)));
        assertNull(ref(null, null));
        VehicleSnapshot sim = obdKmh(50, 0);
        sim.simulated = true;
        assertNull(ref(null, sim));
    }

    @Test public void kitNuncaEReferenciaDeleMesmo() {
        drive();
        hub.turnOn(KitSignal.KMH, false, now);
        assertNull(ref(merge(can(), null), null));
    }

    @Test public void portaMantidaPelaNwdContaAsTrocas() {
        for (int i = 0; i < 8; i++) {
            now += 1000;
            VehicleSnapshot c = can();
            c.doors.frontLeft = i % 2 == 1;
            c.evidence.put("doors.front_left", new VehicleSnapshot.Evidence("NWD CAN · DoorInfo", 60_000, true));
            kit(KitSignal.PORTA_DE, i % 2);
            merge(c, null);
        }
        assertEquals(KitCompare.Verdict.MATCH, hub.gate().compare(KitSignal.PORTA_DE).verdict());
    }

    // ---- tanque

    private Double tank(KitSignal s, Double v) {
        now += 1000;
        if (v != null) kit(s, v);
        return hub.tankLiters(now, 60);
    }

    @Test public void tanqueUsaMedianaDeUmMinutoEUmaVezPorMinuto() {
        assertNull("em sombra", tank(KitSignal.TANQUE_L, 30.0));
        assertEquals(KitGate.Answer.NEEDS_PANEL_CHECK, hub.turnOn(KitSignal.TANQUE_L, false, now));
        assertEquals(KitGate.Answer.OK, hub.turnOn(KitSignal.TANQUE_L, true, now));
        int sent = 0;
        for (int i = 0; i <= 180; i++) {
            Double l = tank(KitSignal.TANQUE_L, i % 5 == 0 ? 50.0 : 30.0);     // balanço da curva
            if (i < 60) assertNull(l);
            if (l != null) { sent++; assertEquals(30, l, 0); }
        }
        assertEquals(3, sent);
    }

    @Test public void percentualSoSemLitrosENuncaOsDois() {
        tank(KitSignal.TANQUE_PCT, 50.0);
        hub.turnOn(KitSignal.TANQUE_PCT, true, now);
        Double l = null;
        for (int i = 0; i <= 60; i++) l = tank(KitSignal.TANQUE_PCT, 50.0);
        assertEquals(30, l, 0);
        kit(KitSignal.TANQUE_L, 20);
        hub.turnOn(KitSignal.TANQUE_L, true, now);
        for (int i = 0; i < 130; i++) assertNull("litros calados não voltam ao percentual", tank(KitSignal.TANQUE_PCT, i < 3 ? null : 50.0));
    }

    @Test public void silencioRecomecaAJanelaDoTanque() {
        tank(KitSignal.TANQUE_L, 30.0);
        hub.turnOn(KitSignal.TANQUE_L, true, now);
        for (int i = 0; i < 50; i++) tank(KitSignal.TANQUE_L, 30.0);
        for (int i = 0; i < 5; i++) assertNull(tank(KitSignal.TANQUE_L, null));
        for (int i = 0; i < 59; i++) assertNull(tank(KitSignal.TANQUE_L, 20.0));
        assertNull(tank(KitSignal.TANQUE_L, 20.0));
        assertEquals(20, tank(KitSignal.TANQUE_L, 20.0), 0);
    }
}
