package br.os308.shell.media;

/**
 * Decisão PURA (sem Android, sem escrita) da restauração do som nativo ao ligar. Fail-closed: sem todos os sinais de segurança
 * não há permissão de envio. Entra no coordenador, que coleta o estado; aqui só se decide WAIT / READY / SKIP + motivo.
 * Nenhum sinal desconhecido (null) vale como "seguro": ré, chamada, mcu_state e arm_ctrl_ic precisam estar CONFIRMADOS.
 */
public final class NativeAudioBootPolicy {
    /** Uptime mínimo (elapsedRealtime) antes de qualquer envio: a NWD ainda reinicializa o áudio logo depois do boot. */
    public static final long MIN_UPTIME_MS = 15_000;
    /** Leituras consecutivas iguais exigidas (espaçadas por {@link #SAMPLE_GAP_MS}). */
    public static final int STABLE_SAMPLES = 3;
    public static final long SAMPLE_GAP_MS = 2_000;
    /** Janela máxima de espera desde o início do monitor. */
    public static final long WINDOW_MS = 90_000;

    public enum Verdict { WAIT, SKIP, READY }

    public enum Reason {
        OPTED_OUT, NO_PROFILE, NO_USER_CONFIRMATION, PROFILE_FINGERPRINT_CHANGED,
        BOOT_ID_UNKNOWN, ALREADY_ATTEMPTED, MANUAL_OVERRIDE, NOT_PROCESS_OWNER,
        TOO_EARLY, NWD_SERVICE_DOWN, NWD_STATE_UNKNOWN, NWD_NOT_READY, ARM_CONTROL_UNKNOWN, ARM_UNSUPPORTED,
        REVERSE_STATE_UNKNOWN, REVERSE_ACTIVE, CALL_STATE_UNKNOWN, CALL_ACTIVE,
        SNAPSHOT_INVALID, NWD_RESET_NOT_SEEN, NOT_STABLE, READY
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
        /** Escolha do usuário; perfil existe; perfil e atestado são desta compilação; atestado bate com o perfil atual. */
        public final boolean enabled, profilePresent, fingerprintMatches, attestValid;
        public final boolean bootIdKnown, alreadyAttempted, manualOverride, processOwner;
        public final long elapsedSinceBootMs;
        public final Integer mcuState, armCtrlIc;
        /** null = desconhecido (nunca vale como "não"). */
        public final Boolean reverseActive, callActive;
        /** Serviço de ajustes da NWD conectado AGORA. Settings (mcu_state=1) fica gravado do boot anterior e não prova que ele já partiu. */
        public final boolean serviceRunning;
        public final boolean snapshotValid;
        public final int consecutiveStableSamples;
        /** O {@code init audio} da NWD já rodou nesta inicialização ({@link #resetSeen}). Antes dele, o que for enviado se perde no hardware. */
        public final boolean resetSeen;

        public Input(boolean enabled, boolean profilePresent, boolean fingerprintMatches, boolean attestValid,
                     boolean bootIdKnown, boolean alreadyAttempted, boolean manualOverride, boolean processOwner,
                     long elapsedSinceBootMs, Integer mcuState, Integer armCtrlIc, Boolean reverseActive,
                     Boolean callActive, boolean serviceRunning, boolean snapshotValid, int consecutiveStableSamples,
                     boolean resetSeen) {
            this.enabled = enabled;
            this.profilePresent = profilePresent;
            this.fingerprintMatches = fingerprintMatches;
            this.attestValid = attestValid;
            this.bootIdKnown = bootIdKnown;
            this.alreadyAttempted = alreadyAttempted;
            this.manualOverride = manualOverride;
            this.processOwner = processOwner;
            this.elapsedSinceBootMs = elapsedSinceBootMs;
            this.mcuState = mcuState;
            this.armCtrlIc = armCtrlIc;
            this.reverseActive = reverseActive;
            this.callActive = callActive;
            this.serviceRunning = serviceRunning;
            this.snapshotValid = snapshotValid;
            this.consecutiveStableSamples = consecutiveStableSamples;
            this.resetSeen = resetSeen;
        }
    }

    private NativeAudioBootPolicy() { }

    /**
     * Assinatura do reset da NWD em {@code Settings}: preset 1 e loudness 0 (McuAudioManager.initVolume). Os tons não servem: ficam
     * gravados. Valores do boot anterior também ficam parados e parecem estáveis; foi assim que a vc48 enviou o agudo 0,45 s antes do
     * {@code init audio} e o perdeu (campo, 2026-12-13).
     */
    public static boolean resetSeen(NwdEqBaseline cur) {
        return cur != null && cur.eq != null && cur.eq.intValue() == 1 && cur.loudness != null && cur.loudness.intValue() == 0;
    }

    private static Decision d(Verdict v, Reason r) { return new Decision(v, r); }

    public static Decision evaluate(Input x) {
        if (x == null) return d(Verdict.SKIP, Reason.SNAPSHOT_INVALID);
        if (!x.enabled) return d(Verdict.SKIP, Reason.OPTED_OUT);
        if (!x.profilePresent) return d(Verdict.SKIP, Reason.NO_PROFILE);
        if (!x.fingerprintMatches) return d(Verdict.SKIP, Reason.PROFILE_FINGERPRINT_CHANGED);
        if (!x.attestValid) return d(Verdict.SKIP, Reason.NO_USER_CONFIRMATION);
        if (!x.bootIdKnown) return d(Verdict.SKIP, Reason.BOOT_ID_UNKNOWN);
        if (x.alreadyAttempted) return d(Verdict.SKIP, Reason.ALREADY_ATTEMPTED);
        if (x.manualOverride) return d(Verdict.SKIP, Reason.MANUAL_OVERRIDE);
        if (!x.processOwner) return d(Verdict.SKIP, Reason.NOT_PROCESS_OWNER);
        if (x.elapsedSinceBootMs < MIN_UPTIME_MS) return d(Verdict.WAIT, Reason.TOO_EARLY);
        if (!x.serviceRunning) return d(Verdict.WAIT, Reason.NWD_SERVICE_DOWN);
        if (x.mcuState == null) return d(Verdict.WAIT, Reason.NWD_STATE_UNKNOWN);
        if (x.mcuState.intValue() != 1) return d(Verdict.WAIT, Reason.NWD_NOT_READY);
        if (x.armCtrlIc == null) return d(Verdict.WAIT, Reason.ARM_CONTROL_UNKNOWN);
        if (x.armCtrlIc.intValue() != 1) return d(Verdict.WAIT, Reason.ARM_UNSUPPORTED);
        if (x.reverseActive == null) return d(Verdict.WAIT, Reason.REVERSE_STATE_UNKNOWN);
        if (x.reverseActive.booleanValue()) return d(Verdict.WAIT, Reason.REVERSE_ACTIVE);
        if (x.callActive == null) return d(Verdict.WAIT, Reason.CALL_STATE_UNKNOWN);
        if (x.callActive.booleanValue()) return d(Verdict.WAIT, Reason.CALL_ACTIVE);
        if (!x.snapshotValid) return d(Verdict.WAIT, Reason.SNAPSHOT_INVALID);
        if (!x.resetSeen) return d(Verdict.WAIT, Reason.NWD_RESET_NOT_SEEN);
        if (x.consecutiveStableSamples < STABLE_SAMPLES) return d(Verdict.WAIT, Reason.NOT_STABLE);
        return d(Verdict.READY, Reason.READY);
    }
}
