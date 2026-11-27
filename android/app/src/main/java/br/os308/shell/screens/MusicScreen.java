package br.os308.shell.screens;

import android.view.View;
import android.widget.LinearLayout;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Apps;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.media.MediaHub;
import br.os308.shell.widget.MusicCard;

/** 308 Media — player atual (qualquer app com MediaSession) e fontes. */
public final class MusicScreen extends Screen {
    private MusicCard card;

    public MusicScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Música"; }

    @Override
    protected View build() {
        LinearLayout root = ui.row();
        card = new MusicCard(ui, true);
        root.addView(card.view, ui.margins(Ui.weight(1.6f), 0, 0, 12, 0));
        LinearLayout src = ui.card();
        src.addView(ui.title("Fontes"));
        String[][] list = {{"Spotify", Apps.SPOTIFY}, {"YouTube Music", Apps.YT_MUSIC}, {"Rádio FM", Apps.NWD_RADIO},
                {"Bluetooth", Apps.NWD_BT_MUSIC}};
        for (String[] a : list) src.addView(ui.button(a[0], false, v -> Apps.launch(host, a[1])), ui.margins(ui.matchW(), 0, 10, 0, 0));
        src.addView(ui.button("Equalizador", true, v -> host.show("eq")), ui.margins(ui.matchW(), 0, 10, 0, 0));
        if (!MediaHub.get(host).hasNotificationAccess()) {
            src.addView(ui.button("Permitir ver o player", false, v -> Apps.start(host,
                    new android.content.Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))), ui.margins(ui.matchW(), 0, 10, 0, 0));
        }
        android.widget.ScrollView sv = new android.widget.ScrollView(ui.ctx());
        sv.addView(src);
        root.addView(sv, Ui.weight(1));
        return root;
    }

    @Override public void onShow() { card.attach(); }
    @Override public void onHide() { card.detach(); }
}
