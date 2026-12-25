package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import java.util.List;

import org.junit.Test;

/**
 * "Minha viagem": início/fim pela ignição, parada no trânsito, OBD perdido, queda de energia com retomada, simulado,
 * checkpoints e Raise (Trip A/B) integrado. Relógio sintético (ms) e acumuladores do {@link TripEstimator} reais.
 */
public class MyTripRecorderTest {
    static final long T0 = 1_700_000_000_000L;
    static final double MAF = 12.0;   // g/s -> ~4 L/h

    /** Bancada: recorder + estimador (o mesmo que o BoardModel alimenta) + relógio. */
    static final class Rig {
        final MemoryTripRepository repo;
        MyTripRecorder rec;
        final TripEstimator est = new TripEstimator();
        long now = T0;
        RaiseTrip raise;

        Rig() { this(new MemoryTripRepository()); }

        Rig(MemoryTripRepository repo) {
            this.repo = repo;
            rec = new MyTripRecorder(repo);
            rec.setPrice(6.0);
        }

        /** Avança {@code seconds} s em passos de 1 s com a velocidade, a vazão (null = OBD perdido) e a ACC dadas. */
        void run(int seconds, Double speed, Double maf, Boolean acc) {
            for (int i = 0; i < seconds; i++) {
                now += 1000;
                est.feed(now, speed, maf, false);
                rec.feed(now, speed, false, acc, est.distKm(), est.fuelL(), est.baseKm(), raise, TripHistory.SRC_CAN);
            }
        }

        void drive(int seconds, double kmh, Boolean acc) { run(seconds, kmh, MAF, acc); }
    }

    @Test
    public void ignicaoLigadaIniciaEDesligadaFechaComMotivoEConfianca() {
        Rig r = new Rig();
        r.run(5, 0.0, MAF, true);                 // ignição ligada, parado: viagem armada, ainda sem gravar
        assertTrue(r.rec.active());
        assertEquals(0, r.repo.commits);
        r.drive(120, 60, true);                   // 2 km
        r.run(2, 0.0, MAF, false);                // ACC cai: ainda dentro da confirmação
        assertTrue(r.rec.active());
        long offAt = r.now - 1000;                // primeiro tick com ACC falsa
        r.run(5, 0.0, MAF, false);
        assertFalse(r.rec.active());
        List<MyTrip> l = r.repo.listClosed();
        assertEquals(1, l.size());
        MyTrip t = l.get(0);
        assertEquals(MyTrip.CloseReason.IGNITION, t.reason);
        assertEquals(MyTrip.Confidence.HIGH, t.endConfidence());
        assertEquals(offAt, t.endMs);
        assertEquals(2.0, t.distKm, 0.05);
        assertTrue(t.ignitionSeen);
        assertNotNull(t.id);
        assertEquals(6.0, t.pricePerL, 0);
    }

    @Test
    public void pararNoTransitoNaoEncerraComIgnicaoLigada() {
        Rig r = new Rig();
        r.drive(120, 40, true);
        r.run(40 * 60, 0.0, MAF, true);           // 40 min parado com a ignição ligada (engarrafamento / semáforo longo)
        assertTrue("trânsito não encerra", r.rec.active());
        r.drive(60, 40, true);
        r.run(5, 0.0, MAF, false);
        r.run(5, 0.0, MAF, false);
        assertFalse(r.rec.active());
        MyTrip t = r.repo.listClosed().get(0);
        assertEquals(1, r.repo.listClosed().size());
        assertTrue("tempo parado contabilizado", t.stoppedMs >= 39 * 60_000L);
        assertTrue(t.movingMs >= 170_000);
    }

    @Test
    public void obdPerdidoNaoEncerraEViraTempoSemDado() {
        Rig r = new Rig();
        r.drive(120, 50, true);
        r.run(15 * 60, null, null, true);         // OBD/CAN mudos por 15 min, ignição ainda ligada
        assertTrue(r.rec.active());
        MyTrip cur = r.rec.current();
        assertTrue("sem dado separado de parado", cur.gapMs >= 14 * 60_000L);
        assertTrue(cur.stoppedMs < 5_000);
        r.drive(120, 50, true);
        assertTrue(r.rec.active());
        assertEquals(0, r.repo.listClosed().size());
    }

    @Test
    public void semIgnicaoUsaTimeoutLongoComConfiancaBaixa() {
        Rig r = new Rig();
        r.rec.setIdleTimeoutMs(30 * 60_000L);
        r.drive(180, 50, null);                   // ACC desconhecida: começa pelo movimento
        long lastMoving = r.now;
        assertTrue(r.rec.active());
        r.run(29 * 60, 0.0, MAF, null);
        assertTrue("29 min ainda não encerra", r.rec.active());
        r.run(2 * 60, 0.0, MAF, null);
        assertFalse(r.rec.active());
        MyTrip t = r.repo.listClosed().get(0);
        assertEquals(MyTrip.CloseReason.IDLE_TIMEOUT, t.reason);
        assertEquals(MyTrip.Confidence.LOW, t.endConfidence());
        assertEquals("fim = último movimento", lastMoving, t.endMs);
        assertTrue("a espera não infla a viagem", t.stoppedMs < 2_000);
    }

    @Test
    public void acaoAcPerdidaNoMeioCaiParaTimeout() {
        Rig r = new Rig();
        r.drive(120, 50, true);                   // ignição confiável
        r.run(40 * 60, 0.0, MAF, null);           // ACC some (null) e o carro fica parado 40 min
        assertFalse(r.rec.active());
        assertEquals(MyTrip.CloseReason.IDLE_TIMEOUT, r.repo.listClosed().get(0).reason);
    }

    @Test
    public void quedaDeEnergiaFechaOrfaNoUltimoCheckpointNoProximoInicio() {
        MemoryTripRepository repo = new MemoryTripRepository();
        Rig r = new Rig(repo);
        r.drive(300, 50, true);                   // 4,2 km, checkpoints a cada 15 s
        r.run(60, 0.0, MAF, true);                // estaciona (parado) e a central apaga sem ACC falsa
        long lastCp = repo.listOpen().get(0).checkpointMs;
        assertTrue(repo.listOpen().size() == 1 && repo.listClosed().isEmpty());
        assertTrue(lastCp <= r.now && r.now - lastCp <= MyTripRecorder.CHECKPOINT_MS + 1000);

        // nova execução, 3 h depois
        Rig r2 = new Rig(repo);
        r2.now = r.now + 3 * 3600_000L;
        r2.rec.loadOrphans(repo.listOpen());
        r2.run(2, 0.0, MAF, true);
        List<MyTrip> closed = repo.listClosed();
        assertEquals(1, closed.size());
        assertEquals(MyTrip.CloseReason.POWER_LOSS, closed.get(0).reason);
        assertEquals(lastCp, closed.get(0).endMs);
        assertEquals(4.1, closed.get(0).distKm, 0.3);
        assertTrue(r2.rec.active());
        assertNotEquals(closed.get(0).id, r2.rec.current().id);
    }

    @Test
    public void fechamentoQueNaoGravouEReenviado() {
        final boolean[] disco = {true};
        MemoryTripRepository mem = new MemoryTripRepository();
        TripRepository repo = (TripRepository) java.lang.reflect.Proxy.newProxyInstance(TripRepository.class.getClassLoader(),
                new Class<?>[] {TripRepository.class}, (px, m, a) -> {
                    if (m.getName().equals("commitAsync") && !disco[0]) { ((TripRepository.Done) a[2]).done(false); return null; }
                    return m.invoke(mem, a);
                });
        Rig r = new Rig(mem);
        r.rec = new MyTripRecorder(repo);
        r.drive(300, 60, true);
        disco[0] = false;
        r.run(10, 0.0, MAF, false);
        assertFalse(r.rec.active());
        assertTrue(mem.listClosed().isEmpty());
        disco[0] = true;
        r.run(20, 0.0, MAF, false);
        assertEquals(1, mem.listClosed().size());
        assertEquals(5.0, mem.listClosed().get(0).distKm, 0.1);
    }

    @Test
    public void retomadaComLeituraRuimNaoReusaNumeroDeTrecho() {
        MyTrip o = new MyTrip();
        o.distKm = 7.4;
        java.util.ArrayList<TripSegment> l = new java.util.ArrayList<>();
        assertEquals(0, MyTripRecorder.nextSegment(l, false, o));
        assertTrue(MyTripRecorder.nextSegment(l, true, o) > 7);
        l.add(new TripSegment(11, T0, 1, 0.1, 1));
        assertEquals(12, MyTripRecorder.nextSegment(l, false, o));   // segue o último número, não a quantidade
    }

    @Test
    public void rebootCurtoRodandoRetomaAMesmaViagem() {
        MemoryTripRepository repo = new MemoryTripRepository();
        Rig r = new Rig(repo);
        r.drive(300, 60, true);
        MyTrip before = repo.listOpen().get(0);
        String id = before.id;
        Rig r2 = new Rig(repo);
        r2.now = r.now + 40_000;                  // 40 s de queda, voltou rodando
        r2.rec.loadOrphans(repo.listOpen());
        r2.drive(60, 60, true);
        assertTrue(r2.rec.active());
        MyTrip cur = r2.rec.current();
        assertEquals(id, cur.id);
        assertEquals(1, cur.resumes);
        assertTrue("a queda vira tempo sem dado", cur.gapMs >= 30_000);
        assertTrue("a distância continua somando", cur.distKm > before.distKm);
        assertTrue(repo.listClosed().isEmpty());
    }

    @Test
    public void reiniciarParadoOuComAccFalsaNaoRetoma() {
        MyTrip o = new MyTrip();
        o.checkpointMs = T0;
        o.lastSpeed = 0;
        assertFalse(MyTripRecorder.canResume(o, T0 + 20_000, true));
        o.lastSpeed = 60;
        assertTrue(MyTripRecorder.canResume(o, T0 + 20_000, null));
        assertFalse("ACC falsa", MyTripRecorder.canResume(o, T0 + 20_000, false));
        assertFalse("demorou demais", MyTripRecorder.canResume(o, T0 + 10 * 60_000L, true));
        assertFalse("relógio voltou", MyTripRecorder.canResume(o, T0 - 1000, true));
    }

    /** Campo 2026-12-07 08:09: atualização do app (PREPARE_UPDATE) no trânsito parado dividiu a viagem. Reinício PLANEJADO retoma. */
    @Test
    public void reinicioPlanejadoRetomaMesmoParado() {
        MyTrip o = new MyTrip();
        o.checkpointMs = T0;
        o.lastSpeed = 0;
        assertTrue(MyTripRecorder.canResume(o, T0 + 60_000, true, true));
        assertTrue(MyTripRecorder.canResume(o, T0 + 60_000, null, true));
        assertFalse("ACC falsa", MyTripRecorder.canResume(o, T0 + 60_000, false, true));
        assertFalse("sem reinício planejado continua não retomando", MyTripRecorder.canResume(o, T0 + 60_000, true, false));
        assertFalse("planejado mas muito depois", MyTripRecorder.canResume(o, T0 + MyTripRecorder.PLANNED_RESUME_MS + 1, true, true));
    }

    @Test
    public void marcaDeReinicioPlanejadoSoNesteBootERecente() {
        assertTrue(MyTripService.isPlannedRestart(1_000_000, 1_060_000));
        assertFalse("sem marca", MyTripService.isPlannedRestart(0, 1_060_000));
        assertFalse("reboot: relógio do boot recomeçou", MyTripService.isPlannedRestart(1_000_000, 50_000));
        assertFalse("velha", MyTripService.isPlannedRestart(1_000_000, 1_000_000 + MyTripRecorder.PLANNED_RESUME_MS + 1));
    }

    @Test
    public void reinicioPlanejadoRetomaNoGravador() {
        MemoryTripRepository repo = new MemoryTripRepository();
        Rig r = new Rig(repo);
        r.drive(100, 50, true);
        r.run(5, 0.0, MAF, true);                                  // parou no trânsito
        String id = repo.listOpen().get(0).id;
        Rig r2 = new Rig(repo);                                    // processo novo (atualização)
        r2.now = r.now + 60_000;
        r2.rec.setPlannedRestart(true);
        r2.rec.loadOrphans(repo.listOpen());
        r2.run(3, 0.0, MAF, true);
        assertTrue(r2.rec.active());
        assertEquals("mesma viagem", id, r2.rec.current().id);
        assertTrue(repo.listClosed().isEmpty());
    }

    @Test
    public void simuladoNaoGravaNemTocaViagemReal() {
        Rig r = new Rig();
        for (int i = 0; i < 300; i++) {
            r.now += 1000;
            r.rec.feed(r.now, 80.0, true, true, 100 + i, 5, 100 + i, null, "can");
        }
        assertFalse(r.rec.active());
        assertEquals(0, r.repo.commits);
        // viagem real aberta, depois dado simulado no meio: a real não é tocada
        r.drive(120, 50, true);
        double km = r.rec.current().distKm;
        for (int i = 0; i < 30; i++) {
            r.now += 1000;
            r.rec.feed(r.now, 90.0, true, true, 1, 1, 1, null, "can");
        }
        assertTrue(r.rec.active());
        assertEquals(km, r.rec.current().distKm, 1e-9);
        assertTrue(r.repo.listClosed().isEmpty());
        for (MyTrip t : r.repo.listOpen()) assertFalse(t.simulated);
    }

    @Test
    public void checkpointsSoDepoisDeSerViagemEEmIntervaloCurto() {
        Rig r = new Rig();
        r.run(60, 0.0, MAF, true);                // parado: nada gravado
        assertEquals(0, r.repo.commits);
        r.drive(120, 90, true);                   // 3 km em 2 min; 200 m a 90 km/h = 8 s
        assertTrue("checkpoint por 200 m ou 15 s", r.repo.commits >= 8);
        assertTrue("sem gravar a cada tick", r.repo.commits <= 25);
    }

    @Test
    public void checkpointForcadoAoPararMostraParadoParaAQuedaDeEnergia() {
        MemoryTripRepository repo = new MemoryTripRepository();
        Rig r = new Rig(repo);
        r.drive(100, 50, true);
        r.run(3, 0.0, MAF, true);                 // parou há 3 s (o próximo checkpoint periódico só viria em ~15 s)
        MyTrip cp = repo.listOpen().get(0);
        assertEquals("o último checkpoint já diz parado", 0.0, cp.lastSpeed, 1e-9);
        assertFalse("parado no checkpoint: uma reinicialização não retoma", MyTripRecorder.canResume(cp, cp.checkpointMs + 30_000, true));
    }

    @Test
    public void precoEOrigemDoPrecoVaoParaAViagem() {
        Rig r = new Rig();
        r.rec.setPrice(5.5, "padrao");
        r.drive(150, 60, true);
        r.run(10, 0.0, MAF, false);
        MyTrip t = r.repo.listClosed().get(0);
        assertEquals(5.5, t.pricePerL, 0);
        assertEquals("padrao", t.priceSrc);
    }

    @Test
    public void accFalsaComVelocidadeDesconhecidaNaoEncerraEm3s() {
        Rig r = new Rig();
        r.drive(120, 50, true);
        r.run(30, null, null, false);             // OBD/CAN mudos e ACC falsa (glitch)
        assertTrue("sem velocidade conhecida, 3 s de ACC falsa não bastam", r.rec.active());
        r.run(40, null, null, false);             // passou de 60 s
        assertFalse(r.rec.active());
        assertEquals(MyTrip.CloseReason.IGNITION, r.repo.listClosed().get(0).reason);
        Rig q = new Rig();
        q.drive(120, 50, true);
        q.run(10, null, null, false);
        q.drive(30, 50, true);                    // ACC volta e há movimento: continua
        assertTrue(q.rec.active());
    }

    @Test
    public void escritaQueFalhaNaoPerdeTrechosEsoMarcaGravadaComConfirmacao() {
        MemoryTripRepository repo = new MemoryTripRepository();
        Rig r = new Rig(repo);
        repo.failWrites = true;
        r.drive(200, 60, true);                   // ~3,3 km, checkpoints falhando
        assertEquals(0, repo.commits);
        assertTrue(repo.listOpen().isEmpty());
        int segs = r.rec.currentSegments().size();
        assertTrue(segs >= 3);
        repo.failWrites = false;
        r.drive(40, 60, true);                    // o próximo checkpoint entrega TUDO o que ficou pendente
        String id = repo.listOpen().get(0).id;
        assertEquals("nenhum trecho perdido pela falha", r.rec.currentSegments().size(), repo.segments(id).size());
        assertTrue(repo.segments(id).size() >= segs);
        int idx = 0;
        for (TripSegment s : repo.segments(id)) assertEquals("sem buraco nem duplicata", idx++, s.idx);
    }

    @Test
    public void viagemCurtaEDescartada() {
        Rig r = new Rig();
        r.drive(20, 20, true);                    // ~110 m
        r.run(5, 0.0, MAF, false);
        r.run(5, 0.0, MAF, false);
        assertFalse(r.rec.active());
        assertTrue(r.repo.listClosed().isEmpty());
        assertTrue(r.repo.listOpen().isEmpty());
        assertNull(r.rec.lastClosed());
    }

    @Test
    public void lacunaGrandeDeRelogioFechaNoUltimoTick() {
        Rig r = new Rig();
        r.drive(300, 60, true);
        long last = r.now;
        r.now += 3600_000L;                       // o relógio saltou 1 h (NTP/RTC ausente)
        r.est.feed(r.now, 60.0, MAF, false);
        r.rec.feed(r.now, 60.0, false, true, r.est.distKm(), r.est.fuelL(), r.est.baseKm(), null, "can");
        assertEquals(MyTrip.CloseReason.CLOCK_GAP, r.repo.listClosed().get(0).reason);
        assertEquals(last, r.repo.listClosed().get(0).endMs);
    }

    @Test
    public void relogioQueVoltaNaoQuebra() {
        Rig r = new Rig();
        r.drive(120, 60, true);
        r.now -= 500_000;
        r.drive(60, 60, true);
        assertTrue(r.rec.active());
        assertTrue(r.rec.current().distKm > 1.5);
    }

    @Test
    public void trechosDe1KmComConsumoPorTrecho() {
        Rig r = new Rig();
        r.drive(330, 60, true);                   // 5,5 km
        List<TripSegment> segs = r.rec.currentSegments();
        assertEquals(5, segs.size());
        for (TripSegment s : segs) {
            assertEquals(1.0, s.km, 0.1);
            assertNotNull(s.kmPerL());
            assertFalse(s.partial());
        }
        r.run(120, 60.0, null, true);             // 2 km sem vazão de ar
        List<TripSegment> more = r.rec.currentSegments();
        assertTrue(more.get(more.size() - 1).noData());
    }

    @Test
    public void consumoPonderadoPorDistanciaCobertaNaoMediaDeInstantaneos() {
        Rig r = new Rig();
        r.drive(300, 60, true);                   // 5 km com vazão
        r.run(300, 60.0, null, true);             // 5 km SEM vazão (cobertura 50%)
        r.run(10, 0.0, MAF, false);
        MyTrip t = r.repo.listClosed().get(0);
        assertEquals(10.0, t.distKm, 0.3);
        assertEquals(5.0, t.fuelKm(), 0.3);
        double expected = t.fuelKm() / t.fuelL();
        assertEquals(expected, t.avgKmPerL(), 1e-9);
        assertNotEquals("não é distância total / litros parciais", t.distKm / t.fuelL(), t.avgKmPerL(), 1.0);
        assertTrue(t.incomplete());
        assertNull("custo de litros parciais não existe", t.cost());
        assertEquals(0.5, t.coverageEstimated(), 0.05);
        assertEquals(0.0, t.coverageMeasured(), 0);
    }

    // ---- Raise (Trip A/B) integrado

    static NwdTripFrame fd(int type, int rawL100x10, int kmh, int km) {
        int[] p = {rawL100x10 >> 8, rawL100x10 & 255, kmh >> 8, kmh & 255, km >> 8, km & 255};
        int len = p.length + 3;
        StringBuilder sb = new StringBuilder("FD").append(String.format("%02X", len)).append(String.format("%02X", type));
        int sum = len + type;
        for (int v : p) { sb.append(String.format("%02X", v)); sum += v; }
        NwdTripFrame f = NwdTripFrame.parse(sb.append(String.format("%02X", sum & 255)).toString());
        assertNotNull(f);
        return f;
    }

    /** 1 h a 60 km/h com a Trip A do painel em 100 km e 8,0 L/100 km: um quadro no início, um a cada 10 min e um no fim. */
    private static MyTrip driveWithRaise(MemoryTripRepository repo, int resetAtStep) {
        Rig r = new Rig(repo);
        NwdTripStore store = new NwdTripStore(new br.os308.shell.FakeMono(T0));
        RaiseTrip.Cfg cfg = new RaiseTrip.Cfg(false, RaiseTrip.Unit.UNKNOWN);
        int panelKm = 100;
        r.run(3, 0.0, MAF, true);
        for (int sec = 0; sec <= 3600; sec++) {
            if (sec % 600 == 0) {
                int step = sec / 600;
                if (step == resetAtStep) panelKm = 0;   // o motorista zerou a Trip A no painel
                else if (step > 0) panelKm += 10;
                store.put(fd(NwdTripFrame.TRIP_A, panelKm == 0 ? 0 : 80, 40, panelKm), r.now, false);
            }
            r.now += 1000;
            r.est.feed(r.now, 60.0, MAF, false);
            r.raise = RaiseTrip.compute(store, cfg, r.now);
            r.rec.feed(r.now, 60.0, false, true, r.est.distKm(), r.est.fuelL(), r.est.baseKm(), r.raise, TripHistory.SRC_CAN);
        }
        r.run(10, 0.0, MAF, false);
        return repo.listClosed().get(0);
    }

    @Test
    public void raiseSubstituiEstimativaQuandoADiferencaServe() {
        MyTrip t = driveWithRaise(new MemoryTripRepository(), -1);
        assertEquals("A", t.raiseTrip);
        assertEquals(60.0, t.raiseKm, 0.01);
        assertEquals("litros = (160 - 100) km x 8,0 L/100", 4.8, t.raiseL, 0.01);
        assertTrue(t.coverageMeasured() > 0.9);
        assertEquals("km/L = km cobertos / litros (8,0 L/100 = 12,5 km/L)", 12.5, t.avgKmPerL(), 0.2);
        assertTrue(t.fuelSourceText().contains("Raise"));
    }

    @Test
    public void resetDaTripNoMeioCaiParaOBDNoTrechoAfetado() {
        MyTrip t = driveWithRaise(new MemoryTripRepository(), 3);   // zerada aos 30 min
        // janelas: 100->120 km (antes do reset) e 10->30 km (depois); o intervalo do reset (20 min) é do OBD
        assertEquals(40.0, t.raiseKm, 1.5);
        assertEquals(0.67, t.coverageMeasured(), 0.05);
        assertEquals("o trecho do reset vem do OBD", 0.33, t.coverageEstimated(), 0.05);
        assertEquals(1.0, t.coverageTotal(), 0.02);
        assertNotNull(t.avgKmPerL());
    }
}
