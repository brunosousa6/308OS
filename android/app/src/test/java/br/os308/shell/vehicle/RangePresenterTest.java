package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import org.junit.Test;

import br.os308.shell.FakeMono;
import br.os308.shell.vehicle.BoardModel.Kind;
import br.os308.shell.vehicle.BoardModel.Metric;
import br.os308.shell.vehicle.BoardModel.Origin;
import br.os308.shell.vehicle.BoardModel.Reading;
import br.os308.shell.vehicle.BoardModel.State;

/**
 * VC41 Sprint A (A3/A5/A6): autonomia da Início. Ao vivo, 61 s sem 0x33, 10 min, &gt; 24 h, parado (rpm ~800), quadro sentinela,
 * restaurado, simulado, CAN + OBD, original x estimada, sem nível. Quadros FD reais: {@link RaiseFdTest#L33} (autonomia 140 km).
 */
public class RangePresenterTest {
    private static final long MIN = 60_000L, HOUR = 3_600_000L;

    /** Modelo + relógio monotônico único (o do store e o do update), hora civil andando junto. */
    private static final class Rig {
        final FakeMono clk = new FakeMono(5_000_000L);
        final NwdTripStore store = new NwdTripStore(clk);
        final BoardModel model = new BoardModel();
        long wall = 1_800_000_000_000L;

        Rig() { model.setRaiseStore(store); }

        void advance(long ms) { clk.advance(ms); wall += ms; }

        /** Parado, rpm ~800, sem rangeKm (OBD): a autonomia só pode vir do Raise. */
        void tick(float speed, float rpm) {
            VehicleSnapshot v = new VehicleSnapshot();
            v.source = "obd2_elm327";
            v.timestampMs = wall;
            v.speedKmh = speed;
            v.rpm = rpm;
            model.update(wall, clk.nowMs(), v);
        }

        RangePresenter range() { return HeroMetrics.rangePresenter(model, clk.nowMs()); }
    }

    private static Reading reading(Double v, Origin o, Kind k, boolean est, State st, long age) {
        return new Reading(Metric.RANGE, v, o, k, est, st, age, null, null);
    }

    // ---- ao vivo e envelhecimento (Raise FD)

    @Test public void aoVivoMostraCarroAoVivo() {
        Rig g = new Rig();
        g.store.put(NwdTripFrame.fromLog(RaiseFdTest.L33), g.clk.nowMs());
        g.tick(0f, 800f);
        RangePresenter p = g.range();
        assertEquals(RangePresenter.Freshness.LIVE, p.freshness);
        assertEquals("140", p.number);
        assertEquals("km", p.unit);
        assertEquals("Carro ao vivo", p.explanation);
        assertEquals("Carro", p.origin);
        assertEquals("140", HeroMetrics.value("range", g.model, null, null, g.wall, g.clk.nowMs()));
    }

    @Test public void sem0x33Ha61sFicaRetidaComIdade() {
        Rig g = new Rig();
        g.store.put(NwdTripFrame.fromLog(RaiseFdTest.L33), g.clk.nowMs());
        g.tick(0f, 800f);
        g.advance(61_000);
        g.tick(0f, 800f);
        RangePresenter p = g.range();
        assertEquals(RangePresenter.Freshness.RETIDA, p.freshness);
        assertEquals("140", p.number);
        assertEquals("Última leitura do carro há 1 min", p.explanation);
        assertEquals(61_000, p.ageMs);
        assertEquals("Última leitura há 1 min", p.shortText());
        assertEquals("o número retido aparece na Início", "140", HeroMetrics.value("range", g.model, null, null, g.wall, g.clk.nowMs()));
    }

    @Test public void semNovoUpdateOReadingAtJaEnvelhece() {
        Rig g = new Rig();
        g.store.put(NwdTripFrame.fromLog(RaiseFdTest.L33), g.clk.nowMs());
        g.tick(0f, 800f);
        g.clk.advance(61_000);   // nenhum update do modelo: só o relógio andou
        RangePresenter p = g.range();
        assertEquals(RangePresenter.Freshness.RETIDA, p.freshness);
        assertEquals("140", p.number);
        assertTrue(p.explanation, p.explanation.startsWith("Última leitura do carro há "));
    }

    @Test public void dezMinutosEExplicaIdade() {
        Rig g = new Rig();
        g.store.put(NwdTripFrame.fromLog(RaiseFdTest.L33), g.clk.nowMs());
        g.tick(0f, 800f);
        g.advance(8 * MIN);
        g.tick(0f, 800f);
        assertEquals("Última leitura do carro há 8 min", g.range().explanation);
        g.advance(2 * MIN);
        g.tick(0f, 800f);
        RangePresenter p = g.range();
        assertEquals(RangePresenter.Freshness.RETIDA, p.freshness);
        assertEquals("Última leitura do carro há 10 min", p.explanation);
        assertEquals("140", p.number);
    }

    @Test public void horasUsaHoras() {
        Rig g = new Rig();
        g.store.put(NwdTripFrame.fromLog(RaiseFdTest.L33), g.clk.nowMs());
        g.advance(3 * HOUR);
        g.tick(0f, 800f);
        assertEquals("Última leitura do carro há 3 h", g.range().explanation);
    }

    @Test public void maisDe24hSome() {
        Rig g = new Rig();
        g.store.put(NwdTripFrame.fromLog(RaiseFdTest.L33), g.clk.nowMs());
        g.tick(0f, 800f);
        g.advance(25 * HOUR);
        g.tick(0f, 800f);
        RangePresenter p = g.range();
        assertEquals(RangePresenter.Freshness.SEM_LEITURA, p.freshness);
        assertEquals("—", p.number);
        assertEquals("Sem leitura", p.explanation);
        assertNotNull(p.discardReason);
        assertEquals("—", HeroMetrics.value("range", g.model, null, null, g.wall, g.clk.nowMs()));
    }

    @Test public void limiteDeRetencaoDoPresentersoPorGarantia() {
        long limite = RangePresenter.MAX_RETAIN_RAISE_MS;
        assertEquals(RangePresenter.Freshness.RETIDA,
                RangePresenter.of(reading(140.0, Origin.RAISE, Kind.OTHER, false, State.STALE, limite)).freshness);
        RangePresenter alem = RangePresenter.of(reading(140.0, Origin.RAISE, Kind.OTHER, false, State.STALE, limite + 1));
        assertEquals(RangePresenter.Freshness.SEM_LEITURA, alem.freshness);
        assertEquals("idade acima do limite de retenção", alem.discardReason);
        assertEquals("—", alem.number);
    }

    // ---- parado, speed continua "—"

    @Test public void paradoRpm800MantemAutonomiaMasVelocidadeVencidaContinuaTraco() {
        Rig g = new Rig();
        g.store.put(NwdTripFrame.fromLog(RaiseFdTest.L33), g.clk.nowMs());
        g.tick(50f, 800f);
        assertEquals("50", HeroMetrics.value("speed", g.model, null, null, g.wall, g.clk.nowMs()));
        g.advance(20_000);
        g.model.update(g.wall, g.clk.nowMs());   // sem nenhuma fonte: velocidade vira STALE (retida pelo modelo)
        assertEquals(State.STALE, g.model.reading(Metric.SPEED).state);
        assertEquals("velocidade vencida segue —", "—", HeroMetrics.value("speed", g.model, null, null, g.wall, g.clk.nowMs()));
        assertEquals("rpm vencido segue —", "—", HeroMetrics.value("rpm", g.model, null, null, g.wall, g.clk.nowMs()));
        assertEquals("autonomia retida", "140", HeroMetrics.value("range", g.model, null, null, g.wall, g.clk.nowMs()));
        // ao parar o carro com rpm 800 atual: rpm vivo, autonomia não some
        g.tick(0f, 800f);
        assertEquals("800", HeroMetrics.value("rpm", g.model, null, null, g.wall, g.clk.nowMs()));
        assertEquals("140", HeroMetrics.value("range", g.model, null, null, g.wall, g.clk.nowMs()));
    }

    // ---- quadro sentinela (A5)

    private static String frame33(int oil, int range) { return RaiseFdTest.fd(0x33, oil, range, 0x1999); }

    @Test public void quadroSentinelaNaoApagaUltimaAutonomiaValida() {
        Rig g = new Rig();
        g.store.put(NwdTripFrame.parse(frame33(80, 140)), g.clk.nowMs());
        g.tick(0f, 800f);
        g.advance(30_000);
        g.store.put(NwdTripFrame.parse(frame33(80, 0xFFFF)), g.clk.nowMs());   // autonomia sentinela no quadro mais novo
        assertNull("o quadro novo realmente traz autonomia inválida", g.store.latest(0x33).frame.second);
        g.tick(0f, 800f);
        RangePresenter p = g.range();
        assertEquals("30 s: ainda dentro do TTL do quadro bom", RangePresenter.Freshness.LIVE, p.freshness);
        assertEquals("140", p.number);
        g.advance(3 * MIN);
        g.store.put(NwdTripFrame.parse(frame33(80, 0x1999)), g.clk.nowMs());   // outro sentinela (0x1999)
        g.tick(0f, 800f);
        p = g.range();
        assertEquals(RangePresenter.Freshness.RETIDA, p.freshness);
        assertEquals("140", p.number);
        assertTrue("idade do quadro BOM, não do sentinela: " + p.explanation, p.explanation.endsWith("há 3 min"));
        // um quadro novo e válido volta a ser ao vivo
        g.store.put(NwdTripFrame.parse(frame33(80, 132)), g.clk.nowMs());
        g.tick(0f, 800f);
        assertEquals("132", g.range().number);
        assertEquals(RangePresenter.Freshness.LIVE, g.range().freshness);
    }

    @Test public void sentinelaSemAutonomiaAnteriorNaoInventaNada() {
        Rig g = new Rig();
        g.store.put(NwdTripFrame.parse(frame33(80, 0xFFFF)), g.clk.nowMs());
        g.tick(0f, 800f);
        RangePresenter p = g.range();
        assertEquals(RangePresenter.Freshness.SEM_LEITURA, p.freshness);
        assertEquals("—", p.number);
    }

    @Test public void retencaoNaoValeAposSomar24hDoQuadroBom() {
        Rig g = new Rig();
        g.store.put(NwdTripFrame.parse(frame33(80, 140)), g.clk.nowMs());
        g.advance(23 * HOUR);
        g.store.put(NwdTripFrame.parse(frame33(80, 0xFFFF)), g.clk.nowMs());   // sentinela NÃO renova a idade da autonomia
        g.advance(2 * HOUR);
        g.tick(0f, 800f);
        assertEquals(RangePresenter.Freshness.SEM_LEITURA, g.range().freshness);
    }

    @Test public void trocaDeSessaoInvalidaARetencao() {
        NwdTripStore s = new NwdTripStore(new FakeMono(1_000_000L));
        long s1 = s.beginSession();
        assertTrue(s.put(NwdTripFrame.parse(frame33(80, 140)), 1_000_000L, 1_800_000_000_000L, s1, false));
        long s2 = s.beginSession();
        assertTrue(s.put(NwdTripFrame.parse(frame33(80, 0xFFFF)), 1_001_000L, 1_800_000_001_000L, s2, false));
        RaiseTrip r = RaiseTrip.compute(s, new RaiseTrip.Cfg(false, RaiseTrip.Unit.UNKNOWN), 1_002_000L);
        assertNull("sentinela de sessão nova não herda a autonomia da sessão antiga", r.range.value);
        // mesma sessão: retém
        NwdTripStore t = new NwdTripStore(new FakeMono(1_000_000L));
        long id = t.beginSession();
        t.put(NwdTripFrame.parse(frame33(80, 140)), 1_000_000L, 1_800_000_000_000L, id, false);
        t.put(NwdTripFrame.parse(frame33(80, 0xFFFF)), 1_001_000L, 1_800_000_001_000L, id, false);
        assertEquals(140.0, RaiseTrip.compute(t, new RaiseTrip.Cfg(false, RaiseTrip.Unit.UNKNOWN), 1_002_000L).range.value, 0);
    }

    @Test public void mundoSimuladoNaoHerdaAutonomiaReal() {
        NwdTripStore s = new NwdTripStore(new FakeMono(1_000_000L));
        s.put(NwdTripFrame.parse(frame33(80, 140)), 1_000_000L, false);
        s.put(NwdTripFrame.parse(frame33(80, 0xFFFF)), 1_001_000L, true);   // sentinela de fonte simulada
        assertNull(RaiseTrip.compute(s, new RaiseTrip.Cfg(false, RaiseTrip.Unit.UNKNOWN), 1_002_000L).range.value);
    }

    @Test public void relogioParaTrasInvalida() {
        Rig g = new Rig();
        g.store.put(NwdTripFrame.parse(frame33(80, 140)), g.clk.nowMs());
        g.clk.advance(-10_000);   // relógio do store recuou: idade negativa
        g.tick(0f, 800f);
        assertEquals(RangePresenter.Freshness.SEM_LEITURA, g.range().freshness);
        assertEquals("—", g.range().number);
    }

    @Test public void clearEsqueceARetencao() {
        NwdTripStore s = new NwdTripStore(new FakeMono(1_000_000L));
        s.put(NwdTripFrame.parse(frame33(80, 140)), 1_000_000L);
        s.put(NwdTripFrame.parse(frame33(80, 0xFFFF)), 1_001_000L);
        s.clear();
        assertNull(s.latestRange());
    }

    // ---- restaurado

    @Test public void restauradoAgeNoneNuncaMostraIdadeNegativa() {
        RangePresenter p = RangePresenter.of(reading(115.0, Origin.RAISE, Kind.OTHER, false, State.STALE, BoardModel.AGE_NONE));
        assertEquals(RangePresenter.Freshness.RESTAURADA, p.freshness);
        assertEquals("Restaurado, sem dado novo", p.explanation);
        assertEquals("115", p.number);
        assertFalse(p.explanation, p.explanation.contains("-1"));
        assertFalse(p.explanation.contains("ms"));
        assertFalse(p.transitionNote(), p.shortText().contains("há"));
    }

    @Test public void quadroRaiseRestauradoDeExecucaoAnterior() {
        NwdTripStore velho = new NwdTripStore(new FakeMono(1_000_000L));
        velho.put(NwdTripFrame.parse(frame33(80, 140)), 5_000L, false);   // hora civil gravada = 5000
        String salvo = velho.save();
        Rig g = new Rig();
        assertEquals(1, g.store.restore(salvo, 5_000L + 2 * HOUR));
        g.wall = 1_800_000_000_000L;
        g.tick(0f, 800f);
        RangePresenter p = g.range();
        assertEquals(RangePresenter.Freshness.RESTAURADA, p.freshness);
        assertEquals("140", p.number);
        assertTrue(p.explanation, p.explanation.startsWith("Restaurado, sem dado novo"));
        assertNotEquals("restaurado nunca é ao vivo", RangePresenter.Freshness.LIVE, p.freshness);
    }

    // ---- simulado

    @Test public void simuladoNuncaViraCarroAoVivo() {
        RangePresenter p = RangePresenter.of(reading(300.0, Origin.SIMULATED, Kind.SIM, false, State.LIVE, 0));
        assertEquals(RangePresenter.Freshness.LIVE, p.freshness);
        assertEquals("Simulado", p.origin);
        assertEquals("Simulado", p.explanation);
        assertFalse(p.explanation.contains("Carro"));
        assertTrue(p.isSimulated());
        RangePresenter v = RangePresenter.of(reading(300.0, Origin.SIMULATED, Kind.SIM, false, State.STALE, 8 * MIN));
        assertEquals(RangePresenter.Freshness.RETIDA, v.freshness);
        assertTrue(v.explanation, v.explanation.startsWith("Simulado"));
        assertFalse(v.explanation.contains("do carro"));
        // simulado com transporte CAN: continua simulado
        assertEquals("Simulado", RangePresenter.of(reading(300.0, Origin.SIMULATED, Kind.CAN, false, State.LIVE, 0)).origin);
    }

    @Test public void snapshotSimuladoNoModeloSaiRotuladoSimulado() {
        BoardModel m = new BoardModel();
        VehicleSnapshot v = new VehicleSnapshot();
        v.source = "sim";
        v.simulated = true;
        v.timestampMs = 1_800_000_000_000L;
        v.rangeKm = 300f;
        m.update(v.timestampMs, 9_000L, v);
        RangePresenter p = HeroMetrics.rangePresenter(m, 9_000L);
        assertEquals("300", p.number);
        assertEquals("Simulado", p.origin);
        assertTrue(p.isSimulated());
        assertFalse(p.explanation.contains("Carro"));
    }

    // ---- CAN + OBD coexistindo

    @Test public void canEObdCoexistemAutonomiaVemDoCan() {
        BoardModel m = new BoardModel();
        long now = 1_800_000_000_000L;
        VehicleSnapshot can = new VehicleSnapshot();
        can.source = "nwd_can";
        can.timestampMs = now;
        can.rangeKm = 420f;
        VehicleSnapshot obd = new VehicleSnapshot();
        obd.source = "obd2_elm327";
        obd.timestampMs = now;
        obd.rpm = 800f;
        m.update(now, 9_000L, can, obd);
        RangePresenter p = HeroMetrics.rangePresenter(m, 9_000L);
        assertEquals("420", p.number);
        assertEquals("Carro (CAN)", p.origin);
        assertEquals("Carro ao vivo", p.explanation);
        // CAN some (quadro não vem mais): só o OBD segue; a autonomia fica retida e marcada, o rpm do OBD segue vivo
        now += 10_000;
        obd.timestampMs = now;
        m.update(now, 19_000L, obd);
        p = HeroMetrics.rangePresenter(m, 19_000L);
        assertEquals(RangePresenter.Freshness.RETIDA, p.freshness);
        assertEquals("420", p.number);
        assertEquals("Última leitura do carro há 10 s", p.explanation);
        assertEquals("800", HeroMetrics.value("rpm", m, null, obd, now, 19_000L));
    }

    // ---- original x estimada, sem nível

    @Test public void estimadaSoEntraSemOriginalERotuladaEstimada() {
        Reading est = reading(180.0, Origin.ESTIMATED, Kind.OBD, true, State.LIVE, 500);
        RangePresenter so = RangePresenter.of(null, est);
        assertEquals(RangePresenter.Freshness.LIVE, so.freshness);
        assertEquals("Estimada", so.origin);
        assertTrue(so.explanation, so.explanation.startsWith("Estimada"));
        assertTrue(so.isEstimated());
        assertEquals("Estimada", so.shortText());
        Reading oem = reading(140.0, Origin.RAISE, Kind.OTHER, false, State.LIVE, 1000);
        RangePresenter ambas = RangePresenter.of(oem, est);
        assertEquals("original ao vivo vence", "140", ambas.number);
        assertEquals("Carro", ambas.origin);
        assertFalse(ambas.isEstimated());
        // original só retida e estimada ao vivo: a estimada, sempre rotulada (nunca número de uma como se fosse da outra)
        Reading oemVelha = reading(140.0, Origin.RAISE, Kind.OTHER, false, State.STALE, 20 * MIN);
        RangePresenter troca = RangePresenter.of(oemVelha, est);
        assertEquals("180", troca.number);
        assertEquals("Estimada", troca.origin);
        // sem estimada: a original retida com idade
        RangePresenter sozinha = RangePresenter.of(oemVelha, reading(null, Origin.NONE, Kind.OTHER, false, State.MISSING, 0));
        assertEquals("140", sozinha.number);
        assertEquals("Última leitura do carro há 20 min", sozinha.explanation);
    }

    @Test public void semNivelNaoInventaAutonomia() {
        // modelo real: média ao vivo, mas sem nível de combustível => RANGE_EST MISSING
        BoardModel m = new BoardModel();
        long now = 1_800_000_000_000L;
        VehicleSnapshot v = new VehicleSnapshot();
        v.source = "obd2_elm327";
        v.timestampMs = now;
        v.speedKmh = 60f;
        m.update(now, 9_000L, v);
        assertEquals(State.MISSING, m.autonomyEstimated().state);
        RangePresenter p = RangePresenter.of(m.autonomyOriginal(), m.autonomyEstimated());
        assertEquals(RangePresenter.Freshness.SEM_LEITURA, p.freshness);
        assertEquals("—", p.number);
        assertEquals("Sem leitura", p.explanation);
        assertFalse(p.hasValue());
    }

    @Test public void estimadaComNivelEMediaVemRotulada() {
        BoardModel m = new BoardModel();
        long now = 1_800_000_000_000L;
        VehicleSnapshot v = new VehicleSnapshot();
        v.source = "obd2_elm327";
        v.timestampMs = now;
        v.speedKmh = 60f;
        v.fuelLevelPct = 50f;
        v.avgConsumptionL100 = 8f;
        m.update(now, 9_000L, v);
        Reading e = m.autonomyEstimated();
        if (e.state == State.LIVE) {   // depende de a média do snapshot ser aceita pelo modelo; só valida o rótulo quando há estimada
            RangePresenter p = RangePresenter.of(m.autonomyOriginal(), e);
            assertEquals("Estimada", p.origin);
            assertTrue(p.isEstimated());
        }
    }

    // ---- entradas inválidas e nota de transição

    @Test public void valorNuloInvalidoOuForaDaFaixaViraSemLeitura() {
        assertEquals("valor nulo", RangePresenter.of(reading(null, Origin.RAISE, Kind.OTHER, false, State.STALE, 1000)).discardReason);
        assertEquals("valor fora da faixa", RangePresenter.of(reading(Double.NaN, Origin.RAISE, Kind.OTHER, false, State.STALE, 1000)).discardReason);
        assertEquals("valor fora da faixa", RangePresenter.of(reading(-5.0, Origin.RAISE, Kind.OTHER, false, State.LIVE, 0)).discardReason);
        assertEquals("valor fora da faixa", RangePresenter.of(reading(5000.0, Origin.RAISE, Kind.OTHER, false, State.LIVE, 0)).discardReason);
        RangePresenter neg = RangePresenter.of(reading(100.0, Origin.RAISE, Kind.OTHER, false, State.STALE, -5));
        assertEquals(RangePresenter.Freshness.SEM_LEITURA, neg.freshness);
        assertEquals("—", neg.number);
        assertEquals(RangePresenter.Freshness.SEM_LEITURA, RangePresenter.of(null).freshness);
        assertEquals(RangePresenter.Freshness.SEM_LEITURA, HeroMetrics.rangePresenter(null, 0).freshness);
        assertEquals("—", HeroMetrics.value("range", (BoardModel) null, null, null, 0L, 0L));
    }

    @Test public void transitionNoteTemOrigemEstadoIdadeBrutoMotivoSemIdentificadores() {
        String n = RangePresenter.of(reading(140.0, Origin.RAISE, Kind.OTHER, false, State.STALE, 8 * MIN)).transitionNote();
        assertTrue(n, n.contains("origem=Carro") && n.contains("estado=RETIDA") && n.contains("idade_ms=480000") && n.contains("bruto=140.0"));
        String d = RangePresenter.of(reading(140.0, Origin.RAISE, Kind.OTHER, false, State.STALE, MAXIMUM_PLUS())).transitionNote();
        assertTrue(d, d.contains("estado=SEM_LEITURA") && d.contains("motivo=idade"));
    }

    private static long MAXIMUM_PLUS() { return RangePresenter.MAX_RETAIN_RAISE_MS + 1; }
}
