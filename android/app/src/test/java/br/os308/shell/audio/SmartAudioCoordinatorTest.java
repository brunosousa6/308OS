package br.os308.shell.audio;

import br.os308.aaengine.SpeedVolumeOwnership;
import br.os308.shell.audio.SmartVolumeCoordinator.Mode;

import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class SmartAudioCoordinatorTest {
    @Before public void reset() { NwdMasterVolumeSink.resetForTest(); }

    private static final class MasterLoop {
        int level = 20;
        int writes;
        final NwdMasterVolumeSink sink = new NwdMasterVolumeSink(() -> level, value -> { level = value; writes++; });
        final SmartAudioCoordinator audio = new SmartAudioCoordinator(sink);
        final SmartVolumeCoordinator policy = new SmartVolumeCoordinator(sink);

        void tick(long now, SmartAudioCoordinator.Source source, boolean fresh, boolean reverse, boolean call, boolean manual) {
            if (audio.sample(now, source, manual, !reverse && !call, fresh)) policy.onManualAdjust(now);
            policy.tick(now, audio.sourceForPolicy(), 120, fresh, reverse, call);
            sink.applyOffset(policy.offset());
            audio.advance(now, policy.mode() != Mode.OFF);
        }
    }

    @Test public void masterSourceSelectionUsesTheNativeRouteAndPlaybackEvidence() {
        assertEquals(SmartAudioCoordinator.Source.FM, SmartAudioCoordinator.selectSource(true, false, false, true, true, false));
        assertEquals(SmartAudioCoordinator.Source.AA, SmartAudioCoordinator.selectSource(false, true, false, true, true, true));
        assertEquals(SmartAudioCoordinator.Source.BT_NATIVE, SmartAudioCoordinator.selectSource(false, true, true, false, true, false));
        assertEquals(SmartAudioCoordinator.Source.LOCAL, SmartAudioCoordinator.selectSource(false, true, false, false, true, true));
        assertEquals(SmartAudioCoordinator.Source.NONE, SmartAudioCoordinator.selectSource(false, false, false, false, true, false));
    }

    @Test public void masterSourceSwitchRampsToTheReferenceBeforeAddingAgain() {
        MasterLoop loop = new MasterLoop();
        loop.policy.setMode(Mode.HIGH);
        loop.tick(0, SmartAudioCoordinator.Source.AA, true, false, false, false);
        loop.tick(2000, SmartAudioCoordinator.Source.AA, true, false, false, false);
        loop.tick(4000, SmartAudioCoordinator.Source.AA, true, false, false, false);
        assertEquals(22, loop.level);

        loop.tick(6000, SmartAudioCoordinator.Source.FM, true, false, false, false);
        assertEquals(SmartAudioCoordinator.Source.FM, loop.audio.source());
        assertEquals(0, loop.policy.offset());
        assertEquals(21, loop.level);
        loop.tick(8000, SmartAudioCoordinator.Source.FM, true, false, false, false);
        assertEquals(20, loop.level);
        loop.tick(10000, SmartAudioCoordinator.Source.FM, true, false, false, false);
        assertEquals(21, loop.level);
    }

    @Test public void masterDefersInCallAndReverseThenRampsEvenWithNoSpeed() {
        MasterLoop loop = new MasterLoop();
        loop.policy.setMode(Mode.HIGH);
        SmartAudioCoordinator.Source source = SmartAudioCoordinator.Source.BT_NATIVE;
        loop.tick(0, source, true, false, false, false);
        loop.tick(2000, source, true, false, false, false);
        loop.tick(4000, source, true, false, false, false);
        loop.tick(6000, source, true, false, true, false);
        loop.tick(8000, source, true, true, false, false);
        assertEquals(22, loop.level);
        assertEquals(0, loop.policy.offset());
        loop.tick(10000, source, false, false, false, false);
        assertEquals(21, loop.level);
        loop.tick(11000, source, false, false, false, false);
        assertEquals(21, loop.level);
        loop.tick(12000, source, false, false, false, false);
        assertEquals(20, loop.level);
    }

    @Test public void masterOffSendsNothingAndAaGateSuppressesAllAaAdjustmentsWhileOwned() {
        MasterLoop loop = new MasterLoop();
        SpeedVolumeOwnership ownership = new SpeedVolumeOwnership(false);
        int[] aaWrites = {0};
        SpeedVolumeOwnership.Action aa = generation -> aaWrites[0]++;
        SmartAudioCoordinator.Source source = SmartAudioCoordinator.Source.AA;
        ownership.runIfAaOwns(aa);
        loop.tick(0, source, true, false, false, false);
        assertEquals(0, loop.writes);

        ownership.setShellOwner(true);
        loop.policy.setMode(Mode.LOW);
        ownership.runIfAaOwns(aa);
        loop.tick(2000, source, true, false, false, false);
        loop.tick(4000, source, true, false, false, false);
        assertEquals(1, aaWrites[0]);
        assertEquals(2, loop.writes);

        loop.policy.setMode(Mode.OFF);
        ownership.setShellOwner(false);
        loop.tick(6000, source, true, false, false, false);
        ownership.runIfAaOwns(aa);
        // C04 (1.1.0): OFF devolve o volume à base, então há exatamente uma escrita de restauração.
        assertEquals(3, loop.writes);
        loop.tick(8000, source, true, false, false, false);
        assertEquals(3, loop.writes);
        assertEquals(2, aaWrites[0]);
    }
}
