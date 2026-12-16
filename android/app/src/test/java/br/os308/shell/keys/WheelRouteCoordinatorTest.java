package br.os308.shell.keys;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import android.view.KeyEvent;

import br.os308.shell.keys.WheelEvent.LogicalKey;
import br.os308.shell.keys.WheelEvent.Phase;
import br.os308.shell.keys.WheelEvent.Provenance;
import br.os308.shell.keys.WheelEvent.Role;
import br.os308.shell.keys.WheelEvent.Source;
import br.os308.shell.keys.WheelGestureInterpreter.Gesture;
import br.os308.shell.keys.WheelRouteCoordinator.Decision;
import br.os308.shell.keys.WheelRouteCoordinator.Destination;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class WheelRouteCoordinatorTest {
    private long nowMs;
    private final WheelEventNormalizer normalizer = new WheelEventNormalizer(SteeringKeyMap.production());
    private final List<Decision> observed = new ArrayList<>();
    private final WheelRouteCoordinator coordinator = new WheelRouteCoordinator(() -> nowMs, observed::add);

    @Test public void curtoEmAaGeraUmaAcaoERegistraLatenciaDesdePrimeiroEvento() {
        Gesture gesture = mediaGesture(5, 1_000);
        nowMs = 1_475;
        Decision decision = coordinator.route(gesture, Role.AA, false, false, false);
        assertEquals(Destination.AA, decision.destino);
        assertEquals("NEXT", decision.actionId);
        assertEquals(1, decision.actionCount);
        assertEquals(Source.NWD_BROADCAST, decision.origem);
        assertEquals(LogicalKey.NEXT, decision.logicalKey);
        assertSame(gesture, decision.gesto);
        assertEquals(475L, decision.latenciaMs);
        assertNull(decision.motivoDescarte);
        assertSame(decision, observed.get(0));
        assertEquals(observed, coordinator.recentDecisions());
    }

    @Test public void duploDoExemploSinteticoGeraDuasAcoesNoMesmoDestino() {
        Gesture gesture = mediaGesture(5, 100_000, 100_180);
        nowMs = 100_630;
        Decision decision = coordinator.route(gesture, Role.AA, false, false, false);
        assertEquals(Destination.AA, decision.destino);
        assertEquals("NEXT", decision.actionId);
        assertEquals(2, decision.actionCount);
        assertEquals(630L, decision.latenciaMs);
        assertEquals(1, observed.size());
    }

    @Test public void volumeMudoETelefoneSempreFicamNoNativo() {
        for (Role role : Role.values()) {
            for (int code : new int[] {KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN,
                    KeyEvent.KEYCODE_MUTE, KeyEvent.KEYCODE_CALL, KeyEvent.KEYCODE_ENDCALL}) {
                nowMs = 1_000;
                Decision decision = coordinator.route(nativeGesture(code), role, true, true, true);
                assertPassthrough(null, decision);
                assertEquals(0L, decision.latenciaMs);
            }
        }
    }

    @Test public void chamadaEReBloqueiamAcoesDoShellAntesDeConsultarVinculo() {
        WheelRouteCoordinator guarded = new WheelRouteCoordinator(() -> nowMs,
                (key, gesture, role) -> { throw new AssertionError("Vínculo não deveria ser consultado"); },
                observed::add);
        Gesture next = mediaGesture(5, 1_000);
        nowMs = 1_450;
        assertPassthrough("CALL_PRIORITY", guarded.route(next, Role.CALL, false, false, false));
        assertPassthrough("CALL_PRIORITY", guarded.route(next, Role.AA, true, false, false));
        assertPassthrough("REVERSE_PRIORITY", guarded.route(next, Role.AA, false, true, false));
        assertEquals(3, observed.size());
    }

    @Test public void a2dpConectadoBloqueiaNextPreviousMasPreservaPlayPauseEmAa() {
        nowMs = 1_450;
        for (int code : new int[] {5, 6}) {
            assertPassthrough("NATIVE_A2DP_TRACK_OWNER",
                    coordinator.route(mediaGesture(code, 1_000), Role.AA, false, false, true));
        }
        Decision playPause = coordinator.route(mediaGesture(7, 1_000), Role.AA, false, false, true);
        assertEquals(Destination.AA, playPause.destino);
        assertEquals("PLAY_PAUSE", playPause.actionId);
    }

    @Test public void fmEBtFicamNoNativoELocalTemDestinoProprio() {
        Gesture previous = mediaGesture(6, 1_000);
        nowMs = 1_450;
        assertPassthrough("NATIVE_MEDIA_OWNER", coordinator.route(previous, Role.FM, false, false, false));
        assertPassthrough("NATIVE_MEDIA_OWNER", coordinator.route(previous, Role.BT_NATIVE, false, false, true));
        Decision local = coordinator.route(previous, Role.LOCAL, false, false, false);
        assertEquals(Destination.LOCAL, local.destino);
        assertEquals("PREVIOUS", local.actionId);
        assertEquals(1, local.actionCount);
        assertEquals(Destination.NONE, coordinator.route(previous, Role.UNKNOWN, false, false, false).destino);
    }

    @Test public void longSemAcaoPadraoAceitaVinculoConfigurado() {
        Gesture gesture = mediaGesture(5, 1_000, 1_185, 1_370);
        nowMs = 1_820;
        Decision unbound = coordinator.route(gesture, Role.AA, false, false, false);
        assertEquals(Destination.NONE, unbound.destino);
        assertEquals("NO_BINDING", unbound.motivoDescarte);
        assertEquals(0, unbound.actionCount);

        WheelRouteCoordinator custom = new WheelRouteCoordinator(() -> nowMs, (key, g, role) -> {
            assertEquals(LogicalKey.NEXT, key);
            assertSame(gesture, g);
            assertEquals(Role.AA, role);
            return "VOICE";
        }, null);
        Decision bound = custom.route(gesture, Role.AA, false, false, false);
        assertEquals(Destination.AA, bound.destino);
        assertEquals("VOICE", bound.actionId);
        assertEquals(1, bound.actionCount);
    }

    @Test public void historicoMantemUltimas64EDiagnosticoRecebeTodas() {
        Gesture gesture = mediaGesture(5, 1_000);
        for (int i = 0; i < 66; i++) {
            nowMs = 1_450 + i;
            coordinator.route(gesture, Role.AA, false, false, false);
        }
        List<Decision> history = coordinator.recentDecisions();
        assertEquals(66, observed.size());
        assertEquals(64, history.size());
        assertEquals(observed.subList(2, 66), history);
        history.clear();
        assertEquals(64, coordinator.recentDecisions().size());
    }

    private static void assertPassthrough(String reason, Decision decision) {
        assertEquals(Destination.NATIVE_PASSTHROUGH, decision.destino);
        assertEquals(reason, decision.motivoDescarte);
        assertNull(decision.actionId);
        assertEquals(0, decision.actionCount);
    }

    private Gesture mediaGesture(int code, long... times) {
        WheelGestureInterpreter interpreter = new WheelGestureInterpreter(() -> nowMs);
        for (long time : times) {
            interpreter.onEvent(normalizer.fromNwd(code, SteeringKeyMap.TYPE_STEERING, time,
                    Provenance.SYNTHETIC, Role.AA).event);
        }
        return interpreter.flush(times[times.length - 1] + WheelGestureInterpreter.GROUP_WINDOW_MS).get(0);
    }

    private Gesture nativeGesture(int code) {
        WheelGestureInterpreter interpreter = new WheelGestureInterpreter(() -> nowMs);
        WheelEvent event = normalizer.fromAndroid(code, nowMs, Provenance.SYNTHETIC, Role.AA, Phase.DOWN).event;
        return interpreter.onEvent(event).get(0);
    }
}
