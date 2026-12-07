package br.os308.shell;

import static br.os308.shell.NwdCarMergerTest.carcase;
import static br.os308.shell.NwdCarMergerTest.comum;
import static br.os308.shell.NwdCarMergerTest.map;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.NwdCarMergerTest.FakeLink;
import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.NwdCanProvider;
import br.os308.shell.vehicle.NwdCarInfo;
import br.os308.shell.vehicle.NwdCarMerger;
import br.os308.shell.vehicle.SignalBank;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * DATA-01: a idade da velocidade CAN atravessa snapshots e quadros de OUTROS campos (rejuvenescimento), OBD recente vence CAN
 * vencido, velocidade vencida nunca integra distância. Parcels sintéticos (nenhum dado real). Limite documentado: velocidade
 * constante com o resto do objeto mudando não se distingue de "outro campo mudou" (ver {@link NwdCarMerger#onCarInfo}).
 */
public class NwdSignalAgeTest {
    private static NwdCarInfo carcaseComVel(long at, String out, int speed) {
        return NwdCarInfoParserTestAccess.carcase(at, out, speed);
    }

    /** Monta o carcase COMO PUBLICADO com velocidade copiada. */
    private static final class NwdCarInfoParserTestAccess {
        static NwdCarInfo carcase(long at, String out, int speed) {
            return br.os308.shell.vehicle.NwdCarInfoParser.parse(NwdCarMergerTest.parcel(map("mstrOuttemp", out,
                    "mInstantanSpeed", speed, "mEngineSpeed", 800, "mDrivingMile", 123456)), at);
        }
    }

    // ---- 1) rejuvenescimento por outro campo

    @Test
    public void quadrosDeOutrosCamposNaoRejuvenescemAVelocidade() {
        NwdCarMerger m = new NwdCarMerger();
        m.onCarInfo(carcaseComVel(900, "18℃", 50));
        m.onCarInfo(comum(900, map("mInstantanSpeed", 50)));
        m.onCarInfo(comum(900, map("mInstantanSpeed", 50, "mEquallySpeed", 1)));   // o grupo mudou: confirma (P2-01)
        m.onCarInfo(comum(1000, map("mInstantanSpeed", 50, "mEquallySpeed", 1, "mSafetyBelt", (byte) 0)));   // belt 1 seria quadro IDÊNTICO ao anterior (c)
        assertEquals(50f, m.freshFloatAt(NwdCarMerger.SPEED, 1500), 0f);
        // por 10 s só chegam quadros disparados por OUTRO campo (temperatura externa, cinto), todos levando a velocidade antiga
        for (int k = 1; k <= 10; k++) {
            long t = 1000 + 1000L * k;
            m.onCarInfo(carcaseComVel(t, (18 + k) + "℃", 50));
            m.onCarInfo(comum(t + 10, map("mInstantanSpeed", 50, "mEquallySpeed", 1, "mSafetyBelt", (byte) (k % 2), "mEngineSpeed", 800 + k)));
        }
        long now = 11_100;
        assertNull("velocidade vencida não vira atual por quadro de outro campo", m.freshFloatAt(NwdCarMerger.SPEED, now));
        NwdCarMerger.Obs o = m.observeAt(NwdCarMerger.SPEED, now);
        assertEquals(NwdCarMerger.ST_STALE, o.state);
        assertEquals(50f, (Float) o.value, 0f);                         // valor retido continua identificável
        assertEquals(now - 900, o.ageMs);   // observada pela 1ª vez no carcase (900); o comum igual só a carregou                              // idade da ÚLTIMA OBSERVAÇÃO
        assertTrue("o quadro mais recente que carregou o campo é diagnóstico à parte", o.carriedAgeMs < o.ageMs);
        assertEquals(NwdCarMerger.SPEED_LIMIT_MS, o.limitMs);
        // o campo lento do mesmo objeto segue com a semântica antiga (o carro o confirma)
        assertEquals(28f, m.freshFloatAt(NwdCarMerger.OUTSIDE, now), 0.001f);
    }

    @Test
    public void velocidadeQueMudaRenovaEVelocidadeConstanteRecebidaDeVerdadeTambem() {
        NwdCarMerger m = new NwdCarMerger();
        long t = 1000;
        for (int k = 0; k < 20; k++, t += 1000) m.onCarInfo(comum(t, map("mInstantanSpeed", 50 + k)));   // amostras novas
        assertEquals(69f, m.freshFloatAt(NwdCarMerger.SPEED, t + 1500), 0f);
        // constante: velocidade igual com evidência nova do grupo (velocidade média muda) continua válida (P2-01)
        NwdCarMerger c = new NwdCarMerger();
        t = 1000;
        for (int k = 0; k < 20; k++, t += 1000) c.onCarInfo(comum(t, map("mInstantanSpeed", 80, "mEquallySpeed", k)));   // 80 constante; o grupo CAN muda a cada quadro
        assertEquals(80f, c.freshFloatAt(NwdCarMerger.SPEED, t + 1500), 0f);
        assertEquals(NwdCarMerger.ST_FRESH, c.observeAt(NwdCarMerger.SPEED, t + 1500).state);
        // ...mas depois de SPEED_LIMIT_MS sem quadro nenhum ela vence
        assertNull(c.freshFloatAt(NwdCarMerger.SPEED, t + NwdCarMerger.SPEED_LIMIT_MS + 1000));
    }

    @Test
    public void quadroIdenticoSoRenovaComFluxoVivo_reentregaAposSilencioNaoRenova() {
        NwdCarMerger m = new NwdCarMerger();
        m.onCarInfo(comum(1000, map("mInstantanSpeed", 80)));                         // (a) 1º quadro: retido, não confirmado
        m.onCarInfo(comum(2000, map("mInstantanSpeed", 80, "mEquallySpeed", 1)));      // (b) o grupo mudou: confirma
        m.onCarInfo(comum(3000, map("mInstantanSpeed", 80, "mEquallySpeed", 1)));      // (c) idêntico, evidência há 1 s: fluxo vivo
        assertEquals(1, m.renewalsA());
        assertEquals(1, m.renewalsB());
        assertEquals(1, m.renewalsC());
        assertEquals(80f, m.freshFloatAt(NwdCarMerger.SPEED, 3100), 0f);
        // silêncio de 17 s (rebind/reinício do serviço) e reentrega do MESMO objeto: não rejuvenesce
        m.onCarInfo(comum(20_000, map("mInstantanSpeed", 80, "mEquallySpeed", 1)));
        assertNull("reentrega idêntica após silêncio não renova", m.freshFloatAt(NwdCarMerger.SPEED, 20_100));
        assertEquals(NwdCarMerger.ST_STALE, m.observeAt(NwdCarMerger.SPEED, 20_100).state);
        assertEquals(1, m.renewalsC());
        assertEquals(1, m.renewalsRejectedLate());
        // a mudança real do grupo renova (b)
        m.onCarInfo(comum(21_000, map("mInstantanSpeed", 81, "mEquallySpeed", 1)));
        assertEquals(81f, m.freshFloatAt(NwdCarMerger.SPEED, 21_100), 0f);
        assertEquals(2, m.renewalsB());
        m.clear();
        assertEquals(0, m.renewalsA() + m.renewalsB() + m.renewalsC() + m.renewalsRejectedLate());
    }

    @Test
    public void estadoPorEventoMantemSemantica_accNaoEnvelheceComQuadrosDeOutroCampo() {
        NwdCarMerger m = new NwdCarMerger();
        m.onCarInfo(comum(1000, map("mInstantanSpeed", 0)));
        for (int k = 1; k <= 20; k++) m.onCarInfo(comum(1000 + 1000L * k, map("mInstantanSpeed", 0, "mEngineSpeed", 800 + k)));
        assertEquals(Boolean.TRUE, m.freshBoolAt(NwdCarMerger.ACC, 21_000));       // ACC nunca invalidada por número repetido
        assertNull(m.freshFloatAt(NwdCarMerger.SPEED, 21_000));          // a velocidade, essa sim, envelhece
    }

    // ---- 2) idade através de snapshots do provedor

    private static VehicleSnapshot read(NwdCanProvider p, long mono) { return p.read(mono, mono); }

    @Test
    public void snapshotPreservaIdadeIndividualDaVelocidadeEExpoeContrato() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = new NwdCanProvider(l);
        p.activate();
        l.sink.onCarInfo(carcaseComVel(900, "18℃", 60));
        l.sink.onCarInfo(comum(900, map("mInstantanSpeed", 60)));
        l.sink.onCarInfo(comum(900, map("mInstantanSpeed", 60, "mEquallySpeed", 1)));   // o grupo mudou: confirma (P2-01)
        VehicleSnapshot s0 = read(p, 1500);
        assertEquals(60f, s0.speedKmh, 0f);
        VehicleSnapshot.Signal g0 = s0.carSignals.get("speed_kmh");
        assertNotNull(g0);
        assertEquals(SignalBank.State.LIVE, g0.state);
        assertEquals(600, g0.ageMs);
        assertEquals(NwdCarMerger.SPEED_LIMIT_MS, g0.limitMs);
        assertEquals("observada", g0.quality);
        for (int k = 2; k <= 6; k++) l.sink.onCarInfo(carcaseComVel(1000L * k, (10 + k) + "℃", 60));   // outro campo
        VehicleSnapshot s = read(p, 6500);                                // 5,5 s depois da última observação, snapshot "novo"
        assertNull(s.speedKmh);
        assertTrue(s.stale.contains("speed_kmh"));
        VehicleSnapshot.Signal g = s.carSignals.get("speed_kmh");
        assertEquals(SignalBank.State.STALE, g.state);
        assertEquals(5600, g.ageMs);
        assertEquals(60f, g.value, 0f);                                   // retido, identificável
        assertEquals("retida (sem nova observação)", g.quality);
        assertNotNull("rotação (campo lento) segue com a semântica antiga", s.rpm);
    }

    @Test
    public void relogioCivilAlteradoNaoMudaIdade_rebootELinkPerdidoLimpam() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = new NwdCanProvider(l);
        p.activate();
        l.sink.onCarInfo(comum(900_000, map("mInstantanSpeed", 70)));
        l.sink.onCarInfo(comum(900_000, map("mInstantanSpeed", 70, "mEquallySpeed", 1)));   // grupo mudou: confirma (P2-01)
        // hora civil do carro recuou 3 anos: só o monotônico decide
        VehicleSnapshot s = p.read(1_000L, 900_500L);
        assertEquals(70f, s.speedKmh, 0f);
        assertEquals(500, s.carSignals.get("speed_kmh").ageMs);
        s = p.read(4_000_000_000_000L, 905_000L);                         // hora civil saltou para a frente: nada rejuvenesce/vence a mais
        assertNull(s.speedKmh);
        assertEquals(5000, s.carSignals.get("speed_kmh").ageMs);
        // perda do vínculo: nada antigo reaparece
        l.sink.onLinkLost();
        assertNull(p.merger().freshFloatAt(NwdCarMerger.SPEED, 905_100));
        assertFalse(p.merger().has(NwdCarMerger.SPEED));
        // retorno após reboot: o monotônico recomeça pequeno e o quadro novo vale (nunca comparado com o boot anterior)
        l.sink.onCarInfo(comum(100, map("mInstantanSpeed", 33)));
        l.sink.onCarInfo(comum(100, map("mInstantanSpeed", 33, "mEquallySpeed", 1)));   // grupo mudou: confirma (P2-01)
        assertEquals(33f, p.merger().freshFloatAt(NwdCarMerger.SPEED, 150), 0f);
        VehicleSnapshot r = p.read(7L, 200L);
        assertEquals(33f, r.speedKmh, 0f);
        assertEquals(100, r.carSignals.get("speed_kmh").ageMs);
    }

    // ---- 3) seleção de fonte e distância no BoardModel

    private static VehicleSnapshot obd(long ts, float speed) {
        VehicleSnapshot o = new VehicleSnapshot();
        o.timestampMs = ts;
        o.source = "obd2_elm327";
        o.speedKmh = speed;
        return o;
    }

    @Test
    public void obdRecenteVenceCanVencido() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = new NwdCanProvider(l);
        p.activate();
        l.sink.onCarInfo(carcaseComVel(900, "18℃", 80));
        l.sink.onCarInfo(comum(1000, map("mInstantanSpeed", 80)));
        for (int k = 2; k <= 9; k++) l.sink.onCarInfo(carcaseComVel(1000L * k, (10 + k) + "℃", 80));
        long now = 9_500;
        BoardModel model = new BoardModel();
        model.update(now, read(p, now), obd(now, 40f));
        BoardModel.Reading r = model.reading(BoardModel.Metric.SPEED);
        assertEquals(BoardModel.State.LIVE, r.state);
        assertEquals(BoardModel.Origin.OBD, r.origin);
        assertEquals(40.0, r.value, 0.001);
    }

    @Test
    public void semFonteValidaNaoIntegraDistanciaComVelocidadeVencida() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = new NwdCanProvider(l);
        p.activate();
        l.sink.onCarInfo(carcaseComVel(900, "18℃", 60));
        l.sink.onCarInfo(comum(900, map("mInstantanSpeed", 60)));
        l.sink.onCarInfo(comum(900, map("mInstantanSpeed", 60, "mEquallySpeed", 1)));   // o grupo mudou: confirma (P2-01)
        BoardModel model = new BoardModel();
        double atFive = -1;
        for (long t = 1000; t <= 40_000; t += 1000) {
            if (t > 1000 && t % 2000 == 0) l.sink.onCarInfo(carcaseComVel(t, (t / 1000) + "℃", 60));   // só outro campo
            model.update(t, read(p, t));
            if (t == 6000) atFive = model.localTrip().distKm();
        }
        assertTrue("integrou enquanto a velocidade era atual", atFive > 0.02);
        assertEquals("depois do limite não integra mais", atFive, model.localTrip().distKm(), 1e-9);
        BoardModel.Reading r = model.reading(BoardModel.Metric.SPEED);
        assertTrue("não é leitura atual", r.state != BoardModel.State.LIVE);
        assertTrue("limite de 3 s (60 km/h = 0,05 km), nunca os 30 s antigos", model.localTrip().distKm() <= 0.0501);
    }
}
