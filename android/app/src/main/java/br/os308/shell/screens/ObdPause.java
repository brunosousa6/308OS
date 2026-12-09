package br.os308.shell.screens;

import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.ObdCause;
import br.os308.shell.vehicle.ObdLinkState;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleProvider;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * Texto de UI para o OBD pausado por chamada (HFP): o provedor libera o SPP de propósito, então a tela mostra
 * "OBD pausado (chamada)" e não "sem dados/erro". Só leitura de {@link Obd2VehicleProvider#lastInfo()}; nada é alterado.
 */
final class ObdPause {
    static final String PAUSED = "OBD pausado (chamada)";
    /** O-08: outra instância (processo/flavor) tem o adaptador, ou o app foi liberado para atualização: não é erro do adaptador. */
    static final String IN_USE_ELSEWHERE = br.os308.shell.vehicle.ObdOwnership.MSG_OTHER;
    /** O-08 fail-closed: falha da trava de dono / processo legado (detalhe, tentativas e causa: diagnóstico da trava). */
    static final String LOCK_UNAVAILABLE = "OBD bloqueado: trava de dono indisponível";
    static final String LEGACY = "OBD bloqueado: processo legado detectado";
    static final String RESUMING = "OBD retomando após a chamada";

    private ObdPause() { }

    /** Nota para o estado do enlace; null = não é pausa por chamada. */
    static String note(ObdLinkState state, ObdCause cause) {
        if (cause == ObdCause.OWNER_LOCK_UNAVAILABLE) return LOCK_UNAVAILABLE;
        if (cause == ObdCause.LEGACY_PROCESS) return LEGACY;
        if (state == ObdLinkState.OTHER_INSTANCE || cause == ObdCause.OTHER_INSTANCE) return IN_USE_ELSEWHERE;
        if (state == ObdLinkState.CALL_ACTIVE || cause == ObdCause.CALL_ACTIVE) return PAUSED;
        if (cause == ObdCause.SETTLING) return RESUMING;
        return null;
    }

    /** Nota atual do provedor OBD-II do VehicleApi (sem criá-lo); null = sem pausa. */
    static String current() {
        VehicleApi api = VehicleApi.peek();
        if (api == null) return null;
        for (VehicleProvider p : api.providers()) {
            if (p instanceof Obd2VehicleProvider) {
                Obd2VehicleProvider.ObdInfo i = ((Obd2VehicleProvider) p).lastInfo();
                return i == null ? null : note(i.linkState, i.cause);
            }
        }
        return null;
    }

    /** Fonte OBD-II (real ou replay)? */
    static boolean isObdSource(VehicleSnapshot s) {
        return s != null && s.source != null && s.source.startsWith("obd2");
    }

    /** Com pausa por chamada: a nota substitui o erro do OBD (fonte OBD) ou é anexada (outra fonte ativa). */
    static String apply(String health, VehicleSnapshot s) {
        return merge(health, s, current());
    }

    static String merge(String health, VehicleSnapshot s, String note) {
        if (note == null) return health;
        if (isObdSource(s) || health == null || health.isEmpty()) return note;
        return health + "\n" + note;
    }
}
