package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import br.os308.shell.projection.ExternalReceiverProjection;
import br.os308.shell.projection.OpenHeadunitProjection;
import br.os308.shell.projection.OpenHeadunitProjection.Capability;
import br.os308.shell.projection.OpenHeadunitProjection.Presence;
import br.os308.shell.projection.ProjectionBackend.State;
import br.os308.shell.projection.ProjectionHub;
import br.os308.shell.projection.UnavailableProjection;

/** Backend do Open Headunit (ADR-015, Etapa A) com fakes: nenhum dispositivo, nenhum app real. */
public class OpenHeadunitProjectionTest {

    private static final class FakeControl implements OpenHeadunitProjection.Control {
        Presence presence = Presence.READY;
        boolean sendOk = true;
        final List<String> sent = new ArrayList<>();       // "ACTION|k=v,..."
        final List<OpenHeadunitProjection.QueryCallback> queries = new ArrayList<>();
        OpenHeadunitProjection.SessionSink sink;
        int listenCalls;

        @Override public Presence presence() { return presence; }
        @Override public boolean send(String action, String... extras) {
            sent.add(action + (extras.length == 0 ? "" : "|" + Arrays.toString(extras)));
            return sendOk;
        }
        @Override public void query(OpenHeadunitProjection.QueryCallback cb) { queries.add(cb); }
        @Override public void listen(OpenHeadunitProjection.SessionSink s) { sink = s; listenCalls++; }
    }

    private static final class FakeLauncher implements ExternalReceiverProjection.Launcher {
        boolean installed = true;
        @Override public boolean installed(String pkg) { return installed; }
        @Override public boolean launch(String pkg) { return true; }
    }

    @Test
    public void constantesDaApiBatemComOContratoDoOhu() {
        // HeadUnitIntent.kt:15,179,181,184-185,199,232,241,261,308,325-333: um deslize aqui = comando ignorado em silêncio
        assertEquals("com.andrerinas.headunitrevived", OpenHeadunitProjection.PACKAGE);
        assertEquals("com.andrerinas.openheadunit.automation.AutomationReceiver", OpenHeadunitProjection.RECEIVER_CLASS);
        assertEquals("com.andrerinas.openheadunit.ACTION_CONNECT", OpenHeadunitProjection.ACTION_CONNECT);
        assertEquals("com.andrerinas.openheadunit.ACTION_DISCONNECT", OpenHeadunitProjection.ACTION_DISCONNECT);
        assertEquals("com.andrerinas.openheadunit.ACTION_SET_NIGHT_MODE", OpenHeadunitProjection.ACTION_SET_NIGHT_MODE);
        assertEquals("com.andrerinas.openheadunit.ACTION_RAISE_PROJECTION", OpenHeadunitProjection.ACTION_RAISE_PROJECTION);
        assertEquals("com.andrerinas.openheadunit.ACTION_QUERY_STATE", OpenHeadunitProjection.ACTION_QUERY_STATE);
        assertEquals("state", OpenHeadunitProjection.EXTRA_STATE);
        // o broadcast de estado usa o prefixo do PACOTE, não o dos comandos
        assertEquals("com.andrerinas.headunitrevived.SESSION_STATE", OpenHeadunitProjection.SESSION_STATE_ACTION);
        assertEquals("projecting", OpenHeadunitProjection.STATE_PROJECTING);
        assertEquals("day", OpenHeadunitProjection.NIGHT_DAY);
        assertEquals("night", OpenHeadunitProjection.NIGHT_NIGHT);
        assertEquals("auto", OpenHeadunitProjection.NIGHT_AUTO);
    }

    @Test
    public void ausenteOuSemApiViraIndisponivelENaoEnviaNada() {
        FakeControl c = new FakeControl();
        c.presence = Presence.ABSENT;
        OpenHeadunitProjection p = new OpenHeadunitProjection(c);
        assertEquals(State.UNAVAILABLE, p.state());
        assertTrue(p.detail().contains("com.andrerinas.headunitrevived"));
        assertFalse(p.simulated());
        p.connect();
        assertFalse(p.setNightMode("night"));
        assertFalse(p.raiseProjection());
        assertTrue(c.sent.isEmpty());

        c.presence = Presence.NO_AUTOMATION;
        p.connect();
        assertEquals(State.UNAVAILABLE, p.state());
        assertTrue(p.detail().contains("AutomationReceiver"));
        assertTrue(c.sent.isEmpty());

        c.presence = Presence.READY;                       // instalou/atualizou depois: reavalia no connect
        p.connect();
        assertEquals(State.CONNECTING, p.state());
        assertEquals(1, c.sent.size());
    }

    @Test
    public void conectarEnviaActionConnectSemExtrasEDesconectarSoComSessao() {
        FakeControl c = new FakeControl();
        OpenHeadunitProjection p = new OpenHeadunitProjection(c);
        assertEquals(State.IDLE, p.state());
        p.disconnect();                                    // sem sessão: nada a encerrar (hub.select chama disconnect)
        assertTrue(c.sent.isEmpty());
        assertEquals(State.IDLE, p.state());

        p.connect();
        assertEquals(State.CONNECTING, p.state());
        assertEquals(Arrays.asList("com.andrerinas.openheadunit.ACTION_CONNECT"), c.sent);   // sem extras = checagem de USB

        p.onSession("projecting", "usb", "", 1000);
        assertEquals(State.CONNECTED, p.state());
        p.connect();                                       // já conectado: não repete
        assertEquals(1, c.sent.size());
        p.disconnect();
        assertEquals(State.DISCONNECTED, p.state());
        assertEquals("com.andrerinas.openheadunit.ACTION_DISCONNECT", c.sent.get(1));
    }

    @Test
    public void sistemaRecusaOComando() {
        FakeControl c = new FakeControl();
        c.sendOk = false;
        OpenHeadunitProjection p = new OpenHeadunitProjection(c);
        p.connect();
        assertEquals(State.FAILED, p.state());
        c.sendOk = true;
        p.connect();
        assertEquals(State.CONNECTING, p.state());
    }

    @Test
    public void sessionStateMapeiaParaOsEstadosDoShell() {
        FakeControl c = new FakeControl();
        OpenHeadunitProjection p = new OpenHeadunitProjection(c);
        p.onSession("connecting", "usb", "", 0);
        assertEquals(State.CONNECTING, p.state());
        p.onSession("connected", "usb", "", 0);            // transporte no ar, ainda sem vídeo
        assertEquals(State.CONNECTING, p.state());
        assertTrue(p.detail().contains("aguardando"));
        p.onSession("projecting", "usb", "", 500);
        assertEquals(State.CONNECTED, p.state());
        assertTrue(p.detail().contains("[usb]"));
        p.onSession("disconnected", "unknown", "link_lost", 0);
        assertEquals(State.DISCONNECTED, p.state());
        assertTrue(p.detail().contains("enlace perdido"));
        p.onSession("failed", "usb", "handshake_failed", 0);
        assertEquals(State.FAILED, p.state());
        p.onSession("disconnected", "usb", "razao_nova", 0);
        assertTrue("reason é string aberta", p.detail().contains("razao_nova"));
        State before = p.state();
        p.onSession("estado_futuro", "usb", "", 0);        // valor desconhecido: ignorado
        p.onSession(null, null, null, 0);
        assertEquals(before, p.state());
    }

    @Test
    public void connectSemTelefoneExpiraParaIdleEPermiteNovaTentativa() {
        FakeControl c = new FakeControl();
        OpenHeadunitProjection p = new OpenHeadunitProjection(c);
        p.connect();
        p.tick(100_000);                                   // 1º tick arma o relógio
        p.tick(100_000 + 19_999);
        assertEquals(State.CONNECTING, p.state());
        p.tick(100_000 + 20_000);
        assertEquals(State.IDLE, p.state());
        assertTrue(p.detail().contains("Nenhum telefone"));
        p.connect();
        assertEquals(State.CONNECTING, p.state());
        assertEquals(2, c.sent.size());
    }

    @Test
    public void conexaoConfirmadaPeloOhuNaoExpira() {
        FakeControl c = new FakeControl();
        OpenHeadunitProjection p = new OpenHeadunitProjection(c);
        p.connect();
        p.tick(0);
        p.onSession("connecting", "usb", "", 0);           // o OHU respondeu: o timeout deixa de valer
        p.tick(1_000_000);
        assertEquals(State.CONNECTING, p.state());
    }

    @Test
    public void nightModeSoAceitaOsTresValoresDocumentados() {
        FakeControl c = new FakeControl();
        OpenHeadunitProjection p = new OpenHeadunitProjection(c);
        assertTrue(p.setNightMode("night"));
        assertTrue(p.setNightMode("day"));
        assertTrue(p.setNightMode("auto"));
        assertFalse(p.setNightMode("NIGHT"));
        assertFalse(p.setNightMode(""));
        assertFalse(p.setNightMode(null));
        assertEquals(3, c.sent.size());
        assertEquals("com.andrerinas.openheadunit.ACTION_SET_NIGHT_MODE|[state, night]", c.sent.get(0));
        assertEquals("com.andrerinas.openheadunit.ACTION_SET_NIGHT_MODE|[state, auto]", c.sent.get(2));
    }

    @Test
    public void raiseSoComProjecaoAtiva() {
        FakeControl c = new FakeControl();
        OpenHeadunitProjection p = new OpenHeadunitProjection(c);
        assertFalse(p.raiseProjection());
        p.onSession("projecting", "usb", "", 0);
        assertTrue(p.raiseProjection());
        assertEquals("com.andrerinas.openheadunit.ACTION_RAISE_PROJECTION", c.sent.get(0));
    }

    @Test
    public void capacidadesSemApiPublicaFicamIndisponiveisComMotivo() {
        assertNull(OpenHeadunitProjection.unavailableReason(Capability.CONNECT_USB));
        assertNull(OpenHeadunitProjection.unavailableReason(Capability.DISCONNECT));
        assertNull(OpenHeadunitProjection.unavailableReason(Capability.SESSION_STATE));
        assertNull(OpenHeadunitProjection.unavailableReason(Capability.NIGHT_MODE));
        assertNull(OpenHeadunitProjection.unavailableReason(Capability.RAISE_PROJECTION));
        assertNotNull(OpenHeadunitProjection.unavailableReason(Capability.AUTO_START));
        assertTrue(OpenHeadunitProjection.unavailableReason(Capability.AUTO_START).contains("ACTION_SET_SETTINGS"));
        assertNotNull(OpenHeadunitProjection.unavailableReason(Capability.RETURN_TO_SHELL));
        // nenhuma tentativa de "início automático" parte do backend: só existem os 5 comandos documentados
        FakeControl c = new FakeControl();
        OpenHeadunitProjection p = new OpenHeadunitProjection(c);
        p.onSelected();
        p.connect();
        p.disconnect();
        p.setNightMode("day");
        for (String s : c.sent) assertFalse(s, s.contains("SETTINGS"));
    }

    @Test
    public void sondagemQueryStateLeSoOBooleanoConnected() {
        assertEquals(Boolean.TRUE, parse("{\"action\":\"x\",\"versionName\":\"4.2.0\",\"connected\":true,\"wireless\":false,\"state\":\"Idle\",\"ok\":true}"));
        assertEquals(Boolean.FALSE, parse("{\"connected\" : false}"));
        assertNull(parse(null));
        assertNull(parse("{\"error\":\"x\",\"ok\":false}"));
        assertNull(parse("lixo"));

        long[] now = {0};
        FakeControl c = new FakeControl();
        OpenHeadunitProjection p = new OpenHeadunitProjection(c, () -> now[0]);
        p.probe();
        assertEquals(1, c.queries.size());
        p.probe();                                         // dentro do intervalo mínimo: não acorda o OHU de novo
        assertEquals(1, c.queries.size());
        c.queries.get(0).onReply("{\"connected\":true}");  // sessão já existia antes do Shell abrir a tela
        assertEquals(State.CONNECTING, p.state());
        now[0] = 6_000;
        p.probe();
        assertEquals(2, c.queries.size());
        p.onSession("projecting", "usb", "", 0);
        c.queries.get(1).onReply("{\"connected\":false}");  // projeção que o Shell achava ativa já não existe
        assertEquals(State.DISCONNECTED, p.state());
        c.queries.get(1).onReply(null);                    // OHU mudo: não inventa estado
        assertEquals(State.DISCONNECTED, p.state());
    }

    private static Boolean parse(String json) {
        // parseConnected é package-private; exercita via onQueryReply num backend limpo
        FakeControl c = new FakeControl();
        OpenHeadunitProjection p = new OpenHeadunitProjection(c);
        p.probe();
        c.queries.get(0).onReply(json);
        if (p.state() == State.CONNECTING) return Boolean.TRUE;
        p.onSession("projecting", "usb", "", 0);
        c.queries.get(0).onReply(json);
        return p.state() == State.DISCONNECTED ? Boolean.FALSE : null;
    }

    @Test
    public void aoVoltarAoShellMantemEstadoEConfereSoComSessao() {
        long[] now = {0};
        FakeControl c = new FakeControl();
        OpenHeadunitProjection p = new OpenHeadunitProjection(c, () -> now[0]);
        p.onReturnedToShell();                             // IDLE: não acorda o OHU à toa
        assertTrue(c.queries.isEmpty());
        p.onSession("projecting", "usb", "", 0);
        p.onReturnedToShell();
        assertEquals("não cai para IDLE como o HUR", State.CONNECTED, p.state());
        assertEquals(1, c.queries.size());
    }

    @Test
    public void hubRegistraOuvinteAoSelecionarELiberaAoTrocar() {
        FakeControl c = new FakeControl();
        OpenHeadunitProjection ohu = new OpenHeadunitProjection(c);
        ProjectionHub hub = new ProjectionHub(() -> 0, new UnavailableProjection(), ohu);
        assertEquals(0, c.listenCalls);
        assertTrue(hub.select(OpenHeadunitProjection.ID));
        assertNotNull(c.sink);                             // SESSION_STATE ligado só com o backend ativo
        c.sink.onSession("projecting", "usb", "", 0);
        assertEquals(State.CONNECTED, hub.active().state());
        assertTrue(hub.select("unavailable"));
        assertNull(c.sink);
        assertEquals(State.DISCONNECTED, ohu.state());     // trocar encerra a sessão do Shell
        assertEquals("com.andrerinas.openheadunit.ACTION_DISCONNECT", c.sent.get(c.sent.size() - 1));
    }

    @Test
    public void ouvinteRegistraQuandoOhuFicaProntoDepoisDeSelecionado() {
        FakeControl c = new FakeControl();
        c.presence = Presence.ABSENT;
        OpenHeadunitProjection p = new OpenHeadunitProjection(c);
        ProjectionHub hub = new ProjectionHub(() -> 0, new UnavailableProjection(), p);
        assertTrue(hub.select(OpenHeadunitProjection.ID));   // pref gravada com o OHU ainda ausente
        assertNull(c.sink);
        c.presence = Presence.READY;                         // usuário instalou o OHU com o Shell aberto
        p.connect();
        assertNotNull("SESSION_STATE precisa estar ligado ou o estado nunca chega", c.sink);
        c.sink.onSession("projecting", "usb", "", 0);
        assertEquals(State.CONNECTED, p.state());
        int calls = c.listenCalls;
        p.connect();
        p.probe();
        assertEquals("registra uma vez só", calls, c.listenCalls);
    }

    @Test
    public void hubEventosEntramNoCanalAdjacenteDoTwin() {
        long[] now = {10_000};
        FakeControl c = new FakeControl();
        OpenHeadunitProjection ohu = new OpenHeadunitProjection(c);
        ProjectionHub hub = new ProjectionHub(() -> now[0], ohu);
        now[0] = 11_000;
        ohu.onSession("connecting", "usb", "", 0);
        now[0] = 12_000;
        ohu.onSession("projecting", "usb", "", 0);
        assertEquals("[{\"t_ms\":0,\"channel\":\"projection\",\"value\":\"disconnected\"},"
                + "{\"t_ms\":1000,\"channel\":\"projection\",\"value\":\"connecting\"},"
                + "{\"t_ms\":2000,\"channel\":\"projection\",\"value\":\"connected\"}]", hub.adjacentEventsJson());
    }

    @Test
    public void prioridadeSemEscolhaGravadaOhuDepoisHurDepoisIndisponivel() {
        FakeControl c = new FakeControl();
        FakeLauncher l = new FakeLauncher();
        OpenHeadunitProjection ohu = new OpenHeadunitProjection(c);
        ExternalReceiverProjection hur = new ExternalReceiverProjection(l);
        ProjectionHub hub = new ProjectionHub(() -> 0, new UnavailableProjection(), ohu, hur);

        hub.selectBest();                                  // OHU e HUR instalados: OHU vence
        assertSame(ohu, hub.active());

        c.presence = Presence.ABSENT;                      // OHU ausente: HUR (fallback, comportamento atual intacto)
        ohu.refresh();
        hub.selectBest();
        assertSame(hur, hub.active());
        assertEquals("external", hub.active().id());

        l.installed = false;                               // nenhum receptor: indisponível
        ProjectionHub hub2 = new ProjectionHub(() -> 0, new UnavailableProjection(), new OpenHeadunitProjection(c),
                new ExternalReceiverProjection(l));
        hub2.selectBest();
        assertEquals("unavailable", hub2.active().id());
    }

    @Test
    public void selecaoExplicitaDoHurContinuaFuncionandoComOhuInstalado() {
        FakeControl c = new FakeControl();
        FakeLauncher l = new FakeLauncher();
        ProjectionHub hub = new ProjectionHub(() -> 0, new UnavailableProjection(), new OpenHeadunitProjection(c),
                new ExternalReceiverProjection(l));
        assertTrue(hub.select("external"));                // escolha do usuário prevalece sobre a prioridade automática
        assertEquals("external", hub.active().id());
        hub.active().connect();
        assertEquals(State.CONNECTING, hub.active().state());
        assertTrue(c.sent.isEmpty());                      // o OHU não é tocado
    }
}
