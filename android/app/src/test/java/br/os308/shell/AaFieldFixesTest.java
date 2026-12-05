package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.Surface;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import br.os308.aaengine.EngineState;
import br.os308.shell.projection.AaMicPermission;
import br.os308.shell.projection.EmbeddedAaProjection;
import br.os308.shell.projection.ProjectionBackend;
import br.os308.shell.projection.ProjectionBackend.State;
import br.os308.shell.projection.UsbPhone;
import br.os308.shell.projection.UsbPhone.Mode;

/** Correções de campo 2026-12-04: pedido de microfone na autoconexão e cartão da Home acompanhando o motor. */
public class AaFieldFixesTest {
    // ---- microfone: uma vez por sessão, negação respeitada ----------------------------------------------------------------

    @Test public void autoconexaoPedeMicUmaVezPorSessao() {
        AaMicPermission p = new AaMicPermission();
        assertTrue(p.shouldRequestAuto(25, false));
        assertTrue(p.askedThisSession());
        assertFalse("negado: não insiste a cada plug/reabrir", p.shouldRequestAuto(25, false));
        assertFalse(p.shouldRequestAuto(25, false));
    }

    @Test public void concedidoOuApiAntigaNaoPede() {
        AaMicPermission p = new AaMicPermission();
        assertFalse(p.shouldRequestAuto(25, true));
        assertFalse("concedido não consome o pedido", p.askedThisSession());
        assertFalse(p.shouldRequestAuto(22, false));
        assertFalse(p.shouldRequestManual(22, false));
        assertTrue("revogada depois: ainda pede uma vez", p.shouldRequestAuto(25, false));
    }

    @Test public void toqueEmConectarPodePedirDeNovoEBloqueiaAutoconexao() {
        AaMicPermission p = new AaMicPermission();
        assertTrue(p.shouldRequestAuto(25, false));
        assertTrue("ação explícita do usuário", p.shouldRequestManual(25, false));
        assertFalse(p.shouldRequestManual(25, true));
        AaMicPermission q = new AaMicPermission();
        assertTrue(q.shouldRequestManual(25, false));
        assertFalse("o manual já contou como pedido da sessão", q.shouldRequestAuto(25, false));
    }

    @Test public void codigoDoPedidoEhEstavel() { assertEquals(3082, AaMicPermission.REQ_CODE); }

    // ---- cartão da Home: estado -> texto ---------------------------------------------------------------------------------

    @Test public void cartaoRefleteCadaEstadoDoMotor() {
        assertEquals("Projetando", UsbPhone.embeddedSubtitle(State.CONNECTED, "Android Auto em execução no motor embutido.", Mode.ACCESSORY));
        assertEquals("Conectando · Handshake com o telefone", UsbPhone.embeddedSubtitle(State.CONNECTING, "Handshake com o telefone", Mode.ACCESSORY));
        assertEquals("Conectando · Ligando ao motor Android Auto (:aa)", UsbPhone.embeddedSubtitle(State.CONNECTING, "Ligando ao motor Android Auto (:aa)...", Mode.NONE));
        assertEquals("Conectando · nenhum celular detectado por usb", UsbPhone.embeddedSubtitle(State.CONNECTING, "", Mode.NONE));
        assertEquals("Erro · O telefone recusou o modo acessório", UsbPhone.embeddedSubtitle(State.FAILED, "O telefone recusou o modo acessório", Mode.PHONE));
        assertEquals("Erro no motor Android Auto", UsbPhone.embeddedSubtitle(State.FAILED, null, Mode.PHONE));
        assertEquals("Sessão encerrada · Celular conectado (USB)", UsbPhone.embeddedSubtitle(State.DISCONNECTED, "x", Mode.PHONE));
        assertEquals("Sessão encerrada · Nenhum celular detectado por USB", UsbPhone.embeddedSubtitle(State.DISCONNECTED, "x", Mode.NONE));
        assertEquals("Pronto · Celular conectado (USB)", UsbPhone.embeddedSubtitle(State.IDLE, "Motor embutido pronto. Só USB.", Mode.PHONE));
        assertEquals("Motor embutido indisponível", UsbPhone.embeddedSubtitle(State.UNAVAILABLE, "", Mode.NONE));
    }

    @Test public void detalheLongoEhTruncadoEUmaLinha() {
        String s = UsbPhone.embeddedSubtitle(State.FAILED, "linha um\nlinha dois muito longa muito longa muito longa muito longa muito longa", Mode.NONE);
        assertFalse(s.contains("\n"));
        assertTrue(s.length() <= "Erro · ".length() + 56);
        assertTrue(s.endsWith("…"));
    }

    @Test public void duasArgumentosMantemCompatibilidade() {
        assertEquals("Projetando", UsbPhone.embeddedSubtitle(State.CONNECTED, Mode.NONE));
        assertEquals("Conectando", UsbPhone.embeddedSubtitle(State.CONNECTING, Mode.PHONE));
    }

    // ---- ouvinte do backend: cada mudança notifica; remoção para de notificar -----------------------------------------------

    private static final class Eng implements EmbeddedAaProjection.Engine {
        @Override public boolean present() { return true; }
        @Override public boolean bind(EmbeddedAaProjection t) { return true; }
        @Override public void unbind() { }
        @Override public boolean bound() { return true; }
        @Override public void connectUsb() { }
        @Override public void releaseUpdateHold() { }
        @Override public void disconnect() { }
        @Override public void suspendForReverse(boolean on) { }
        @Override public void suspendForCall(boolean on) { }
        @Override public void setNightMode(String mode) { }
        @Override public void sendKey(int code) { }
        @Override public void attachSurface(Surface s, int w, int h, int dpi) { }
        @Override public void detachSurface() { }
        @Override public void sendTouches(int a, int ai, int[] ids, float[] xs, float[] ys, int c) { }
    }

    @Test public void ouvinteRecebeCadaEstadoERemocaoParaDeNotificar() {
        EmbeddedAaProjection p = new EmbeddedAaProjection(new Eng());
        p.onSelected();
        final List<String> seen = new ArrayList<>();
        ProjectionBackend.Listener l = (s, d) -> seen.add(UsbPhone.embeddedSubtitle(s, d, Mode.ACCESSORY));
        p.addListener(l);
        p.onEngineState(EngineState.CONNECTING, "Handshake com o telefone");
        p.onEngineState(EngineState.RUNNING, "");
        p.onEngineState(EngineState.ERROR, "falhou");
        assertEquals(3, seen.size());
        assertEquals("Conectando · Handshake com o telefone", seen.get(0));
        assertEquals("Projetando", seen.get(1));
        assertEquals("Erro · falhou", seen.get(2));
        p.removeListener(l);
        p.onEngineState(EngineState.CONNECTING, "outro");
        assertEquals(3, seen.size());
    }
}
