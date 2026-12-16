package br.os308.shell.keys;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.view.KeyEvent;

import br.os308.shell.keys.WheelEvent.LogicalKey;
import br.os308.shell.keys.WheelEvent.Phase;
import br.os308.shell.keys.WheelEvent.Provenance;
import br.os308.shell.keys.WheelEvent.Role;
import br.os308.shell.keys.WheelEvent.Source;
import br.os308.shell.keys.WheelGestureInterpreter.Gesture;
import br.os308.shell.keys.WheelGestureInterpreter.Type;

import java.util.List;

import org.junit.Test;

public class WheelGestureInterpreterTest {
    private long nowMs;
    private final WheelGestureInterpreter interpreter = new WheelGestureInterpreter(() -> nowMs);
    private final WheelEventNormalizer normalizer = new WheelEventNormalizer(SteeringKeyMap.production());

    @Test public void curtoNoFechamentoDaJanela() {
        assertTrue(interpreter.onEvent(nwd(5, 1_000)).isEmpty());
        nowMs = 1_449;
        assertTrue(interpreter.flush().isEmpty());
        nowMs = 1_450;
        Gesture gesture = only(interpreter.flush());
        assertEquals(Type.SHORT, gesture.type);
        assertEquals(1, gesture.eventCount);
        assertEquals(LogicalKey.NEXT, gesture.firstEvent.logicalKey);
        assertTrue(interpreter.flush().isEmpty());
    }

    @Test public void duploDaMesmaRotaDoExemploSintetico() {
        // WHEEL_EXAMPLE_DOUBLE de casos_volante.jsonl.
        assertTrue(interpreter.onEvent(nwd(5, 100_000)).isEmpty());
        assertTrue(interpreter.onEvent(nwd(5, 100_180)).isEmpty());
        assertTrue(interpreter.flush(100_629).isEmpty());
        Gesture gesture = only(interpreter.flush(100_630));
        assertEquals(Type.DOUBLE, gesture.type);
        assertEquals(2, gesture.eventCount);
        assertEquals(Provenance.SYNTHETIC, gesture.firstEvent.provenance);
    }

    @Test public void tresToquesIrregularesSaoMultiMesmoComMediaDe220Ms() {
        assertTrue(interpreter.onEvent(nwd(5, 1_000)).isEmpty());
        assertTrue(interpreter.onEvent(nwd(5, 1_180)).isEmpty());
        assertTrue(interpreter.onEvent(nwd(5, 1_440)).isEmpty());
        Gesture gesture = only(interpreter.flush(1_890));
        assertEquals(Type.MULTI, gesture.type);
        assertEquals(3, gesture.eventCount);
    }

    @Test public void tresToquesRegularesA250MsSaoMulti() {
        interpreter.onEvent(nwd(5, 1_000));
        interpreter.onEvent(nwd(5, 1_250));
        assertTrue(interpreter.onEvent(nwd(5, 1_500)).isEmpty());
        Gesture gesture = only(interpreter.flush(1_950));
        assertEquals(Type.MULTI, gesture.type);
        assertEquals(3, gesture.eventCount);
    }

    @Test public void oitoRepeticoesA185MsGeramUmLong() {
        for (int i = 0; i < 8; i++) {
            WheelEvent event = nwd(5, 1_000 + i * 185);
            assertEquals(Phase.UNKNOWN, event.phase);
            assertTrue(interpreter.onEvent(event).isEmpty());
        }
        assertTrue(interpreter.flush(2_744).isEmpty());
        Gesture gesture = only(interpreter.flush(2_745));
        assertEquals(Type.LONG, gesture.type);
        assertEquals(8, gesture.eventCount);
        assertTrue(interpreter.flush(3_500).isEmpty());
    }

    @Test public void limitesDeMediaEDesvioSaoInclusivos() {
        interpreter.onEvent(nwd(5, 1_000));
        interpreter.onEvent(nwd(5, 1_190));
        interpreter.onEvent(nwd(5, 1_440));
        assertEquals(Type.LONG, only(interpreter.flush(1_890)).type);
    }

    @Test public void duplicataDe30MsNaoEstendeJanela() {
        interpreter.onEvent(nwd(5, 1_000));
        assertTrue(interpreter.onEvent(nwd(5, 1_030)).isEmpty());
        Gesture gesture = only(interpreter.flush(1_450));
        assertEquals(Type.SHORT, gesture.type);
        assertEquals(1, gesture.eventCount);
        assertEquals(1_000L, gesture.lastEventMs);
    }

    @Test public void ecoEntreRotasDoExemploSintetico() {
        // WHEEL_EXAMPLE_CROSS_SOURCE de casos_volante.jsonl.
        interpreter.onEvent(nwd(6, 120_000));
        WheelEventNormalizer.Result echo = normalizer.fromAndroid(KeyEvent.KEYCODE_MEDIA_PREVIOUS,
                120_035, Provenance.SYNTHETIC, Role.AA, Phase.DOWN);
        assertEquals(WheelEventNormalizer.DropReason.DUP_CROSS_ROUTE, echo.dropReason);
        Gesture gesture = only(interpreter.flush(120_450));
        assertEquals(Type.SHORT, gesture.type);
        assertEquals(Source.NWD_BROADCAST, gesture.firstEvent.source);
    }

    @Test public void teclasIntercaladasTemJanelasIndependentes() {
        interpreter.onEvent(nwd(5, 1_000));
        interpreter.onEvent(nwd(6, 1_020));
        interpreter.onEvent(nwd(5, 1_041));
        Gesture previous = only(interpreter.flush(1_470));
        assertEquals(LogicalKey.PREVIOUS, previous.firstEvent.logicalKey);
        assertEquals(Type.SHORT, previous.type);
        Gesture next = only(interpreter.flush(1_491));
        assertEquals(LogicalKey.NEXT, next.firstEvent.logicalKey);
        assertEquals(Type.DOUBLE, next.type);
    }

    @Test public void toqueNoLimiteDaJanelaComecaOutroGrupo() {
        interpreter.onEvent(nwd(5, 1_000));
        Gesture first = only(interpreter.onEvent(nwd(5, 1_450)));
        assertEquals(Type.SHORT, first.type);
        assertEquals(Type.SHORT, only(interpreter.flush(1_900)).type);
    }

    @Test public void volumeMudoETelefoneTemPassthroughImediato() {
        for (int code : new int[] {KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN,
                KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_CALL, KeyEvent.KEYCODE_ENDCALL}) {
            for (long time : new long[] {1_000, 1_030}) {
                WheelEvent event = normalizer.fromAndroid(code, time, Provenance.SYNTHETIC,
                        Role.AA, Phase.DOWN).event;
                Gesture gesture = only(interpreter.onEvent(event));
                assertEquals(Type.NATIVE_PASSTHROUGH, gesture.type);
                assertEquals(event, gesture.firstEvent);
            }
        }
        assertTrue(interpreter.flush(2_000).isEmpty());
    }

    @Test public void solturaAndroidNaoContaComoToque() {
        int code = KeyEvent.KEYCODE_MEDIA_NEXT;
        interpreter.onEvent(normalizer.fromAndroid(code, 1_000, Provenance.SYNTHETIC, Role.AA, Phase.DOWN).event);
        interpreter.onEvent(normalizer.fromAndroid(code, 1_100, Provenance.SYNTHETIC, Role.AA, Phase.UP).event);
        assertEquals(Type.SHORT, only(interpreter.flush(1_450)).type);
    }

    private WheelEvent nwd(int code, long time) {
        return normalizer.fromNwd(code, SteeringKeyMap.TYPE_STEERING, time, Provenance.SYNTHETIC, Role.AA).event;
    }

    private static Gesture only(List<Gesture> gestures) {
        assertEquals(1, gestures.size());
        return gestures.get(0);
    }
}
