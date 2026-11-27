package br.os308.shell.media;

/**
 * Estado honesto da mídia: quando não há MediaSession ativa a UI mostra "Sem mídia" e o motivo,
 * nunca uma faixa inventada. Sem dependência de Android (testável em JVM).
 */
public final class MediaState {
    public enum Kind { ACTIVE, NO_ACCESS, NO_SESSION }

    private MediaState() {}

    public static Kind of(boolean hasNotificationAccess, boolean hasSession) {
        if (hasSession) return Kind.ACTIVE;
        return hasNotificationAccess ? Kind.NO_SESSION : Kind.NO_ACCESS;
    }

    public static String title(Kind k, String sessionTitle) {
        if (k != Kind.ACTIVE) return "Sem mídia";
        return sessionTitle == null ? "Nada tocando" : sessionTitle;
    }

    /** Motivo mostrado abaixo do título quando não há sessão. */
    public static String reason(Kind k) {
        switch (k) {
            case NO_ACCESS: return "Sem acesso às notificações: o Shell não vê o player. Conceda em Configurações.";
            case NO_SESSION: return "Nenhum player com sessão de mídia ativa. Abra Spotify, Rádio ou Bluetooth.";
            default: return "";
        }
    }
}
