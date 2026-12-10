package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

/**
 * TRIP-01: cobertura de combustível por TEMPO e DISTÂNCIA com as classes reais ({@link TripEstimator} + {@link MyTripRecorder}).
 * Regressão: 10 km cobertos e ~1 L, depois 600 atualizações de 1 s parado (velocidade CAN 0 válida, ACC ativa, combustível
 * desconhecido, sem janela Raise) NÃO pode virar 100% / 10 km/L / custo completo.
 */
public class TripFuelCoverageTest {
    static final long WALL0 = 1_700_000_000_000L;
    static final double MAF_1L = 18.0;   // g/s: ~5,96 L/h -> ~1 L em 600 s (10 km a 60 km/h)

    /** Bancada com relógio civil (wall) e monotônico (mono) separados. */
    static final class Rig {
        final MemoryTripRepository repo;
        MyTripRecorder rec;
        final TripEstimator est = new TripEstimator();
        long mono = 5_000, wall = WALL0;

        Rig() { this(new MemoryTripRepository()); }

        Rig(MemoryTripRepository repo) {
            this.repo = repo;
            rec = new MyTripRecorder(repo);
            rec.setPrice(6.0);
        }

        /** 1 tick/s: velocidade (null = sem), MAF (null = sem vazão), motor parado comprovado, ACC. */
        void run(int seconds, Double speed, Double maf, boolean engineOff, Boolean acc) {
            for (int i = 0; i < seconds; i++) {
                mono += 1000;
                wall += 1000;
                est.feed(mono, speed, maf, false, false, engineOff);
                rec.feed(wall, mono, speed, false, acc, est.distKm(), est.fuelL(), est.baseKm(), est.fuelKnownMs(), est.fuelZeroMs(),
                        null, TripHistory.SRC_CAN);
            }
        }

        MyTrip closeByIgnition() {
            run(10, 0.0, null, false, false);
            assertFalse(rec.active());
            List<MyTrip> l = repo.listClosed();
            assertEquals(1, l.size());
            return l.get(0);
        }
    }

    @Test
    public void regressao600sParadoSemCombustivelNaoViraViagemCompleta() {
        Rig r = new Rig();
        r.run(1, 60.0, MAF_1L, false, true);
        r.run(600, 60.0, MAF_1L, false, true);                // 10 km, ~1 L
        // 600 atualizações CONSECUTIVAS de 1 s (não um salto de 600 s): CAN velocidade 0 válida, ACC ativa, sem combustível
        r.run(600, 0.0, null, false, true);
        MyTrip live = r.rec.current();
        assertEquals(10.0, live.distKm, 0.05);
        assertEquals(1.0, live.fuelL(), 0.05);
        // a lógica anterior olhava só a distância: 100%, nada faltando
        assertTrue("só pela distância parecia 100%", live.coverageTotal() >= 0.99);
        assertTrue("agora a viagem é parcial", live.incomplete());
        assertEquals("lacuna de combustível ~600 s", 600_000, live.fuelGapMs, 3_000);
        assertEquals("sem lacuna de distância (parado)", 0.0, live.fuelGapKm, 0.05);
        assertEquals("tempo coberto ~50%", 0.5, live.coverageTime(), 0.02);
        assertNull("custo parcial não vira custo completo", live.cost());
        assertTrue(live.avgIsPartial());
        assertTrue(live.fuelPartialKnown());
        assertFalse("ACC ligada não prova consumo zero", live.hasProvenZero());
        assertEquals(MyTrip.FuelBasis.ESTIMATED, live.fuelBasis());
        // a velocidade válida em 0 é tempo PARADO, não lacuna de velocidade
        assertEquals(0, live.gapMs, 3_000);
        assertEquals(600_000, live.stoppedMs, 3_000);
        MyTrip t = r.closeByIgnition();
        assertTrue(t.incomplete());
        assertNull(t.cost());
        assertEquals(MyTrip.CALC_VERSION, t.calcVersion);
        assertEquals(MyTrip.QUALITY_V2, t.quality);
    }

    @Test
    public void motorParadoComprovadoEhZeroComprovadoENaoLacuna() {
        Rig r = new Rig();
        r.run(1, 60.0, MAF_1L, false, true);
        r.run(600, 60.0, MAF_1L, false, true);
        r.run(600, 0.0, null, true, true);                    // rotação real 0 atual: zero comprovado
        MyTrip live = r.rec.current();
        assertEquals(0, live.fuelGapMs, 3_000);
        assertEquals(600_000, live.fuelZeroMs, 3_000);
        assertTrue(live.hasProvenZero());
        assertFalse(live.incomplete());
        assertEquals(1.0, live.coverageTime(), 0.02);
        assertEquals(10.0 / live.fuelL(), live.avgKmPerL(), 0.2);
        assertNotNull(live.cost());
    }

    @Test
    public void paradoComVazaoValidaEhObservadoEMarchaLentaContaLitros() {
        Rig r = new Rig();
        r.run(1, 60.0, MAF_1L, false, true);
        r.run(600, 60.0, MAF_1L, false, true);
        r.run(600, 0.0, 3.0, false, true);                    // marcha lenta com MAF: combustível OBSERVADO/estimado, não lacuna
        MyTrip live = r.rec.current();
        assertEquals(0, live.fuelGapMs, 3_000);
        assertFalse(live.incomplete());
        assertTrue("litros do idle entram", live.fuelL() > 1.1);
    }

    @Test
    public void lacunaDeDistanciaSeparadaDaLacunaDeVelocidade() {
        Rig r = new Rig();
        r.run(1, 60.0, MAF_1L, false, true);
        r.run(300, 60.0, MAF_1L, false, true);                // 5 km com combustível
        r.run(300, 60.0, null, false, true);                  // 5 km SEM vazão (OBD perdido), velocidade CAN válida
        MyTrip live = r.rec.current();
        assertEquals(10.0, live.distKm, 0.05);
        assertEquals(5.0, live.effectiveFuelGapKm(), 0.1);
        assertEquals(300_000, live.fuelGapMs, 3_000);
        assertEquals("velocidade válida: sem lacuna de velocidade", 0, live.gapMs, 3_000);
        assertTrue(live.incomplete());
        assertEquals("média = km cobertos / litros do mesmo intervalo", 5.0 / live.fuelL(), live.avgKmPerL(), 1e-6);
        // velocidade AUSENTE é lacuna de velocidade E de combustível (separadas nos contadores)
        r.run(120, null, null, false, true);
        MyTrip l2 = r.rec.current();
        assertEquals(120_000, l2.gapMs, 3_000);
        assertEquals(420_000, l2.fuelGapMs, 4_000);
    }

    @Test
    public void desconexaoDoObdOuSemVelocidadeNaoFechaNemAbreViagem() {
        Rig r = new Rig();
        r.run(1, 60.0, MAF_1L, false, true);
        r.run(120, 60.0, MAF_1L, false, true);
        String id = r.rec.current().id;
        r.run(30 * 60, 60.0, null, false, true);              // OBD perdido por 30 min (CAN segue): continua a mesma viagem
        assertTrue(r.rec.active());
        r.run(10 * 60, null, null, false, true);              // tudo mudo por 10 min com ACC ligada
        assertTrue(r.rec.active());
        assertEquals(id, r.rec.current().id);
        assertEquals(0, r.repo.listClosed().size());
    }

    @Test
    public void relogioCivilAlteradoNaoFabricaNemApagaDistanciaEOffsetViraEvento() {
        Rig r = new Rig();
        r.run(1, 60.0, MAF_1L, false, true);
        r.run(60, 60.0, MAF_1L, false, true);
        long civilStart = r.rec.current().startMs;
        r.wall += 3_600_000L;                                 // hora do carro saltou 1 h para a frente (GPS/NTP)
        r.run(60, 60.0, MAF_1L, false, true);
        r.wall -= 7_200_000L;                                 // e 2 h para trás
        r.run(60, 60.0, MAF_1L, false, true);
        MyTrip live = r.rec.current();
        assertEquals("distância só pelo monotônico: 180 s a 60 km/h", 3.0, live.distKm, 0.05);
        assertEquals(180_000, live.movingMs, 3_000);
        assertEquals(0, live.gapMs);
        assertTrue(r.rec.active());
        // C06: o início é reancorado no referencial civil novo a cada salto (+1 h e depois -2 h = -1 h líquida); fim - início segue monotônico
        assertEquals(civilStart - 3_600_000L, live.startMs);
        assertEquals("duas alterações do horário civil registradas", 2, live.civilJumps);
        assertTrue("fim em horário civil sempre depois do início", r.closeByIgnition().endMs > live.startMs);
    }

    @Test
    public void processoInterrompidoNaoDuplicaEPreservaContadoresDeCombustivel() {
        MemoryTripRepository repo = new MemoryTripRepository();
        Rig a = new Rig(repo);
        a.run(1, 60.0, MAF_1L, false, true);
        a.run(300, 60.0, MAF_1L, false, true);
        a.run(300, 60.0, null, false, true);
        a.run(20, 60.0, MAF_1L, false, true);                 // garante checkpoint recente
        MyTrip cp = repo.listOpen().get(0);
        assertTrue(cp.fuelGapMs >= 290_000);
        // novo processo (atualização do app): retoma a MESMA viagem, sem linha duplicada
        Rig b = new Rig(repo);
        b.rec.setPlannedRestart(true);
        b.rec.loadOrphans(repo.listOpen());
        b.wall = cp.checkpointMs + 20_000;
        b.mono = 1_000;                                       // monotônico recomeça (boot/processo novo)
        b.run(30, 60.0, MAF_1L, false, true);
        MyTrip cur = b.rec.current();
        assertEquals(cp.id, cur.id);
        assertEquals(1, cur.resumes);
        assertTrue("lacuna de combustível anterior preservada (+ a queda)", cur.fuelGapMs >= cp.fuelGapMs + 20_000 - 1_000);
        assertTrue(cur.fuelKnownMs >= cp.fuelKnownMs);
        assertEquals(1, repo.listOpen().size());
        assertEquals(0, repo.listClosed().size());
        assertEquals(MyTrip.CALC_VERSION, cur.calcVersion);
    }

    @Test
    public void viagemLegadaRetomadaContinuaLegadaNuncaCompleta() {
        MemoryTripRepository repo = new MemoryTripRepository();
        MyTrip old = new MyTrip();
        old.id = "old";
        old.startMs = WALL0;
        old.checkpointMs = WALL0 + 60_000;
        old.lastSpeed = 60;
        old.distKm = 3;
        old.movingMs = 180_000;
        old.obdFuelKm = 3;
        old.obdFuelL = 0.3;
        repo.commit(old, null);
        assertTrue(old.legacyFuel());
        Rig b = new Rig(repo);
        b.rec.setPlannedRestart(true);
        b.rec.loadOrphans(repo.listOpen());
        b.wall = old.checkpointMs + 10_000;
        b.run(30, 60.0, MAF_1L, false, true);
        MyTrip cur = b.rec.current();
        assertEquals("old", cur.id);
        assertTrue(cur.legacyFuel());
        assertEquals(-1, cur.fuelGapMs);
        assertEquals(MyTrip.QUALITY_LEGACY, cur.quality);
    }

    // ---- reconciliação por janela Raise (TripRaiseDelta + MyTrip), sem dupla contagem

    @Test
    public void janelaRaiseValidaReconciliaALacunaQueElaCobre_semDuplicarLitros() {
        TripRaiseDelta d = new TripRaiseDelta();
        // início: lacuna acumulada 0; fim: 10 km depois, 600 s de lacuna DENTRO da janela
        d.observe(0, 7.0, 0, 0, 0, 0, 0, 0);
        d.observe(10, 7.0, 10.0, 0.9, 10.0, 0, 600_000, 0);
        TripRaiseDelta.Result res = d.result();
        assertTrue(res.any());
        assertEquals(600_000, res.fuelGapMs);
        MyTrip t = new MyTrip();
        t.calcVersion = MyTrip.CALC_VERSION;
        t.quality = MyTrip.QUALITY_V2;
        t.distKm = 10;
        t.obdFuelKm = 10;
        t.obdFuelL = 0.9;
        t.fuelKnownMs = 600_000;
        t.fuelGapMs = 600_000;
        t.fuelGapKm = 0;
        assertTrue("sem janela: parcial", t.incomplete());
        t.raiseL = res.liters;
        t.raiseKm = res.km;
        t.raiseObdL = res.obdLiters;
        t.raiseObdKm = res.obdBaseKm;
        t.raiseGapMs = res.fuelGapMs;
        assertFalse("janela válida que cobre a lacuna reconcilia", t.incomplete());
        assertEquals(1.0, t.coverageTime(), 1e-9);
        assertEquals("litros do Raise substituem o OBD da janela, sem soma dupla", res.liters, t.fuelL(), 1e-9);
        // cobre só metade da lacuna: continua parcial
        t.raiseGapMs = 300_000;
        assertTrue(t.incomplete());
        assertEquals(300_000, t.effectiveFuelGapMs());
    }

    @Test
    public void janelaRaiseInvalidaNaoReconciliaNada() {
        TripRaiseDelta d = new TripRaiseDelta();
        d.observe(100, 7.0, 0, 0, 0, 0, 0, 0);
        d.observe(103, 7.0, 3.0, 0.2, 3.0, 0, 600_000, 0);     // < MIN_KM
        assertFalse(d.result().any());
        assertEquals(0, d.result().fuelGapMs);
    }

    // ---- divisão por zero, método/parâmetros, estimativa continua estimada

    @Test
    public void zeroKmZeroLitrosNaoGeraDivisaoInvalida() {
        MyTrip t = new MyTrip();
        t.calcVersion = MyTrip.CALC_VERSION;
        t.fuelGapMs = 0;
        t.fuelGapKm = 0;
        assertNull(t.avgKmPerL());
        assertNull(t.cost());
        assertEquals(1.0, t.coverageTime(), 0);
        assertEquals(0.0, t.coverageTotal(), 0);
        assertEquals(MyTrip.FuelBasis.UNKNOWN, t.fuelBasis());
        assertNull(t.avgSpeedKmh());
        t.distKm = 5;
        t.obdFuelKm = 5;
        t.obdFuelL = 0;                                        // 5 km "cobertos" com 0 L: nunca infinito
        assertNull(t.avgKmPerL());
    }

    @Test
    public void metodoEParametrosGravadosPorViagemEEstimativaContinuaEstimada() {
        Rig r = new Rig();
        r.rec.setFuelModel("map_sd", "ve=0.80;fator=1.00;afr=14.7;etanol=30");
        r.run(1, 60.0, MAF_1L, false, true);
        r.run(600, 60.0, MAF_1L, false, true);
        MyTrip t = r.rec.current();
        assertEquals("map_sd", t.fuelMethod);
        assertEquals("ve=0.80;fator=1.00;afr=14.7;etanol=30", t.fuelParams);
        assertEquals("100% coberta pela VE padrão continua estimada", MyTrip.FuelBasis.ESTIMATED, t.fuelBasis());
        assertFalse(t.incomplete());
        r.rec.setFuelModel("maf", "ve=0.80;fator=1.00;afr=14.7;etanol=30");
        r.run(5, 60.0, MAF_1L, false, true);
        assertEquals("map_sd+maf", r.rec.current().fuelMethod);
        r.rec.setFuelModel("map_sd", "ve=0.80;fator=1.10;afr=14.7;etanol=30");
        r.run(5, 60.0, MAF_1L, false, true);
        assertTrue("parâmetro alterado no meio fica registrado", r.rec.current().fuelParams.contains("fator=1.10"));
    }

    // ---- persistência e migração (camada pura; o SQLiteOpenHelper roda só no aparelho)

    @Test
    public void camposNovosSobrevivemAoIdaEVoltaDeLinha() {
        MyTrip t = new MyTrip();
        t.id = "n";
        t.calcVersion = MyTrip.CALC_VERSION;
        t.quality = MyTrip.QUALITY_V2;
        t.fuelKnownMs = 1000;
        t.fuelZeroMs = 400;
        t.fuelGapMs = 600_000;
        t.fuelGapKm = 1.25;
        t.raiseGapMs = 5;
        t.raiseGapKm = 0.5;
        t.fuelMethod = "map_sd";
        t.fuelParams = "ve=0.80";
        t.civilJumps = 2;
        MyTrip b = TripDbSchema.fromRow(TripDbSchema.toRow(t));
        assertEquals(MyTrip.CALC_VERSION, b.calcVersion);
        assertEquals(MyTrip.QUALITY_V2, b.quality);
        assertEquals(1000, b.fuelKnownMs);
        assertEquals(400, b.fuelZeroMs);
        assertEquals(600_000, b.fuelGapMs);
        assertEquals(1.25, b.fuelGapKm, 0);
        assertEquals(5, b.raiseGapMs);
        assertEquals(0.5, b.raiseGapKm, 0);
        assertEquals("map_sd", b.fuelMethod);
        assertEquals("ve=0.80", b.fuelParams);
        assertEquals(2, b.civilJumps);
    }

    /** Linha como o código da vc 27 (schema v1) a gravou: só as colunas v1. */
    private static Map<String, Object> rowV1() {
        MyTrip t = new MyTrip();
        t.id = "velha";
        t.startMs = WALL0;
        t.endMs = WALL0 + 3_600_000;
        t.closed = true;
        t.reason = MyTrip.CloseReason.IGNITION;
        t.distKm = 10;
        t.movingMs = 600_000;
        t.stoppedMs = 600_000;
        t.obdFuelKm = 10;
        t.obdFuelL = 1;
        Map<String, Object> full = TripDbSchema.toRow(t), v1 = new LinkedHashMap<>();
        for (String c : TripDbSchema.TRIP_COLS_V1) v1.put(c, full.get(c));
        return v1;
    }

    @Test
    public void bancoV1AbreComOsNovosPreservaLinhasEMarcaLegado() {
        // colunas que PRAGMA table_info devolveria para um banco criado pelo schema v1 atual (DDL_TRIPS_V1)
        List<String> have = new ArrayList<>(Arrays.asList(TripDbSchema.TRIP_COLS_V1));
        for (String c : TripDbSchema.TRIP_COLS_V1) assertTrue(TripDbSchema.DDL_TRIPS_V1.contains(c + " "));
        for (String[] e : TripDbSchema.EXTRA_COLS) assertFalse("v1 não tem " + e[0], TripDbSchema.DDL_TRIPS_V1.contains(e[0]));
        assertEquals("o banco continua em user_version 1 (reverter para a vc 27 não dispara onDowngrade)", 1, TripDbSchema.VERSION);
        String[] alters = TripDbSchema.addMissingColumns(have);
        assertEquals(TripDbSchema.EXTRA_COLS.length, alters.length);
        for (String a : alters) {
            assertTrue(a, a.startsWith("ALTER TABLE trips ADD COLUMN "));
            assertTrue("default não destrutivo: " + a, a.contains("DEFAULT"));
        }
        // defaults legados/desconhecidos
        String all = Arrays.toString(alters);
        assertTrue(all.contains("fuel_gap_ms INTEGER NOT NULL DEFAULT -1"));
        assertTrue(all.contains("calc_ver INTEGER NOT NULL DEFAULT 0"));
        assertTrue(all.contains("quality TEXT NOT NULL DEFAULT 'legado'"));
        // idempotente: depois de aplicadas, nada a fazer; e reaplicar sobre banco já migrado/criado novo = vazio
        for (String[] e : TripDbSchema.EXTRA_COLS) have.add(e[0]);
        assertEquals(0, TripDbSchema.addMissingColumns(have).length);
        assertEquals(0, TripDbSchema.addMissingColumns(Arrays.asList(TripDbSchema.TRIP_COLS)).length);
        // migração parcial (uma coluna já existe): só as ausentes
        List<String> part = new ArrayList<>(Arrays.asList(TripDbSchema.TRIP_COLS_V1));
        part.add("CALC_VER");
        assertEquals(TripDbSchema.EXTRA_COLS.length - 1, TripDbSchema.addMissingColumns(part).length);
        // linha antiga lida pelo código novo: identidade preservada, qualidade legada/desconhecida, nunca "completa"
        MyTrip m = TripDbSchema.fromRow(rowV1());
        assertEquals("velha", m.id);
        assertEquals(10.0, m.distKm, 0);
        assertEquals(MyTrip.QUALITY_LEGACY, m.quality);
        assertEquals(MyTrip.CALC_LEGACY, m.calcVersion);
        assertEquals(-1, m.fuelGapMs);
        assertEquals(-1.0, m.fuelGapKm, 0);
        assertTrue(m.legacyFuel());
        assertEquals("sem tempo conhecido: não fabrica amostras nem lacuna", -1, m.effectiveFuelGapMs());
    }

    @Test
    public void esquemaResultanteContinuaLegivelPelasConsultasAntigas() {
        // a vc 27 consulta com lista explícita (SqliteTripRepository.query -> TRIP_COLS da época): todas as colunas v1 seguem
        // existindo, com os mesmos nomes, no DDL novo e no banco migrado; colunas extras são ignoradas por quem não as lista
        for (String c : TripDbSchema.TRIP_COLS_V1) assertTrue(TripDbSchema.DDL_TRIPS.contains(c + " "));
        assertArrayEquals(TripDbSchema.TRIP_COLS_V1, Arrays.copyOf(TripDbSchema.TRIP_COLS, TripDbSchema.TRIP_COLS_V1.length));
        // e o código antigo grava só as colunas v1: as novas precisam de DEFAULT (NOT NULL sem default quebraria o INSERT dele)
        for (String[] e : TripDbSchema.EXTRA_COLS) assertTrue(e[0], e[1].contains("DEFAULT"));
        assertEquals(3, TripDbSchema.create().length);
        assertEquals(0, TripDbSchema.upgrade(0).length);
    }
}
