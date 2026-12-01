package br.os308.shell.media;

/**
 * Último aparelho visto conectado no Bluetooth da central (lido por NwdMediaControl.btStatus). Usado pela tela de
 * Perfis ("vincular celular conectado") e pela troca automática de perfil. O MAC fica só em memória e nas
 * preferências privadas do app; nunca em log.
 */
public final class BtPresence {
    private static volatile String mac, name;

    private BtPresence() { }

    public static void set(String m, String n) {
        mac = m == null || m.trim().isEmpty() ? null : m.trim().toUpperCase(java.util.Locale.ROOT);
        name = mac == null ? null : n;
    }

    /** {MAC, nome} ou null se nenhum aparelho conectado (ou ainda não lido). */
    public static String[] phone() {
        String m = mac;
        return m == null ? null : new String[] {m, name};
    }
}
