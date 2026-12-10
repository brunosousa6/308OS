package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

import org.junit.Test;

/**
 * C06 (2026-12-10): relógios das viagens. Hora civil (hora do carro/GPS/NTP, ~1,7969e12 ms em 2026) só carimba início/fim; o
 * MONOTÔNICO (minutos desde o boot) integra, mede durações e dispara timeouts. Dois relógios falsos independentes: um salto do
 * civil (+1 h/-1 h) nunca fecha viagem, nem fabrica/apaga tempo; reboot reinicia o monotônico em 0 com o civil continuando.
 * Banco: só {@link MemoryTripRepository} (memória; nenhum SQLite real aqui).
 */
public class TripClockC06Test {
    static final long CIVIL0 = 1_796_900_000_000L;   // 2026-12-10 ~09:33 UTC
    static final long MONO0 = 20 * 60_000L;          // 20 min desde o boot
    static final long HOUR = 3_600_000L;
    static final double MAF = 12.0;

    /** Relógios falsos: tick avança os dois; jump só o civil; reboot zera o monotônico (civil continua). */
    static final class Clk {
        long civil = CIVIL0, mono = MONO0;
        void tick(long ms) { civil += ms; mono += ms; }
        void jump(long ms) { civil += ms; }
        void reboot(long offMs) { civil += offMs; mono = 0; }
    }

    // ---------------------------------------------------------------- TripRecorder (histórico)

    static final class TR {
        final Clk c;
        final TripRecorder r = new TripRecorder();
        final List<TripHistory.Entry> out = new ArrayList<>();
        TR(Clk c) { this.c = c; r.setSink(out::add); }
        void run(int seconds, Double kmh, Boolean acc) {
            for (int i = 0; i < seconds; i++) {
                c.tick(1000);
                r.feed(c.civil, c.mono, kmh, kmh == null ? null : MAF, 30.0, false, false, TripHistory.SRC_CAN, acc);
            }
        }
    }

    /** Roteiro de controle e com salto: 2 min rodando, [salto], 2 min rodando, 11 min parado (fecha por tempo parado). */
    private static TripHistory.Entry trScenario(long jump) {
        TR t = new TR(new Clk());
        t.run(120, 60.0, null);
        t.c.jump(jump);
        t.run(120, 60.0, null);
        assertTrue("o salto do relógio civil não pode fechar a viagem em andamento", t.r.active());
        assertTrue(t.out.isEmpty());
        t.run(11 * 60, 0.0, null);
        assertFalse(t.r.active());
        assertEquals(1, t.out.size());
        return t.out.get(0);
    }

    @Test public void trSaltoDeUmaHoraParaFrenteDirigindoNaoFechaNemDistorce() {
        TripHistory.Entry ctl = trScenario(0), e = trScenario(HOUR);
        assertEquals(ctl.km, e.km, 1e-9);
        assertEquals("duração sai do monotônico", ctl.endMs - ctl.startMs, e.endMs - e.startMs);
        assertEquals(ctl.activeMs, e.activeMs);
    }

    @Test public void trSaltoDeUmaHoraParaTrasDirigindoNaoFechaNemDistorce() {
        TripHistory.Entry ctl = trScenario(0), e = trScenario(-HOUR);
        assertEquals(ctl.km, e.km, 1e-9);
        assertEquals(ctl.endMs - ctl.startMs, e.endMs - e.startMs);
        assertEquals(ctl.activeMs, e.activeMs);
    }

    @Test public void trSaltoDuranteAEsperaNaoAdiantaNemAtrasaOFimPorTempoParado() {
        for (long jump : new long[] {HOUR, -HOUR}) {
            TR t = new TR(new Clk());
            t.run(120, 60.0, null);
            t.run(5 * 60, 0.0, null);
            t.c.jump(jump);
            t.run(4 * 60, 0.0, null);   // 9 min parado (< 10) com salto no meio
            assertTrue("salto " + jump, t.r.active());
            t.run(2 * 60, 0.0, null);   // 11 min
            assertFalse("salto " + jump, t.r.active());
            assertEquals(1, t.out.size());
        }
    }

    @Test public void trAccRealDesligadaComCarroParadoFechaSemDependerDoCivil() {
        for (long jump : new long[] {0, HOUR, -HOUR}) {
            TR t = new TR(new Clk());
            t.run(2, 0.0, true);
            t.run(120, 60.0, true);
            t.c.jump(jump);
            t.run(1, 0.0, true);
            t.run(1, 0.0, false);       // ACC 1 -> 0 com o carro parado
            assertFalse("salto " + jump, t.r.active());
            assertEquals(1, t.out.size());
            TripHistory.Entry e = t.out.get(0);
            assertEquals(2.0, e.km, 0.1);
            assertTrue(e.endMs > e.startMs);
            assertTrue("duração ~2 min, não ~1 h: " + (e.endMs - e.startMs), e.endMs - e.startMs < 4 * 60_000L);
        }
    }

    @Test public void trSemAccMovimentoInicia_ePerdaDeDadoParadoNaoEncerraNemFabricaMovimento() {
        TR t = new TR(new Clk());
        t.run(60, 3.0, null);
        assertFalse("abaixo de 5 km/h não inicia", t.r.active());
        t.run(120, 60.0, null);
        assertTrue(t.r.active());
        t.run(60, 0.0, null);
        double km = t.r.openKm();
        t.run(5 * 60, null, null);       // perda de CAN/OBD parado (velocidade null) por 5 min
        assertTrue("5 min sem dado < 10 min: não encerra", t.r.active());
        assertEquals("nada de movimento fabricado", km, t.r.openKm(), 1e-9);
        t.run(60, 0.0, null);
        assertTrue(t.r.active());
        assertEquals(km, t.r.openKm(), 1e-9);
    }

    @Test public void trRebootComViagemAbertaRetomaDentroDaJanelaSemDuplicar() {
        Clk c = new Clk();
        TR a = new TR(c);
        a.run(120, 60.0, null);
        String saved = a.r.save();
        assertNotNull(saved);
        double kmBefore = a.r.openKm();
        long start = a.r.startMs();
        c.reboot(40_000);                     // 40 s de queda; monotônico recomeça em 0
        TR b = new TR(c);
        assertTrue(b.r.restore(saved));
        b.run(60, 60.0, null);
        assertTrue("retoma: sem viagem fechada", b.r.active());
        assertTrue(b.out.isEmpty());
        assertEquals(start, b.r.startMs());
        assertTrue(b.r.openKm() > kmBefore);
        b.run(11 * 60, 0.0, null);            // agora para: fecha por tempo parado
        assertEquals("exatamente uma viagem, nada duplicado", 1, b.out.size());
        TripHistory.Entry e = b.out.get(0);
        assertEquals(start, e.startMs);
        assertTrue(e.endMs > e.startMs);
        assertTrue("fim no último movimento, não na espera", e.endMs <= c.civil - 10 * 60_000L);
    }

    @Test public void trRebootRetomadoMantemOTempoParadoJaDecorridoNoTimeout() {
        Clk c = new Clk();
        TR a = new TR(c);
        a.run(120, 60.0, null);
        String saved = a.r.save();
        c.reboot(9 * 60_000L);                // 9 min desligado (< 10 min): retoma, mas os 9 min já contam como parado
        TR b = new TR(c);
        assertTrue(b.r.restore(saved));
        b.run(1, 0.0, null);
        assertTrue(b.r.active());
        b.run(2 * 60, 0.0, null);             // +2 min parado: passou de 10 min desde o último movimento
        assertFalse(b.r.active());
        assertEquals(1, b.out.size());
    }

    @Test public void trRebootAposJanelaFechaNoUltimoMovimentoENovaViagemNaoSobrepoe() {
        Clk c = new Clk();
        TR a = new TR(c);
        a.run(120, 60.0, null);
        String saved = a.r.save();
        long lastMovingCivil = c.civil;
        c.reboot(20 * 60_000L);               // 20 min desligado: acima do limite de 10 min
        TR b = new TR(c);
        assertTrue(b.r.restore(saved));
        b.run(1, 60.0, null);                 // primeiro dado real: fecha a antiga e (movimento) abre outra
        assertEquals(1, b.out.size());
        assertEquals(lastMovingCivil, b.out.get(0).endMs);
        assertTrue("a nova abre depois do fim da antiga", b.r.active() && b.r.startMs() >= b.out.get(0).endMs);
    }

    @Test public void trRebootComCivilParaTrasFechaESemTravar() {
        Clk c = new Clk();
        TR a = new TR(c);
        a.run(120, 60.0, null);
        String saved = a.r.save();
        c.reboot(-HOUR);                      // sem RTC: civil voltou
        TR b = new TR(c);
        assertTrue(b.r.restore(saved));
        b.run(1, 0.0, null);
        assertFalse(b.r.active());
        assertEquals(1, b.out.size());
        assertTrue(b.out.get(0).endMs >= b.out.get(0).startMs);
    }

    // ---------------------------------------------------------------- MyTripRecorder (Minha viagem / foto 10/12)

    static final class MT {
        final Clk c;
        final MemoryTripRepository repo;
        final MyTripRecorder rec;
        final TripEstimator est = new TripEstimator();
        MT(Clk c) { this(c, new MemoryTripRepository()); }
        MT(Clk c, MemoryTripRepository repo) {
            this.c = c;
            this.repo = repo;
            rec = new MyTripRecorder(repo);
            rec.setPrice(6.0);
        }
        void run(int seconds, Double kmh, Boolean acc) {
            for (int i = 0; i < seconds; i++) {
                c.tick(1000);
                est.feed(c.mono, kmh, kmh == null ? null : MAF, false);
                rec.feed(c.civil, c.mono, kmh, false, acc, est.distKm(), est.fuelL(), est.baseKm(), est.fuelKnownMs(), est.fuelZeroMs(),
                        null, TripHistory.SRC_CAN);
            }
        }
    }

    @Test public void myAccReal1para0ParadoFechaAposConfirmacao() {
        MT m = new MT(new Clk());
        m.run(5, 0.0, true);
        m.run(120, 60.0, true);
        m.run(1, 0.0, false);
        m.run(1, 0.0, false);
        assertTrue("dentro da confirmação (3 s)", m.rec.active());
        long offAt = m.c.civil - 1000;
        m.run(5, 0.0, false);
        assertFalse(m.rec.active());
        MyTrip t = m.repo.listClosed().get(0);
        assertEquals(MyTrip.CloseReason.IGNITION, t.reason);
        assertEquals(MyTrip.Confidence.HIGH, t.endConfidence());
        assertEquals("fim = primeiro tick com ACC falsa (civil)", offAt, t.endMs);
    }

    @Test public void mySemAccIniciaComConfiancaBaixaEFechaPorTempoParado() {
        MT m = new MT(new Clk());
        m.rec.setIdleTimeoutMs(30 * 60_000L);
        m.run(180, 50.0, null);
        long lastMovingCivil = m.c.civil;
        assertTrue(m.rec.active());
        assertTrue("sem ignição confiável", m.rec.current().startedWithoutIgnition);
        m.run(29 * 60, 0.0, null);
        assertTrue("29 min parado com ACC ausente ainda não fecha", m.rec.active());
        m.run(2 * 60, 0.0, null);
        assertFalse(m.rec.active());
        MyTrip t = m.repo.listClosed().get(0);
        assertEquals(MyTrip.CloseReason.IDLE_TIMEOUT, t.reason);
        assertEquals(MyTrip.Confidence.LOW, t.endConfidence());
        assertEquals("fim = último movimento (civil)", lastMovingCivil, t.endMs);
    }

    @Test public void myTrintaMinParadoSemAccComSaltoNoMeioNaoAdiantaNemAtrasa() {
        for (long jump : new long[] {HOUR, -HOUR}) {
            MT m = new MT(new Clk());
            m.rec.setIdleTimeoutMs(30 * 60_000L);
            m.run(180, 50.0, null);
            m.run(10 * 60, 0.0, null);
            m.c.jump(jump);
            m.run(15 * 60, 0.0, null);        // 25 min parado no total
            assertTrue("salto " + jump + ": 25 min < 30 min não fecha", m.rec.active());
            m.run(6 * 60, 0.0, null);         // 31 min
            assertFalse("salto " + jump + ": 31 min fecha", m.rec.active());
            MyTrip t = m.repo.listClosed().get(0);
            assertEquals(MyTrip.CloseReason.IDLE_TIMEOUT, t.reason);
            assertTrue("início<fim e duração ~3 min, não ~1 h: " + (t.endMs - t.startMs),
                    t.endMs > t.startMs && t.endMs - t.startMs < 6 * 60_000L);
        }
    }

    @Test public void myPerdaDeCanObdParadoNaoEncerraNemFabricaMovimento() {
        MT m = new MT(new Clk());
        m.run(180, 50.0, null);
        m.run(120, 0.0, null);
        MyTrip before = m.rec.current();
        double km = before.distKm;
        long moving = before.movingMs;
        m.run(10 * 60, null, null);           // CAN/OBD perdido parado no sinal, ACC ausente
        assertTrue("perda de OBD não encerra", m.rec.active());
        MyTrip mid = m.rec.current();
        assertEquals("nenhuma distância fabricada", km, mid.distKm, 1e-9);
        assertEquals("nenhum movimento fabricado", moving, mid.movingMs);
        m.run(60, 0.0, null);
        assertTrue(m.rec.active());
        assertEquals(km, m.rec.current().distKm, 1e-9);
    }

    /** Controle e com salto: ACC real, 5 min rodando, [salto], 5 min rodando, ACC cai parado. */
    private static MyTrip myScenario(long jump) {
        MT m = new MT(new Clk());
        m.run(3, 0.0, true);
        m.run(300, 60.0, true);
        m.c.jump(jump);
        m.run(300, 60.0, true);
        assertTrue("o salto do civil não fecha a viagem", m.rec.active());
        m.run(8, 0.0, false);
        assertFalse(m.rec.active());
        List<MyTrip> l = m.repo.listClosed();
        assertEquals(1, l.size());
        return l.get(0);
    }

    @Test public void mySaltoDeUmaHoraParaFrenteNaoDistorceDuracaoNemDistancia() {
        MyTrip ctl = myScenario(0), t = myScenario(HOUR);
        assertEquals(ctl.distKm, t.distKm, 1e-9);
        assertEquals(ctl.durationMs(), t.durationMs());
        assertEquals("fim-início sai do monotônico", ctl.endMs - ctl.startMs, t.endMs - t.startMs);
        assertEquals(1, t.civilJumps);
    }

    @Test public void mySaltoDeUmaHoraParaTrasNaoDistorceDuracaoNemDistancia() {
        MyTrip ctl = myScenario(0), t = myScenario(-HOUR);
        assertEquals(ctl.distKm, t.distKm, 1e-9);
        assertEquals(ctl.durationMs(), t.durationMs());
        assertEquals(ctl.endMs - ctl.startMs, t.endMs - t.startMs);
        assertEquals(1, t.civilJumps);
    }

    @Test public void myRebootRodandoRetomaAMesmaViagemComMonotonicoZeradoSemDuplicar() {
        MemoryTripRepository repo = new MemoryTripRepository();
        Clk c = new Clk();
        MT a = new MT(c, repo);
        a.run(300, 60.0, true);
        MyTrip before = repo.listOpen().get(0);
        c.reboot(40_000);
        MT b = new MT(c, repo);
        b.rec.loadOrphans(repo.listOpen());
        b.run(60, 60.0, true);
        assertTrue(b.rec.active());
        assertEquals(before.id, b.rec.current().id);
        assertEquals(1, b.rec.current().resumes);
        b.run(8, 0.0, false);
        assertFalse(b.rec.active());
        assertEquals("uma única viagem, sem duplicata", 1, repo.listClosed().size());
        assertTrue(repo.listOpen().isEmpty());
        MyTrip t = repo.listClosed().get(0);
        assertEquals(before.id, t.id);
        assertEquals(before.startMs, t.startMs);
        assertTrue(t.endMs > before.checkpointMs);
        assertTrue(t.distKm > before.distKm);
    }

    @Test public void myRebootComCarroParadoFechaAOrfaEAProximaNaoSobrepoe() {
        MemoryTripRepository repo = new MemoryTripRepository();
        Clk c = new Clk();
        MT a = new MT(c, repo);
        a.run(300, 50.0, true);
        a.run(60, 0.0, true);                 // estacionou: último checkpoint parado
        long cp = repo.listOpen().get(0).checkpointMs;
        c.reboot(3 * HOUR);
        MT b = new MT(c, repo);
        b.rec.loadOrphans(repo.listOpen());
        b.run(5, 0.0, true);
        b.run(120, 60.0, true);
        List<MyTrip> closed = repo.listClosed();
        assertEquals(1, closed.size());
        assertEquals(MyTrip.CloseReason.POWER_LOSS, closed.get(0).reason);
        assertEquals(cp, closed.get(0).endMs);
        assertTrue(b.rec.active());
        assertNotEquals(closed.get(0).id, b.rec.current().id);
        assertTrue("a nova começa depois do fim da órfã", b.rec.current().startMs >= closed.get(0).endMs);
    }

    @Test public void myRebootComCivilParaTrasNaoRetomaNemDuplicaOrfa() {
        MemoryTripRepository repo = new MemoryTripRepository();
        Clk c = new Clk();
        MT a = new MT(c, repo);
        a.run(300, 60.0, true);
        c.reboot(-HOUR);                      // sem RTC: civil anterior ao último checkpoint
        MT b = new MT(c, repo);
        b.rec.loadOrphans(repo.listOpen());
        b.run(30, 60.0, true);
        List<MyTrip> closed = repo.listClosed();
        assertEquals("a órfã fecha uma vez", 1, closed.size());
        assertEquals(MyTrip.CloseReason.POWER_LOSS, closed.get(0).reason);
        assertTrue(closed.get(0).endMs >= closed.get(0).startMs);
        assertNotEquals(closed.get(0).id, b.rec.current().id);
    }

    // ---------------------------------------------------------------- salto do civil NA MESMA viagem em que depois há reboot

    @Test public void trSaltoNoMeioEDepoisRebootNaoSobrepoeNemDuplica() {
        for (long jump : new long[] {HOUR, -HOUR}) {
            Clk c = new Clk();
            TR a = new TR(c);
            a.run(120, 60.0, null);
            c.jump(jump);
            a.run(120, 60.0, null);
            String saved = a.r.save();
            assertNotNull("salto " + jump, saved);
            c.reboot(40_000);
            TR b = new TR(c);
            assertTrue("salto " + jump + ": o texto salvo é aceito (lm >= início)", b.r.restore(saved));
            b.run(60, 60.0, null);
            b.run(11 * 60, 0.0, null);
            assertEquals("salto " + jump, 1, b.out.size());
            TripHistory.Entry e = b.out.get(0);
            assertTrue(e.endMs > e.startMs);
            assertTrue("duração ~7 min (4 min + queda + 1 min), não ~1 h: " + (e.endMs - e.startMs), e.endMs - e.startMs < 10 * 60_000L);
        }
    }

    @Test public void trSaltoNoMeioEDepoisRebootLongoFechaAAntigaEANovaNaoSobrepoe() {
        for (long jump : new long[] {HOUR, -HOUR}) {
            Clk c = new Clk();
            TR a = new TR(c);
            a.run(120, 60.0, null);
            c.jump(jump);
            a.run(120, 60.0, null);
            String saved = a.r.save();
            c.reboot(30 * 60_000L);
            TR b = new TR(c);
            assertTrue(b.r.restore(saved));
            b.run(30, 60.0, null);
            assertEquals("salto " + jump, 1, b.out.size());
            TripHistory.Entry old = b.out.get(0);
            assertTrue(old.endMs >= old.startMs);
            assertTrue("salto " + jump + ": nova começa depois do fim da antiga", b.r.active() && b.r.startMs() >= old.endMs);
        }
    }

    @Test public void mySaltoNoMeioEDepoisRebootRapidoRetomaOuSeparaSemSobrepor() {
        for (long jump : new long[] {HOUR, -HOUR}) {
            MemoryTripRepository repo = new MemoryTripRepository();
            Clk c = new Clk();
            MT a = new MT(c, repo);
            a.run(300, 60.0, true);
            c.jump(jump);
            a.run(300, 60.0, true);
            String id = repo.listOpen().get(0).id;
            c.reboot(40_000);
            MT b = new MT(c, repo);
            b.rec.loadOrphans(repo.listOpen());
            b.run(60, 60.0, true);
            b.run(8, 0.0, false);
            assertFalse(b.rec.active());
            assertTrue(repo.listOpen().isEmpty());
            List<MyTrip> all = repo.listClosed();
            java.util.Set<String> ids = new java.util.HashSet<>();
            for (MyTrip t : all) {
                assertTrue("salto " + jump + ": id único " + t.id, ids.add(t.id));
                assertTrue("salto " + jump, t.endMs >= t.startMs);
            }
            assertTrue(ids.contains(id));
            assertEquals("salto " + jump + ": retoma a mesma viagem (queda de 40 s, rodando)", 1, all.size());
            assertTrue("duração ~11 min, não ~1 h: " + all.get(0).durationMs(), all.get(0).durationMs() < 15 * 60_000L);
        }
    }

    @Test public void mySaltoNoMeioEDepoisRebootDeCarroParadoNaoSobrepoe() {
        for (long jump : new long[] {HOUR, -HOUR}) {
            MemoryTripRepository repo = new MemoryTripRepository();
            Clk c = new Clk();
            MT a = new MT(c, repo);
            a.run(300, 60.0, true);
            c.jump(jump);
            a.run(300, 60.0, true);
            a.run(60, 0.0, true);             // estaciona
            c.reboot(2 * 60_000L);
            MT b = new MT(c, repo);
            b.rec.loadOrphans(repo.listOpen());
            b.run(5, 0.0, true);
            b.run(120, 60.0, true);
            List<MyTrip> closed = repo.listClosed();
            assertEquals("salto " + jump, 1, closed.size());
            MyTrip old = closed.get(0);
            assertEquals(MyTrip.CloseReason.POWER_LOSS, old.reason);
            assertTrue(old.endMs >= old.startMs);
            assertTrue("salto " + jump + ": nova depois do fim da antiga: " + b.rec.current().startMs + " vs " + old.endMs,
                    b.rec.current().startMs >= old.endMs);
            assertNotEquals(old.id, b.rec.current().id);
        }
    }

    // ---------------------------------------------------------------- resumo diário com registro legado

    @Test public void resumoDiarioNaoTrataLegadoDeCoberturaDesconhecidaComoCompleto() {
        MyTrip legacy = new MyTrip();
        legacy.id = "legado";
        legacy.startMs = CIVIL0;
        legacy.endMs = CIVIL0 + HOUR;
        legacy.closed = true;
        legacy.reason = MyTrip.CloseReason.IGNITION;
        legacy.distKm = 10;
        legacy.movingMs = 2_400_000L;
        legacy.stoppedMs = 900_000L;
        legacy.obdFuelKm = 10;                // até 100% da distância "coberta" no registro antigo...
        legacy.obdFuelL = 1.0;
        legacy.calcVersion = 0;               // ...mas sem contabilidade de tempo: cobertura desconhecida
        legacy.fuelGapMs = -1;
        assertTrue(legacy.legacyFuel());
        assertFalse("legado nunca é completo", legacy.fuelComplete());
        assertEquals("tempo sem cobertura conhecida: -1, não 0", -1L, legacy.effectiveFuelGapMs());
        List<MyTrip> l = new ArrayList<>();
        l.add(legacy);
        List<TripSummaries.Bucket> day = TripSummaries.group(l, TripSummaries.Period.DAY, TimeZone.getTimeZone("UTC"));
        assertEquals(1, day.size());
        assertTrue(day.get(0).anyLegacy);
        assertTrue("dia com legado fica parcial, nunca 'completo'", day.get(0).partial);
    }

    // ---------------------------------------------------------------- BoardModel passa o monotônico ao gravador

    private static VehicleSnapshot can(long at, float kmh) {
        VehicleSnapshot s = new VehicleSnapshot();
        s.source = "nwd_can";
        s.timestampMs = at;
        s.speedKmh = kmh;
        return s;
    }

    private static BoardModel boardScenario(long jump, boolean idleAfter) {
        BoardModel m = new BoardModel();
        Clk c = new Clk();
        for (int i = 0; i < 120; i++) { c.tick(1000); m.update(c.civil, c.mono, can(c.civil, 60f)); }
        c.jump(jump);
        for (int i = 0; i < 120; i++) { c.tick(1000); m.update(c.civil, c.mono, can(c.civil, 60f)); }
        assertTrue("salto do civil não fecha a viagem gravada", m.recorder().active());
        return m;
    }

    @Test public void boardModelSaltoDoCivilNaoFechaNemDistorceViagemGravada() {
        BoardModel ctl = boardScenario(0, false);
        for (long jump : new long[] {HOUR, -HOUR}) {
            BoardModel m = boardScenario(jump, false);
            assertEquals(ctl.recorder().openKm(), m.recorder().openKm(), 1e-9);
            assertEquals(ctl.localTrip().distKm(), m.localTrip().distKm(), 1e-9);
        }
    }
}
