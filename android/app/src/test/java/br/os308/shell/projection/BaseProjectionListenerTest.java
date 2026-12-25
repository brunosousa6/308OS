package br.os308.shell.projection;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** O mesmo ouvinte registrado duas vezes recebe um aviso só e sai com uma remoção (senão a tela antiga ficava presa). */
public class BaseProjectionListenerTest {
    @Test public void registroRepetidoNaoDuplicaNemVaza() {
        BaseProjection p = projection();
        int[] n = {0};
        ProjectionBackend.Listener l = (s, d) -> n[0]++;
        p.addListener(l);
        p.addListener(l);
        p.set(ProjectionBackend.State.CONNECTING, "a");
        assertEquals(1, n[0]);
        p.removeListener(l);
        p.set(ProjectionBackend.State.CONNECTED, "b");
        assertEquals(1, n[0]);
    }

    private static BaseProjection projection() { 
        return new BaseProjection(ProjectionBackend.State.IDLE, "") {
            @Override public String id() { return "t"; }
            @Override public String label() { return "t"; }
            @Override public boolean simulated() { return true; }
            @Override public void connect() {}
            @Override public void disconnect() {}
        };
    }
}
