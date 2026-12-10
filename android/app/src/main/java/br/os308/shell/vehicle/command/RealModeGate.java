package br.os308.shell.vehicle.command;

/**
 * Modo real = DESLIGADO por padrão. Exige, ao mesmo tempo: (1) flag de build (constante abaixo, {@code false} neste código; o
 * arquiteto troca por BuildConfig no marco de campo) e (2) permissão local explícita concedida pelo usuário nesta central.
 * Nunca é ligada pelo backend nem por mensagem externa.
 */
public final class RealModeGate {
    private RealModeGate() {}

    /** Flag de build. Mantida {@code false}: nenhum build atual consegue transmitir. */
    public static final boolean BUILD_ALLOWS_REAL = false;

    /** Permissão local explícita (ex.: chave guardada nas preferências por ação confirmada do usuário). Padrão: negada. */
    public interface LocalPermission {
        boolean explicitlyGranted();
    }

    public static final LocalPermission DENIED = new LocalPermission() {
        @Override public boolean explicitlyGranted() { return false; }
    };

    /**
     * Permissão local da consulta TripInfo: concedida só se a ROM declara {@code raise_trip_query = "pilot"} E o usuário consentiu.
     * Reavaliada a cada pergunta (revogar o consentimento fecha na hora). Sem arquivo da ROM: negada.
     */
    public static LocalPermission tripQueryPermission(final br.os308.shell.core.RomFeatures rom, final LocalPermission user) {
        final boolean romAllows = rom != null && "pilot".equals(rom.value(br.os308.shell.core.RomFeatures.Feature.RAISE_TRIP_QUERY));
        return new LocalPermission() {
            @Override public boolean explicitlyGranted() { return romAllows && user != null && user.explicitlyGranted(); }
        };
    }

    static boolean open(boolean buildFlag, LocalPermission p) { return buildFlag && p != null && p.explicitlyGranted(); }
}
