package br.os308.shell.media;

/**
 * Decide se o listener de notificações do app está habilitado em enabled_notification_listeners
 * (lista "pkg/classe" separada por ':'). Sem dependência de Android (testável em JVM).
 * Compara pacote e classe (aceita classe curta ".Cls"), em vez de substring do pacote.
 */
public final class NotificationAccess {
    public enum State { NOT_GRANTED, GRANTED_WAITING, CONNECTED }

    private NotificationAccess() {}

    public static boolean isEnabled(String enabledList, String pkg, String cls) {
        if (enabledList == null || pkg == null || cls == null) return false;
        for (String entry : enabledList.split(":")) {
            int slash = entry.indexOf('/');
            if (slash <= 0) continue;
            String p = entry.substring(0, slash).trim();
            String c = entry.substring(slash + 1).trim();
            if (c.startsWith(".")) c = p + c;
            if (p.equals(pkg) && c.equals(cls)) return true;
        }
        return false;
    }

    public static State state(boolean enabled, boolean connected) {
        if (!enabled) return State.NOT_GRANTED;
        return connected ? State.CONNECTED : State.GRANTED_WAITING;
    }
}
