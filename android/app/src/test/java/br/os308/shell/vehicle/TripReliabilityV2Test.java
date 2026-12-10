package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TimeZone;

import org.junit.Test;

import br.os308.shell.widget.TripPresenter;

/** Pacote V2 (A3), P2-07/08/09: regressões do TripAudit, retenção em todas as saídas, janela do IDLE_TIMEOUT e boot. Dados SINTÉTICOS. */
public class TripReliabilityV2Test {
    static final long WALL0 = 1_700_000_000_000L;
    static final TimeZone SP = TimeZone.getTimeZone("America/Sao_Paulo");

    static MyTrip sample() {   // = TripAudit.sample()
        MyTrip t = new MyTrip();
        t.id = "synthetic-trip-audit";
        t.startMs = 1796641200000L;
        t.endMs = t.startMs + 3_600_000L;
        t.closed = true;
        t.calcVersion = MyTrip.CALC_VERSION;
        t.quality = MyTrip.QUALITY_V2;
        t.distKm = 10;
        t.obdFuelKm = 10;
        t.obdFuelL = 1;
        t.pricePerL = 6.0;
        t.movingMs = 3_600_000L;
        t.fuelKnownMs = 3_600_000L;
        t.fuelGapMs = 0;
        t.fuelGapKm = 0;
        return t;
    }

    // ---------------------------------------------------------------- P2-07

    @Test
    public void tempo95PorCentoCobertoContinuaParcialSemCusto() {
        MyTrip t = sample();
        assertTrue(t.fuelComplete());
        assertNotNull(t.cost());
        t.fuelKnownMs = 3_420_000L;
        t.fuelGapMs = 180_000L;
        assertEquals(0.95, t.coverageTime(), 0.001);
        assertTrue("média parcial ainda é útil", t.avgSufficient());
        assertFalse("mas não é completa", t.fuelComplete());
        assertTrue(t.fuelPartialKnown());
        assertTrue(t.avgIsPartial());
        assertNull("custo total indisponível em cobertura parcial", t.cost());
        assertNotNull("a média parcial continua existindo", t.avgKmPerL());
        assertEquals("parcial", TripCsv.qualityText(t));
        assertTrue(TripPresenter.myTrip(t).partial);
        assertTrue(TripPresenter.myTrip(t).avg.endsWith("*"));
    }

    @Test
    public void quantizacaoDe1HzNaoRebaixaViagemCompleta() {
        MyTrip t = sample();
        t.fuelKnownMs = 3_598_000L;
        t.fuelGapMs = 2_000L;
        assertTrue(t.fuelComplete());
        t.fuelGapMs = 4_000L;
        assertFalse(t.fuelComplete());
    }

    @Test
    public void legado100PorCentoDaDistanciaComTempoDesconhecidoNaoSustentaCusto() {
        MyTrip l = sample();
        l.calcVersion = 0;
        l.quality = MyTrip.QUALITY_LEGACY;
        l.fuelGapMs = -1;
        assertTrue(l.legacyFuel());
        assertNull(l.cost());
        assertFalse(l.fuelComplete());
        assertTrue(l.avgIsPartial());
        assertEquals("legado (cobertura desconhecida)", TripCsv.qualityText(l));
        TripSummaries.Bucket b = TripSummaries.group(Arrays.asList(l), TripSummaries.Period.DAY, SP).get(0);
        assertTrue(b.partial);
        assertTrue(b.anyLegacy);
        assertNull("sem custo completo no resumo", b.cost());
        assertTrue(b.anyCostMissing);
    }

    @Test
    public void grupoMensalPreservaQualidadeDeUmaViagemParcial() {
        MyTrip ok = sample();
        ok.id = "a";
        MyTrip p = sample();
        p.id = "b";
        p.startMs = ok.startMs + 86_400_000L;
        p.fuelKnownMs = 3_420_000L;
        p.fuelGapMs = 180_000L;
        TripSummaries.Bucket b = TripSummaries.group(Arrays.asList(ok, p), TripSummaries.Period.MONTH, SP).get(0);
        assertEquals(2, b.trips);
        assertTrue(b.partial);
        assertFalse("suficiente, só parcial", b.incomplete);
        assertEquals(6.0, b.cost(), 1e-9);     // só a viagem completa tem custo
        assertTrue(b.anyCostMissing);
        assertEquals("Σkm cobertos / Σlitros", 20.0 / 2.0, b.avgKmPerL(), 1e-9);
    }

    @Test
    public void liquidoDeReconciliacaoNuncaNegativoNemCobreMaisQueAJanela() {
        MyTrip t = sample();
        t.fuelKnownMs = 3_000_000L;
        t.fuelGapMs = 600_000L;
        t.fuelGapKm = 1;
        t.raiseGapMs = 900_000L;     // inconsistente: maior que a lacuna
        t.raiseGapKm = 5;
        assertEquals(0, t.effectiveFuelGapMs());
        assertEquals(0, t.effectiveFuelGapKm(), 0);
        assertTrue(t.coverageTime() <= 1.0 && t.coverageTime() >= 0);
        t.raiseObdL = 5;            // OBD "dentro da janela" maior que o total: líquido 0, não negativo
        t.raiseObdKm = 50;
        assertTrue(t.estimatedL() >= 0);
        assertTrue(t.fuelL() >= 0);
        assertTrue(t.fuelKm() >= 0);
    }

    @Test
    public void lacunaForaDaJanelaRaiseContinuaLacunaEResetFechaAJanela() {
        TripRaiseDelta d = new TripRaiseDelta();
        // lacuna de 100 s ANTES da primeira observação da janela: não é reconciliada
        d.observe(100, 6.0, 0, 0, 0, 0, 100_000, 0);
        d.observe(110, 6.0, 10, 0.6, 10, 0, 100_000, 0);
        d.observe(120, 6.0, 20, 1.2, 20, 0, 100_000, 0);
        TripRaiseDelta.Result r = d.result();
        assertTrue(r.any());
        assertEquals("a lacuna anterior à janela não é coberta", 0, r.fuelGapMs);
        // reset do Trip A/B (queda do acumulado): janela fecha, outra recomeça
        d.observe(3, 6.0, 25, 1.5, 25, 0, 100_000, 0);
        assertEquals(1, d.resets());
        assertTrue(d.result().km >= r.km);
    }

    // ---------------------------------------------------------------- P2-08

    @Test
    public void dezKmMaisDoisRetidosEmUmaHoraExplicamOsDoisNumeros() {
        MyTrip t = sample();
        t.retainedKm = 2;
        t.retainedMs = 600_000L;
        assertEquals(10.0, t.avgSpeedKmh(), 1e-9);          // média principal = distância principal / duração
        assertEquals(12.0, t.totalAvgSpeedKmh(), 1e-9);     // outro número, estimado
        TripPresenter.MyTripView v = TripPresenter.myTrip(t);
        assertEquals("10 km/h", v.speed);
        assertTrue(v.retention, v.retention.contains("2,0 km retidos (estimado)"));
        assertTrue(v.total, v.total.contains("12,0 km") && v.total.contains("12 km/h"));
        assertTrue(v.summary().contains("2,0 km retidos"));
    }

    @Test
    public void notaDeRetencaoApareceSemCombustivelEComVelocidadeZeroRetida() {
        MyTrip t = sample();
        t.obdFuelKm = 0;
        t.obdFuelL = 0;
        t.retainedKm = 1.5;
        t.retainedMs = 90_000L;
        assertFalse(t.hasFuel());
        assertTrue(TripPresenter.coverage(t).contains("1,5 km com velocidade retida"));
        MyTrip z = sample();
        z.retainedStoppedMs = 120_000L;     // 0 km, só parado por zero retido
        assertTrue(z.hasRetention());
        assertTrue(TripPresenter.retainedNote(z).contains("parado por velocidade retida"));
        assertTrue(TripPresenter.coverage(z).contains("parado por velocidade retida"));
        assertFalse(TripPresenter.myTrip(z).retention.isEmpty());
    }

    @Test
    public void csvMantemColunasAntigasEAcrescentaNovasNoFim() {
        String old = "id;inicio;fim;duracao_s;distancia_km;em_movimento_s;parado_s;sem_dado_s;consumo_km_l;litros;"
                + "litros_medidos_raise;litros_estimados_obd;cobertura_medida_pct;cobertura_estimada_pct;velocidade_media_kmh;"
                + "preco_litro;preco_origem;custo;motivo_fim;confianca_fim;qualidade;fonte_velocidade;fonte_combustivel;origem;"
                + "lacuna_combustivel_s;metodo_combustivel";
        assertTrue(TripCsv.HEADER.startsWith(old + ";retencao_km;"));
        assertTrue(TripCsv.HEADER_V2.endsWith(";base_media_velocidade;esquema_csv"));
        assertTrue(TripCsv.HEADER.startsWith(TripCsv.HEADER_V2 + ";motor_ligado_s;"));
        MyTrip t = sample();
        t.retainedKm = 2;
        t.retainedMs = 600_000L;
        t.retainedStoppedMs = 60_000L;
        t.fuelParams = "ve=0.80;fator=1.00";
        String csv = TripCsv.build(Arrays.asList(t), SP);
        String[] lines = csv.split("\r\n");
        List<String> h = parse(lines[0]), r = parse(lines[1]);
        assertEquals(h.size(), r.size());
        assertEquals("campo com ';' preservado entre aspas", "ve=0.80;fator=1.00", r.get(h.indexOf("parametros_combustivel")));
        assertEquals("10,00", r.get(h.indexOf("distancia_km")));
        assertEquals("principal = registrada/duração", "10,0", r.get(h.indexOf("velocidade_media_kmh")));
        assertEquals("2,00", r.get(h.indexOf("retencao_km")));
        assertEquals("12,00", r.get(h.indexOf("total_estimado_km")));
        assertEquals("12,0", r.get(h.indexOf("velocidade_media_total_estimada_kmh")));
        assertEquals("600", r.get(h.indexOf("movimento_retido_s")));
        assertEquals("60", r.get(h.indexOf("parado_retido_s")));
        assertEquals("100", r.get(h.indexOf("cobertura_temporal_pct")));
        assertEquals("distancia_registrada", r.get(h.indexOf("base_media_velocidade")));
        assertEquals("3", r.get(h.indexOf("esquema_csv")));
        assertEquals(String.valueOf(MyTrip.CALC_VERSION), r.get(h.indexOf("versao_calculo")));
    }

    @Test
    public void csvDeRegistroAnteriorTemRetencaoEMetadadosDeCoberturaVazios() {
        MyTrip l = sample();
        l.calcVersion = MyTrip.CALC_FUEL_MIN;   // v2 anterior à contabilidade de retenção: 0 é desconhecido
        assertFalse(l.retentionKnown());
        assertFalse(l.legacyFuel());
        List<String> h = parse(TripCsv.HEADER), r = parse(TripCsv.build(Arrays.asList(l), SP).split("\r\n")[1]);
        assertEquals("", r.get(h.indexOf("retencao_km")));
        assertEquals("", r.get(h.indexOf("movimento_retido_s")));
        assertEquals("", r.get(h.indexOf("parado_retido_s")));
        MyTrip g = sample();
        g.calcVersion = 0;
        g.fuelGapMs = -1;
        g.fuelGapKm = -1;
        r = parse(TripCsv.build(Arrays.asList(g), SP).split("\r\n")[1]);
        assertEquals("", r.get(h.indexOf("cobertura_temporal_pct")));
        assertEquals("", r.get(h.indexOf("lacuna_combustivel_km")));
        assertEquals("", r.get(h.indexOf("lacuna_combustivel_s")));
        assertEquals("", r.get(h.indexOf("custo")));
    }

    static List<String> parse(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        boolean q = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (q) {
                if (c == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') { sb.append('"'); i++; }
                else if (c == '"') q = false;
                else sb.append(c);
            } else if (c == '"') q = true;
            else if (c == ';') { out.add(sb.toString()); sb.setLength(0); }
            else sb.append(c);
        }
        out.add(sb.toString());
        return out;
    }

    @Test
    public void resumoSomaRetencaoSoDeViagensComRetencaoContabilizada() {
        MyTrip a = sample();
        a.retainedKm = 2;
        MyTrip b = sample();
        b.id = "b";
        b.calcVersion = MyTrip.CALC_FUEL_MIN;
        b.retainedKm = 7;   // 0/valor sem proveniência: não soma
        TripSummaries.Bucket k = TripSummaries.group(Arrays.asList(a, b), TripSummaries.Period.DAY, SP).get(0);
        assertEquals(2.0, k.retainedKm, 1e-9);
        assertEquals(1, k.retentionUnknownTrips);
        assertEquals(22.0, k.totalKm(), 1e-9);
        assertEquals(20.0, k.km, 1e-9);
    }

    // ---------------------------------------------------------------- P2-09

    static final class Rig {
        final MemoryTripRepository repo;
        final MyTripRecorder rec;
        final TripEstimator est = new TripEstimator();
        long mono = 5_000, wall = WALL0;

        Rig() { this(new MemoryTripRepository()); }

        Rig(MemoryTripRepository repo) { this.repo = repo; rec = new MyTripRecorder(repo); rec.setPrice(6.0); }

        void run(int seconds, Double speed, Double maf, Boolean acc) {
            for (int i = 0; i < seconds; i++) {
                mono += 1000;
                wall += 1000;
                est.feed(mono, speed, maf, false, false, false);
                rec.feed(wall, mono, speed, false, acc, est.distKm(), est.fuelL(), est.baseKm(), est.fuelKnownMs(), est.fuelZeroMs(),
                        null, TripHistory.SRC_CAN);
            }
        }
    }

    @Test
    public void idleTimeoutFechaTempoELitrosDaMesmaJanela() {
        Rig r = new Rig();
        r.rec.setIdleTimeoutMs(60_000);
        r.run(1, 60.0, 18.0, null);
        r.run(300, 60.0, 18.0, null);           // 5 km
        MyTrip mov = r.rec.current();
        double driveL = mov.fuelL();
        long driveKnown = mov.fuelKnownMs;
        r.run(120, 0.0, 3.0, null);              // marcha lenta COM vazão até estourar o timeout (sem ACC)
        assertFalse("fechou por inatividade", r.rec.active());
        MyTrip c = r.repo.listClosed().get(0);
        assertEquals(MyTrip.CloseReason.IDLE_TIMEOUT, c.reason);
        assertEquals("litros da cauda parada ficam fora", driveL, c.fuelL(), 0.02);
        assertEquals("tempo de combustível = duração", c.durationMs(), c.fuelKnownMs + c.fuelGapMs, 1_500);
        assertEquals(c.movingMs, c.durationMs() - c.stoppedMs - c.gapMs, 1);
        assertEquals(driveKnown, c.fuelKnownMs, 2_000);
        assertTrue(c.retainedStoppedMs <= c.stoppedMs);
        assertTrue(c.endMs > c.startMs);
    }

    @Test
    public void retencaoSobreviveARetomadaEOIdNaoDuplica() {
        MemoryTripRepository repo = new MemoryTripRepository();
        Rig a = new Rig(repo);
        a.run(1, 60.0, 18.0, true);
        a.run(120, 60.0, 18.0, true);
        for (int i = 0; i < 30; i++) {          // 30 s retidos a 60 km/h
            a.mono += 1000; a.wall += 1000;
            a.est.feed(a.mono, null, 18.0, false, false, false);
            a.rec.setRetainedKmh(60.0);
            a.rec.feed(a.wall, a.mono, null, false, true, a.est.distKm(), a.est.fuelL(), a.est.baseKm(), a.est.fuelKnownMs(),
                    a.est.fuelZeroMs(), null, TripHistory.SRC_CAN);
        }
        a.run(20, 60.0, 18.0, true);
        MyTrip cp = repo.listOpen().get(0);
        assertTrue(cp.retainedKm > 0.4);
        Rig b = new Rig(repo);
        b.rec.setPlannedRestart(true);
        b.rec.loadOrphans(repo.listOpen());
        b.wall = cp.checkpointMs + 5_000;
        b.mono = 1_000;
        b.run(20, 60.0, 18.0, true);
        MyTrip cur = b.rec.current();
        assertEquals(cp.id, cur.id);
        assertEquals(cp.retainedKm, cur.retainedKm, 1e-9);
        assertEquals(cp.retainedMs, cur.retainedMs);
        assertTrue(cur.retentionKnown());
        assertEquals(1, repo.listOpen().size());
        assertEquals(0, repo.listClosed().size());
    }

    @Test
    public void relogioCivilAlteradoNaoFabricaDuracaoNegativa() {
        Rig r = new Rig();
        r.run(1, 60.0, 18.0, true);
        r.run(60, 60.0, 18.0, true);
        r.wall -= 3_600_000L;                   // hora civil volta 1 h
        r.run(60, 60.0, 18.0, true);
        MyTrip cur = r.rec.current();
        assertEquals(1, cur.civilJumps);
        assertTrue(cur.durationMs() >= 119_000 && cur.durationMs() <= 122_000);
        r.run(10, 0.0, null, false);
        r.run(10, 0.0, null, false);
        assertFalse(r.rec.active());
        MyTrip c = r.repo.listClosed().get(0);
        assertTrue(c.endMs > c.startMs);
        assertTrue(c.durationMs() > 0);
    }

    @Test
    public void identidadeDeBootEvitaFundirViagensEmBootsDiferentes() {
        long prepEl = 1_000_000, prepWall = WALL0;
        long prepEpoch = MyTripService.bootEpoch(prepWall, prepEl);
        // mesmo boot: elapsed e civil avançam juntos
        assertTrue(MyTripService.isPlannedRestart(prepEl, prepEpoch, prepEl + 60_000,
                MyTripService.bootEpoch(prepWall + 60_000, prepEl + 60_000)));
        // outro boot com elapsed numericamente parecido: época do boot muito diferente
        assertFalse(MyTripService.isPlannedRestart(prepEl, prepEpoch, prepEl + 60_000,
                MyTripService.bootEpoch(prepWall + 3_600_000L, prepEl + 60_000)));
        // hora civil ajustada além da tolerância: não planejado (divide, não funde)
        assertFalse(MyTripService.isPlannedRestart(prepEl, prepEpoch, prepEl + 60_000,
                MyTripService.bootEpoch(prepWall + 60_000 + MyTripService.BOOT_EPOCH_TOL_MS + 1, prepEl + 60_000)));
        // marca sem época (versão antiga) e marca velha
        assertFalse(MyTripService.isPlannedRestart(prepEl, 0, prepEl + 60_000, prepEpoch));
        assertFalse(MyTripService.isPlannedRestart(prepEl, prepEpoch, prepEl + MyTripRecorder.PLANNED_RESUME_MS + 1, prepEpoch));
        assertFalse("elapsed recomeçou", MyTripService.isPlannedRestart(prepEl, prepEpoch, 50_000, prepEpoch));
    }
}
