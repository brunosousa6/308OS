package br.os308.shell.keys;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.KeyEvent;

import br.os308.shell.core.KeyValueStore;
import br.os308.shell.keys.WheelEvent.LogicalKey;
import br.os308.shell.keys.WheelEvent.Provenance;
import br.os308.shell.keys.WheelEvent.Role;
import br.os308.shell.keys.WheelEvent.Source;
import br.os308.shell.keys.WheelGestureInterpreter.Type;
import br.os308.shell.keys.WheelProfileStore.BindingKey;
import br.os308.shell.keys.WheelRouteCoordinator.Decision;
import br.os308.shell.keys.WheelRouteCoordinator.Destination;
import br.os308.shell.media.MediaCommand;
import br.os308.shell.media.MediaCommandRouter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.junit.Test;

public class WheelIntegrationTest {
    private final List<MediaCommand.Action> actions = new ArrayList<>();
    private final List<Decision> decisions = new ArrayList<>();
    private final TreeMap<Long, List<Runnable>> timers = new TreeMap<>();
    private long now;
    private WheelControl.State state = new WheelControl.State(Role.AA, false, false, false);
    private final WheelControl wheel = new WheelControl(new MemoryStore(), () -> now,
            (task, delay) -> timers.computeIfAbsent(now + delay, ignored -> new ArrayList<>()).add(task),
            () -> state, this::deliver, Provenance.SYNTHETIC, decisions::add);
    private final KeyEventAdapter adapter = new KeyEventAdapter(new KeyEventLog(), SteeringKeyMap.production(),
            this::deliver, null, wheel);

    @Test public void fabricaEncaminhaPrimeiroESegundoToqueSemTemporizador() {
        nwd(1_000, 5);
        assertEquals(Collections.singletonList(MediaCommand.Action.NEXT), actions);
        nwd(1_180, 5);
        assertEquals(Arrays.asList(MediaCommand.Action.NEXT, MediaCommand.Action.NEXT), actions);
        assertTrue(timers.isEmpty());
        assertEquals(0L, decisions.get(0).latenciaMs);
        assertEquals(0L, decisions.get(1).latenciaMs);
        assertEquals(Provenance.SYNTHETIC, decisions.get(0).gesto.firstEvent.provenance);
        assertEquals("origem=NWD_BROADCAST destino=AA latenciaMs=0 motivo=-",
                WheelControl.decisionPayload(decisions.get(0)));
        assertEquals(decisions, wheel.coordinator().recentDecisions());
    }

    @Test public void duploConfiguradoEsperaSilencioSomenteNaTeclaConfigurada() {
        bind(Type.DOUBLE, MediaCommand.Action.PAUSE);
        nwd(1_000, 5);
        nwd(1_180, 5);
        nwd(1_210, 6);
        assertEquals(Collections.singletonList(MediaCommand.Action.PREVIOUS), actions);
        advance(1_629);
        assertEquals(1, actions.size());
        advance(1_630);
        assertEquals(Arrays.asList(MediaCommand.Action.PREVIOUS, MediaCommand.Action.PAUSE,
                MediaCommand.Action.PAUSE), actions);
        assertEquals(Type.DOUBLE, decisions.get(1).gesto.type);
        assertEquals(630L, decisions.get(1).latenciaMs);
    }

    @Test public void triploIrregularFechaComoMultiplo() {
        bind(Type.MULTI, MediaCommand.Action.PREVIOUS);
        nwd(1_000, 5);
        nwd(1_100, 5);
        nwd(1_400, 5);
        advance(1_849);
        assertTrue(actions.isEmpty());
        advance(1_850);
        assertEquals(Collections.singletonList(MediaCommand.Action.PREVIOUS), actions);
        assertEquals(Type.MULTI, decisions.get(0).gesto.type);
        assertEquals(3, decisions.get(0).gesto.eventCount);
    }

    @Test public void cadenciaRegularUsaLongoSomenteQuandoConfigurado() {
        for (long time : new long[] {1_000, 1_180, 1_360, 1_540}) nwd(time, 5);
        assertEquals(Arrays.asList(MediaCommand.Action.NEXT, MediaCommand.Action.NEXT), actions);
        assertTrue(timers.isEmpty());

        bind(Type.LONG, MediaCommand.Action.PAUSE);
        for (long time : new long[] {3_000, 3_180, 3_360, 3_540}) nwd(time, 5);
        advance(3_989);
        assertEquals(2, actions.size());
        advance(3_990);
        assertEquals(Arrays.asList(MediaCommand.Action.NEXT, MediaCommand.Action.NEXT,
                MediaCommand.Action.PAUSE), actions);
        assertEquals(Type.LONG, decisions.get(2).gesto.type);
    }

    @Test public void perfilComLongoMantemDoisToquesERevalidaFonteAntesDeEnviar() {
        bind(Type.LONG, MediaCommand.Action.PAUSE);
        nwd(1_000, 5);
        nwd(1_180, 5);
        assertTrue(actions.isEmpty());
        advance(1_630);
        assertEquals(Arrays.asList(MediaCommand.Action.NEXT, MediaCommand.Action.NEXT), actions);

        nwd(3_000, 5);
        state = new WheelControl.State(Role.CALL, false, false, false);
        advance(3_450);
        assertEquals(2, actions.size());
        assertEquals("CALL_PRIORITY", decisions.get(1).motivoDescarte);
    }

    @Test public void volumeMudoETelefoneSeguemNativos() {
        for (int code : new int[] {14, 15, 2}) assertEquals("-", nwd(now + 100, code).forwarded);
        for (int code : new int[] {KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN,
                KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_CALL, KeyEvent.KEYCODE_ENDCALL}) {
            advance(now + 100);
            assertFalse(wheel.onAndroidDown(code, now, Provenance.SYNTHETIC));
            assertEquals(Destination.NATIVE_PASSTHROUGH, decisions.get(decisions.size() - 1).destino);
        }
        assertTrue(actions.isEmpty());
        assertTrue(timers.isEmpty());
    }

    @Test public void dedupeNwdAndroidEAaPreservaNovoToqueForaDaJanela() {
        nwd(1_000, 5);
        advance(1_010);
        assertTrue(wheel.onAndroidDown(KeyEvent.KEYCODE_MEDIA_NEXT, now, Provenance.SYNTHETIC));
        advance(1_020);
        assertTrue(wheel.onAa(KeyEvent.KEYCODE_MEDIA_NEXT, null, now, WheelGesturePolicy.Source.SIMULATED,
                Provenance.SYNTHETIC));
        assertEquals(Collections.singletonList(MediaCommand.Action.NEXT), actions);

        advance(1_180);
        assertTrue(wheel.onAa(KeyEvent.KEYCODE_MEDIA_NEXT, null, now, WheelGesturePolicy.Source.SIMULATED,
                Provenance.SYNTHETIC));
        assertEquals(KeyEventLog.Record.Phase.DUPLICATE, nwd(1_195, 5).phase);
        assertEquals(Arrays.asList(MediaCommand.Action.NEXT, MediaCommand.Action.NEXT), actions);
        assertEquals(Source.AA_ENGINE, decisions.get(1).origem);
        assertEquals(3L, wheel.normalizer().droppedCount(WheelEventNormalizer.DropReason.DUP_CROSS_ROUTE));
    }

    @Test public void a2dpNativoMantemProximaSemConsumirAndroidNemEsperarGesto() {
        bind(Type.DOUBLE, MediaCommand.Action.PAUSE);
        state = new WheelControl.State(Role.AA, false, true, false);
        nwd(1_000, 5);
        advance(1_010);
        assertFalse(wheel.onAndroidDown(KeyEvent.KEYCODE_MEDIA_NEXT, now, Provenance.SYNTHETIC));
        assertTrue(actions.isEmpty());
        assertTrue(timers.isEmpty());
        assertEquals("NATIVE_A2DP_TRACK_OWNER", decisions.get(0).motivoDescarte);
        nwd(1_200, 7);
        assertEquals(Collections.singletonList(MediaCommand.Action.PLAY_PAUSE), actions);
    }

    @Test public void androidQueChegaPrimeiroSuprimeParNwd() {
        advance(1_000);
        assertTrue(wheel.onAndroidDown(KeyEvent.KEYCODE_MEDIA_PREVIOUS, now, Provenance.SYNTHETIC));
        assertEquals(KeyEventLog.Record.Phase.DUPLICATE, nwd(1_025, 6).phase);
        assertEquals(Collections.singletonList(MediaCommand.Action.PREVIOUS), actions);
        assertEquals(Source.ANDROID_KEYEVENT, decisions.get(0).origem);
    }

    private void bind(Type gesture, MediaCommand.Action action) {
        Map<BindingKey, String> bindings = WheelProfileStore.factoryBindings();
        bindings.put(new BindingKey(LogicalKey.NEXT, gesture.name(), Role.AA), action.name());
        wheel.profileStore().save(bindings);
    }

    private KeyEventLog.Record nwd(long time, int code) {
        advance(time);
        return adapter.onEvent(now, KeyEventReceiver.ACTION, code, SteeringKeyMap.TYPE_STEERING, "", "AA");
    }

    private void advance(long time) {
        while (!timers.isEmpty() && timers.firstKey() <= time) {
            Map.Entry<Long, List<Runnable>> entry = timers.pollFirstEntry();
            now = entry.getKey();
            for (Runnable task : entry.getValue()) task.run();
        }
        now = time;
    }

    private MediaCommandRouter.Result deliver(MediaCommand command) {
        actions.add(command.action);
        return MediaCommandRouter.Result.DELIVERED;
    }

    private static final class MemoryStore implements KeyValueStore.Writable {
        private final Map<String, Object> values = new HashMap<>();

        @Override public String getString(String key, String fallback) {
            return (String) values.getOrDefault(key, fallback);
        }
        @Override public int getInt(String key, int fallback) {
            return (Integer) values.getOrDefault(key, fallback);
        }
        @Override public boolean getBool(String key, boolean fallback) {
            return (Boolean) values.getOrDefault(key, fallback);
        }
        @Override public void putString(String key, String value) { values.put(key, value); }
        @Override public void putInt(String key, int value) { values.put(key, value); }
        @Override public void putBool(String key, boolean value) { values.put(key, value); }
    }
}
