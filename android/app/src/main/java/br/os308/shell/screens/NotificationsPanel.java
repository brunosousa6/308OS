package br.os308.shell.screens;

import android.content.Intent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Apps;
import br.os308.shell.core.NotificationPolicy;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.media.MediaHub;
import br.os308.shell.media.NotificationService;
import br.os308.shell.vehicle.AlertHistory;
import br.os308.shell.widget.Icon;

/** Central de notificações (painel lateral). Lista simples; toque abre o app de origem. */
public final class NotificationsPanel extends Screen implements NotificationService.Listener {
    private LinearLayout list;
    private boolean lastCollapsed;

    public NotificationsPanel(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Notificações"; }

    @Override
    protected View build() {
        LinearLayout root = ui.col();
        root.setBackgroundColor(ui.p.bg);
        root.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16));
        root.addView(ui.title("Notificações"));
        list = ui.col();
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(list);
        root.addView(sv, ui.margins(Ui.vweight(1), 0, 12, 0, 0));
        return root;
    }

    /** Histórico de alertas do veículo (origem e horário; uma entrada por evento, sem duplicação). */
    private void renderVehicleAlerts() {
        List<AlertHistory.Entry> es = AlertHistory.get().entries();
        list.addView(ui.section("Alertas do veículo"));
        if (es.isEmpty()) {
            list.addView(ui.label("Nenhum alerta de abertura nesta sessão"), ui.margins(ui.matchW(), 0, 8, 0, 16));
            return;
        }
        SimpleDateFormat f = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());
        for (AlertHistory.Entry e : es) {
            LinearLayout c = ui.card();
            c.addView(ui.label(f.format(new Date(e.whenMs)) + " · " + e.source + (e.simulated ? " · SIMULADO" : "")));
            c.addView(ui.text(e.text, 17, ui.p.warn, true), ui.margins(ui.matchW(), 0, 4, 0, 0));
            list.addView(c, ui.margins(ui.matchW(), 0, 8, 0, 0));
        }
        list.addView(ui.button("Limpar histórico", false, v -> { AlertHistory.get().clear(); render(); }), ui.margins(ui.matchW(), 0, 10, 0, 14));
    }

    private void render() {
        list.removeAllViews();
        lastCollapsed = NotificationPolicy.collapsed(host.driveActive(), host.prefs().driveHideNotif());
        renderVehicleAlerts();
        list.addView(ui.section("Apps"), ui.margins(ui.matchW(), 0, 0, 0, 8));
        if (MediaHub.get(host).notificationState() == br.os308.shell.media.NotificationAccess.State.GRANTED_WAITING) {
            MediaHub.get(host).rebindListener();
            list.addView(ui.body("Acesso concedido. Conectando ao serviço de notificações…"));
            list.addView(ui.button("Reconectar", true, v -> { MediaHub.get(host).rebindListener(); render(); }),
                    ui.margins(ui.matchW(), 0, 12, 0, 0));
            return;
        }
        if (!MediaHub.get(host).hasNotificationAccess()) {
            list.addView(ui.body("O 308 OS precisa de acesso às notificações para mostrá-las aqui e para ler o player de mídia."));
            list.addView(ui.button("Conceder acesso", true, v -> Apps.start(host, new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))),
                    ui.margins(ui.matchW(), 0, 12, 0, 0));
            return;
        }
        List<NotificationService.Item> items = NotificationService.items();
        if (items.isEmpty()) {
            list.addView(ui.empty(Icon.Kind.BELL, "Nenhuma notificação", "Os avisos dos apps aparecem aqui."), ui.matchW());
            return;
        }
        if (lastCollapsed) {   // modo condução: só resumo por app, sem texto nem abrir apps; volta com o veículo parado
            list.addView(ui.title("Modo condução"), ui.margins(ui.matchW(), 0, 6, 0, 0));
            list.addView(ui.body(NotificationPolicy.summary(items.size())));
            java.util.List<String> pk = new java.util.ArrayList<>();
            for (NotificationService.Item it : items) pk.add(it.pkg);
            for (java.util.Map.Entry<String, Integer> e : NotificationPolicy.countByPackage(pk).entrySet())
                list.addView(ui.label(e.getKey() + " · " + e.getValue()), ui.margins(ui.matchW(), 0, 4, 0, 0));
            return;
        }
        SimpleDateFormat f = new SimpleDateFormat("HH:mm", Locale.getDefault());
        for (NotificationService.Item it : items) {
            LinearLayout c = ui.card();
            c.addView(ui.label(f.format(new Date(it.when)) + " · " + it.pkg));
            c.addView(ui.text(NotificationPolicy.shortTitle(it.title), 17, ui.p.text, true), ui.margins(ui.matchW(), 0, 4, 0, 0));
            if (!it.text.isEmpty()) c.addView(ui.body(it.text));
            c.setClickable(true);
            c.setOnClickListener(v -> { host.closePanel(); Apps.launch(host, it.pkg); });
            list.addView(c, ui.margins(ui.matchW(), 0, 0, 0, 10));
        }
    }

    @Override public void onShow() { NotificationService.addListener(this); render(); }
    @Override public void onVehicle(br.os308.shell.vehicle.VehicleSnapshot s) {
        if (list != null && NotificationPolicy.collapsed(host.driveActive(), host.prefs().driveHideNotif()) != lastCollapsed) render();
    }
    @Override public void onHide() { NotificationService.removeListener(this); }
    @Override public void onNotificationsChanged() { host.runOnUiThread(this::render); }
}
