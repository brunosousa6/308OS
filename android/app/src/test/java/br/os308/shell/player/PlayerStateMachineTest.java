package br.os308.shell.player;

import static br.os308.shell.player.PlayerStateMachine.Engine;
import static br.os308.shell.player.PlayerStateMachine.Phase;
import static org.junit.Assert.*;

import org.junit.Test;

public class PlayerStateMachineTest {
    @Test public void normalDspFlow() {
        PlayerStateMachine m = new PlayerStateMachine();
        assertEquals(Phase.IDLE, m.phase());
        assertFalse(m.dspActive());
        m.begin(true);
        assertEquals(Phase.PREPARING, m.phase());
        assertEquals(Engine.DSP, m.engine());
        assertFalse("DSP só conta ativo com faixa pronta", m.dspActive());
        assertTrue(m.onPrepared());
        assertTrue(m.prepared());
        assertTrue(m.dspActive());
        assertTrue(m.play());
        assertTrue(m.playing());
        assertTrue(m.pause());
        assertFalse(m.playing());
        assertTrue(m.play());
        assertTrue(m.onEnded());
        assertEquals(Phase.ENDED, m.phase());
        assertFalse(m.dspActive());
        m.stop();
        assertEquals(Engine.NONE, m.engine());
        assertNull(m.dspNote());
    }

    @Test public void fallbackIsMarkedAndNeverShowsDspActive() {
        PlayerStateMachine m = new PlayerStateMachine();
        m.begin(true);
        assertTrue(m.onDspFallback("6 canais"));
        assertEquals(Engine.FALLBACK, m.engine());
        assertTrue(m.dspNote().startsWith("DSP indisponível para esta faixa"));
        assertTrue(m.dspNote().contains("6 canais"));
        assertTrue(m.onPrepared());
        assertFalse("fallback nunca mostra DSP ativo", m.dspActive());
        assertTrue(m.play());
        assertFalse(m.dspActive());
        assertNotNull(m.dspNote());
    }

    @Test public void midTrackFallbackReturnsToPreparing() {
        PlayerStateMachine m = new PlayerStateMachine();
        m.begin(true);
        m.onPrepared();
        m.play();
        assertTrue(m.onMidTrackFallback("erro do codec"));
        assertEquals(Phase.PREPARING, m.phase());
        assertEquals(Engine.FALLBACK, m.engine());
        assertFalse(m.dspActive());
        assertFalse("segundo fallback não sobrescreve", m.onMidTrackFallback("outro"));
    }

    @Test public void dspDisabledGoesStraightToFallbackWithNote() {
        PlayerStateMachine m = new PlayerStateMachine();
        m.begin(false);
        assertEquals(Engine.FALLBACK, m.engine());
        assertNotNull(m.dspNote());
        m.onPrepared();
        assertFalse(m.dspActive());
    }

    @Test public void staleEventsAreIgnored() {
        PlayerStateMachine m = new PlayerStateMachine();
        assertFalse(m.onPrepared());                 // sem faixa
        assertFalse(m.onEnded());
        assertFalse(m.onDspFallback("x"));
        m.begin(true);
        m.onPrepared();
        assertFalse("onPrepared repetido", m.onPrepared());
        assertFalse("fallback depois de pronto só pelo caminho mid-track", m.onDspFallback("x"));
        m.begin(true);                               // nova faixa zera a nota
        assertNull(m.dspNote());
        m.onFailed();
        assertEquals(Phase.FAILED, m.phase());
        assertFalse(m.play());
    }
}
