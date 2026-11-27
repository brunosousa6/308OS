package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import br.os308.shell.projection.ExternalReceiverProjection;
import br.os308.shell.projection.ProjectionBackend;
import br.os308.shell.projection.ProjectionBackend.State;
import br.os308.shell.projection.ProjectionHub;
import br.os308.shell.projection.SimulatedProjection;
import br.os308.shell.projection.UnavailableProjection;
import br.os308.shell.vehicle.TwinScenario;

/** Máquina de estados da projeção (E5): conexão, falha, desconexão, retorno, pacote ausente. Tudo simulado/fake. */
public class ProjectionTest {

    private static final class FakeLauncher implements ExternalReceiverProjection.Launcher {
        boolean installed = true, launchOk = true;
        final List<String> launched = new ArrayList<>();
        @Override public boolean installed(String pkg) { return installed; }
        @Override public boolean launch(String pkg) { launched.add(pkg); return launchOk; }
    }

    @Test
    public void indisponivelEPadraoENaoFazNada() {
        UnavailableProjection u = new UnavailableProjection();
        assertEquals(State.UNAVAILABLE, u.state());
        u.connect();
        u.tick(1_000_000);
        assertEquals(State.UNAVAILABLE, u.state());
        assertFalse(u.simulated());
        u.disconnect();
        assertEquals(State.UNAVAILABLE, u.state());
    }

    @Test
    public void simuladoConectaDesconectaERetorna() {
        SimulatedProjection s = new SimulatedProjection(2000, false);
        assertTrue(s.simulated());                          // a UI mostra a faixa SIMULADO
        assertEquals(State.IDLE, s.state());
        s.connect();
        assertEquals(State.CONNECTING, s.state());
        s.tick(10_000);                                     // 1º tick arma o relógio
        assertEquals(State.CONNECTING, s.state());
        s.tick(11_999);
        assertEquals(State.CONNECTING, s.state());
        s.tick(12_000);
        assertEquals(State.CONNECTED, s.state());
        assertTrue(s.detail().startsWith("SIMULADO"));
        s.simulateDrop();                                   // queda
        assertEquals(State.DISCONNECTED, s.state());
        s.connect();                                        // retorno
        assertEquals(State.CONNECTING, s.state());
        s.tick(20_000);
        s.tick(22_000);
        assertEquals(State.CONNECTED, s.state());
        s.disconnect();
        assertEquals(State.DISCONNECTED, s.state());
    }

    @Test
    public void simuladoFalhaERecuperaNaSegundaTentativa() {
        SimulatedProjection s = new SimulatedProjection(1000, true);
        s.connect();
        s.tick(0);
        s.tick(1000);
        assertEquals(State.FAILED, s.state());
        s.connect();
        s.tick(5000);
        s.tick(6000);
        assertEquals(State.CONNECTED, s.state());
    }

    @Test
    public void receptorExternoAbreSoPorIntentDeLauncher() {
        FakeLauncher l = new FakeLauncher();
        ExternalReceiverProjection p = new ExternalReceiverProjection(l);
        assertEquals(State.IDLE, p.state());
        assertFalse(p.simulated());
        p.connect();
        assertEquals(State.CONNECTING, p.state());
        assertEquals(1, l.launched.size());
        assertEquals("gb.xxy.hr", l.launched.get(0));
        p.tick(99_999_999);
        assertEquals("nunca vira CONNECTED: o Shell não observa o receptor", State.CONNECTING, p.state());
        assertTrue(p.detail().contains("não os lê"));
        p.onReturnedToShell();                              // retorno ao Shell
        assertEquals(State.IDLE, p.state());
        p.connect();                                        // abre de novo
        assertEquals(2, l.launched.size());
        p.disconnect();
        assertEquals(State.DISCONNECTED, p.state());
    }

    @Test
    public void pacoteAusenteViraIndisponivelSemLancar() {
        FakeLauncher l = new FakeLauncher();
        l.installed = false;
        ExternalReceiverProjection p = new ExternalReceiverProjection(l);
        assertEquals(State.UNAVAILABLE, p.state());
        p.connect();
        assertEquals(State.UNAVAILABLE, p.state());
        assertTrue(l.launched.isEmpty());                   // nada é aberto
        l.installed = true;                                 // instalou depois: reavalia
        p.connect();
        assertEquals(State.CONNECTING, p.state());
    }

    @Test
    public void falhaAoAbrirReceptor() {
        FakeLauncher l = new FakeLauncher();
        l.launchOk = false;
        ExternalReceiverProjection p = new ExternalReceiverProjection(l);
        p.connect();
        assertEquals(State.FAILED, p.state());
        l.launchOk = true;
        p.connect();
        assertEquals(State.CONNECTING, p.state());
    }

    @Test
    public void hubPadraoIndisponivelESelecaoDesconectaOAnterior() {
        long[] now = {1000};
        SimulatedProjection sim = new SimulatedProjection(0, false);
        ProjectionHub hub = new ProjectionHub(() -> now[0], new UnavailableProjection(), new ExternalReceiverProjection(new FakeLauncher()), sim);
        assertEquals("unavailable", hub.active().id());
        assertFalse(hub.select("nao_existe"));
        assertTrue(hub.select("simulated"));
        sim.connect();
        sim.tick(0);
        assertEquals(State.CONNECTED, sim.state());
        assertTrue(hub.select("unavailable"));
        assertEquals(State.DISCONNECTED, sim.state());      // trocar de backend desconecta o anterior
        assertEquals("unavailable", hub.active().id());
    }

    @Test
    public void eventosAlimentamOCanalAdjacenteDoTwin() {
        long[] now = {50_000};
        SimulatedProjection sim = new SimulatedProjection(1000, false);
        ProjectionHub hub = new ProjectionHub(() -> now[0], sim);
        now[0] = 51_000;
        sim.connect();
        sim.tick(0);
        now[0] = 52_500;
        sim.tick(1000);
        now[0] = 60_000;
        sim.simulateDrop();
        assertEquals(State.DISCONNECTED, sim.state());
        assertEquals("connecting", ProjectionBackend.toAdjacent(State.CONNECTING));
        assertEquals("disconnected", ProjectionBackend.toAdjacent(State.FAILED));
        String json = hub.adjacentEventsJson();
        assertEquals("[{\"t_ms\":0,\"channel\":\"projection\",\"value\":\"disconnected\"},"
                + "{\"t_ms\":1000,\"channel\":\"projection\",\"value\":\"connecting\"},"
                + "{\"t_ms\":2500,\"channel\":\"projection\",\"value\":\"connected\"},"
                + "{\"t_ms\":10000,\"channel\":\"projection\",\"value\":\"disconnected\"}]", json);
        // o JSON é aceito pelo motor do twin (sem rejeições) e produz o mesmo estado adjacente
        TwinScenario sc = TwinScenario.parse("{\"schema\":\"308os.twin-scenario/1\",\"signals\":{\"rpm\":{\"type\":\"float\",\"unit\":\"rpm\",\"min\":0,\"max\":1}},"
                + "\"events\":[],\"adjacent_events\":" + json + "}");
        assertTrue(sc.rejects.isEmpty());
        assertEquals("connected", sc.adjacent(3000).get("projection").value);
        assertEquals("disconnected", sc.adjacent(10000).get("projection").value);
    }
}
