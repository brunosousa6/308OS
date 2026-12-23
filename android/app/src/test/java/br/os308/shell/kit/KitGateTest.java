package br.os308.shell.kit;

import static org.junit.Assert.*;

import org.junit.Test;

public class KitGateTest {
    private final KitStore store = KitStoreTest.store();
    private final KitGate gate = new KitGate(store);
    private long now = 1000, seq = 1;

    private boolean step(KitSignal s, double kit, Double ref) {
        now += 1000;
        store.accept(KitStoreTest.can(1, ++seq, "\"" + s.key + "\":" + kit), "", now);
        return gate.observe(s, ref, now);
    }

    /** Volta com patamares de 0 a 80 km/h, 12 leituras em cada. */
    private void drive(double scale, double offset) {
        for (int v = 0; v <= 80; v += 10) for (int i = 0; i < 12; i++) step(KitSignal.KMH, v * scale + offset, (double) v);
    }

    @Test public void nasceEmSombraENaoApareceNoApp() {
        step(KitSignal.KMH, 50, 50.0);
        assertEquals(KitGate.Mode.SHADOW, gate.mode(KitSignal.KMH));
        assertNull(gate.value(KitSignal.KMH, now));
        assertEquals(KitGate.Answer.NEEDS_MORE_DATA, gate.turnOn(KitSignal.KMH, true, now));
    }

    @Test public void confereEntaoLiga() {
        drive(1, 0.7);
        assertEquals(KitCompare.Verdict.MATCH, gate.compare(KitSignal.KMH).verdict());
        assertEquals(KitGate.Answer.OK, gate.turnOn(KitSignal.KMH, false, now));
        assertEquals(80.7, gate.value(KitSignal.KMH, now), 1e-9);
    }

    @Test public void escalaErradaNuncaLiga() {
        drive(1.1, 0);
        assertEquals(KitCompare.Verdict.DIVERGES, gate.compare(KitSignal.KMH).verdict());
        assertEquals("nem com o Bruno dizendo que conferiu", KitGate.Answer.DIVERGES, gate.turnOn(KitSignal.KMH, true, now));
    }

    @Test public void valorParadoNaoProvaEscala() {
        for (int i = 0; i < 200; i++) step(KitSignal.KMH, 0, 0.0);
        assertEquals(KitCompare.Verdict.COLLECTING, gate.compare(KitSignal.KMH).verdict());
    }

    @Test public void freadaNaoContaComoDivergencia() {
        drive(1, 0);
        int before = gate.compare(KitSignal.KMH).pairs();
        for (int v = 64; v >= 0; v -= 16) step(KitSignal.KMH, v, (double) v + 14);
        assertEquals(before, gate.compare(KitSignal.KMH).pairs());
        assertEquals(KitCompare.Verdict.MATCH, gate.compare(KitSignal.KMH).verdict());
    }

    @Test public void ligadoQueDivergeCaiSozinho() {
        drive(1, 0);
        gate.turnOn(KitSignal.KMH, false, now);
        boolean dropped = false;
        int steps = 0;
        while (!dropped && steps++ < 30) dropped = step(KitSignal.KMH, 30, 80.0);
        assertTrue(dropped);
        assertEquals("10 s seguidos", 11, steps);
        assertEquals(KitGate.Mode.SHADOW, gate.mode(KitSignal.KMH));
        assertNull(gate.value(KitSignal.KMH, now));
    }

    @Test public void portaPrecisaDeTresTrocas() {
        for (int i = 0; i < 3; i++) { step(KitSignal.PORTA_DE, 0, 0.0); step(KitSignal.PORTA_DE, 1, 1.0); }
        assertEquals(KitGate.Answer.OK, gate.turnOn(KitSignal.PORTA_DE, false, now));
    }

    @Test public void portaTrocadaDeLadoDiverge() {
        for (int i = 0; i < 6; i++) step(KitSignal.PORTA_DD, 0, 1.0);
        assertEquals(KitCompare.Verdict.DIVERGES, gate.compare(KitSignal.PORTA_DD).verdict());
    }

    @Test public void semFonteParaCompararPedeOlhoNoPainel() {
        step(KitSignal.TANQUE_PCT, 50, null);
        assertEquals(KitGate.Answer.NEEDS_PANEL_CHECK, gate.turnOn(KitSignal.TANQUE_PCT, false, now));
        assertEquals(KitGate.Answer.OK, gate.turnOn(KitSignal.TANQUE_PCT, true, now));
        assertEquals(50, gate.value(KitSignal.TANQUE_PCT, now), 0);
        assertEquals("sem leitura agora não há o que conferir", KitGate.Answer.NEEDS_MORE_DATA, gate.turnOn(KitSignal.OLEO, true, now));
    }

    @Test public void motorPelaLinhaKNaoPassaPorAqui() {
        step(KitSignal.K_RPM, 900, null);
        assertEquals(KitGate.Answer.USE_OBD, gate.turnOn(KitSignal.K_RPM, true, now));
        gate.restore(KitSignal.K_RPM, "ON");
        assertEquals(KitGate.Mode.SHADOW, gate.mode(KitSignal.K_RPM));
    }

    @Test public void simuladoNuncaLiga() {
        KitStore lab = new KitStore(true);
        lab.allow("can", "a1b2c3");
        KitGate g = new KitGate(lab);
        lab.accept(KitStoreTest.can(1, 1, "\"tanque_pct\":50").replace("{\"v\":4", "{\"v\":4,\"sim\":true"), "", 0);
        assertEquals(KitGate.Answer.SIMULATED, g.turnOn(KitSignal.TANQUE_PCT, true, 0));
        g.restore(KitSignal.TANQUE_PCT, "ON");
        assertNull(g.value(KitSignal.TANQUE_PCT, 0));
    }

    @Test public void rotaDoObd() {
        ObdRoute r = new ObdRoute();
        long t = 0;
        assertFalse(r.tick(true, "ok", t));
        assertFalse(r.tick(true, "sem resposta", t += 5000));
        assertFalse("recomeça a contar", r.tick(true, "ok", t += 5000));
        assertFalse(r.tick(true, "ok", t += 9000));
        assertTrue(r.tick(true, "ok", t += 1000));
        assertEquals(ObdRoute.Via.READER, r.via());
        assertFalse(r.tick(true, null, t += 1000));
        assertTrue("volta ao Bluetooth sem esperar 2 min", r.tick(true, null, t += 10_000));
        assertFalse(r.tick(true, "ok", t += 1000));
        assertFalse("ir de novo ao leitor espera 2 min", r.tick(true, "ok", t += 60_000));
        assertTrue(r.tick(true, "ok", t += 60_000));
        assertTrue("desligou a chave: volta na hora", r.tick(false, "ok", t + 1));
    }
}
