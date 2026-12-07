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

    /** Reprodução do achado E01: 80 km/h em t1,t2; mesmo objeto em t20 e t21. t21 não pode voltar a renovar. */
    @Test public void segundoReplayAposSilencioNaoRejuvenesce() {
        NwdCarMerger m = new NwdCarMerger();
        m.onCarInfo(comum(1000, map("mInstantanSpeed", 80)));
        m.onCarInfo(comum(2000, map("mInstantanSpeed", 80)));
        m.onCarInfo(comum(20_000, map("mInstantanSpeed", 80)));
        m.onCarInfo(comum(21_000, map("mInstantanSpeed", 80)));
        assertNull("replay em t21 não é observação nova", m.freshFloatAt(SP, 21_100));
        assertEquals(NwdCarMerger.ST_STALE, m.observeAt(SP, 21_100).state);
        assertEquals("idade = última evidência (t2)", 19_100, m.observeAt(SP, 21_100).ageMs);
        assertEquals(1, m.renewalsC());
        assertEquals(2, m.renewalsRejectedLate());
    }

    @Test public void quadroDePortaOuTemperaturaNaoPreparaRenovacaoPorRepeticao() {
        NwdCarMerger m = new NwdCarMerger();
        m.onCarInfo(comum(1000, map("mInstantanSpeed", 80)));
        m.onCarInfo(comum(2000, map("mInstantanSpeed", 80)));
        m.onCarInfo(comum(10_000, map("mInstantanSpeed", 80, "mSafetyBelt", (byte) 0)));   // evento de outro campo (recusado)
        m.onCarInfo(comum(10_500, map("mInstantanSpeed", 80, "mSafetyBelt", (byte) 0)));   // repete o recusado, logo depois
        assertNull(m.freshFloatAt(SP, 10_600));
    }

    @Test public void ordemInvertidaNaoRenovaNemRegrideEstado() {
        NwdCarMerger m = new NwdCarMerger();
        m.onCarInfo(comum(1000, map("mInstantanSpeed", 80)));
        m.onCarInfo(comum(2000, map("mInstantanSpeed", 80)));
        m.onCarInfo(comum(30_000, map("mInstantanSpeed", 80, "mSafetyBelt", (byte) 0)));
        m.onCarInfo(comum(1500, map("mInstantanSpeed", 80)));          // chegou fora de ordem (atrasado)
        assertNull(m.freshFloatAt(SP, 30_100));
        assertEquals(1, m.renewalsC());
    }

    @Test public void alternanciaDeOrigemNaoMisturaEvidencia() {
        NwdCarMerger m = new NwdCarMerger();
        m.onCarInfo(comum(1000, map("mInstantanSpeed", 80)));
        m.onCarInfo(comum(2000, map("mInstantanSpeed", 80)));
        // objeto do carcase (origem A) com a mesma velocidade copiada, depois de silêncio: só carrega
        m.onCarInfo(carcase80(20_000));
        m.onCarInfo(carcase80(21_000));
        assertNull(m.freshFloatAt(SP, 21_100));
    }

    private static br.os308.shell.vehicle.NwdCarInfo carcase80(long at) {
        return br.os308.shell.vehicle.NwdCarInfoParser.parse(NwdCarMergerTest.parcel(map("mstrOuttemp", "18℃",
                "mInstantanSpeed", 80, "mEngineSpeed", 800, "mDrivingMile", 123456)), at);
    }

    @Test public void velocidadeConstanteComEvidenciaNovaDoGrupoContinuaValida() {
        NwdCarMerger m = new NwdCarMerger();
        long t = 1000;
        for (int k = 0; k < 30; k++, t += 1000) {   // 80 constante; a velocidade média (mesmo quadro CAN) muda: grupo recebido de novo
            m.onCarInfo(comum(t, map("mInstantanSpeed", 80, "mEquallySpeed", 60 + k)));
        }
        assertEquals(80f, m.freshFloatAt(SP, t + 500), 0f);
        assertEquals(NwdCarMerger.ST_FRESH, m.observeAt(SP, t + 500).state);
    }

    @Test public void primeiraVelocidadeAposClearEhRetidaAteEvidenciaDoGrupo() {
        NwdCarMerger m = new NwdCarMerger();
        int g0 = m.generation();
        m.onCarInfo(comum(1000, map("mInstantanSpeed", 80)));
        assertNull("1ª entrega (possível cache do serviço) ainda não prova aquisição", m.freshFloatAt(SP, 1100));
        NwdCarMerger.Obs o = m.observeAt(SP, 1100);
        assertEquals(NwdCarMerger.ST_STALE, o.state);
        assertTrue(o.unconfirmed);
        assertEquals(80f, (Float) o.value, 0f);
        m.onCarInfo(comum(2000, map("mInstantanSpeed", 80)));          // quadro idêntico com fluxo vivo: confirma
        assertEquals(80f, m.freshFloatAt(SP, 2100), 0f);
        m.clear();
        assertEquals(g0 + 1, m.generation());
        m.onCarInfo(comum(3000, map("mInstantanSpeed", 81)));
        assertNull(m.freshFloatAt(SP, 3100));
        m.onCarInfo(comum(4000, map("mInstantanSpeed", 82)));          // o grupo mudou: confirma
        assertEquals(82f, m.freshFloatAt(SP, 4100), 0f);
    }

    /** E04: sono de 20 min com uptime (nanoTime) parado e elapsed andando; o cache anterior não volta vivo. */
    @Test public void sonoDe20MinComElapsedNaoReviveCache() {
        FakeMono elapsed = new FakeMono(5_000_000L);
        NwdCanProvider p = new NwdCanProvider(null, null, elapsed);
        NwdCarMerger m = p.merger();
        long t0 = elapsed.nowMs();
        m.onCarInfo(comum(t0, map("mInstantanSpeed", 80)));
        m.onCarInfo(comum(t0 + 1000, map("mInstantanSpeed", 80)));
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
        p.merger().onCarInfo(comum(t + 1000, map("mInstantanSpeed", 51)));
        SpeedSample v = p.speedSample(t + 1500);
        assertEquals(SpeedSample.State.VALID, v.state);
        assertEquals(51f, v.value, 0f);
        assertEquals(500, v.ageMs);
        assertEquals(false, v.simulated);
        assertEquals(SpeedSample.State.RETAINED, p.speedSample(t + 10_000).state);
    }
}
