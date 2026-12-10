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

    static boolean open(boolean buildFlag, LocalPermission p) { return buildFlag && p != null && p.explicitlyGranted(); }
}
