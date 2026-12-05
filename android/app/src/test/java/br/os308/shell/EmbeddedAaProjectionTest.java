package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.view.Surface;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import br.os308.aaengine.EngineState;
import br.os308.shell.projection.AaSignals;
import br.os308.shell.projection.AaTouch;
import br.os308.shell.projection.EmbeddedAaProjection;
import br.os308.shell.projection.ExternalReceiverProjection;
import br.os308.shell.projection.OpenHeadunitProjection;
import br.os308.shell.projection.ProjectionBackend;
import br.os308.shell.projection.ProjectionBackend.State;
import br.os308.shell.projection.ProjectionHub;
import br.os308.shell.projection.UnavailableProjection;
import br.os308.shell.vehicle.VehicleSnapshot;

/** Motor embutido (ADR-016, Etapa B): máquina de estados/reconexão, ré, escala de toque e seleção. Binder simulado (fake). */
public class EmbeddedAaProjectionTest {

    private static final class FakeEngine implements EmbeddedAaProjection.Engine {
        boolean present = true, bindOk = true, bound;
        final List<String> calls = new ArrayList<>();
        int touches;
        @Override public boolean present() { return present; }
        @Override public boolean bind(EmbeddedAaProjection t) { calls.add("bind"); if (bindOk) bound = true; return bindOk; }
        @Override public void unbind() { calls.add("unbind"); bound = false; }
        @Override public boolean bound() { return bound; }
        @Override public void connectUsb() { calls.add("connectUsb"); }
        @Override public void releaseUpdateHold() { calls.add("releaseHold"); }
        @Override public void disconnect() { calls.add("disconnect"); }
        @Override public void suspendForReverse(boolean on) { calls.add("reverse:" + on); }
        @Override public void suspendForCall(boolean on) { calls.add("call:" + on); }
        @Override public void setNightMode(String m) { calls.add("night:" + m); }
        @Override public void sendKey(int code) { calls.add("key:" + code); }
        @Override public void attachSurface(Surface s, int w, int h, int dpi) { calls.add("attach:" + w + "x" + h); }
        @Override public void detachSurface() { calls.add("detach"); }
        @Override public void sendTouches(int a, int i, int[] ids, float[] xs, float[] ys, int n) { touches++; }
        int count(String c) { int n = 0; for (String s : calls) if (s.equals(c)) n++; return n; }
    }

    private static final class Events implements EmbeddedAaProjection.Events {
        int raised, home;
        @Override public void raiseProjection() { raised++; }
        @Override public void goHome() { home++; }
    }

    private final FakeEngine eng = new FakeEngine();
    private final Events ev = new Events();

    private EmbeddedAaProjection make() {
        EmbeddedAaProjection p = new EmbeddedAaProjection(eng);
        p.setEvents(ev);
        p.onSelected();
        return p;
    }

    @Test
    public void ausenteFicaIndisponivelENaoLiga() {
        eng.present = false;
        EmbeddedAaProjection p = make();
        assertEquals(State.UNAVAILABLE, p.state());
        p.connect();
        assertEquals(State.UNAVAILABLE, p.state());
        assertEquals(0, eng.count("bind"));
        assertFalse(p.simulated());
    }

    @Test
    public void conectaLigaBinderEPedeUsbSoDepoisDeLigado() {
        EmbeddedAaProjection p = make();
        assertEquals(State.IDLE, p.state());
        p.connect();
        assertEquals(State.CONNECTING, p.state());
        assertEquals(0, eng.count("connectUsb"));   // aguarda onServiceConnected
        p.onBound();
        assertEquals(1, eng.count("connectUsb"));
        p.onEngineState(EngineState.CONNECTING, "Handshake com o telefone");
        assertEquals(State.CONNECTING, p.state());
        p.onEngineState(EngineState.RUNNING, "");
        assertEquals(State.CONNECTED, p.state());
    }

    @Test
    public void bindRecusadoFalha() {
        eng.bindOk = false;
        EmbeddedAaProjection p = make();
        p.connect();
        assertEquals(State.FAILED, p.state());
    }

    @Test
    public void erroDoMotorViraFailedEIdleSemDesejoViraDisconnected() {
        EmbeddedAaProjection p = make();
        p.connect();
        p.onBound();
        p.onEngineState(EngineState.ERROR, "O telefone recusou o modo acessório");
        assertEquals(State.FAILED, p.state());
        p.onEngineState(EngineState.RUNNING, "");
        p.onEngineState(EngineState.IDLE, "Sessão terminou");
        assertEquals(State.DISCONNECTED, p.state());
    }

    @Test
    public void semTelefoneContinuaConectandoEnquantoDesejado() {
        EmbeddedAaProjection p = make();
        p.connect();
        p.onBound();
        p.onEngineState(EngineState.IDLE, "Nenhum telefone USB encontrado");   // o motor tenta de novo sozinho
        assertEquals(State.CONNECTING, p.state());
        assertTrue(p.detail().contains("Nenhum telefone"));
    }

    @Test
    public void mortoDoProcessoAaVoltaHomeSemCrashERealigaSobDemanda() {
        EmbeddedAaProjection p = make();
        p.connect();
        p.onBound();
        p.onEngineState(EngineState.RUNNING, "");
        p.onEngineDied();
        assertEquals(State.DISCONNECTED, p.state());
        assertEquals(1, ev.home);
        assertEquals(1, eng.count("unbind"));
        assertFalse(p.wantsSurface());
        p.onEngineDied();   // segunda notificação (Binder + onServiceDisconnected): sem efeito colateral de estado
        assertEquals(State.DISCONNECTED, p.state());
        p.connect();        // religa sob demanda
        assertEquals(2, eng.count("bind"));
        assertEquals(State.CONNECTING, p.state());
        p.onBound();
        assertEquals(2, eng.count("connectUsb"));
    }

    @Test
    public void mortoDuranteIdleNaoViraDesconectado() {
        EmbeddedAaProjection p = make();
        p.onEngineDied();
        assertEquals(State.IDLE, p.state());
    }

    @Test
    public void sairDoAndroidAutoVoltaHomeESemReconectar() {
        EmbeddedAaProjection p = make();
        p.connect();
        p.onBound();
        p.onEngineState(EngineState.RUNNING, "");
        p.onEngineHome(EngineState.HOME_APP);
        assertEquals(1, ev.home);
        p.onEngineState(EngineState.IDLE, "Sessão encerrada");
        assertEquals(State.DISCONNECTED, p.state());   // desejo apagado: não volta a CONNECTING
    }

    @Test
    public void superficieSoComSessaoOuHandshakeAguardando() {
        EmbeddedAaProjection p = make();
        p.connect();
        p.onBound();
        assertFalse(p.wantsSurface());
        p.onEngineState(EngineState.CONNECTING, "Aguardando a tela do Shell");
        p.onEngineProjectionRequested();
        assertTrue(p.wantsSurface());
        assertEquals(1, ev.raised);
        p.onEngineState(EngineState.RUNNING, "");
        assertTrue(p.wantsSurface());
        p.onEngineState(EngineState.IDLE, "fim");
        assertFalse(p.wantsSurface());
    }

    @Test
    public void reEsconderSoPausaEDescartaToque() {
        EmbeddedAaProjection p = make();
        p.connect();
        p.onBound();
        p.onEngineState(EngineState.RUNNING, "");
        p.sendTouches(0, 0, new int[] {0}, new float[] {1}, new float[] {1}, 1);
        assertEquals(1, eng.touches);
        p.onReverse(true);
        assertTrue(p.isSuspended());
        assertEquals(1, eng.count("reverse:true"));
        assertEquals(State.CONNECTED, p.state());      // não derruba a sessão
        p.sendTouches(0, 0, new int[] {0}, new float[] {1}, new float[] {1}, 1);
        assertEquals(1, eng.touches);
        p.onEngineProjectionRequested();               // navegação pede foco com ré ativa: não traz a tela
        assertEquals(0, ev.raised);
        p.onReverse(true);                              // idempotente
        assertEquals(1, eng.count("reverse:true"));
        p.onReverse(false);
        assertFalse(p.isSuspended());
        assertEquals(1, eng.count("reverse:false"));
    }

    @Test
    public void reAntesDeLigarEhAplicadaAoLigar() {
        EmbeddedAaProjection p = make();
        p.onReverse(true);
        assertEquals(0, eng.count("reverse:true"));    // sem Binder: nada a chamar
        p.connect();
        p.onBound();
        assertEquals(1, eng.count("reverse:true"));
    }

    @Test
    public void desconectarEDeselecionarLiberamBinder() {
        EmbeddedAaProjection p = make();
        p.connect();
        p.onBound();
        p.onEngineState(EngineState.RUNNING, "");
        p.disconnect();
        assertEquals(1, eng.count("disconnect"));
        assertEquals(State.DISCONNECTED, p.state());
        p.onDeselected();
        assertEquals(1, eng.count("unbind"));
    }

    @Test
    public void reverseSoComSinalConfirmado() {
        VehicleSnapshot s = new VehicleSnapshot();
        s.reverse = true;
        assertTrue(AaSignals.reverseActive(s));
        s.stale.add("reverse");
        assertFalse(AaSignals.reverseActive(s));
        VehicleSnapshot t = new VehicleSnapshot();
        t.reverse = true;
        t.noData.add(VehicleSnapshot.ALL_SIGNALS);
        assertFalse(AaSignals.reverseActive(t));
        VehicleSnapshot u = new VehicleSnapshot();
        assertFalse(AaSignals.reverseActive(u));       // ré desconhecida: não esconde
        assertFalse(AaSignals.reverseActive(null));
    }

    @Test
    public void escalaDeToqueDaViewParaASurface() {
        assertEquals(512f, AaTouch.scale(256f, 500, 1000), 0.001f);     // surface maior
        assertEquals(100f, AaTouch.scale(200f, 1000, 500), 0.001f);     // surface menor
        assertEquals(300f, AaTouch.scale(300f, 1024, 1024), 0.001f);    // 1:1
        assertEquals(0f, AaTouch.scale(-5f, 1024, 1024), 0.001f);       // limita
        assertEquals(1024f, AaTouch.scale(2000f, 1024, 1024), 0.001f);
        assertEquals(40f, AaTouch.scale(40f, 0, 0), 0.001f);            // sem tamanho: não divide por zero
    }

    @Test
    public void constantesEspelhamOContratoDoMotor() {
        // os literais do backend (sem dependência do módulo) precisam bater com EngineState
        assertEquals(EngineState.IDLE, 0);
        assertEquals(EngineState.CONNECTING, 1);
        assertEquals(EngineState.RUNNING, 2);
        assertEquals(EngineState.ERROR, 3);
        assertEquals(EngineState.SUSPEND_REVERSE, 1);
        assertEquals(EngineState.SUSPEND_CALL, 2);
    }

    @Test
    public void selecaoNuncaAutomaticaNemPresaEmIndisponivel() {
        FakeEngine absent = new FakeEngine();
        absent.present = false;
        EmbeddedAaProjection emb = new EmbeddedAaProjection(eng);
        ProjectionHub hub = new ProjectionHub(() -> 0, new UnavailableProjection(),
                new OpenHeadunitProjection(new OhuAbsent()), emb);
        hub.selectBest();                                        // OHU ausente e motor presente: o motor NÃO entra sozinho
        assertSame(hub.backends().get(0), hub.active());
        assertSame(emb, hub.embedded());
        assertTrue(hub.select(EmbeddedAaProjection.ID));        // só por escolha explícita
        assertSame(emb, hub.activeEmbedded());
        assertNotSame(hub.backends().get(0), hub.active());
        hub.select("unavailable");
        assertEquals(1, eng.count("unbind"));                   // trocar de projeção solta o Binder (:aa pode morrer)
        EmbeddedAaProjection gone = new EmbeddedAaProjection(absent);
        assertEquals(State.UNAVAILABLE, gone.state());
    }

    private static final class OhuAbsent implements OpenHeadunitProjection.Control {
        @Override public OpenHeadunitProjection.Presence presence() { return OpenHeadunitProjection.Presence.ABSENT; }
        @Override public boolean send(String a, String... e) { return false; }
        @Override public void query(OpenHeadunitProjection.QueryCallback cb) { }
        @Override public void listen(OpenHeadunitProjection.SessionSink sink) { }
    }
}
