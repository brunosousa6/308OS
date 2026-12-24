package br.os308.shell.diagnostics;

/** Gatilhos de incidente do blackbox (ROM 1.0.0 T06). */
public enum IncidentTrigger {
    SPP_STALE, AUDIO_BOOT_FAIL, WHEEL_DOUBLE_TAP, CAN_AGE, OBD_AGE, INTENT_GUARDED, KIT_STALE, KIT_DIVERGED
}
