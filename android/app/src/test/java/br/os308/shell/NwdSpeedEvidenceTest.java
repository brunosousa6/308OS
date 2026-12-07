package br.os308.shell;

import static br.os308.shell.NwdCarMergerTest.comum;
import static br.os308.shell.NwdCarMergerTest.map;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.vehicle.NwdCanProvider;
import br.os308.shell.vehicle.NwdCarMerger;
import br.os308.shell.vehicle.SpeedSample;

/** P2-01 (E01/E04): recepção != evidência de observação. Dados sintéticos; nenhuma captura de campo. */
public class NwdSpeedEvidenceTest {
    private static final int SP = NwdCarMerger.SPEED;

    /** Quadro de origem B (protocolo comum) com 80 km/h e o grupo CAN (velocidade média) escolhido. */
    private static br.os308.shell.vehicle.NwdCarInfo f80(long at, int avg) {
        return comum(at, map("mInstantanSpeed", 80, "mEquallySpeed", avg));
    }

    private static br.os308.shell.vehicle.NwdCarInfo speed(long at, int instant, int avg) {
        return comum(at, map("mInstantanSpeed", instant, "mEquallySpeed", avg));
    }

    /** Reprodução do achado E01: 80 km/h em t1,t2 (grupo mudou = evidência); mesmo objeto em t20 e t21 não renova. */
    @Test public void segundoReplayAposSilencioNaoRejuvenesce() {
        NwdCarMerger m = new NwdCarMerger();
        m.onCarInfo(speed(1000, 80, 0));
        m.onCarInfo(speed(2000, 81, 1));
        m.onCarInfo(speed(3000, 81, 2));
        assertEquals(81f, m.freshFloatAt(SP, 3100), 0f);
        m.onCarInfo(speed(20_000, 81, 2));
        m.onCarInfo(speed(21_000, 81, 2));
        assertNull("replay em t21 não é observação nova", m.freshFloatAt(SP, 21_100));
        assertEquals(NwdCarMerger.ST_STALE, m.observeAt(SP, 21_100).state);
        assertEquals("idade = última mudança da instantânea (t2)", 19_100, m.observeAt(SP, 21_100).ageMs);
        assertEquals(1, m.renewalsB());
        assertEquals(0, m.renewalsC());
        assertEquals(2, m.renewalsRejectedLate());
    }

    @Test public void quadroDePortaOuTemperaturaNaoPreparaRenovacaoPorRepeticao() {
        NwdCarMerger m = new NwdCarMerger();
        m.onCarInfo(speed(1000, 80, 0));
        m.onCarInfo(speed(2000, 81, 1));
        m.onCarInfo(comum(10_000, map("mInstantanSpeed", 81, "mEquallySpeed", 2, "mSafetyBelt", (byte) 0)));
        m.onCarInfo(comum(10_500, map("mInstantanSpeed", 81, "mEquallySpeed", 3, "mSafetyBelt", (byte) 0)));
        assertNull(m.freshFloatAt(SP, 10_600));
    }

    @Test public void mudancaDaMediaSozinhaNaoRenovaVelocidadeInstantanea() {
        NwdCarMerger m = new NwdCarMerger();
        m.onCarInfo(speed(1000, 80, 0));
        m.onCarInfo(speed(2000, 81, 1));
        m.onCarInfo(speed(5200, 81, 2)); // instantânea constante; média mudou após expirar
        assertNull(m.freshFloatAt(SP, 5200));
        assertEquals(NwdCarMerger.ST_STALE, m.observeAt(SP, 5200).state);
        assertEquals(3200L, m.observeAt(SP, 5200).ageMs);
    }

    @Test public void ordemInvertidaNaoRenovaNemRegrideEstado() {
        NwdCarMerger m = new NwdCarMerger();
        m.onCarInfo(speed(1000, 80, 0));
        m.onCarInfo(speed(2000, 81, 1));
        m.onCarInfo(speed(3000, 81, 2));
        m.onCarInfo(comum(30_000, map("mInstantanSpeed", 81, "mEquallySpeed", 3, "mSafetyBelt", (byte) 0)));
        m.onCarInfo(speed(1500, 80, 1));
        assertNull(m.freshFloatAt(SP, 30_100));
        assertEquals(1, m.renewalsB());
        assertEquals(1, m.outOfOrderFrames());
    }

    @Test public void alternanciaDeOrigemNaoMisturaEvidencia() {
        NwdCarMerger m = new NwdCarMerger();
        m.onCarInfo(f80(1000, 0));
        m.onCarInfo(f80(2000, 1));
        // objeto do carcase (origem A) com a mesma velocidade copiada, depois de silêncio: só carrega
        m.onCarInfo(carcase80(20_000));
        m.onCarInfo(carcase80(21_000));
        assertNull(m.freshFloatAt(SP, 21_100));
    }

    private static br.os308.shell.vehicle.NwdCarInfo carcase80(long at) {
        return br.os308.shell.vehicle.NwdCarInfoParser.parse(NwdCarMergerTest.parcel(map("mstrOuttemp", "18℃",
                "mInstantanSpeed", 80, "mEngineSpeed", 800, "mDrivingMile", 123456)), at);
    }

    @Test public void mudancaDaVelocidadeInstantaneaContinuaValida() {
        NwdCarMerger m = new NwdCarMerger();
        long t = 1000;
        for (int k = 0; k < 30; k++, t += 1000) m.onCarInfo(speed(t, 60 + k, 60 + k));
        assertEquals(89f, m.freshFloatAt(SP, t + 500), 0f);
        assertEquals(NwdCarMerger.ST_FRESH, m.observeAt(SP, t + 500).state);
    }

    /** Revisão independente: replays idênticos (2, 3...) após clear/rebind NÃO confirmam; só a mudança do grupo confirma. */
    @Test public void doisETresReplaysIdenticosAposRebindContinuamRetidos() {
        NwdCarMerger m = new NwdCarMerger();
        int g0 = m.generation();
        for (int round = 0; round < 2; round++) {
            long t = 1000 + round * 100_000L;
            m.onCarInfo(f80(t, 0));
            assertNull("1ª entrega (possível cache) não prova aquisição", m.freshFloatAt(SP, t + 100));
            NwdCarMerger.Obs o = m.observeAt(SP, t + 100);
            assertEquals(NwdCarMerger.ST_STALE, o.state);
            assertTrue(o.unconfirmed);
            assertEquals(80f, (Float) o.value, 0f);
            m.onCarInfo(f80(t + 500, 0));                              // 2º replay idêntico em < 3 s
            assertNull(m.freshFloatAt(SP, t + 600));
            m.onCarInfo(f80(t + 1000, 0));                             // 3º replay idêntico
            m.onCarInfo(f80(t + 1500, 0));                             // 4º
            assertNull("replays idênticos nunca viram velocidade atual", m.freshFloatAt(SP, t + 1600));
            assertTrue(m.observeAt(SP, t + 1600).unconfirmed);
            m.onCarInfo(speed(t + 2000, 81, 1));                        // a instantânea mudou: confirma
            assertEquals(81f, m.freshFloatAt(SP, t + 2100), 0f);
            assertTrue(!m.observeAt(SP, t + 2100).unconfirmed);
            m.clear();
            assertEquals(g0 + round + 1, m.generation());
        }
    }

    /** E04: sono de 20 min com uptime (nanoTime) parado e elapsed andando; o cache anterior não volta vivo. */
    @Test public void sonoDe20MinComElapsedNaoReviveCache() {
        FakeMono elapsed = new FakeMono(5_000_000L);
        NwdCanProvider p = new NwdCanProvider(null, null, elapsed);
        NwdCarMerger m = p.merger();
        long t0 = elapsed.nowMs();
        m.onCarInfo(f80(t0, 0));
        m.onCarInfo(f80(t0 + 1000, 1));
        elapsed.advance(1000 + 20 * 60_000L);                          // o relógio que conta o sono avançou 20 min
        assertNull(m.freshFloatAt(SP, elapsed.nowMs()));
        assertEquals(NwdCarMerger.ST_STALE, m.observe(SP, 0).state);   // observe() usa o relógio do provider (o merger recebeu o mesmo)
        SpeedSample s = p.speedSample(elapsed.nowMs());
        assertEquals(SpeedSample.State.RETAINED, s.state);
        assertTrue(s.ageMs >= 20 * 60_000L);
        assertNotNull(s.value);
    }

    @Test public void speedSampleAusenteValidoERetido() {
        FakeMono clk = new FakeMono(1_000_000L);
        NwdCanProvider p = new NwdCanProvider(null, null, clk);
        assertEquals(SpeedSample.State.ABSENT, p.speedSample(clk.nowMs()).state);
        long t = clk.nowMs();
        p.merger().onCarInfo(comum(t, map("mInstantanSpeed", 50)));
        assertEquals("1ª entrega: retida", SpeedSample.State.RETAINED, p.speedSample(t + 100).state);
        p.merger().onCarInfo(comum(t + 1000, map("mInstantanSpeed", 51)));
        SpeedSample v = p.speedSample(t + 1500);
        assertEquals(SpeedSample.State.VALID, v.state);
        assertEquals(51f, v.value, 0f);
        assertEquals(500, v.ageMs);
        assertEquals(false, v.simulated);
        assertEquals(SpeedSample.State.RETAINED, p.speedSample(t + 10_000).state);
    }
}
