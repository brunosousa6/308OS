package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.vehicle.CallGuard;
import br.os308.shell.vehicle.CallState;

/** Política de chamada pura (sem Android, sem tempo real): mapeamento de valores, UNKNOWN, prazo, evento tardio. */
public class CallGuardTest {
    private static final long T = 1_000_000L;

    @Test public void mapeamentoDosValoresBrutos() {
        assertEquals(CallState.IDLE, CallState.fromRaw(0));
        assertEquals(CallState.IDLE, CallState.fromRaw(1));
        assertEquals(CallState.IDLE, CallState.fromRaw(2));
        assertEquals(CallState.RINGING, CallState.fromRaw(3));
        assertEquals(CallState.DIALING, CallState.fromRaw(4));
        assertEquals(CallState.ACTIVE, CallState.fromRaw(5));
        assertEquals(CallState.UNKNOWN, CallState.fromRaw(6));
        assertEquals(CallState.UNKNOWN, CallState.fromRaw(-1));
        assertEquals(CallState.UNKNOWN, CallState.fromRaw(null));
        assertTrue(CallState.RINGING.isCall() && CallState.DIALING.isCall() && CallState.ACTIVE.isCall());
        assertFalse(CallState.IDLE.isCall() || CallState.UNKNOWN.isCall());
    }

    private static final class Count implements CallGuard.Listener {
        int starts, ends;
        @Override public void onCallStart() { starts++; }
        @Override public void onCallEnd() { ends++; }
    }

    @Test public void chamadaPausaEIdleArmaOAssentamentoDe10s() {
        CallGuard g = new CallGuard();
        Count c = new Count();
        g.addListener(c);
        assertFalse(g.paused(T));
        g.onState(CallState.RINGING, T);
        g.onState(CallState.ACTIVE, T + 1000);               // RINGING -> ACTIVE: o mesmo episódio
        assertEquals(1, c.starts);
        assertTrue(g.paused(T + 5000));
        assertEquals(0, g.settleRemainingMs(T + 5000));
        g.onState(CallState.IDLE, T + 60_000);
        assertEquals(1, c.ends);
        assertFalse(g.paused(T + 60_000));
        assertEquals(10_000, g.settleRemainingMs(T + 60_000));
        assertEquals(1, g.settleRemainingMs(T + 69_999));
        assertEquals(0, g.settleRemainingMs(T + 70_000));
        assertEquals(1, g.episodes());
    }

    /** Relógio de teto falso: o teto de UNKNOWN lê ESTE relógio, não o tempo passado a onState/paused. */
    private static final class FakeClock implements br.os308.shell.vehicle.MonoClock {
        long now = T;
        @Override public long nowMs() { return now; }
    }

    @Test public void activeNaoTemTetoMasUnknownTem() {
        FakeClock clk = new FakeClock();
        CallGuard g = new CallGuard(clk);
        final long h3 = 3 * 3_600_000L;
        g.onState(CallState.ACTIVE, T);
        clk.now = T + h3;
        assertTrue("chamada longa é legítima (ACTIVE sem teto, mesmo com o relógio do teto adiantado)", g.paused(T + h3));
        g.onState(CallState.UNKNOWN, T + h3);                        // leitura falhou depois da chamada: mantém
        clk.now = T + h3 + 599_999;
        assertTrue(g.paused(T + h3 + 599_999));
        clk.now = T + h3 + 600_000;
        assertFalse("teto de 10 min contado da entrada em UNKNOWN", g.paused(T + h3 + 600_000));
        assertEquals(1, g.ceilingReleases());
        assertEquals(10_000, g.settleRemainingMs(T + h3 + 600_000));
    }

    @Test public void unknownSemChamadaPreviaNaoBloqueia() {
        CallGuard g = new CallGuard();
        for (int i = 0; i < 5; i++) g.onState(CallState.UNKNOWN, T + i * 1000L);   // chave ausente: nunca suportada
        assertFalse(g.paused(T + 10_000));
        assertEquals(0, g.settleRemainingMs(T + 10_000));
        assertEquals(0, g.episodes());
    }

    @Test public void unknownLogoAposChamadaMantemAteIdleConfirmado() {
        CallGuard g = new CallGuard();
        g.onState(CallState.DIALING, T);
        g.onState(CallState.UNKNOWN, T + 1000);
        g.onState(CallState.UNKNOWN, T + 2000);
        assertTrue(g.paused(T + 2000));
        g.onState(CallState.IDLE, T + 3000);
        assertFalse(g.paused(T + 3000));
        assertEquals(10_000, g.settleRemainingMs(T + 3000));
        g.onState(CallState.UNKNOWN, T + 4000);                       // UNKNOWN depois do IDLE confirmado: livre
        assertFalse(g.paused(T + 4000));
    }

    @Test public void eventoTardioNaoDesfazEstadoMaisNovo() {
        CallGuard g = new CallGuard();
        g.onState(CallState.ACTIVE, 100);
        long idleAt = 100 + CallGuard.LATE_CALL_WINDOW_MS + 1_000;
        g.onState(CallState.IDLE, idleAt);
        long old = idleAt - CallGuard.LATE_CALL_WINDOW_MS - 1;       // mais velha que a janela: ignorada
        assertFalse("leitura de chamada fora da janela chegou depois do IDLE: ignorada", g.onState(CallState.ACTIVE, old));
        assertFalse(g.paused(idleAt + 100));
        assertEquals(1, g.lateEvents());
        assertEquals(CallState.IDLE, g.lastState());
    }

    @Test public void leituraDeChamadaDentroDaJanelaTardiaEAceitaConservadoramente() {
        CallGuard g = new CallGuard();
        g.onState(CallState.ACTIVE, 100);
        long idleAt = 5_000;
        g.onState(CallState.IDLE, idleAt);
        assertFalse(g.paused(idleAt));
        assertTrue("ACTIVE 1 s mais velho que o IDLE (dentro da janela): pausa de novo (pior caso = pausa a mais)",
                g.onState(CallState.ACTIVE, idleAt - 1_000));
        assertTrue(g.paused(idleAt + 1));
        assertEquals(CallState.ACTIVE, g.lastState());
        g.onState(CallState.IDLE, idleAt + 2_000);                   // o próximo IDLE confirmado libera
        assertFalse(g.paused(idleAt + 2_000));
        assertEquals(CallGuard.SETTLE_MS, g.settleRemainingMs(idleAt + 2_000));
    }

    @Test public void leituraDeChamadaMaisVelhaQueAJanelaNaoPausa() {
        CallGuard g = new CallGuard();
        g.onState(CallState.IDLE, 50_000);
        assertFalse(g.onState(CallState.RINGING, 50_000 - CallGuard.LATE_CALL_WINDOW_MS - 1));
        assertFalse(g.paused(50_001));
    }

    @Test public void duasChamadasSeguidasCadaUmaCobraOPrazoDoSeuFim() {
        CallGuard g = new CallGuard();
        Count c = new Count();
        g.addListener(c);
        g.onState(CallState.ACTIVE, T);
        g.onState(CallState.IDLE, T + 1000);
        g.onState(CallState.ACTIVE, T + 5000);                       // antes dos 10 s: a pausa volta
        assertTrue(g.paused(T + 5000));
        assertEquals(0, g.settleRemainingMs(T + 5000));
        g.onState(CallState.IDLE, T + 6000);
        assertEquals(10_000, g.settleRemainingMs(T + 6000));         // contado do FIM da última
        assertEquals(2, c.starts);
        assertEquals(2, c.ends);
    }

    @Test public void ouvinteComDefeitoNaoDerrubaOsOutros() {
        CallGuard g = new CallGuard();
        g.addListener(new CallGuard.Listener() {
            @Override public void onCallStart() { throw new IllegalStateException("x"); }
            @Override public void onCallEnd() { }
        });
        Count c = new Count();
        g.addListener(c);
        g.onState(CallState.ACTIVE, T);
        assertEquals(1, c.starts);
    }
}
