package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.view.Surface;

import org.junit.Test;

import br.os308.aaengine.EngineState;
import br.os308.shell.projection.EmbeddedAaProjection;
import br.os308.shell.projection.ProjectionBackend.State;

/**
 * Callback TARDIO do motor depois da morte do :aa (risco levantado na frente A): o Binder entrega onState(RUNNING) já na fila
 * da thread principal quando o processo morre. Em produção o AndroidAaEngine.post() descarta se {@code live == null}; este
 * teste prova a mesma garantia na própria máquina de estados (defesa em profundidade): sem Binder ligado nenhuma notificação
 * do motor pode virar CONNECTED/CONNECTING/FAILED.
 */
public class AaStaleEngineCallbackTest {

    private static final class Eng implements EmbeddedAaProjection.Engine {
        boolean bound;
        @Override public boolean present() { return true; }
        @Override public boolean bind(EmbeddedAaProjection t) { bound = true; return true; }
        @Override public void unbind() { bound = false; }
        @Override public boolean bound() { return bound; }
        @Override public void connectUsb() { }
        @Override public void releaseUpdateHold() { }
        @Override public void disconnect() { }
        @Override public void suspendForReverse(boolean on) { }
        @Override public void suspendForCall(boolean on) { }
        @Override public void setNightMode(String m) { }
        @Override public void sendKey(int code) { }
        @Override public void attachSurface(Surface s, int w, int h, int dpi) { }
        @Override public void detachSurface() { }
        @Override public void sendTouches(int a, int i, int[] ids, float[] xs, float[] ys, int n) { }
    }

    private static EmbeddedAaProjection live(Eng e) {
        EmbeddedAaProjection p = new EmbeddedAaProjection(e);
        p.onSelected();
        p.connect();
        p.onBound();
        p.onEngineState(EngineState.RUNNING, "");
        assertEquals(State.CONNECTED, p.state());
        return p;
    }

    @Test public void runningTardioDepoisDaMorteNaoViraConnectedSemMotor() {
        Eng e = new Eng();
        EmbeddedAaProjection p = live(e);
        p.onEngineDied();
        assertEquals(State.DISCONNECTED, p.state());
        p.onEngineState(EngineState.RUNNING, "");          // callback velho que já estava na fila da main
        assertEquals("sem Binder não pode estar CONNECTED", State.DISCONNECTED, p.state());
        assertFalse(p.wantsSurface());
    }

    @Test public void connectingEErrorTardiosDepoisDaMorteSaoIgnorados() {
        Eng e = new Eng();
        EmbeddedAaProjection p = live(e);
        p.onEngineDied();
        p.onEngineState(EngineState.CONNECTING, "velho");
        assertEquals(State.DISCONNECTED, p.state());
        p.onEngineState(EngineState.ERROR, "velho");
        assertEquals(State.DISCONNECTED, p.state());
        p.onEngineState(EngineState.IDLE, "velho");
        assertEquals(State.DISCONNECTED, p.state());
    }

    @Test public void notificacaoLegitimaDeOutraSessaoAindaFunciona() {
        Eng e = new Eng();
        EmbeddedAaProjection p = live(e);
        p.onEngineDied();
        p.onEngineState(EngineState.RUNNING, "");           // tardio, ignorado
        p.connect();                                        // religa sob demanda
        p.onBound();
        p.onEngineState(EngineState.RUNNING, "");
        assertEquals(State.CONNECTED, p.state());
    }
}
