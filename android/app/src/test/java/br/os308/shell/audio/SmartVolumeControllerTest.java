package br.os308.shell.audio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import br.os308.shell.core.KeyValueStore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

public class SmartVolumeControllerTest {
    static final class Store implements KeyValueStore {
        final Map<String, String> m = new HashMap<>();
        @Override public String getString(String k, String d) { return m.containsKey(k) ? m.get(k) : d; }
        @Override public int getInt(String k, int d) { return d; }
        @Override public boolean getBool(String k, boolean d) { return d; }
    }

    static final class Sched implements SmartVolumeController.Scheduler {
        final List<Runnable> pending = new ArrayList<>();
        int posts;
        @Override public void postDelayed(Runnable r, long ms) { posts++; pending.add(r); }
        @Override public void cancel(Runnable r) { pending.remove(r); }
        void runOne() { Runnable r = pending.remove(0); r.run(); }
    }

    private final Store store = new Store();
    private final Sched sched = new Sched();
    private final long[] now = {10_000};
    private double speed = 100;
    private final SmartVolumeController.Inputs in = new SmartVolumeController.Inputs() {
        @Override public SmartVolumeCoordinator.Source source() { return SmartVolumeCoordinator.Source.AA; }
        @Override public double speedKmh() { return speed; }
        @Override public boolean speedFresh() { return true; }
        @Override public boolean reversing() { return false; }
        @Override public boolean inCall() { return false; }
    };
    private final SmartVolumeController.Clock clock = new SmartVolumeController.Clock() { @Override public long now() { return now[0]; } };

    private SmartVolumeController make(SmartVolumeController.VolumePath path) { return new SmartVolumeController(store, in, sched, clock, path); }

    @Test public void defaultOff_noTickScheduled_noEffect() {
        SmartVolumeController c = make(steps -> { throw new AssertionError("não deve aplicar"); });
        c.refresh();
        assertEquals(SmartVolumeCoordinator.Mode.OFF, c.coordinator().mode());
        assertEquals(0, sched.posts);
        assertTrue(sched.pending.isEmpty());
        c.onUserVolume();                       // sem efeito
        assertEquals(0, c.coordinator().offset());
    }

    @Test public void parse_isConservative() {
        assertEquals(SmartVolumeCoordinator.Mode.OFF, SmartVolumeController.parse(null));
        assertEquals(SmartVolumeCoordinator.Mode.OFF, SmartVolumeController.parse("lixo"));
        assertEquals(SmartVolumeCoordinator.Mode.HIGH, SmartVolumeController.parse(" high "));
    }

    @Test public void modeOn_ticksAtOneHz_andAppliesThroughPath() {
        store.m.put(SmartVolumeController.PREF_MODE, "HIGH");
        final List<Integer> applied = new ArrayList<>();
        SmartVolumeController c = make(steps -> { applied.add(steps); return true; });
        c.refresh();
        assertEquals(1, sched.pending.size());
        sched.runOne();                          // 100 km/h em HIGH => alvo 5; sobe 1 passo
        assertEquals(1, applied.size());
        assertEquals(1, (int) applied.get(0));
        assertEquals(1, sched.pending.size());   // reagendou
    }

    @Test public void noSafePath_sinkReturnsFalse_unsupportedAndNothingApplied() {
        store.m.put(SmartVolumeController.PREF_MODE, "LOW");
        SmartVolumeController c = make(null);
        c.refresh();
        sched.runOne();
        assertTrue(c.coordinator().isUnsupported());
        assertEquals(0, c.coordinator().offset());
    }

    @Test public void ownAdjustmentIsNotManual_userAdjustmentDropsOffset() {
        store.m.put(SmartVolumeController.PREF_MODE, "HIGH");
        final SmartVolumeController[] ref = new SmartVolumeController[1];
        final boolean[] reentered = {false};
        ref[0] = make(steps -> { ref[0].onUserVolume(); reentered[0] = true; return true; });   // eco do próprio ajuste
        ref[0].refresh();
        sched.runOne();
        assertTrue(reentered[0]);
        assertEquals("eco do Sink não zera o offset", 1, ref[0].coordinator().offset());
        ref[0].onUserVolume();                   // ajuste do usuário: nível atual vira a base
        assertEquals(0, ref[0].coordinator().offset());
    }

    @Test public void switchingBackToOffStopsTicking() {
        store.m.put(SmartVolumeController.PREF_MODE, "LOW");
        SmartVolumeController c = make(null);
        c.refresh();
        assertFalse(sched.pending.isEmpty());
        store.m.put(SmartVolumeController.PREF_MODE, "OFF");
        c.refresh();
        assertTrue(sched.pending.isEmpty());
    }

    @Test public void staticNoteManualVolume_isNoOpWithoutController() {
        SmartVolumeController.install(null);
        SmartVolumeController.noteManualVolume();   // não lança
    }

    @Test public void uninstallOnlyClearsOwnInstance() {
        SmartVolumeController a = make(null), b = make(null);
        SmartVolumeController.install(a);
        SmartVolumeController.install(b);       // Activity nova
        SmartVolumeController.uninstall(a);      // velha morre tarde: não derruba a nova
        store.m.put(SmartVolumeController.PREF_MODE, "HIGH");
        b.refresh();
        sched.runOne();
        b.onUserVolume();
        SmartVolumeController.noteManualVolume();   // ainda chega em b
        SmartVolumeController.uninstall(b);
    }
}
