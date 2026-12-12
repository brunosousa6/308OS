package br.os308.shell.media;

/**
 * REFERENCE ONLY: pure-Java sketch of the boot auto-restore safety decision.
 * To integrate, adapt to concrete NWD settings and the real process-owner lock.
 * This class never writes to hardware, Settings, or the profile store.
 */
public final class NativeAudioBootPolicy {
    public enum Verdict { WAIT, SKIP, READY }
    public enum Reason {
        OPTED_OUT, NO_PROFILE, NO_USER_CONFIRMATION, PROFILE_FINGERPRINT_CHANGED,
        BOOT_ID_UNKNOWN, ALREADY_ATTEMPTED, MANUAL_OVERRIDE, NOT_PROCESS_OWNER,
        TOO_EARLY, NWD_STATE_UNKNOWN, NWD_NOT_READY, ARM_CONTROL_UNKNOWN, ARM_UNSUPPORTED,
        REVERSE_STATE_UNKNOWN, REVERSE_ACTIVE, CALL_STATE_UNKNOWN, CALL_ACTIVE,
        SNAPSHOT_INVALID, NOT_STABLE, READY
    }
    public static final class Decision {
        public final Verdict verdict;
        public final Reason reason;
        Decision(Verdict verdict, Reason reason) {
            this.verdict = verdict;
            this.reason = reason;
        }
        public boolean maySend() { return verdict == Verdict.READY; }
    }
    public static final class Input {
        public final boolean enabled, profilePresent, profileConfirmed, fingerprintMatches;
        public final boolean bootIdKnown, alreadyAttempted, manualOverride, processOwner;
        public final long elapsedSinceBootMs;
        public final Integer mcuState, armCtrlIc;
        public final Boolean reverseActive, callActive;
        public final boolean snapshotValid;
        public final int consecutiveStableSamples;

        public Input(boolean enabled, boolean profilePresent, boolean profileConfirmed,
                     boolean fingerprintMatches, boolean bootIdKnown, boolean alreadyAttempted,
                     boolean manualOverride, boolean processOwner, long elapsedSinceBootMs,
                     Integer mcuState, Integer armCtrlIc, Boolean reverseActive,
                     Boolean callActive, boolean snapshotValid, int consecutiveStableSamples) {
            this.enabled = enabled;
            this.profilePresent = profilePresent;
            this.profileConfirmed = profileConfirmed;
            this.fingerprintMatches = fingerprintMatches;
            this.bootIdKnown = bootIdKnown;
            this.alreadyAttempted = alreadyAttempted;
            this.manualOverride = manualOverride;
            this.processOwner = processOwner;
            this.elapsedSinceBootMs = elapsedSinceBootMs;
            this.mcuState = mcuState;
            this.armCtrlIc = armCtrlIc;
            this.reverseActive = reverseActive;
            this.callActive = callActive;
            this.snapshotValid = snapshotValid;
            this.consecutiveStableSamples = consecutiveStableSamples;
        }
    }
    private NativeAudioBootPolicy() { }
    private static Decision d(Verdict verdict, Reason reason) { return new Decision(verdict, reason); }

    /** Fail-closed. No permission to send if any safety signal is absent. */
    public static Decision evaluate(Input x) {
        if (x == null) return d(Verdict.SKIP, Reason.SNAPSHOT_INVALID);
        if (!x.enabled) return d(Verdict.SKIP, Reason.OPTED_OUT);
        if (!x.profilePresent) return d(Verdict.SKIP, Reason.NO_PROFILE);
        if (!x.profileConfirmed) return d(Verdict.SKIP, Reason.NO_USER_CONFIRMATION);
        if (!x.fingerprintMatches) return d(Verdict.SKIP, Reason.PROFILE_FINGERPRINT_CHANGED);
        if (!x.bootIdKnown) return d(Verdict.SKIP, Reason.BOOT_ID_UNKNOWN);
        if (x.alreadyAttempted) return d(Verdict.SKIP, Reason.ALREADY_ATTEMPTED);
        if (x.manualOverride) return d(Verdict.SKIP, Reason.MANUAL_OVERRIDE);
        if (!x.processOwner) return d(Verdict.SKIP, Reason.NOT_PROCESS_OWNER);
        if (x.elapsedSinceBootMs < 15_000) return d(Verdict.WAIT, Reason.TOO_EARLY);
        if (x.mcuState == null) return d(Verdict.WAIT, Reason.NWD_STATE_UNKNOWN);
        if (x.mcuState.intValue() != 1) return d(Verdict.WAIT, Reason.NWD_NOT_READY);
        if (x.armCtrlIc == null) return d(Verdict.WAIT, Reason.ARM_CONTROL_UNKNOWN);
        if (x.armCtrlIc.intValue() != 1) return d(Verdict.WAIT, Reason.ARM_UNSUPPORTED);
        if (x.reverseActive == null) return d(Verdict.WAIT, Reason.REVERSE_STATE_UNKNOWN);
        if (x.reverseActive.booleanValue()) return d(Verdict.WAIT, Reason.REVERSE_ACTIVE);
        if (x.callActive == null) return d(Verdict.WAIT, Reason.CALL_STATE_UNKNOWN);
        if (x.callActive.booleanValue()) return d(Verdict.WAIT, Reason.CALL_ACTIVE);
        if (!x.snapshotValid) return d(Verdict.WAIT, Reason.SNAPSHOT_INVALID);
        if (x.consecutiveStableSamples < 3) return d(Verdict.WAIT, Reason.NOT_STABLE);
        return d(Verdict.READY, Reason.READY);
    }
}
