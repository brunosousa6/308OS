package br.os308.shell.media;

/**
 * Estado honesto da mídia: quando não há MediaSession ativa a UI mostra "Sem mídia" e o motivo,
 * nunca uma faixa inventada. Sem dependência de Android (testável em JVM).
 */
public final class MediaState {
    public enum Kind { ACTIVE, NO_ACCESS, NO_SESSION, WAITING_LISTENER }

    private MediaState() {}

    public static Kind of(boolean hasNotificationAccess, boolean hasSession) {
        if (hasSession) return Kind.ACTIVE;
        return hasNotificationAccess ? Kind.NO_SESSION : Kind.NO_ACCESS;
    }

    /** Permissão concedida mas serviço ainda não conectado = {@link Kind#WAITING_LISTENER}. */
    public static Kind of(boolean enabled, boolean listenerConnected, boolean hasSession) {
        if (hasSession) return Kind.ACTIVE;
        if (!enabled) return Kind.NO_ACCESS;
        return listenerConnected ? Kind.NO_SESSION : Kind.WAITING_LISTENER;
    }

    public static String title(Kind k, String sessionTitle) {
        if (k != Kind.ACTIVE) return "Sem mídia";
        return sessionTitle == null ? "Nada tocando" : sessionTitle;
    }

    /** Motivo mostrado abaixo do título quando não há sessão. */
    public static String reason(Kind k) {
        switch (k) {
            case NO_ACCESS: return "Sem acesso às notificações.";
            case WAITING_LISTENER: return "Permissão ok, conectando ao serviço…";
            case NO_SESSION: return "Nenhum player ativo.";
            default: return "";
        }
    }
}
