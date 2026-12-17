package br.os308.shell.audio;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class SmartVolumeRatchetTest {
    @Before public void reset() { NwdMasterVolumeSink.resetForTest(); }

    private static final class Loop {
        int level = 15;
        long now;
        final List<Integer> sent = new ArrayList<>();
        NwdMasterVolumeSink sink;
        SmartAudioCoordinator audio;
        SmartVolumeCoordinator policy;

        Loop() {
            sink = new NwdMasterVolumeSink(() -> level, value -> {
                level = value;
                sent.add(value);
            });
            sink.observe(0, true); // cada cenário começa com uma base manual limpa
            audio = new SmartAudioCoordinator(sink);
            createPolicy();
        }

        void createPolicy() {
            // Mesmo adaptador VolumePath -> Sink usado por SmartVolumeController em produção.
            policy = new SmartVolumeCoordinator(new SmartVolumeCoordinator.Sink() {
                @Override public boolean applyOffset(int steps) { return sink.applyOffset(steps); }
            });
        }

        void enable() { policy.setMode(SmartVolumeCoordinator.Mode.HIGH); }

        void tick() {
            now += SmartVolumeCoordinator.MIN_APPLY_INTERVAL_MS;
            if (audio.sample(now, SmartAudioCoordinator.Source.AA, false, true, true)) {
                policy.onManualAdjust(now);
            }
            policy.tick(now, audio.sourceForPolicy(), 100, true, false, false);
            sink.applyOffset(policy.offset());
            audio.advance(now, policy.mode() != SmartVolumeCoordinator.Mode.OFF);
        }

        void settle() {
            for (int i = 0; i < 8; i++) tick();
            assertEquals(20, level);
            assertEquals(5, policy.offset());
        }

        void recreate() {
            policy.setMode(SmartVolumeCoordinator.Mode.OFF); // caminho usado por onDestroy/stop
            sink = new NwdMasterVolumeSink(() -> level, value -> {
                level = value;
                sent.add(value);
            });
            audio = new SmartAudioCoordinator(sink);
            createPolicy();
            policy.setMode(SmartVolumeCoordinator.Mode.HIGH);
        }

        void manualAdjust(int newLevel) {
            level = newLevel;
            now += SmartVolumeCoordinator.MIN_APPLY_INTERVAL_MS;
            if (audio.sample(now, SmartAudioCoordinator.Source.AA, true, true, true)) {
                policy.onManualAdjust(now);
            }
            policy.tick(now, audio.sourceForPolicy(), 100, true, false, false);
            sink.applyOffset(policy.offset());
            audio.advance(now, true);
        }
    }

    @Test public void tenRecreationsAt100KmhKeepTheSameCeiling() {
        Loop loop = new Loop();
        loop.enable();
        loop.settle();
        for (int recreation = 0; recreation < 10; recreation++) {
            assertEquals(20, loop.level);
            loop.recreate();
            loop.settle();
        }
        assertEquals(20, loop.level);
        assertEquals(20, (int) Collections.max(loop.sent));
    }

    @Test public void offRestoresTheBaselineWithoutAnotherScheduledAdvance() {
        Loop loop = new Loop();
        loop.enable();
        loop.settle();
        loop.policy.setMode(SmartVolumeCoordinator.Mode.OFF);

        assertEquals(15, loop.level);
        assertEquals(15, (int) loop.sent.get(loop.sent.size() - 1));
        assertEquals(0, loop.policy.offset());
        int writes = loop.sent.size();
        loop.policy.tick(loop.now + 2000, SmartVolumeCoordinator.Source.AA, 100, true, false, false);
        loop.audio.advance(loop.now + 2000, false);
        assertEquals(writes, loop.sent.size());
    }

    @Test public void manualAdjustmentWinsOverOffDestroyAndRecreation() {
        Loop loop = new Loop();
        loop.enable();
        loop.settle();
        loop.manualAdjust(23);
        int writes = loop.sent.size();

        loop.policy.setMode(SmartVolumeCoordinator.Mode.OFF);
        assertEquals(23, loop.level);
        loop.recreate();
        assertEquals(23, loop.level);
        assertEquals(writes, loop.sent.size());
    }

    @Test public void remainsDisabledByDefault() {
        Loop loop = new Loop();
        for (int i = 0; i < 8; i++) loop.tick();
        assertEquals(SmartVolumeCoordinator.Mode.OFF, loop.policy.mode());
        assertEquals(15, loop.level);
        assertTrue(loop.sent.isEmpty());
    }
}
