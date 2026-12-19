package br.os308.shell.vehicle.command;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import br.os308.shell.vehicle.MonoClock;

/** CMD02: fábrica SOMENTE simulada. Nada transmite; transporte real é inalcançável por esta API. */
public class CommandStatusFactoryTest {
    private long now;
    private CommandStatusFactory f;

    @Before public void setUp() {
        now = 5_000L;
        MonoClock clock = new MonoClock() {
            @Override public long nowMs() { return now; }
        };
        f = CommandStatusFactory.simulatedOnly(new VehicleFactsReadOnlyAdapter(clock), clock);
    }

    @Test public void simulaOTrioSemTransmitir() {
        assertEquals("SIMULADO", f.modeLabel());
        assertFalse(f.realBuildFlag());
        QueryReport r = f.simulateTrio();
        assertEquals(QueryStatus.SIMULATED, r.status());
        assertTrue(r.simulated());
        assertEquals(3, f.simulatedFrameCount());
        assertEquals(3, f.audit().entries().size());
        assertEquals("SIMULATED_SEND", f.audit().entries().get(0).event);
        assertEquals(r, f.last());
    }

    @Test public void segundaChamadaImediataERecusadaPelaPolitica() {
        assertEquals(QueryStatus.SIMULATED, f.simulateTrio().status());
        now += 100;
        QueryReport r = f.simulateTrio();
        assertEquals(QueryStatus.REFUSED, r.status());
        assertTrue(r.reasons().toString(), r.reasons().get(0).contains("política"));
        assertEquals(3, f.simulatedFrameCount());     // nada novo registrado
        now += CommandPolicy.WINDOW_MS + 1;
        assertEquals(QueryStatus.SIMULATED, f.simulateTrio().status());
        assertEquals(6, f.simulatedFrameCount());
    }

    @Test public void paradaDeEmergenciaBloqueiaESoUsuarioRearma() {
        f.stop().trip(EmergencyStop.Cause.USER_BUTTON);
        QueryReport r = f.simulateTrio();
        assertEquals(QueryStatus.REFUSED, r.status());
        assertEquals(0, f.simulatedFrameCount());
        f.stop().resetByUser();
        assertEquals(QueryStatus.SIMULATED, f.simulateTrio().status());
    }

    @Test public void catalogoFechadoEmSimuladoENuncaHabilitaReal() {
        // C41/D6: o trio tem maturidade de piloto, mas ESTA fachada é só simulada (modeLabel/realBuildFlag); real só pelo TripQueryAction
        for (CommandCapability c : f.catalog().all()) assertEquals(c.contract().id.raiseQuery() != null, c.canRunReal());
        assertEquals("SIMULADO", f.modeLabel());
        assertFalse(f.realBuildFlag());
        for (CommandCapability c : f.catalog().all()) {
            List<CommandPreconditions.Block> b = f.blockersIfReal(c.contract().id);
            assertFalse(c.contract().id + " sem bloqueios", b.isEmpty());
        }
    }

    @Test public void apiNaoAceitaNemExpoeTransporte() {
        for (Method m : CommandStatusFactory.class.getMethods()) {
            for (Class<?> p : m.getParameterTypes()) {
                assertFalse(m.getName() + " recebe transporte", CommandTransport.class.isAssignableFrom(p));
            }
            assertFalse(m.getName() + " devolve transporte", CommandTransport.class.isAssignableFrom(m.getReturnType()));
        }
    }

    @Test public void telaEArquivosNovosNaoLigamTransporteRealNemOExecutor() throws IOException {
        String[] banned = {"requestTrio(", "new VehicleCommandExecutor(", "NwdTripQueryTransport", "tripQueryPermission(",
                "TX_WRITE_CHECKSUM_DATA", "SimulatorTransport", "CommandTransport", "NwdQueryGuard", "RaiseTripQueryFrames"};
        File screen = file("br/os308/shell/screens/CommandStatusScreen.java");
        String s = read(screen);
        for (String w : banned) assertFalse("tela contém " + w, s.contains(w));
        for (String n : new String[] {"VehicleFactsReadOnlyAdapter", "CommandStatusFactory"}) {
            String src = read(file("br/os308/shell/vehicle/command/" + n + ".java"));
            for (String w : new String[] {"requestTrio(", "new VehicleCommandExecutor(", "new NwdTripQueryTransport(", "tripQueryPermission(", "TX_WRITE_CHECKSUM_DATA"}) {
                assertFalse(n + " contém " + w, src.contains(w));
            }
        }
        assertNotNull(f);
    }

    private static File file(String rel) {
        File f = new File("src/main/java/" + rel);
        if (!f.isFile()) f = new File("app/src/main/java/" + rel);
        assertTrue("fonte não encontrada: " + rel, f.isFile());
        return f;
    }

    private static String read(File f) throws IOException {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }
}
