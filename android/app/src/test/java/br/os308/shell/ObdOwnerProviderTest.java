package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

import br.os308.shell.vehicle.ElmTransport;
import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.ObdCause;
import br.os308.shell.vehicle.ObdException;
import br.os308.shell.vehicle.ObdLinkState;
import br.os308.shell.vehicle.ObdOwnership;

/**
 * O-08 no provedor: sem a trava de dono nenhum open() (socket SPP/TCP) acontece e o estado é "OBD em uso por outra instância"
 * (sem dado fictício); ao dono morrer, a instância seguinte abre. NÃO_TESTADO_AVD / NÃO_TESTADO_CARRO (LocalServerSocket real).
 */
public class ObdOwnerProviderTest {

    /** Transporte real-de-mentira (não simulado): só conta open(); falha logo para a passada terminar sem esperar adaptador. */
    static final class CountingTransport extends ElmTransport {
        int opens, closes;
        @Override public boolean isSimulated() { return false; }
        @Override public String kind() { return "teste"; }
        @Override public void open() { opens++; throw new ObdException.Transport("sem adaptador (teste)", ObdCause.UNKNOWN); }
        @Override public void close() { closes++; }
        @Override protected void writeRaw(byte[] data) { throw new AssertionError("nenhuma escrita esperada"); }
        @Override protected byte[] readRaw(long timeoutMs) { return new byte[0]; }
    }

    static final class Clock implements MonoClock {
        long now = 1_000;
        @Override public long nowMs() { return now; }
    }

    @Test public void semATravaNaoAbreSocketEComOMesmoNomeAbreAposAMorte() {
        final Set<String> names = new HashSet<>();
        final Clock clock = new Clock();
        ObdOwnership.Backend kernel = () -> {
            if (!names.add("n")) return null;
            return () -> names.remove("n");
        };
        ObdOwnership dono = new ObdOwnership(kernel, clock, ObdOwnership.RETRY_MS);
        ObdOwnership eu = new ObdOwnership(kernel, clock, ObdOwnership.RETRY_MS);
        assertTrue(dono.mayRun());

        CountingTransport t = new CountingTransport();
        Obd2VehicleProvider p = new Obd2VehicleProvider(t, 50, 0, clock);
        p.attachOwnership(eu);
        for (int i = 0; i < 3; i++) {
            clock.now += 100;
            p.snapshot(System.currentTimeMillis());
        }
        assertEquals("nenhum socket aberto sem a trava", 0, t.opens);
        assertEquals(ObdLinkState.OTHER_INSTANCE, p.linkState());
        assertEquals("other_instance", p.lastInfo().status);
        assertEquals(ObdCause.OTHER_INSTANCE, p.lastInfo().cause);
        assertEquals("OBD em uso por outra instância", p.lastInfo().detail);

        names.clear();   // o dono morreu (o kernel liberou o nome)
        clock.now += ObdOwnership.RETRY_MS;
        p.snapshot(System.currentTimeMillis());
        assertTrue("assumiu e tentou abrir", t.opens >= 1);
        assertFalse(p.linkState() == ObdLinkState.OTHER_INSTANCE);
    }

    @Test public void donoAbreNormalmenteEPerdeAoSerSuspenso() {
        final Clock clock = new Clock();
        ObdOwnership o = new ObdOwnership(() -> () -> { }, clock, ObdOwnership.RETRY_MS);
        CountingTransport t = new CountingTransport();
        Obd2VehicleProvider p = new Obd2VehicleProvider(t, 50, 0, clock);
        p.attachOwnership(o);
        p.snapshot(System.currentTimeMillis());
        assertEquals(1, t.opens);
        o.suspend();   // PREPARE_UPDATE
        clock.now += 60_000;
        int antes = t.opens;
        p.snapshot(System.currentTimeMillis());
        assertEquals("suspenso: nada novo abre", antes, t.opens);
        assertEquals(ObdLinkState.OTHER_INSTANCE, p.linkState());
    }

    @Test public void falhaDaTravaBloqueiaOpenEAbreAposRecuperar() {
        final Clock clock = new Clock();
        final int[] calls = {0};
        ObdOwnership o = new ObdOwnership(() -> {
            if (++calls[0] <= 2) throw new java.io.IOException("Permission denied");
            return () -> { };
        }, clock, ObdOwnership.RETRY_MS);
        CountingTransport t = new CountingTransport();
        Obd2VehicleProvider p = new Obd2VehicleProvider(t, 50, 0, clock);
        p.attachOwnership(o);
        for (int i = 0; i < 10; i++) {
            clock.now += 100;
            p.snapshot(System.currentTimeMillis());
        }
        assertEquals("FAIL-CLOSED: nenhum socket com o mecanismo falhando", 0, t.opens);
        assertEquals(ObdLinkState.OTHER_INSTANCE, p.linkState());
        assertEquals(ObdCause.OWNER_LOCK_UNAVAILABLE, p.lastInfo().cause);
        assertTrue(p.lastInfo().detail, p.lastInfo().detail.contains("Permission denied"));
        clock.now += 2000;   // 2ª falha (recuo 2 s)
        p.snapshot(System.currentTimeMillis());
        assertEquals(0, t.opens);
        clock.now += 4000;   // 3ª tentativa funciona
        p.snapshot(System.currentTimeMillis());
        assertTrue("recuperou: abre", t.opens >= 1);
        assertFalse(p.linkState() == ObdLinkState.OTHER_INSTANCE);
    }

    @Test public void processoLegadoBloqueiaOpenEMostraPid() {
        final Clock clock = new Clock();
        ObdOwnership o = new ObdOwnership(() -> () -> { }, clock, ObdOwnership.RETRY_MS);
        o.setLegacyDetector(() -> "pid 4242");
        CountingTransport t = new CountingTransport();
        Obd2VehicleProvider p = new Obd2VehicleProvider(t, 50, 0, clock);
        p.attachOwnership(o);
        for (int i = 0; i < 5; i++) {
            clock.now += 100;
            p.snapshot(System.currentTimeMillis());
        }
        assertEquals(0, t.opens);
        assertEquals(ObdCause.LEGACY_PROCESS, p.lastInfo().cause);
        assertTrue(p.lastInfo().detail, p.lastInfo().detail.contains("pid 4242"));
    }

    @Test public void linhaDoPcParaOCancel() {
        assertEquals("owner=reacquired", PrepareUpdateReceiver.ownerResumeToken(ObdOwnership.State.OWNER));
        assertEquals("owner=busy", PrepareUpdateReceiver.ownerResumeToken(ObdOwnership.State.OTHER_INSTANCE));
        assertEquals("owner=blocked(lock_unavailable)", PrepareUpdateReceiver.ownerResumeToken(ObdOwnership.State.UNAVAILABLE));
        assertEquals("owner=blocked(legacy_process)", PrepareUpdateReceiver.ownerResumeToken(ObdOwnership.State.LEGACY_PROCESS));
    }
}
