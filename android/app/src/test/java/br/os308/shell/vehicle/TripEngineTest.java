package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

import org.junit.Test;

/**
 * Motor de viagens (spec 14, 2026-12-10): início por motor (RPM com debounce), ACC sozinha = sessão acessória, marcha lenta com
 * litros e custo sem km, preço ausente / trocado no meio, retomada com motor ativo, migração aditiva e compatibilidade das viagens
 * existentes (v3/legado nunca são recalculadas). Classes reais ({@link TripEstimator} + {@link MyTripRecorder}), relógio sintético.
 */
public class TripEngineTest {
    static final long WALL0 = 1_700_000_000_000L;
    static final double MAF_IDLE = 3.0;   // g/s: ~1 L/h (marcha lenta)
    static final double MAF_CRUISE = 18.0;
    static final List<CalibrationLedger.Entry> NO_LEDGER = new ArrayList<>();

    static final class Rig {
        final MemoryTripRepository repo;
        MyTripRecorder rec;
        TripEstimator est = new TripEstimator();
        long mono = 5_000, wall = WALL0;

        Rig() { this(new MemoryTripRepository()); }

        Rig(MemoryTripRepository repo) {
            this.repo = repo;
            rec = new MyTripRecorder(repo);
            rec.setPrice(6.0, "usuario");
        }

        /** 1 tick/s: velocidade, vazão, RPM (null = sem leitura) e ACC. */
        void run(int seconds, Double speed, Double maf, Double rpm, Boolean acc) {
            for (int i = 0; i < seconds; i++) {
                mono += 1000;
                wall += 1000;
                est.setEngineRpm(rpm);
                est.feed(mono, speed, maf, false, false, rpm != null && rpm < 1.0);
                rec.setEngineRpm(est.engineRpm());
                rec.feed(wall, mono, speed, false, acc, est.distKm(), est.fuelL(), est.baseKm(), est.fuelKnownMs(), est.fuelZeroMs(), null,
                        TripHistory.SRC_CAN);
            }
        }

        void idle(int seconds) { run(seconds, 0.0, MAF_IDLE, 800.0, true); }

        void drive(int seconds, double kmh) { run(seconds, kmh, MAF_CRUISE, 2000.0, true); }

        /** Reinício do processo: novo gravador/estimador sobre o mesmo banco, com as viagens abertas como órfãs. */
        void restart() {
            rec = new MyTripRecorder(repo);
            rec.setPrice(6.0, "usuario");
            est = new TripEstimator();
            rec.loadOrphans(repo.listOpen());
        }
    }

    // ---- início por motor / sessão acessória

    @Test
    public void viagemSemMotorNaoCriaViagemNemConsumo() {
        Rig r = new Rig();
        r.run(600, 0.0, null, 0.0, true);   // 10 min de ACC com RPM lida = 0: rádio ligado, motor parado
        assertFalse(r.rec.active());
        assertEquals(0, r.repo.commits);
        assertTrue(r.repo.listClosed().isEmpty() && r.repo.listOpen().isEmpty());
        assertFalse(TripStats.current(r.rec.current(), 1000, NO_LEDGER).available);
    }

    @Test
    public void accSozinhaEAcessoriaEMotorComDebounceIniciaAViagem() {
        Rig r = new Rig();
        r.run(5, 0.0, null, 0.0, true);
        assertFalse("ACC com RPM 0 não abre viagem", r.rec.active());
        r.run(2, 0.0, MAF_IDLE, 800.0, true);
        assertFalse("debounce: 2 s de RPM ainda não é partida", r.rec.active());
        r.run(1, 0.0, MAF_IDLE, 800.0, true);
        assertTrue(r.rec.active());
        MyTrip t = r.rec.current();
        assertEquals(MyTrip.START_ENGINE, t.startBasis);
        assertTrue(t.v4());
        assertEquals(MyTrip.CALC_VERSION, t.calcVersion);
    }

    @Test
    public void picoDeRpmSemSustentacaoNaoInicia() {
        Rig r = new Rig();
        r.run(1, 0.0, null, 800.0, true);
        r.run(5, 0.0, null, 0.0, true);
        r.run(1, 0.0, null, 800.0, true);
        r.run(5, 0.0, null, 0.0, true);
        assertFalse(r.rec.active());
        r.run(4, 0.0, null, 250.0, true);   // partida (250 rpm) também não conta
        assertFalse(r.rec.active());
    }

    @Test
    public void rpmDesconhecidaMantemOComportamentoAntigoPorAcc() {
        Rig r = new Rig();
        r.run(5, 0.0, MAF_IDLE, null, true);
        assertTrue("sem RPM lida: a ACC segue abrindo a viagem armada (compatível)", r.rec.active());
        assertEquals(MyTrip.START_ACC, r.rec.current().startBasis);
        Rig s = new Rig();
        s.run(3, 40.0, MAF_CRUISE, null, null);   // sem ACC nem RPM: velocidade abre
        assertTrue(s.rec.active());
        assertEquals(MyTrip.START_SPEED, s.rec.current().startBasis);
    }

    @Test
    public void viagemArmadaPelaAccEDescartadaQuandoMotorProvadoParado() {
        Rig r = new Rig();
        r.run(5, 0.0, null, null, true);   // OBD ainda conectando: armada pela ACC
        assertTrue(r.rec.active());
        r.run(5, 0.0, null, 0.0, true);    // RPM lida = 0: era só acessório
        assertFalse(r.rec.active());
        assertEquals(0, r.repo.commits);
        r.run(5, 0.0, MAF_IDLE, 800.0, true);   // partida de verdade
        assertTrue(r.rec.active());
        assertEquals(MyTrip.START_ENGINE, r.rec.current().startBasis);
    }

    @Test
    public void stopStartEPerdaBreveDeObdNaoEncerram() {
        Rig r = new Rig();
        r.idle(5);
        r.drive(120, 40);
        r.run(8, 0.0, null, 0.0, true);          // stop-start: motor desligado no semáforo, ACC ligada
        r.run(15, 0.0, null, null, true);        // OBD cai por 15 s
        r.run(3, 0.0, MAF_IDLE, 800.0, true);    // motor volta
        r.drive(60, 40);
        assertTrue(r.rec.active());
        assertTrue(r.repo.listClosed().isEmpty());
        assertEquals(1, r.rec.current().resumes + 1);
    }

    @Test
    public void resetFechaEAProximaPartidaAbreOutra() {
        Rig r = new Rig();
        r.idle(5);
        r.drive(300, 60);
        r.rec.finish(r.wall);
        assertFalse(r.rec.active());
        assertEquals(1, r.repo.listClosed().size());
        assertEquals(MyTrip.CloseReason.MANUAL, r.repo.listClosed().get(0).reason);
        r.est.reset();
        r.drive(5, 30);
        assertTrue(r.rec.active());
        assertEquals("contadores novos, não herdados", 0.0, r.rec.current().obdFuelL, 0.2);
    }

    // ---- marcha lenta

    @Test
    public void marchaLenta20MinSomaLitrosECustoSemSomarKm() {
        Rig r = new Rig();
        r.idle(1200);
        r.run(5, 0.0, MAF_IDLE, 800.0, false);   // ACC cai: fecha
        r.run(5, 0.0, null, null, false);
        assertFalse(r.rec.active());
        List<MyTrip> l = r.repo.listClosed();
        assertEquals("marcha lenta sem km é viagem guardada (zero km não é zero consumo)", 1, l.size());
        MyTrip t = l.get(0);
        double expectedL = TripEstimator.litersPerHour(MAF_IDLE) * 1200 / 3600.0;
        assertEquals(0.0, t.distKm, 1e-9);
        assertEquals(expectedL, t.fuelL(), expectedL * 0.05);
        assertTrue(t.hasFuel() && t.v4());
        assertNull("km/L indisponível com 0 km", t.avgKmPerL());
        assertNotNull(t.litersPerHour());
        assertEquals(TripEstimator.litersPerHour(MAF_IDLE), t.litersPerHour(), 0.1);
        assertTrue("custo = litros x preço, mesmo com 0 km", t.fuelComplete());
        assertEquals(t.fuelL() * 6.0, t.cost(), 1e-9);
        TripStats.Current c = TripStats.current(t.copy(), 0, NO_LEDGER);
        assertTrue(c.idleOnly);
        assertNull(c.kmPerL);
        assertNull(c.l100);
        assertNotNull(c.liters);
        assertNotNull(c.litersPerHour);
        assertEquals(Double.valueOf(t.cost()), c.costBrl);
    }

    @Test
    public void marchaLentaTemCheckpointECrashRetomaComMotorLigado() {
        Rig r = new Rig();
        r.idle(300);
        assertTrue("checkpoint de marcha lenta existe (a viagem não depende de andar)", r.repo.commits > 0);
        List<MyTrip> open = r.repo.listOpen();
        assertEquals(1, open.size());
        assertTrue(open.get(0).engineOn);
        double lAtCrash = open.get(0).obdFuelL;
        assertTrue(lAtCrash > 0);
        // queda do processo: volta 6 s depois; a RPM só chega 4 s depois (OBD conectando)
        r.wall += 6_000;
        r.mono += 6_000;
        r.restart();
        r.run(4, 0.0, null, null, true);
        assertFalse("à espera da RPM: não fecha nem abre", r.rec.active());
        assertTrue(r.repo.listClosed().isEmpty());
        r.run(1, 0.0, MAF_IDLE, 800.0, true);
        assertTrue("motor ligado agora: retoma a MESMA viagem", r.rec.active());
        assertEquals(1, r.rec.current().resumes);
        assertEquals(open.get(0).id, r.rec.current().id);
        r.idle(30);
        assertTrue(r.rec.current().obdFuelL >= lAtCrash);
        assertEquals(1, r.repo.listOpen().size());
    }

    @Test
    public void quedaComMotorDesligadoOuPrazoVencidoFechaComoQuedaDeEnergia() {
        Rig r = new Rig();
        r.idle(300);
        String id = r.repo.listOpen().get(0).id;
        r.wall += 6_000;
        r.mono += 6_000;
        r.restart();
        r.run(5, 0.0, null, 0.0, true);   // RPM lida = 0: nova ignição, não é a mesma viagem
        assertFalse(r.rec.active());
        MyTrip o = r.repo.get(id);
        assertTrue(o.closed);
        assertEquals(MyTrip.CloseReason.POWER_LOSS, o.reason);
        // prazo vencido sem RPM
        Rig q = new Rig();
        q.idle(300);
        String id2 = q.repo.listOpen().get(0).id;
        q.wall += 6_000;
        q.mono += 6_000;
        q.restart();
        q.run(95, 0.0, null, null, true);
        assertTrue(q.repo.get(id2).closed);
        assertEquals(MyTrip.CloseReason.POWER_LOSS, q.repo.get(id2).reason);
    }

    @Test
    public void motorLigadoEmMarchaLentaContaComoAtividadeNoTimeoutSemAcc() {
        Rig r = new Rig();
        r.rec.setIdleTimeoutMs(30 * 60_000L);
        r.run(5, 0.0, MAF_IDLE, 800.0, null);        // sem ACC conhecida: o motor abre a viagem
        assertTrue(r.rec.active());
        assertTrue(r.rec.current().startedWithoutIgnition);
        r.run(40 * 60, 0.0, MAF_IDLE, 800.0, null);  // 40 min de marcha lenta > timeout de 30 min
        assertTrue("motor ligado = atividade: o consumo parado não é descartado", r.rec.active());
        double lBefore = r.rec.current().fuelL();
        r.run(40 * 60, 0.0, null, 0.0, null);        // motor desligado provado + 40 min
        assertFalse(r.rec.active());
        MyTrip t = r.repo.listClosed().get(0);
        assertEquals(MyTrip.CloseReason.IDLE_TIMEOUT, t.reason);
        assertEquals("litros da marcha lenta preservados", lBefore, t.fuelL(), 0.05);
        assertTrue(t.fuelL() > 0.5);
    }

    // ---- sinais ruins

    @Test
    public void movimentoComBlackoutDeObdNaoInventaLitrosNemCusto() {
        Rig r = new Rig();
        r.idle(5);
        r.run(300, 60.0, null, null, true);   // CAN dá velocidade; OBD mudo (sem vazão, sem RPM)
        r.run(5, 0.0, null, null, false);
        r.run(5, 0.0, null, null, false);
        List<MyTrip> l = r.repo.listClosed();
        assertEquals(1, l.size());
        MyTrip t = l.get(0);
        assertEquals(5.0, t.distKm, 0.1);
        assertFalse(t.hasFuel());
        assertNull(t.cost());
        assertNull(t.costCovered());
        assertNull(t.avgKmPerL());
        TripStats.Current c = TripStats.current(t, -1, NO_LEDGER);
        assertNull(c.liters);
        assertNull(c.costBrl);
        assertEquals(TripStats.Confidence.NONE, c.confidence);
        assertEquals("—", c.sourceLabel);
        assertTrue("sem dado de frescor = vencido", c.stale);
    }

    @Test
    public void saltoDeHoraCivilNaoMudaDuracaoNemConsumo() {
        Rig r = new Rig();
        r.idle(5);
        r.drive(120, 60);
        r.wall += 3_600_000L;   // GPS/NTP acerta a hora em +1 h
        r.drive(120, 60);
        r.wall -= 7_200_000L;   // e depois volta 2 h
        r.drive(120, 60);
        MyTrip t = r.rec.current();
        assertTrue("duração = relógio monotônico", Math.abs(t.durationMs() - 360_000L) < 8_000L);
        assertEquals(6.0, t.distKm, 0.2);
        assertEquals(2, t.civilJumps);
        assertTrue(t.fuelL() > 0);
    }

    @Test
    public void valoresZeroENegativosNaoViramConsumoNemDistancia() {
        TripEstimator e = new TripEstimator();
        e.feed(1000, 0.0, 5.0, false);
        e.feed(2000, -30.0, 5.0, false);      // velocidade negativa: ignorada
        e.feed(3000, Double.NaN, 5.0, false); // NaN: ignorado
        e.feed(4000, 0.0, -2.0, false);       // vazão negativa: sem litros
        e.feed(5000, 0.0, 0.0, false);        // vazão zero: sem litros
        assertEquals(0.0, e.distKm(), 0);
        assertEquals(0.0, e.fuelL(), 0);
        assertNull(TripEstimator.litersPerHour(-1.0));
        assertNull(TripEstimator.litersPerHour(0.0));
        assertNull(TripEstimator.litersPerHour(Double.NaN));
        e.feed(6000, 0.0, 5.0, false);        // marcha lenta válida: litros sem km
        assertTrue(e.fuelL() > 0);
        assertEquals(0.0, e.distKm(), 0);
        e.setEngineRpm(-5.0);
        assertNull(e.engineRpm());
        TripStats.Current c = TripStats.current(null, 0, NO_LEDGER);
        assertFalse(c.available);
        assertNull(c.liters);
        assertNull(c.costBrl);
    }

    // ---- preço

    @Test
    public void precoAusenteDeixaCustoTracoENuncaZero() {
        Rig r = new Rig();
        r.rec.setPrice(null, "");
        r.idle(5);
        r.drive(600, 60);
        TripStats.Current open = TripStats.current(r.rec.current(), 500, NO_LEDGER);
        assertNotNull(open.liters);
        assertNull(open.costBrl);
        assertNull(open.costCoveredBrl);
        assertNull(open.pricePerL);
        assertEquals("", open.priceSrc);
        r.run(5, 0.0, MAF_IDLE, 800.0, false);
        r.run(5, 0.0, null, null, false);
        MyTrip t = r.repo.listClosed().get(0);
        assertTrue(t.hasFuel());
        assertNull(t.cost());
        assertNull(t.pricePerL);
        assertEquals("sem preço", t.priceSrcText());
    }

    @Test
    public void serviceNaoInventaPrecoPadraoParaViagensNovas() {
        MyTripService s = MyTripService.get();
        assertNull(s.tripPrice(null));
        assertEquals("", s.tripPriceSource(null));
        assertEquals(5.79, s.tripPrice(5.79), 0);
        assertEquals("abastecimento", s.tripPriceSource(5.79));
        assertNull("preço absurdo não vale", s.tripPrice(99.0));
        assertEquals("a tela de Configurações segue com a assinatura e o padrão antigo", MyTripService.DEFAULT_PRICE, s.pricePerL(null), 0);
    }

    /** Campo 2026-12-21: preço digitado 6,65 seguia valendo depois de abastecer a 4,7899. */
    @Test
    public void abastecimentoNovoSubstituiPrecoDigitadoAntes() {
        final java.util.Map<String, String> m = new java.util.HashMap<>();
        br.os308.shell.core.KeyValueStore.Writable st = new br.os308.shell.core.KeyValueStore.Writable() {
            @Override public String getString(String k, String d) { return m.containsKey(k) ? m.get(k) : d; }
            @Override public int getInt(String k, int d) { return d; }
            @Override public boolean getBool(String k, boolean d) { return d; }
            @Override public void putString(String k, String v) { m.put(k, v); }
            @Override public void putInt(String k, int v) { }
            @Override public void putBool(String k, boolean v) { }
        };
        MyTripService s = MyTripService.get();
        br.os308.shell.core.KeyValueStore.Writable old = s.swapPrefs(st);
        try {
            s.setUserPrice(6.65);
            s.onFueling(null);
            assertEquals("lançamento sem preço não muda nada", 6.65, s.tripPrice(6.69), 0);
            s.onFueling(4.7899);
            assertEquals(4.7899, s.tripPrice(4.7899), 0);
            assertEquals("abastecimento", s.tripPriceSource(4.7899));
            s.setUserPrice(5.00);
            assertEquals("ajuste manual posterior vence", 5.00, s.tripPrice(4.7899), 0);
        } finally {
            s.swapPrefs(old);
        }
    }

    @Test
    public void trocaDePrecoNoMeioReprecificaSoOQueFoiConsumidoDepois() {
        Rig r = new Rig();
        r.idle(5);
        r.drive(600, 60);
        double l1 = r.rec.current().obdFuelL;
        r.rec.setPrice(7.0, "usuario");
        r.drive(600, 60);
        MyTrip t = r.rec.current();
        double l2 = t.obdFuelL - l1;
        assertEquals(1, t.priceChanges);
        assertEquals("misto", t.priceSrc);
        double expected = l1 * 6.0 + l2 * 7.0;
        assertEquals(expected, t.costCovered(), expected * 0.02);
        assertEquals(expected / t.obdFuelL, t.avgPricePerL(), 0.02);
        assertTrue("o preço novo não reprecifica os litros já consumidos", t.costCovered() < t.obdFuelL * 7.0 - 0.5);
        // preço some no meio: os litros sem preço tornam o custo desconhecido ("—"), não parcial inventado
        r.rec.setPrice(null, "");
        r.drive(120, 60);
        assertNull(r.rec.current().costCovered());
        assertEquals(2, r.rec.current().priceChanges);
    }

    @Test
    public void trocaDeCombustivelNoMeioIntegraCadaTickComSuaMistura() {
        TripEstimator mixed = new TripEstimator(), gas = new TripEstimator(), eth = new TripEstimator();
        gas.setEthanolPct(0.0);
        eth.setEthanolPct(100.0);
        long t = 1000;
        for (int i = 0; i < 600; i++) {
            t += 1000;
            mixed.setEthanolPct(i < 300 ? 0.0 : 100.0);
            mixed.feed(t, 60.0, 18.0, false);
            gas.feed(t, 60.0, 18.0, false);
            eth.feed(t, 60.0, 18.0, false);
        }
        assertEquals("meio a meio", (gas.fuelL() + eth.fuelL()) / 2, mixed.fuelL(), 0.01);   // o 1º tick de cada estimador só ancora o relógio
        assertTrue(mixed.fuelL() > gas.fuelL() && mixed.fuelL() < eth.fuelL());
        assertTrue(eth.fuelL() > gas.fuelL());
    }

    // ---- compatibilidade: nada existente é recalculado

    @Test
    public void viagemV3ComPrecoPadraoELegadoNaoMudamDeFormula() {
        MyTrip v3 = new MyTrip();
        v3.id = "v3";
        v3.startMs = WALL0;
        v3.closed = true;
        v3.calcVersion = MyTrip.CALC_RETENTION;   // 3
        v3.quality = MyTrip.QUALITY_V2;
        v3.distKm = 10;
        v3.movingMs = 600_000;
        v3.obdFuelL = 1.0;
        v3.obdFuelKm = 10;
        v3.fuelKnownMs = 600_000;
        v3.fuelGapMs = 0;
        v3.fuelGapKm = 0;
        v3.pricePerL = 6.0;
        v3.priceSrc = "padrao";
        assertFalse(v3.v4());
        assertEquals(-1.0, v3.pricedL, 0);
        assertTrue(v3.fuelComplete());
        assertEquals(10.0, v3.avgKmPerL(), 1e-9);
        assertEquals(6.0, v3.cost(), 1e-9);
        assertEquals(6.0, v3.avgPricePerL(), 0);
        assertTrue(v3.retentionKnown());
        // v3 SEM km: continua sem combustível (a semântica de marcha lenta é só do CALC 4)
        MyTrip idle3 = v3.copy();
        idle3.distKm = 0;
        idle3.obdFuelKm = 0;
        assertFalse(idle3.hasFuel());
        assertNull(idle3.cost());
        // legado (calc 0, cobertura de tempo desconhecida): nunca completo, custo null
        MyTrip leg = new MyTrip();
        leg.distKm = 10;
        leg.obdFuelL = 1.0;
        leg.obdFuelKm = 10;
        leg.pricePerL = 6.0;
        leg.priceSrc = "padrao";
        assertTrue(leg.legacyFuel());
        assertFalse(leg.fuelComplete());
        assertNull(leg.cost());
        assertEquals(6.0, leg.costCovered(), 1e-9);   // fórmula antiga (litros x preço único), só sem a exigência de cobertura
        // a linha v3 agregada: custo vem da fórmula antiga e o preço assumido é sinalizado
        TripStats.Aggregate a = TripStats.aggregate(Arrays.asList(v3), TripStats.Window.ALL, WALL0 + 86_400_000L, TimeZone.getTimeZone("UTC"), NO_LEDGER);
        assertEquals(6.0, a.costBrl, 1e-9);
        assertEquals(1, a.tripsWithAssumedPrice);
    }

    @Test
    public void viagemV3RestauradaComoOrfaContinuaV3() {
        MemoryTripRepository repo = new MemoryTripRepository();
        MyTrip o = new MyTrip();
        o.id = "o3";
        o.startMs = WALL0 - 300_000;
        o.checkpointMs = WALL0 - 2_000;
        o.calcVersion = MyTrip.CALC_RETENTION;
        o.quality = MyTrip.QUALITY_V2;
        o.fuelGapMs = 0;
        o.fuelGapKm = 0;
        o.lastSpeed = 60;
        o.distKm = 3;
        o.movingMs = 180_000;
        o.obdFuelL = 0.3;
        o.obdFuelKm = 3;
        o.fuelKnownMs = 180_000;
        o.pricePerL = 6.0;
        o.priceSrc = "padrao";
        repo.commit(o, null);
        Rig r = new Rig(repo);
        r.rec.loadOrphans(repo.listOpen());
        r.run(5, 60.0, MAF_CRUISE, 2000.0, true);
        assertTrue(r.rec.active());
        MyTrip t = r.rec.current();
        assertEquals(1, t.resumes);
        assertFalse("retomada de v3 não ganha contabilidade v4", t.v4());
        assertEquals(-1.0, t.pricedL, 0);
    }

    // ---- esquema / migração

    @Test
    public void migracaoAditivaDeVc35AcrescentaSeisColunasSemSubirVersao() {
        assertEquals(1, TripDbSchema.VERSION);
        List<String> atual = new ArrayList<>(Arrays.asList(TripDbSchema.TRIP_COLS_V1));
        for (String[] e : TripDbSchema.EXTRA_COLS) {
            if (!Arrays.asList("engine_ms", "engine_on", "start_basis", "priced_l", "priced_brl", "price_changes").contains(e[0])) atual.add(e[0]);
        }
        assertEquals("26 colunas v1 + 14 aditivas já existentes (schema vc35)", 40, atual.size());
        String[] alter = TripDbSchema.addMissingColumns(atual);
        assertEquals(6, alter.length);
        for (String a : alter) assertTrue(a, a.startsWith("ALTER TABLE trips ADD COLUMN "));
        assertTrue(Arrays.toString(alter).contains("priced_l REAL NOT NULL DEFAULT -1"));
        assertTrue(Arrays.toString(alter).contains("start_basis TEXT NOT NULL DEFAULT ''"));
        assertEquals("idempotente", 0, TripDbSchema.addMissingColumns(Arrays.asList(TripDbSchema.TRIP_COLS)).length);
        // banco v1 original: as 14 do TRIP-01 + as 6 novas
        assertEquals(20, TripDbSchema.addMissingColumns(Arrays.asList(TripDbSchema.TRIP_COLS_V1)).length);
        assertFalse("o DDL v1 não tem coluna nova", TripDbSchema.DDL_TRIPS_V1.contains("priced_l"));
        // leitura só com as colunas que existem (migração falhou): sem as novas
        List<String> rd = Arrays.asList(TripDbSchema.readableCols(atual));
        assertFalse(rd.contains("priced_l"));
    }

    @Test
    public void linhaDaVc35LidaSemColunasNovasViraSemContabilidadeNuncaV4() {
        MyTrip src = new MyTrip();
        src.id = "x";
        src.calcVersion = MyTrip.CALC_RETENTION;
        src.fuelGapMs = 0;
        src.fuelGapKm = 0;
        src.pricePerL = 6.0;
        src.priceSrc = "padrao";
        Map<String, Object> row = TripDbSchema.toRow(src);
        for (String c : new String[] {"engine_ms", "engine_on", "start_basis", "priced_l", "priced_brl", "price_changes"}) row.remove(c);
        MyTrip b = TripDbSchema.fromRow(row);
        assertEquals(-1.0, b.pricedL, 0);
        assertEquals(-1.0, b.pricedBrl, 0);
        assertFalse(b.v4());
        assertEquals("", b.startBasis);
        assertFalse(b.engineOn);
        assertEquals(0, b.priceChanges);
        assertEquals(6.0, b.pricePerL, 0);
        assertEquals("padrao", b.priceSrc);
    }

    @Test
    public void linhaV4IdaEVoltaCompleta() {
        MyTrip t = new MyTrip();
        t.id = "v4";
        t.calcVersion = MyTrip.CALC_VERSION;
        t.engineMs = 123_000;
        t.engineOn = true;
        t.startBasis = MyTrip.START_ENGINE;
        t.pricedL = 1.5;
        t.pricedBrl = 9.0;
        t.priceChanges = 2;
        MyTrip b = TripDbSchema.fromRow(TripDbSchema.toRow(t));
        assertEquals(123_000, b.engineMs);
        assertTrue(b.engineOn);
        assertEquals(MyTrip.START_ENGINE, b.startBasis);
        assertEquals(1.5, b.pricedL, 0);
        assertEquals(9.0, b.pricedBrl, 0);
        assertEquals(2, b.priceChanges);
        assertTrue(b.v4());
        assertEquals(TripDbSchema.TRIP_COLS.length, TripDbSchema.toRow(t).size());
    }

    // ---- locale, calibração

    @Test
    public void ptBrNaoAlteraPersistenciaNemCsv() {
        Locale old = Locale.getDefault();
        try {
            Locale.setDefault(new Locale("pt", "BR"));
            Rig r = new Rig();
            r.idle(5);
            r.drive(300, 60);
            String saved = r.est.save();
            assertTrue(saved, saved.contains("."));
            assertFalse(saved, saved.contains(","));
            TripEstimator e2 = new TripEstimator();
            assertTrue(e2.restore(saved));
            assertEquals(r.est.distKm(), e2.distKm(), 1e-9);
            r.rec.finish(r.wall);
            String csv = TripCsv.build(r.repo.listClosed(), TimeZone.getTimeZone("UTC"));
            assertTrue(csv.contains(";6,00;"));   // preço em decimal pt-BR no CSV
            MapStore s = new MapStore();
            CalibrationLedger.append(s, 5L, 1.0834, 3);
            assertEquals("1.0834", s.getString(CalibrationLedger.KEY, "").split(";")[2]);
        } finally {
            Locale.setDefault(old);
        }
    }

    @Test
    public void coeficienteDeCalibracaoEVersionadoESoVaiParaOFuturo() {
        MapStore s = new MapStore();
        assertEquals(0, CalibrationLedger.version(s));
        assertEquals(1, CalibrationLedger.append(s, 1000L, 1.05, 2));
        assertEquals(2, CalibrationLedger.append(s, 2000L, null, 0));   // volta ao padrão também é uma versão
        assertEquals(2, CalibrationLedger.version(s));
        List<CalibrationLedger.Entry> es = CalibrationLedger.entries(s);
        assertEquals(1.05, es.get(0).factor, 1e-9);
        assertEquals(1.0, es.get(1).factor, 1e-9);
        s.putString(CalibrationLedger.KEY, s.getString(CalibrationLedger.KEY, "") + "\nlixo;;;\n");
        assertEquals("linha corrompida não derruba as demais", 2, CalibrationLedger.entries(s).size());
        for (int i = 0; i < 40; i++) CalibrationLedger.append(s, 3000L + i, 1.0, 1);
        assertEquals(CalibrationLedger.MAX, CalibrationLedger.entries(s).size());
        assertEquals("a versão continua crescendo após o corte", 42, CalibrationLedger.version(s));
        // viagem já gravada guarda o coeficiente com que foi estimada e não muda quando um novo é aplicado
        Rig r = new Rig();
        r.rec.setFuelModel("map_sd", "ve=0.80;fator=1.00;afr=14.7;etanol=30;calib=1");
        r.idle(5);
        r.drive(120, 60);
        r.rec.setFuelModel("map_sd", "ve=0.84;fator=1.05;afr=14.7;etanol=30;calib=2");
        r.drive(120, 60);
        r.rec.finish(r.wall);
        MyTrip t = r.repo.listClosed().get(0);
        assertTrue(t.fuelParams, t.fuelParams.contains("calib=2"));
        assertTrue("o valor anterior segue registrado", t.fuelParams.contains("calib=1"));
    }

    // ---- API da UI

    @Test
    public void confiancaNuncaEAltaSoPorCobertura() {
        MyTrip t = new MyTrip();
        t.id = "c";
        t.closed = true;
        t.calcVersion = MyTrip.CALC_VERSION;
        t.pricedL = 1.0;
        t.pricedBrl = 6.0;
        t.quality = MyTrip.QUALITY_V2;
        t.distKm = 10;
        t.movingMs = 600_000;
        t.obdFuelL = 1.0;
        t.obdFuelKm = 10;
        t.fuelKnownMs = 600_000;
        t.fuelGapMs = 0;
        t.fuelGapKm = 0;
        t.pricePerL = 6.0;
        t.priceSrc = "usuario";
        assertTrue(t.fuelComplete());
        MapStore ms = new MapStore();
        CalibrationLedger.append(ms, 1000L, 1.05, 3);   // versão 1: com 3 trechos cheio-a-cheio
        CalibrationLedger.append(ms, 2000L, null, 0);   // versão 2: volta ao padrão, sem trechos
        List<CalibrationLedger.Entry> ledger = CalibrationLedger.entries(ms);
        assertEquals("cobertura de 100% com estimativa não calibrada", TripStats.Confidence.LOW, TripStats.confidence(t, NO_LEDGER));
        assertEquals("sem calib= (viagem anterior ao coeficiente): não calibrada mesmo existindo calibração", TripStats.Confidence.LOW, TripStats.confidence(t, ledger));
        t.fuelParams = "ve=0.84;fator=1.05;afr=14.7;etanol=30;calib=1";
        assertTrue(TripStats.isCalibrated(t, ledger));
        assertEquals(TripStats.Confidence.MEDIUM, TripStats.confidence(t, ledger));
        t.fuelParams = "ve=0.80;fator=1.00;afr=14.7;etanol=30;calib=2";
        assertFalse("versão 2 = reset sem trechos", TripStats.isCalibrated(t, ledger));
        t.fuelParams = "x;calib=1;y;calib=2";
        assertFalse("coeficiente mudou no meio: todos têm de valer", TripStats.isCalibrated(t, ledger));
        t.fuelParams = "calib=0";
        assertFalse(TripStats.isCalibrated(t, ledger));
        t.fuelParams = "calib=1";
        assertEquals(2 + 1, TripStats.Confidence.values().length);   // NONE, LOW, MEDIUM: não existe nível "alto"
        for (TripStats.Confidence c : TripStats.Confidence.values()) assertFalse(c.name().toUpperCase(Locale.ROOT).contains("HIGH"));
        TripStats.Current cur = TripStats.current(t, 2_000, ledger);
        assertEquals("Estimado", cur.sourceLabel);
        assertTrue(cur.calibrated);
        assertFalse(TripStats.current(t, 2_000, NO_LEDGER).calibrated);
        assertFalse(cur.stale);
        assertEquals(10.0, cur.kmPerL, 1e-9);
        assertEquals(10.0, cur.l100, 1e-9);
        assertTrue(TripStats.current(t, 20_000, ledger).stale);
    }

    @Test
    public void agregadosPorJanelaComFusoMediaMovelECustoPorKm() {
        TimeZone sp = TimeZone.getTimeZone("America/Sao_Paulo");
        java.util.Calendar c = java.util.Calendar.getInstance(sp);
        c.clear();
        c.set(2026, java.util.Calendar.DECEMBER, 10, 12, 0, 0);
        long now = c.getTimeInMillis();
        c.set(2026, java.util.Calendar.DECEMBER, 9, 23, 30, 0);   // ontem 23:30 local = hoje em UTC: o fuso decide o dia
        long ontemTarde = c.getTimeInMillis();
        c.set(2026, java.util.Calendar.DECEMBER, 10, 8, 0, 0);
        long hoje = c.getTimeInMillis();
        c.set(2026, java.util.Calendar.DECEMBER, 1, 9, 0, 0);
        long d9 = c.getTimeInMillis();
        c.set(2026, java.util.Calendar.OCTOBER, 1, 9, 0, 0);
        long velha = c.getTimeInMillis();
        List<MyTrip> l = Arrays.asList(
                trip("a", velha, 20, 2.0, 6.0),     // 10 km/L
                trip("b", d9, 10, 1.0, 6.0),        // 10 km/L
                trip("c", ontemTarde, 30, 2.0, 6.0),// 15 km/L
                trip("d", hoje, 10, 1.0, null),     // 10 km/L sem preço
                trip("e", hoje + 3_600_000L, 0, 0.1, 6.0));  // marcha lenta
        TripStats.Aggregate today = TripStats.aggregate(l, TripStats.Window.TODAY, now, sp, NO_LEDGER);
        assertEquals("ontem 23:30 local NÃO é hoje", 2, today.trips);
        assertEquals(10.0, today.km, 1e-9);
        assertEquals(1, today.idleOnlyTrips);
        assertEquals(1.1, today.liters, 1e-9);
        assertEquals(10.0 / 1.1, today.kmPerL, 1e-9);   // km cobertos / litros TOTAIS desta janela (idle entra nos litros)
        assertEquals(1, today.tripsWithoutCost);
        assertEquals("só a marcha lenta tem custo", 0.6, today.costBrl, 1e-9);
        TripStats.Aggregate d7 = TripStats.aggregate(l, TripStats.Window.DAYS_7, now, sp, NO_LEDGER);
        assertEquals(3, d7.trips);
        TripStats.Aggregate d30 = TripStats.aggregate(l, TripStats.Window.DAYS_30, now, sp, NO_LEDGER);
        assertEquals(4, d30.trips);
        assertEquals(50.0 / 30, d30.kmPerDay, 1e-9);
        TripStats.Aggregate all = TripStats.aggregate(l, TripStats.Window.ALL, now, sp, NO_LEDGER);
        assertEquals(5, all.trips);
        assertEquals(70.0, all.km, 1e-9);
        assertEquals(TripStats.Confidence.LOW, all.confidence);
        assertEquals(5, all.perTrip.size());
        assertEquals("cronológico", "a", all.perTrip.get(0).id);
        assertEquals(10.0, all.perTrip.get(0).kmPerL, 1e-9);
        // média móvel 7 d na viagem "c" (ontem): "b" (1/12) saiu da janela de 7 d? 9/12 - 1/12 = 8 d > 7: só "c"
        assertEquals(15.0, all.perTrip.get(2).ma7KmPerL, 1e-9);
        // 30 d: b + c = 40 km / 3 L
        assertEquals(40.0 / 3.0, all.perTrip.get(2).ma30KmPerL, 1e-9);
        assertNotNull(all.perTrip.get(0).costBrl);
        assertEquals(12.0 / 20.0, all.perTrip.get(0).costPerKm, 1e-9);
        assertNull("viagem sem preço: R$ nulo, não zero", all.perTrip.get(3).costBrl);
        assertTrue(all.kmPerDaySeries.size() >= 4);
        assertFalse(all.weekly.isEmpty());
        assertFalse(all.monthly.isEmpty());
        assertEquals("outubro e dezembro", 2, all.monthly.size());
        assertEquals(0, TripStats.aggregate(new ArrayList<MyTrip>(), TripStats.Window.ALL, now, sp, NO_LEDGER).trips);
        assertNull(TripStats.aggregate(new ArrayList<MyTrip>(), TripStats.Window.TODAY, now, sp, NO_LEDGER).kmPerL);
        assertNull(TripStats.aggregate(new ArrayList<MyTrip>(), TripStats.Window.TODAY, now, sp, NO_LEDGER).costBrl);
    }

    @Test
    public void calibracaoAplicadaDepoisNaoPromoveViagensAntigasNoAgregado() {
        MyTrip antiga = trip("antiga", WALL0, 10, 1.0, 6.0);   // sem calib= (anterior ao coeficiente versionado)
        MyTrip nova = trip("nova", WALL0 + 3_600_000L, 10, 1.0, 6.0);
        nova.fuelParams = "ve=0.84;fator=1.05;afr=14.7;etanol=30;calib=1";
        MapStore ms = new MapStore();
        CalibrationLedger.append(ms, WALL0 + 7_200_000L, 1.05, 4);
        List<CalibrationLedger.Entry> ledger = CalibrationLedger.entries(ms);
        TripStats.Aggregate a = TripStats.aggregate(Arrays.asList(antiga, nova), TripStats.Window.ALL, WALL0 + 86_400_000L, TimeZone.getTimeZone("UTC"), ledger);
        assertEquals(TripStats.Confidence.LOW, a.perTrip.get(0).confidence);
        assertEquals(TripStats.Confidence.MEDIUM, a.perTrip.get(1).confidence);
        assertEquals("o conjunto só é MEDIUM se TODAS as viagens forem", TripStats.Confidence.LOW, a.confidence);
        assertEquals(TripStats.Confidence.MEDIUM, TripStats.aggregate(Arrays.asList(nova), TripStats.Window.ALL, WALL0 + 86_400_000L, TimeZone.getTimeZone("UTC"), ledger).confidence);
    }

    @Test
    public void quedaEmMarchaLentaECarroAndaAntesDaRpmRetomaESoma() {
        Rig r = new Rig();
        r.idle(300);
        MyTrip open = r.repo.listOpen().get(0);
        r.wall += 6_000;
        r.mono += 6_000;
        r.restart();
        r.run(5, 40.0, null, null, true);   // OBD ainda mudo, mas a velocidade CAN já mostra 40 km/h
        assertTrue("andando: é a mesma viagem, sem esperar a RPM", r.rec.active());
        assertEquals(open.id, r.rec.current().id);
        assertEquals(1, r.rec.current().resumes);
        r.run(60, 40.0, MAF_CRUISE, 2000.0, true);
        assertTrue("os km depois da retomada são contados", r.rec.current().distKm > open.distKm + 0.5);
        assertEquals(1, r.repo.listOpen().size());
        assertTrue(r.repo.listClosed().isEmpty());
    }

    private static MyTrip trip(String id, long start, double km, double liters, Double price) {
        MyTrip t = new MyTrip();
        t.id = id;
        t.startMs = start;
        t.endMs = start + 1_800_000L;
        t.closed = true;
        t.calcVersion = MyTrip.CALC_VERSION;
        t.quality = MyTrip.QUALITY_V2;
        t.distKm = km;
        t.movingMs = km > 0 ? 1_200_000L : 0;
        t.stoppedMs = 600_000L;
        t.obdFuelL = liters;
        t.obdFuelKm = km;
        t.fuelKnownMs = 1_800_000L;
        t.fuelGapMs = 0;
        t.fuelGapKm = 0;
        t.pricedL = price == null ? 0 : liters;
        t.pricedBrl = price == null ? 0 : liters * price;
        t.pricePerL = price;
        t.priceSrc = price == null ? "" : "usuario";
        return t;
    }

    @Test
    public void simuladoNuncaEntraNosAgregadosNemNaBase() {
        MyTrip sim = trip("s", WALL0, 50, 3, 6.0);
        sim.simulated = true;
        TripStats.Aggregate a = TripStats.aggregate(Arrays.asList(sim), TripStats.Window.ALL, WALL0 + 1000, TimeZone.getTimeZone("UTC"), NO_LEDGER);
        assertEquals(0, a.trips);
        Rig r = new Rig();
        r.idle(5);
        r.drive(100, 60);
        long commits = r.repo.commits;
        for (int i = 0; i < 100; i++) {
            r.mono += 1000;
            r.wall += 1000;
            r.rec.feed(r.wall, r.mono, 60.0, true, true, 99, 9, 99, 99_000, 0, null, TripHistory.SRC_CAN);   // dado simulado
        }
        assertEquals("simulado não grava", commits, r.repo.commits);
        assertEquals(1, r.repo.listOpen().size());
        assertTrue("distância simulada não entra", r.rec.current().distKm < 5);
    }

    @Test
    public void arredondamentoSoNaUi() {
        Rig r = new Rig();
        r.idle(5);
        r.drive(333, 61.7);
        TripStats.Current c = TripStats.current(r.rec.current(), 500, NO_LEDGER);
        assertNotEquals("a API devolve o valor cru, sem casas fixas", Math.rint(c.km * 100) / 100, c.km, 0);
        assertNotEquals(Math.rint(c.liters * 100) / 100, c.liters, 0);
    }
}
