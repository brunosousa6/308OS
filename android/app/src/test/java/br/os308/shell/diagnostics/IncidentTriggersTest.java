package br.os308.shell.diagnostics;

import android.bluetooth.BluetoothAdapter;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import br.os308.shell.diagnostics.IncidentTriggers.Kind;
import br.os308.shell.media.NwdMediaDecode.A2dp;
import br.os308.shell.projection.ProjectionBackend.State;
import br.os308.shell.vehicle.ObdCause;
import br.os308.shell.vehicle.ObdLinkState;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Testes JVM (C15) da parte pura dos gatilhos automáticos: debounce de 60 s POR gatilho e detecção por
 * BORDA (transição), nunca por nível. {@code sample()}/{@code centralActive()} leem fontes Android
 * (BluetoothAdapter, Settings.System) e ficam fora do JVM; simulado nunca dispara gatilho real.
 */
public class IncidentTriggersTest {

    private static final class Log implements IncidentTriggers.Sink {
        final List<Kind> kinds = new ArrayList<Kind>();
        final List<String> sources = new ArrayList<String>();
        boolean accept = true;

        @Override public boolean trigger(Kind kind, String source) {
            if (!accept) return false;
            kinds.add(kind);
            sources.add(source);
            return true;
        }
    }

    private final Log log = new Log();
    private final IncidentTriggers triggers = new IncidentTriggers(log);

    private int count(Kind kind) {
        int total = 0;
        for (Kind fired : log.kinds) if (fired == kind) total++;
        return total;
    }

    @Test public void debounceDeSessentaSegundosPorGatilhoERecusaNaoBloqueia() {
        assertEquals(60_000L, IncidentTriggers.DEBOUNCE_MS);
        assertTrue(triggers.fire(Kind.MANUAL, "shell", 0));
        assertFalse("dentro da janela de 60 s o mesmo gatilho é engolido", triggers.fire(Kind.MANUAL, "shell", 59_999));
        assertTrue(triggers.fire(Kind.MANUAL, "shell", 60_000));
        assertEquals(2, count(Kind.MANUAL));
        // gatilho recusado pelo coletor não ocupa o debounce: a próxima tentativa pode passar
        log.accept = false;
        assertFalse(triggers.fire(Kind.BT_DISCONNECTED, "spp", 60_000));
        log.accept = true;
        assertTrue(triggers.fire(Kind.BT_DISCONNECTED, "spp", 60_000));
    }

    @Test public void timeoutDeObdSoNaBordaDaCausa() {
        triggers.obd(ObdLinkState.CONNECTED, ObdCause.UNKNOWN, true, true, false, 0);
        triggers.obd(ObdLinkState.CONNECTED, ObdCause.CONNECT_TIMEOUT, false, true, false, 1_000);
        assertEquals(1, count(Kind.OBD_TIMEOUT));
        assertEquals("timeout de OBD não vira queda de Bluetooth", 0, count(Kind.BT_DISCONNECTED));
        // mesma causa além do debounce: não re-dispara (borda, não nível)
        triggers.obd(ObdLinkState.CONNECTED, ObdCause.CONNECT_TIMEOUT, false, true, false, 61_000);
        assertEquals(1, count(Kind.OBD_TIMEOUT));
    }

    @Test public void mundoSimuladoResetaOEstadoSemDisparar() {
        triggers.obd(ObdLinkState.CONNECTED, ObdCause.UNKNOWN, true, true, false, 0);
        triggers.obd(ObdLinkState.CONNECTED, ObdCause.CONNECT_TIMEOUT, false, true, true, 1_000);   // simulado: nunca é gatilho real
        assertTrue(log.kinds.isEmpty());
        triggers.obd(ObdLinkState.CONNECTED, ObdCause.CONNECT_TIMEOUT, false, true, false, 2_000);  // real de novo: a borda voltou
        assertEquals(1, count(Kind.OBD_TIMEOUT));
    }

    @Test public void perdaDeSppGeraQuedaBtEObdParadoMasEsperaIntencionalNao() {
        triggers.obd(ObdLinkState.CONNECTED, ObdCause.UNKNOWN, true, true, false, 0);
        triggers.obd(ObdLinkState.RECOVERING, ObdCause.EOF, false, true, false, 1_000);
        assertEquals(1, count(Kind.BT_DISCONNECTED));
        assertEquals(1, count(Kind.OBD_TIMEOUT));
        assertEquals("spp", log.sources.get(0));
        // central em espera (ACC desligado) é intencional: nenhuma captura nova
        triggers.obd(ObdLinkState.STANDBY, ObdCause.STANDBY, false, true, false, 61_000);
        assertEquals(1, count(Kind.BT_DISCONNECTED));
        assertEquals(1, count(Kind.OBD_TIMEOUT));
    }

    @Test public void cicloDoAdaptadorBluetoothGeraReinicioDaPilha() {
        triggers.adapter(BluetoothAdapter.STATE_OFF, 0);   // nunca chegou a ligar: nada a declarar
        assertTrue(log.kinds.isEmpty());
        triggers.adapter(BluetoothAdapter.STATE_ON, 0);
        triggers.adapter(BluetoothAdapter.STATE_OFF, 1_000);
        triggers.adapter(BluetoothAdapter.STATE_ON, 2_000);
        assertEquals(1, count(Kind.BT_DISCONNECTED));
        assertEquals("adaptador_bluetooth", log.sources.get(0));
        assertEquals(1, count(Kind.BT_STACK_RESTART));
        assertEquals("ciclo_adaptador_bluetooth", log.sources.get(1));
    }

    @Test public void quedaDoA2dpGeraQuedaBtEConectandoNaoContaComoLigado() {
        triggers.media(A2dp.CONNECTED, 0);
        triggers.media(A2dp.DISCONNECTED, 1_000);
        assertEquals(1, count(Kind.BT_DISCONNECTED));
        assertEquals("a2dp", log.sources.get(0));
        triggers.media(A2dp.CONNECTING, 61_000);   // em negociação: mantém o estado anterior (desligado)
        triggers.media(A2dp.DISCONNECTED, 62_000);
        assertEquals(1, count(Kind.BT_DISCONNECTED));
        triggers.media(A2dp.PLAYING, 123_000);
        triggers.media(A2dp.DISCONNECTED, 124_000);
        assertEquals(2, count(Kind.BT_DISCONNECTED));
    }

    @Test public void aaSoCapturaQuedaNaoIntencional() {
        triggers.aa(State.CONNECTED, false, 0);
        triggers.aa(State.DISCONNECTED, false, 1_000);
        assertEquals(1, count(Kind.AA_DISCONNECTED));
        assertEquals("android_auto", log.sources.get(0));
        triggers.aa(State.CONNECTED, false, 61_000);
        triggers.aa(State.DISCONNECTED, true, 62_000);   // encerrado pelo próprio Shell: intencional
        assertEquals(1, count(Kind.AA_DISCONNECTED));
        triggers.aa(State.CONNECTED, false, 123_000);
        triggers.aa(State.FAILED, false, 124_000);
        assertEquals(2, count(Kind.AA_DISCONNECTED));
    }

    @Test public void kindsMapeiamParaGatilhosCanonicos() {
        assertSame(IncidentTrigger.OBD_AGE, Kind.OBD_TIMEOUT.existing);
        assertSame(IncidentTrigger.WHEEL_DOUBLE_TAP, Kind.WHEEL_DOUBLE_TAP.existing);
        assertNull(Kind.MANUAL.existing);   // MANUAL é registrado pelo nome no manifesto pelo DiagnosticsHub
        assertEquals("OBD_TIMEOUT", Kind.OBD_TIMEOUT.event);
        assertEquals("BT_DISCONNECTED", Kind.BT_DISCONNECTED.event);
        assertEquals("AA_DISCONNECTED", Kind.AA_DISCONNECTED.event);
        assertNull(Kind.BT_STACK_RESTART.event);   // sem evento próprio no barramento: detecção por ciclo do adaptador
        assertNull(Kind.UNEXPECTED_REBOOT.event);
    }
}
