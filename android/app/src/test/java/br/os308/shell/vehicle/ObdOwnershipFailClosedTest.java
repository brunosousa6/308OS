package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * O-08 FAIL-CLOSED (decisão 2026-12-09): falha do mecanismo ou processo legado BLOQUEIA OBD e viagem; recupera sozinho com recuo
 * limitado (2, 4, 8, 16, 30 s). Kernel e relógios falsos; o LocalServerSocket real e o ActivityManager reais são NÃO_TESTADO_AVD /
 * NÃO_TESTADO_CARRO (o legado, em particular, só se reproduz com um 2º processo de versão antiga).
 */
public class ObdOwnershipFailClosedTest {
    static final class Clock implements MonoClock {
        long now = 1_000;
        @Override public long nowMs() { return now; }
    }

    /** Backend que falha as primeiras {@code failFirst} tentativas (e registra o instante de cada tentativa). */
    static final class Flaky implements ObdOwnership.Backend {
        final Clock clock;
        int failFirst, calls;
        final List<Long> at = new ArrayList<>();
        final Set<String> names = new HashSet<>();

        Flaky(Clock c, int failFirst) { clock = c; this.failFirst = failFirst; }

        @Override public ObdOwnership.Handle tryBind() throws IOException {
            calls++;
            at.add(clock.now);
            if (calls <= failFirst) throw new IOException("Permission denied (selinux)");
            if (!names.add("n")) return null;
            return () -> names.remove("n");
        }
    }

    private final Clock clock = new Clock();

    @After public void limpa() { ObdOwnership.setSharedForTest(null); }

    private ObdOwnership own(ObdOwnership.Backend b) { return new ObdOwnership(b, clock, ObdOwnership.RETRY_MS); }

    @Test public void excecaoDeQualquerTipoBloqueia() {
        assertFalse(own(() -> { throw new IllegalStateException("boom"); }).mayRun());
        assertFalse(own(() -> { throw new SecurityException("negado"); }).mayRun());
        assertFalse(own(() -> { throw new IOException("Permission denied"); }).mayRun());
    }

    @Test public void diagnosticoTemEstadoCausaTentativasEUltimaFalha() {
        Flaky f = new Flaky(clock, 99);
        ObdOwnership o = own(f);
        o.setWallClockForTest(() -> 1_700_000_000_000L);
        assertFalse(o.diagnostics().tried);
        assertFalse(o.mayRun());
        ObdOwnership.Diag d = o.diagnostics();
        assertEquals(ObdOwnership.State.UNAVAILABLE, d.state);
        assertTrue(d.blocked);
        assertEquals(1, d.attempts);
        assertEquals(1, d.failures);
        assertEquals(1_700_000_000_000L, d.lastFailureWallMs);
        assertTrue(d.cause.contains("Permission denied"));
        String t = d.text();
        assertTrue(t, t.contains("BLOQUEADA"));
        assertTrue(t, t.contains("Permission denied"));
        assertTrue(t, t.contains("Tentativas 1"));
        assertTrue(t, t.contains("próxima tentativa em 2 s"));
    }

    @Test public void recuoDobraELimitaEm30s() {
        Flaky f = new Flaky(clock, 1_000_000);
        ObdOwnership o = own(f);
        for (int i = 0; i < 2 * 60 * 10; i++) {   // 10 min de ticks de 100 ms
            o.mayRun();
            clock.now += 100;
        }
        List<Long> gaps = new ArrayList<>();
        for (int i = 1; i < f.at.size(); i++) gaps.add(f.at.get(i) - f.at.get(i - 1));
        assertEquals(Arrays.asList(2000L, 4000L, 8000L, 16000L, 30000L), gaps.subList(0, 5));
        for (long g : gaps) assertTrue("teto 30 s: " + g, g <= 30_100);
        for (long g : gaps.subList(4, gaps.size())) assertTrue("estabiliza no teto: " + g, g >= 30_000 && g <= 30_100);
        assertEquals(2000L, ObdOwnership.backoffMs(2000, 1));
        assertEquals(30_000L, ObdOwnership.backoffMs(2000, 99));
    }

    @Test public void razaoEstavelEntreTentativas() {
        Flaky f = new Flaky(clock, 1_000_000);
        ObdOwnership o = own(f);
        o.mayRun();
        String r0 = o.reason();
        for (int i = 0; i < 100; i++) {
            clock.now += 1000;
            o.mayRun();
        }
        assertEquals("sem contador no texto: o provedor só republica quando muda", r0, o.reason());
    }

    @Test public void recuperaAposFalhaTransitoriaEZeraORecuo() {
        Flaky f = new Flaky(clock, 3);
        ObdOwnership o = own(f);
        assertFalse(o.mayRun());                     // falha 1 (t=1000)
        clock.now += 1999;
        assertFalse("ainda dentro do recuo", o.mayRun());
        assertEquals(1, f.calls);
        clock.now += 1;
        assertFalse(o.mayRun());                     // falha 2
        clock.now += 4000;
        assertFalse(o.mayRun());                     // falha 3
        clock.now += 8000;
        assertTrue("4ª tentativa funciona: vira dono", o.mayRun());
        ObdOwnership.Diag d = o.diagnostics();
        assertEquals(ObdOwnership.State.OWNER, d.state);
        assertEquals("recuo zerado", 0, d.failures);
        assertEquals("histórico preservado", 3, d.totalFailures);
        assertFalse(d.blocked);
        assertEquals("dono do OBD", o.reason());
    }

    @Test public void outraInstanciaSegueComRetryFixoDe2s() {
        final Set<String> names = new HashSet<>();
        final List<Long> at = new ArrayList<>();
        ObdOwnership.Backend k = () -> {
            at.add(clock.now);
            if (!names.add("n")) return null;
            return () -> names.remove("n");
        };
        ObdOwnership a = own(k), b = own(k);
        assertTrue(a.mayRun());
        for (int i = 0; i < 400; i++) {
            b.mayRun();
            clock.now += 100;
        }
        List<Long> gaps = new ArrayList<>();
        for (int i = 2; i < at.size(); i++) gaps.add(at.get(i) - at.get(i - 1));
        for (long g : gaps) assertTrue("EADDRINUSE não usa o recuo longo: " + g, g <= 2100);
    }

    @Test public void resumeZeraORecuo() {
        Flaky f = new Flaky(clock, 4);
        ObdOwnership o = own(f);
        o.mayRun();
        clock.now += 2000;
        o.mayRun();
        assertEquals(2, o.diagnostics().failures);
        o.suspend();
        o.resume();                                  // CANCEL: tenta já (falha 3 só conta de novo a partir de 0)
        assertEquals(1, o.diagnostics().failures);
        clock.now += 2000;
        assertFalse(o.mayRun());                     // falha 2 (4ª chamada ao backend)
        clock.now += 4000;
        assertTrue(o.mayRun());
    }

    // ------------------------------------------------------------------ processo legado

    @Test public void legadoDetectadoBloqueiaMasMantemATrava() {
        Flaky f = new Flaky(clock, 0);
        ObdOwnership o = own(f);
        o.setLegacyDetector(() -> "pid 4242");
        assertFalse("legado visto => bloqueado", o.mayRun());
        assertEquals(ObdOwnership.State.LEGACY_PROCESS, o.state());
        assertTrue(o.reason(), o.reason().contains("processo legado pid 4242"));
        ObdOwnership.Diag d = o.diagnostics();
        assertTrue(d.blocked);
        assertTrue(d.text(), d.text().contains("processo legado"));
        assertTrue(d.text(), d.text().contains("pid 4242"));
        // a trava segue conosco: outra instância (outro flavor) NÃO disputa o adaptador com o órfão
        ObdOwnership outro = own(f);
        assertEquals(ObdOwnership.State.OTHER_INSTANCE, outro.state());
    }

    @Test public void legadoSomeERecupera() {
        Flaky f = new Flaky(clock, 0);
        ObdOwnership o = own(f);
        final String[] orfao = {"pid 4242"};
        o.setLegacyDetector(() -> orfao[0]);
        assertFalse(o.mayRun());
        orfao[0] = null;                             // o órfão morreu
        assertFalse("dentro do recuo ainda bloqueado", o.mayRun());
        clock.now += 2000;
        assertTrue("recuperou como dono", o.mayRun());
        assertEquals(0, o.diagnostics().failures);
    }

    @Test public void detecaoQueFalhaOuSemContextoNaoBloqueiaEFicaNaoVerificada() {
        ObdOwnership o = own(new Flaky(clock, 0));
        o.setLegacyDetector(() -> { throw new IllegalStateException("getRunningAppProcesses=null"); });
        assertTrue("a detecção é best-effort; a trava vale", o.mayRun());
        assertTrue(o.diagnostics().legacyCheck, o.diagnostics().legacyCheck.contains("não verificado"));
        ObdOwnership semCtx = own(new Flaky(clock, 0));
        assertTrue(semCtx.mayRun());
        assertTrue(semCtx.diagnostics().text(), semCtx.diagnostics().text().contains("não verificado (sem contexto)"));
    }

    @Test public void logicaPuraDoDetectorDeProcessoLegado() {
        List<LegacyProcessDetector.Proc> l = new ArrayList<>();
        l.add(new LegacyProcessDetector.Proc(100, "br.os308.shell"));
        l.add(new LegacyProcessDetector.Proc(101, "br.os308.shell:aa"));
        assertNull("o :aa tem outro nome", LegacyProcessDetector.find(l, 100, "br.os308.shell"));
        l.add(new LegacyProcessDetector.Proc(777, "br.os308.shell"));
        assertEquals("pid 777", LegacyProcessDetector.find(l, 100, "br.os308.shell"));
        assertNull("o próprio pid nunca conta", LegacyProcessDetector.find(Arrays.asList(new LegacyProcessDetector.Proc(5, "x")), 5, "x"));
        assertEquals("sem entrada própria usa o nome do pacote", "pid 777", LegacyProcessDetector.find(
                Arrays.asList(new LegacyProcessDetector.Proc(777, "br.os308.shell")), 100, "br.os308.shell"));
        assertNull("eval e launcher têm nomes diferentes", LegacyProcessDetector.find(
                Arrays.asList(new LegacyProcessDetector.Proc(9, "br.os308.shell.eval")), 100, "br.os308.shell"));
        assertNull(LegacyProcessDetector.find(null, 1, "x"));
    }

    // ------------------------------------------------------------------ consumidores

    @Test public void repositorioDeViagemRecusaEscritaComMecanismoIndisponivel() {
        MemoryTripRepository mem = new MemoryTripRepository();
        ObdOwnership o = own(new Flaky(clock, 99));
        OwnerGuardedTripRepository g = new OwnerGuardedTripRepository(mem, o);
        MyTrip t = new MyTrip();
        t.id = "x";
        assertFalse(g.commit(t, null));
        assertEquals(0, mem.commits);
        assertEquals(o.reason(), g.writeError());
        assertTrue(g.writeError().contains("indisponível"));
    }

    @Test public void gravadorRetomaComoDonoDepoisDaRecuperacao() throws Exception {
        MemoryTripRepository mem = new MemoryTripRepository();
        Flaky f = new Flaky(clock, 1);   // a 1ª tentativa (no install) falha; depois do recuo a seguinte funciona
        ObdOwnership o = own(f);
        MyTripService svc = MyTripService.get();
        try {
            svc.setOwnership(o);
            svc.install(mem);
            MyTripRecorder before = svc.recorder();
            TripEstimator est = new TripEstimator();
            RaiseTrip raise = RaiseTrip.compute(null, new RaiseTrip.Cfg(false, RaiseTrip.Unit.UNKNOWN), 0);
            long wall = 1_700_000_000_000L, mono = 10_000;
            for (int i = 0; i < 100; i++) {
                wall += 1000;
                mono += 1000;
                est.feed(mono, 60.0, 12.0, false);
                svc.onTick(wall, mono, 60.0, false, Boolean.TRUE, est, raise, TripHistory.SRC_CAN, null, null, null);
            }
            assertEquals("bloqueado (fail-closed): nenhum write", 0, mem.commits);
            clock.now += 10_000;                      // recuo vencido: a próxima tentativa funciona
            wall += 1000;
            mono += 1000;
            svc.onTick(wall, mono, 60.0, false, Boolean.TRUE, est, raise, TripHistory.SRC_CAN, null, null, null);
            long limite = System.currentTimeMillis() + 5000;
            while (svc.reloadingForTest() && System.currentTimeMillis() < limite) Thread.yield();
            assertTrue("gravador remontado ao virar dono", svc.recorder() != before);
            for (int i = 0; i < 400; i++) {
                wall += 1000;
                mono += 1000;
                est.feed(mono, 60.0, 12.0, false);
                svc.onTick(wall, mono, 60.0, false, Boolean.TRUE, est, raise, TripHistory.SRC_CAN, null, null, null);
            }
            assertTrue("como dono grava", mem.commits > 0);
        } finally {
            svc.setOwnership(null);
        }
    }

    @Test public void outrosServicosNaoDependemDoEstadoDaTrava() {
        // Raise/NWD: o store de quadros recebe e responde com a trava BLOQUEADA (só OBD e viagem a consultam)
        ObdOwnership o = own(new Flaky(clock, 99));
        assertFalse(o.mayRun());
        NwdTripStore st = new NwdTripStore(clock);
        long sid = st.beginSession();
        NwdTripFrame g = NwdTripFrame.parse("FD093400620032003D0E");
        assertTrue(st.put(g, clock.now, clock.now, 1_700_000_000_000L, sid, false));
        assertEquals(1, st.count());
        assertEquals(NwdTripFrame.TRIP_A, st.latest(NwdTripFrame.TRIP_A).frame.type);
        // e a varredura de fontes: nenhum código de NWD CAN/rádio/AA/mapa/UI de cockpit referencia ObdOwnership
        // (ver OwnershipConsumersTest.soOsConsumidoresPrevistosReferenciamATrava)
    }
}
