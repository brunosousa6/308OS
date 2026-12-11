package br.os308.shell.media;

import android.app.Notification;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Listener de notificações: alimenta a Central de Notificações do 308 Shell e habilita o acesso às
 * sessões de mídia (MediaSessionManager exige este componente habilitado pelo usuário).
 */
public final class NotificationService extends NotificationListenerService {
    public static final class Item {
        public final String key, pkg, title, text;
        public final long when;

        Item(String key, String pkg, String title, String text, long when) {
            this.key = key; this.pkg = pkg; this.title = title; this.text = text; this.when = when;
        }
    }

    public interface Listener { void onNotificationsChanged(); }

    private static final CopyOnWriteArrayList<Item> ITEMS = new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private static volatile boolean connected;

    public static boolean isConnected() { return connected; }
    public static List<Item> items() { return new ArrayList<>(ITEMS); }
    public static void addListener(Listener l) { LISTENERS.add(l); }
    public static void removeListener(Listener l) { LISTENERS.remove(l); }

    @Override public void onListenerConnected() {
        connected = true;
        refresh();
        MediaHub.get(this).onListenerConnected();
    }

    @Override public void onListenerDisconnected() {
        connected = false;
        MediaHub.get(this).rebindListener();
    }
    @Override public void onNotificationPosted(StatusBarNotification sbn) { refresh(); }
    @Override public void onNotificationRemoved(StatusBarNotification sbn) { refresh(); }

    private void refresh() {
        List<Item> list = new ArrayList<>();
        try {
            StatusBarNotification[] all = getActiveNotifications();
            if (all != null) {
                for (StatusBarNotification n : all) {
                    if (!n.isClearable() && (n.getNotification().flags & Notification.FLAG_ONGOING_EVENT) != 0
                            && n.getNotification().category != null && Notification.CATEGORY_TRANSPORT.equals(n.getNotification().category)) {
                        continue;   // player de mídia já aparece no card de música
                    }
                    CharSequence t = n.getNotification().extras.getCharSequence(Notification.EXTRA_TITLE);
                    CharSequence x = n.getNotification().extras.getCharSequence(Notification.EXTRA_TEXT);
                    list.add(new Item(n.getKey(), n.getPackageName(), t == null ? n.getPackageName() : t.toString(),
                            x == null ? "" : x.toString(), n.getPostTime()));
                }
            }
        } catch (SecurityException ignored) {
        }
        ITEMS.clear();
        ITEMS.addAll(list);
        for (Listener l : LISTENERS) l.onNotificationsChanged();
    }

    /** Dispensa uma notificação (ação do usuário na central de notificações). */
    public static void dismiss(NotificationListenerService svc, String key) {
        if (svc != null) svc.cancelNotification(key);
    }
}
