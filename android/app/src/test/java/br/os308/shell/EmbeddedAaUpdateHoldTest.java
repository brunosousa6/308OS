package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.Surface;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import br.os308.aaengine.EngineState;
import br.os308.shell.projection.AaUpdateHold;
import br.os308.shell.projection.EmbeddedAaProjection;
import br.os308.shell.projection.ProjectionBackend.State;

/** Retenção de atualização no backend embutido: estado visível, clique explícito, CANCEL, TTL e o caminho limpo inalterado. */
public class EmbeddedAaUpdateHoldTest {

    private static final class FakeEngine implements EmbeddedAaProjection.Engine {
        boolean bound;
        final List<String> calls = new ArrayList<>();
        @Override public boolean present() { return true; }
        @Override public boolean bind(EmbeddedAaProjection t) { calls.add("bind"); bound = true; return true; }
        @Override public void unbind() { calls.add("unbind"); bound = false; }
        @Override public boolean bound() { return bound; }
        @Override public void connectUsb() { calls.add("connectUsb"); }
        @Override public void releaseUpdateHold() { calls.add("releaseHold"); }
        @Override public void disconnect() { calls.add("disconnect"); }
        @Override public void suspendForReverse(boolean on) { }
        @Override public void suspendForCall(boolean on) { }
        @Override public void setNightMode(String m) { }
        @Override public void sendKey(int code) { }
        @Override public void attachSurface(Surface s, int w, int h, int dpi) { }
        @Override public void detachSurface() { }
        @Override public void sendTouches(int a, int i, int[] ids, float[] xs, float[] ys, int n) { }
    }

    /** Relógio e agendador falsos: advance() executa o que venceu, em ordem. */
    private static final class FakeTiming implements EmbeddedAaProjection.Timing {
        long now = 1_000;
        final List<Object[]> tasks = new ArrayList<>();   // {Runnable, Long dueAt}
        @Override public long now() { return now; }
        @Override public void postDelayed(Runnable r, long delayMs) { tasks.add(new Object[] {r, now + delayMs}); }
        @Override public void cancel(Runnable r) {
            for (Iterator<Object[]> it = tasks.iterator(); it.hasNext(); ) if (it.next()[0] == r) it.remove();
        }
        void advance(long ms) {
            now += ms;
            runDue();
        }
        void runDue() {
            boolean ran = true;
            while (ran) {
                ran = false;
                for (Object[] t : new ArrayList<>(tasks)) {
                    if ((Long) t[1] <= now && tasks.remove(t)) { ((Runnable) t[0]).run(); ran = true; }
                }
            }
        }
    }

    private final FakeEngine eng = new FakeEngine();
    private final FakeTiming tm = new FakeTiming();

    private EmbeddedAaProjection make() {
        EmbeddedAaProjection p = new EmbeddedAaProjection(eng, tm);
        p.onSelected();
        return p;
    }

    @Before @After public void limpa() { AaUpdateHold.release(); }

    private static int count(List<String> l, String c) { int n = 0; for (String s : l) if (s.equals(c)) n++; return n; }

    @Test public void mensagemUsaMinutosRestantesArredondadosParaCima() {
        assertEquals("Atualização em preparação — retoma em 10 min", AaUpdateHold.message(AaUpdateHold.TTL_MS));
        assertEquals("Atualização em preparação — retoma em 1 min", AaUpdateHold.message(1));
        assertEquals("Atualização em preparação — retoma em 1 min", AaUpdateHold.message(60_000));
        assertEquals("Atualização em preparação — retoma em 2 min", AaUpdateHold.message(60_001));
        assertEquals("Atualização em preparação — retoma em 1 min", AaUpdateHold.message(0));
        AaUpdateHold.hold(5_000);
        assertEquals(AaUpdateHold.TTL_MS - 100, AaUpdateHold.remainingMs(5_100));
        assertEquals(0L, AaUpdateHold.remainingMs(5_000 + AaUpdateHold.TTL_MS));
    }

    @Test public void connectSobRetencaoPublicaEstadoVisivelENaoLigaNada() {
        EmbeddedAaProjection p = make();
        AaUpdateHold.hold(tm.now);
        p.connect();
        assertEquals(State.IDLE, p.state());
        assertEquals("Atualização em preparação — retoma em 10 min", p.detail());
        assertEquals(0, count(eng.calls, "bind"));
        assertEquals(1, tm.tasks.size());   // retomada agendada para o fim do TTL
    }

    @Test public void cliqueExplicitoLiberaARetencaoELiberaOMotorAntesDoUsb() {
        EmbeddedAaProjection p = make();
        AaUpdateHold.hold(tm.now);
        p.connect();
        p.connectByUser();
        assertFalse(AaUpdateHold.isHeld(tm.now));
        assertEquals(State.CONNECTING, p.state());
        assertEquals(0, tm.tasks.size());
        p.onBound();
        // o :aa é outro processo: a retenção dele cai ANTES de connectUsb (senão o pedido seria descartado lá)
        assertEquals(java.util.Arrays.asList("bind", "releaseHold", "connectUsb"), eng.calls);
    }

    @Test public void cliqueExplicitoComMotorJaLigadoLiberaAntesDoConnectUsb() {
        EmbeddedAaProjection p = make();
        eng.bound = true;
        p.connectByUser();
        assertEquals(java.util.Arrays.asList("releaseHold", "connectUsb"), eng.calls);
    }

    @Test public void fimDoTtlRetomaASessaoDesejadaSozinho() {
        EmbeddedAaProjection p = make();
        AaUpdateHold.hold(tm.now);
        p.connect();   // barrada: fica querendo
        tm.advance(AaUpdateHold.TTL_MS - 1);
        assertEquals(0, count(eng.calls, "bind"));
        assertEquals(State.IDLE, p.state());
        tm.advance(1);
        assertEquals(State.CONNECTING, p.state());
        p.onBound();
        assertEquals(java.util.Arrays.asList("bind", "releaseHold", "connectUsb"), eng.calls);
    }

    @Test public void disparoAntecipadoDoTimerReagendaEmVezDePerderARetomada() {
        EmbeddedAaProjection p = make();
        AaUpdateHold.hold(tm.now);
        p.connect();
        // Handler usa uptime (não conta suspensão): o tique pode vir antes do TTL no relógio elapsed
        for (Object[] t : new ArrayList<>(tm.tasks)) { tm.tasks.remove(t); ((Runnable) t[0]).run(); }
        assertEquals(1, tm.tasks.size());
        assertEquals(0, count(eng.calls, "bind"));
        tm.advance(AaUpdateHold.TTL_MS);
        assertEquals(State.CONNECTING, p.state());
    }

    @Test public void retencaoProrrogadaPorNovoPrepareAdiaARetomada() {
        EmbeddedAaProjection p = make();
        AaUpdateHold.hold(tm.now);
        p.connect();
        tm.advance(AaUpdateHold.TTL_MS / 2);
        AaUpdateHold.hold(tm.now);   // segundo PREPARE
        p.onUpdateHoldStarted();
        tm.advance(AaUpdateHold.TTL_MS / 2);   // venceria o 1o TTL
        assertEquals(0, count(eng.calls, "bind"));
        tm.advance(AaUpdateHold.TTL_MS / 2);
        assertEquals(State.CONNECTING, p.state());
    }

    @Test public void cancelRetomaSoSeAAutoconexaoEstavaDesejada() {
        // com sessão: PREPARE guarda o desejo, o motor encerra, CANCEL reconecta
        EmbeddedAaProjection p = make();
        p.connect();
        p.onBound();
        p.onEngineState(EngineState.RUNNING, "");
        assertEquals(State.CONNECTED, p.state());
        eng.calls.clear();
        AaUpdateHold.hold(tm.now);
        p.onUpdateHoldStarted();
        p.onEngineState(EngineState.IDLE, "Sessão encerrada");   // ByeBye da preparação
        assertEquals(State.DISCONNECTED, p.state());
        assertTrue(p.detail(), p.detail().startsWith("Atualização em preparação"));
        AaUpdateHold.release();
        p.onUpdateHoldReleased();
        tm.runDue();
        assertEquals(State.CONNECTING, p.state());
        assertEquals(1, count(eng.calls, "connectUsb"));
        assertEquals(1, count(eng.calls, "releaseHold"));
    }

    @Test public void cancelSemDesejoDeConexaoNaoConecta() {
        EmbeddedAaProjection p = make();   // IDLE, nunca pediu conexão
        AaUpdateHold.hold(tm.now);
        p.onUpdateHoldStarted();
        AaUpdateHold.release();
        p.onUpdateHoldReleased();
        tm.runDue();
        assertEquals(State.IDLE, p.state());
        assertEquals(0, count(eng.calls, "bind"));
    }

    @Test public void desconectarDoUsuarioCancelaARetomada() {
        EmbeddedAaProjection p = make();
        AaUpdateHold.hold(tm.now);
        p.connect();
        p.disconnect();
        assertEquals(0, tm.tasks.size());
        tm.advance(AaUpdateHold.TTL_MS);
        assertEquals(0, count(eng.calls, "bind"));
    }

    @Test public void trocarDeProjecaoCancelaARetomada() {
        EmbeddedAaProjection p = make();
        AaUpdateHold.hold(tm.now);
        p.connect();
        p.onDeselected();
        assertEquals(0, tm.tasks.size());
        tm.advance(AaUpdateHold.TTL_MS);
        assertEquals(0, count(eng.calls, "bind"));
    }

    @Test public void retencaoQueComecaDuranteALigacaoDoBinderNaoAbreOUsb() {
        EmbeddedAaProjection p = make();
        p.connect();   // sem retenção: liga o Binder
        AaUpdateHold.hold(tm.now);
        p.onBound();
        assertEquals(0, count(eng.calls, "connectUsb"));
        assertEquals(State.IDLE.equals(p.state()) || State.DISCONNECTED.equals(p.state()), true);
        assertTrue(p.detail(), p.detail().startsWith("Atualização em preparação"));
    }

    @Test public void caminhoLimpoNaoMudou() {
        EmbeddedAaProjection p = make();
        p.connect();
        p.onBound();
        p.onEngineState(EngineState.RUNNING, "");
        // sem retenção nada de liberação do :aa, nada agendado
        assertEquals(java.util.Arrays.asList("bind", "connectUsb"), eng.calls);
        assertEquals(0, tm.tasks.size());
        assertEquals(State.CONNECTED, p.state());
    }
}
