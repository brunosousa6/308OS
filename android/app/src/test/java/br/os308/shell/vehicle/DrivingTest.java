package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import org.junit.Test;

public class DrivingTest {
    /** Carro simulado: 0 a 100 em 11 s, velocidade = 100*(1-e^(-t/6))/(1-e^(-11/6)). */
    private static double v(double s) { return s <= 0 ? 0 : 100 * (1 - Math.exp(-s / 6)) / (1 - Math.exp(-11 / 6.0)); }

    private static SprintTimer.Result run(SprintTimer t, double start, int periodMs) {
        for (int ms = 0; ms < 40_000; ms += periodMs) {
            SprintTimer.Result r = t.onSpeed((double) Math.round(v(ms / 1000.0 - start)), ms);
            if (r != null) return r;
        }
        return null;
    }

    @Test public void zeroACemComLeituraDeUmSegundoAcertaDentroDaMargem() {
        for (double start = 3; start < 4.1; start += 0.13) {
            SprintTimer.Result r = run(new SprintTimer(0, 100), start, 1100);
            assertNotNull(r);
            assertTrue("mín " + r.minSeconds, r.minSeconds <= 11.05);
            assertTrue("máx " + r.maxSeconds, r.maxSeconds >= 10.95);
            assertEquals(11, r.seconds, 1.0);
            assertFalse(r.rough());
        }
    }

    @Test public void leituraRapidaEstreitaAMargem() {
        SprintTimer.Result r = run(new SprintTimer(0, 100), 3.07, 200);
        assertEquals(11, r.seconds, 0.35);
        assertTrue(r.maxSeconds - r.minSeconds < 0.7);
    }

    @Test public void retomada() {
        double real = -6 * (Math.log(1 - (1 - Math.exp(-11 / 6.0))) - Math.log(1 - 0.6 * (1 - Math.exp(-11 / 6.0))));
        assertEquals(real, run(new SprintTimer(60, 100), 3.4, 1100).seconds, 0.6);
    }

    @Test public void freouOuFaltouLeituraDescarta() {
        SprintTimer t = new SprintTimer(0, 60);
        double[] v = {0, 20, 40, 30, 50, 62};
        for (int i = 0; i < v.length; i++) assertNull(t.onSpeed(v[i], i * 1000));
        t = new SprintTimer(0, 60);
        t.onSpeed(0.0, 0);
        t.onSpeed(30.0, 1000);
        assertNull("buraco de 4 s", t.onSpeed(70.0, 5000));
        t = new SprintTimer(0, 60);
        t.onSpeed(0.0, 0);
        t.onSpeed(30.0, 1000);
        t.onSpeed(null, 2000);
        assertNull(t.onSpeed(70.0, 3000));
    }

    @Test public void aprendeAsMarchasDesteCarro() {
        GearLearner g = new GearLearner(5);
        double[] k = {7.6, 14.1, 21.3, 28.4, 36.0};   // inventadas para o teste
        for (int i = 0; i < 5; i++) {
            for (int n = 0; n < 40; n++) g.learn(k[i] * 2.5 * (1 + 0.01 * (n % 3 - 1)), 2500.0);
            g.learn(null, null);
            assertEquals(i == 4, g.ready());
        }
        for (int i = 0; i < 5; i++) assertEquals(i + 1, g.gear(k[i] * 3, 3000.0));
        assertEquals("embreagem apertada", 0, g.gear(60.0, 900.0));
        assertEquals(0, g.gear(0.0, 800.0));
        GearLearner h = new GearLearner(5);
        h.restore(g.save());
        assertEquals(3, h.gear(k[2] * 3, 3000.0));
        h.restore("lixo");
        assertEquals(0, h.gear(k[2] * 3, 3000.0));
    }

    @Test public void trocaDeMarchaNaoEnsina() {
        GearLearner g = new GearLearner(5);
        for (int n = 0; n < 200; n++) g.learn(40.0, 1500.0 * Math.pow(1.05, n % 20));
        assertEquals(0, g.learned());
    }

    private static EngineHealth.Trip trip(int i, double longTrim, int fuel) { return new EngineHealth.Trip(i, fuel, longTrim, 0.0, 300.0, 95.0, 15.0); }

    @Test public void saudeComparaComOProprioCarro() {
        EngineHealth h = new EngineHealth();
        for (int i = 0; i < 10; i++) h.add(trip(i, 8 + (i % 2), 100));
        assertTrue("8% sempre foi o normal deste carro", h.findings().isEmpty());
        h.add(trip(10, 16, 100));
        h.add(trip(11, 16, 100));
        assertTrue("duas viagens não bastam", h.findings().isEmpty());
        h.add(trip(12, 17, 100));
        assertEquals(java.util.Collections.singletonList(EngineHealth.Finding.FUEL_ADDING), h.findings());
    }

    @Test public void trocarDeCombustivelNaoEhDefeito() {
        EngineHealth h = new EngineHealth();
        for (int i = 0; i < 12; i++) h.add(trip(i, 0, 30));
        for (int i = 0; i < 4; i++) h.add(trip(20 + i, 12, 100));
        assertTrue(h.findings().isEmpty());
    }

    @Test public void resumoDaViagem() {
        EngineHealth h = new EngineHealth();
        long t = 0;
        for (int i = 0; i < 300; i++) h.onSample(t += 1000, 20 + i * 0.25, 1500.0, 40.0, 3.0, -1.0);   // 20 a 95 °C
        for (int i = 0; i < 60; i++) h.onSample(t += 1000, 90.0, i % 2 == 0 ? 790.0 : 810.0, 0.0, 3.0, 0.0);
        EngineHealth.Trip r = h.finish(1, 100);
        assertEquals(220, r.warmupS, 2);
        assertEquals(3, r.longTrim, 1e-9);
        assertEquals(10, r.idleJitter, 0.01);
        assertNull("viagem sem dado não vira resumo", h.finish(2, 100));
        EngineHealth g = new EngineHealth();
        g.restore(h.save() + ";lixo");
        assertEquals(1, g.trips().size());
        assertEquals(220, g.trips().get(0).warmupS, 2);
    }

    @Test public void partidaQuenteNaoMedeAquecimento() {
        EngineHealth h = new EngineHealth();
        for (int i = 0; i < 100; i++) h.onSample(i * 1000L, 70.0 + i * 0.2, 1500.0, 40.0, 1.0, 0.0);
        assertNull(h.finish(1, 100).warmupS);
    }
}
