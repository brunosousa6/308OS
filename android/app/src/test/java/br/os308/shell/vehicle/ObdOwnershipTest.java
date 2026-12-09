package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

/**
 * O-08: dono único do OBD/viagem entre processos. O "kernel" é falso (registro de nomes): dois {@link ObdOwnership} sobre o mesmo
 * registro = dois processos. O {@code LocalServerSocket} abstrato real é NÃO_TESTADO_AVD / NÃO_TESTADO_CARRO (SELinux enforcing, API 25).
 */
public class ObdOwnershipTest {

    /** Namespace abstrato do kernel: bind duplicado recusa; fechar (ou morrer) libera. */
    static final class Kernel {
        final Set<String> names = new HashSet<>();

        ObdOwnership.Backend backend(final String name) {
            return () -> {
                if (!names.add(name)) return null;
                return new ObdOwnership.Handle() {
                    boolean closed;
                    @Override public void close() {
                        if (closed) return;
                        closed = true;
                        names.remove(name);
                    }
                };
            };
        }

        /** Morte do processo: o kernel libera o nome sem nenhum close() do dono. */
        void processDied(String name) { names.remove(name); }
    }

    static final class Clock implements MonoClock {
        long now = 1_000;
        @Override public long nowMs() { return now; }
    }

    private final Kernel kernel = new Kernel();
    private final Clock clock = new Clock();

    private ObdOwnership proc() { return new ObdOwnership(kernel.backend(ObdOwnership.SOCKET_NAME), clock, ObdOwnership.RETRY_MS); }

    @After public void limpa() {
        ObdOwnership.setSharedForTest(null);
        MyTripService.get().setOwnership(null);
    }

    @Test public void segundaInstanciaERecusada() {
        ObdOwnership a = proc(), b = proc();
        assertEquals(ObdOwnership.State.OWNER, a.state());
        assertTrue(a.mayRun());
        assertEquals(ObdOwnership.State.OTHER_INSTANCE, b.state());
        assertFalse(b.mayRun());
        assertEquals("OBD em uso por outra instância", b.reason());
        assertEquals("a continua dona", ObdOwnership.State.OWNER, a.state());
    }

    @Test public void liberacaoAoFecharPassaAoOutro() {
        ObdOwnership a = proc(), b = proc();
        assertTrue(a.mayRun());
        assertFalse(b.mayRun());
        a.suspend();
        assertFalse("suspenso para tudo na hora", a.mayRun());
        clock.now += ObdOwnership.RETRY_MS;
        assertFalse("fase 1 mantém a trava: o novo ainda não assume", b.mayRun());
        a.releaseHandle();
        clock.now += ObdOwnership.RETRY_MS;
        assertTrue("fase 2 devolveu a trava", b.mayRun());
        clock.now += ObdOwnership.RETRY_MS;
        assertEquals("suspenso não retoma sozinho", ObdOwnership.State.SUSPENDED, a.state());
        assertEquals("CANCEL: com b dono, a fica de fora", ObdOwnership.State.OTHER_INSTANCE, a.resume());
    }

    @Test public void resumeReassumeQuandoNinguemTomou() {
        ObdOwnership a = proc();
        assertTrue(a.mayRun());
        a.suspend();
        a.releaseHandle();
        assertEquals(ObdOwnership.State.OWNER, a.resume());
    }

    @Test public void reaquisicaoAposMorteSimulada() {
        ObdOwnership a = proc(), b = proc();
        assertTrue(a.mayRun());
        assertFalse(b.mayRun());
        kernel.processDied(ObdOwnership.SOCKET_NAME);   // a morreu: nenhum release()
        assertFalse("dentro do intervalo de nova tentativa não consulta de novo", b.mayRun());
        clock.now += ObdOwnership.RETRY_MS;
        assertTrue("sem lock órfão: b assume", b.mayRun());
        assertEquals(ObdOwnership.State.OWNER, b.state());
    }

    @Test public void falhaDoMecanismoBloqueiaFailClosedEExplicita() {
        ObdOwnership o = new ObdOwnership(() -> { throw new IOException("Permission denied"); }, clock, ObdOwnership.RETRY_MS);
        assertEquals(ObdOwnership.State.UNAVAILABLE, o.state());
        assertFalse("FAIL-CLOSED (antes era fail-open)", o.mayRun());
        assertTrue(o.reason().contains("indisponível"));
        assertTrue(o.reason().contains("bloqueados"));
    }

    @Test public void semATravaNenhumaEscritaDeViagem() {
        MemoryTripRepository mem = new MemoryTripRepository();
        MyTrip t = new MyTrip();
        t.id = "t1";
        assertTrue(mem.commit(t, null));   // existente (gravado quando este processo era dono)
        long v0 = mem.version();
        int c0 = mem.commits;
        ObdOwnership a = proc(), b = proc();
        assertTrue(a.mayRun());
        OwnerGuardedTripRepository g = new OwnerGuardedTripRepository(mem, b);   // b NÃO é dono
        MyTrip t2 = new MyTrip();
        t2.id = "t2";
        assertFalse(g.commit(t2, null));
        final boolean[] cb = {true};
        g.commitAsync(t2, null, ok -> cb[0] = ok);
        assertFalse("callback recebe a recusa", cb[0]);
        g.delete("t1");
        g.deleteAll();
        assertEquals(v0, mem.version());
        assertEquals(c0, mem.commits);
        assertTrue("nada apagado", mem.exists("t1"));
        assertFalse(mem.exists("t2"));
        assertEquals(4, g.refusedCount());
        assertEquals(ObdOwnership.MSG_OTHER, g.writeError());
        assertNotNull("leitura segue livre", g.get("t1"));
        // quando b vira dono, grava
        a.suspend();
        a.releaseHandle();
        clock.now += ObdOwnership.RETRY_MS;
        assertTrue(g.commit(t2, null));
        assertTrue(mem.exists("t2"));
    }

    @Test public void servicoDeViagemNaoAlimentaOGravadorSemATrava() {
        MemoryTripRepository mem = new MemoryTripRepository();
        ObdOwnership a = proc(), b = proc();
        assertTrue(a.mayRun());
        MyTripService svc = MyTripService.get();
        svc.setOwnership(b);   // este "processo" é o b
        svc.install(mem);
        assertTrue(svc.repo() instanceof OwnerGuardedTripRepository);
        TripEstimator est = new TripEstimator();
        RaiseTrip raise = RaiseTrip.compute(null, new RaiseTrip.Cfg(false, RaiseTrip.Unit.UNKNOWN), 0);
        long wall = 1_700_000_000_000L, mono = 10_000;
        for (int i = 0; i < 400; i++) {
            wall += 1000;
            mono += 1000;
            est.feed(mono, 60.0, 12.0, false);
            svc.onTick(wall, mono, 60.0, false, Boolean.TRUE, est, raise, TripHistory.SRC_CAN, null, null, null);
        }
        assertEquals("sem a trava nenhum write", 0, mem.commits);
        assertNull(svc.recorder().current());
        // a morre -> b assume e passa a gravar
        kernel.processDied(ObdOwnership.SOCKET_NAME);
        clock.now += ObdOwnership.RETRY_MS;
        // 1º tick como dono dispara a remontagem ASSÍNCRONA do gravador; espera terminar (em produção os ticks são de 1 s)
        wall += 1000;
        mono += 1000;
        svc.onTick(wall, mono, 60.0, false, Boolean.TRUE, est, raise, TripHistory.SRC_CAN, null, null, null);
        long limite = System.currentTimeMillis() + 5000;
        while (svc.reloadingForTest() && System.currentTimeMillis() < limite) Thread.yield();
        assertFalse("remontagem terminou", svc.reloadingForTest());
        for (int i = 0; i < 400; i++) {
            wall += 1000;
            mono += 1000;
            est.feed(mono, 60.0, 12.0, false);
            svc.onTick(wall, mono, 60.0, false, Boolean.TRUE, est, raise, TripHistory.SRC_CAN, null, null, null);
        }
        assertTrue("como dono grava", mem.commits > 0);
    }

    @Test public void processoSuspensoParaAGravacaoNaHora() {
        MemoryTripRepository mem = new MemoryTripRepository();
        ObdOwnership a = proc();
        MyTripService svc = MyTripService.get();
        svc.setOwnership(a);
        svc.install(mem);
        a.suspend();   // PREPARE_UPDATE fase 1
        TripEstimator est = new TripEstimator();
        RaiseTrip raise = RaiseTrip.compute(null, new RaiseTrip.Cfg(false, RaiseTrip.Unit.UNKNOWN), 0);
        long wall = 1_700_000_000_000L, mono = 10_000;
        for (int i = 0; i < 400; i++) {
            wall += 1000;
            mono += 1000;
            est.feed(mono, 60.0, 12.0, false);
            svc.onTick(wall, mono, 60.0, false, Boolean.TRUE, est, raise, TripHistory.SRC_CAN, null, null, null);
        }
        assertEquals(0, mem.commits);
    }

    @Test public void quemViraDonoHerdaAViagemAbertaDoDonoAnterior() throws Exception {
        MemoryTripRepository mem = new MemoryTripRepository();
        ObdOwnership a = proc(), b = proc();
        assertTrue(a.mayRun());
        MyTripService svc = MyTripService.get();
        svc.setOwnership(b);   // este processo é o b: instala com o banco VAZIO, sem ser dono
        svc.install(mem);
        MyTripRecorder before = svc.recorder();
        // o dono (a) abre e grava uma viagem DEPOIS de o b ter congelado a lista de órfãs, e morre
        MyTripRecorderTest.Rig ra = new MyTripRecorderTest.Rig(mem);
        ra.drive(300, 50, true);
        assertEquals(1, mem.listOpen().size());
        String orfa = mem.listOpen().get(0).id;
        kernel.processDied(ObdOwnership.SOCKET_NAME);
        clock.now += ObdOwnership.RETRY_MS;
        TripEstimator est = new TripEstimator();
        RaiseTrip raise = RaiseTrip.compute(null, new RaiseTrip.Cfg(false, RaiseTrip.Unit.UNKNOWN), 0);
        long wall = ra.now + 3 * 3600_000L, mono = 10_000;
        for (int i = 0; i < 100 && mem.listClosed().isEmpty(); i++) {
            wall += 1000;
            mono += 1000;
            est.feed(mono, 0.0, 12.0, false);
            svc.onTick(wall, mono, 0.0, false, Boolean.TRUE, est, raise, TripHistory.SRC_CAN, null, null, null);
            Thread.sleep(20);   // a remontagem roda em thread de fundo
        }
        assertTrue("o gravador foi remontado", svc.recorder() != before);
        assertEquals("a órfã do dono anterior foi fechada, não ficou aberta para sempre", 1, mem.listClosed().size());
        assertEquals(orfa, mem.listClosed().get(0).id);
        assertEquals(MyTrip.CloseReason.POWER_LOSS, mem.listClosed().get(0).reason);
    }

    @Test public void launcherQuerATravaEOEvalDonoACede() {
        final Kernel k = kernel;
        ObdOwnership.Backend lock = k.backend(ObdOwnership.SOCKET_NAME), want = k.backend(ObdOwnership.WANT_NAME);
        ObdOwnership eval = new ObdOwnership(lock, want, true, clock, ObdOwnership.RETRY_MS);
        ObdOwnership launcher = new ObdOwnership(lock, want, false, clock, ObdOwnership.RETRY_MS);
        assertTrue(eval.mayRun());
        assertFalse(launcher.mayRun());                   // sem trava: sinaliza que quer
        assertTrue(k.names.contains(ObdOwnership.WANT_NAME));
        clock.now += ObdOwnership.RETRY_MS;
        assertFalse("o eval viu o nome e devolveu a trava", eval.mayRun());
        clock.now += ObdOwnership.RETRY_MS;
        assertTrue(launcher.mayRun());
        assertFalse("o launcher dono não quer mais", k.names.contains(ObdOwnership.WANT_NAME));
        clock.now += 10 * ObdOwnership.RETRY_MS;
        assertFalse("o eval não rouba de volta", eval.mayRun());
        assertTrue(launcher.mayRun());
    }

    @Test public void evalNaoRoubaATravaNoDeployDoLauncher() {
        ObdOwnership.Backend lock = kernel.backend(ObdOwnership.SOCKET_NAME), want = kernel.backend(ObdOwnership.WANT_NAME);
        ObdOwnership antigo = new ObdOwnership(lock, want, false, clock, ObdOwnership.RETRY_MS);   // launcher em uso
        ObdOwnership eval = new ObdOwnership(lock, want, true, clock, ObdOwnership.RETRY_MS);       // eval esquecido, tentando a cada 2 s
        assertTrue(antigo.mayRun());
        assertFalse(eval.mayRun());
        antigo.suspend();
        antigo.releaseHandle();                            // fase 2 do PREPARE
        clock.now += ObdOwnership.RETRY_MS;
        assertTrue("sem ninguém querendo, o eval pega (janela curta)", eval.mayRun());
        ObdOwnership novo = new ObdOwnership(lock, want, false, clock, ObdOwnership.RETRY_MS);     // launcher novo sobe
        assertFalse(novo.mayRun());
        clock.now += ObdOwnership.RETRY_MS;
        assertFalse("eval cede", eval.mayRun());
        clock.now += ObdOwnership.RETRY_MS;
        assertTrue("o launcher novo assume", novo.mayRun());
    }

    @Test public void suspensaoSemCancelExpira() {
        ObdOwnership a = proc();
        assertTrue(a.mayRun());
        a.suspend();
        clock.now += ObdOwnership.SUSPEND_MAX_MS;
        assertEquals(ObdOwnership.State.SUSPENDED, a.state());
        clock.now += 1;
        assertEquals("PREPARE sem CANCEL não deixa o processo parado para sempre", ObdOwnership.State.OWNER, a.state());
    }

    @Test public void nomeFixoEMensagemSaoOContrato() {
        assertEquals("br.os308.obd.owner", ObdOwnership.SOCKET_NAME);
        assertTrue(ObdOwnership.AndroidBackend.looksInUse("bind failed: EADDRINUSE (Address already in use)"));
        assertFalse(ObdOwnership.AndroidBackend.looksInUse("Permission denied"));
        assertFalse(ObdOwnership.AndroidBackend.looksInUse(null));
    }
}
