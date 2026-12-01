package br.os308.shell.screens;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Apps;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.media.MediaHub;
import br.os308.shell.media.MediaSourceSelect;
import br.os308.shell.widget.MusicCard;

/** 308 Media — player atual (qualquer app com MediaSession) e fontes; a fonte ativa fica destacada. */
public final class MusicScreen extends Screen implements MediaHub.Listener {
    private static final String[][] SOURCES = {{"Spotify", Apps.SPOTIFY}, {"YouTube Music", Apps.YT_MUSIC}, {"Rádio FM", Apps.NWD_RADIO},
            {"Bluetooth", Apps.NWD_BT_MUSIC}};
    private static final String[] PACKAGES = new String[SOURCES.length];

    static {
        for (int i = 0; i < SOURCES.length; i++) PACKAGES[i] = SOURCES[i][1];
    }

    private MusicCard card;
    private final TextView[] buttons = new TextView[SOURCES.length];
    private int active = -1;

    public MusicScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Música"; }

    @Override
    protected View build() {
        active = -1;   // botões novos (a tela pode ser recriada ao trocar dia/noite)
        LinearLayout root = ui.row();
        card = new MusicCard(ui, true);
        root.addView(card.view, ui.margins(Ui.weight(1.6f), 0, 0, 12, 0));
        LinearLayout src = ui.card();
        src.addView(ui.title("Fontes"));
        for (int i = 0; i < SOURCES.length; i++) {
            final String pkg = SOURCES[i][1];
            buttons[i] = ui.button(SOURCES[i][0], false, v -> selectSource(pkg));
            // toque longo: abre o app de origem (ex.: app de rádio/BT da NWD), como alternativa
            buttons[i].setOnLongClickListener(v -> { Apps.launch(host, pkg); return true; });
            src.addView(buttons[i], ui.margins(ui.matchW(), 0, 10, 0, 0));
        }
        src.addView(ui.button("Telefone e Bluetooth", false, v -> host.show("bluetooth")), ui.margins(ui.matchW(), 0, 10, 0, 0));
        src.addView(ui.button("Equalizador", false, v -> host.show("eq")), ui.margins(ui.matchW(), 0, 10, 0, 0));
        if (!MediaHub.get(host).hasNotificationAccess()) {
            src.addView(ui.button("Permitir ver o player", false, v -> Apps.start(host,
                    new android.content.Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))), ui.margins(ui.matchW(), 0, 10, 0, 0));
        }
        android.widget.ScrollView sv = new android.widget.ScrollView(ui.ctx());
        sv.addView(src);
        root.addView(sv, Ui.weight(1));
        return root;
    }

    /** Destaca o botão da fonte ativa; só toca nas Views quando o índice muda. */
    @Override public void onMedia(MediaHub.NowPlaying np) {
        int idx = MediaSourceSelect.choose(np.pick, np.nwdPackage, np.sessionPackage, PACKAGES);
        if (idx == active) return;
        if (active >= 0 && buttons[active] != null) ui.setPrimary(buttons[active], false);
        if (idx >= 0 && buttons[idx] != null) ui.setPrimary(buttons[idx], true);
        active = idx;
    }

    /** Rádio e Bluetooth: troca de fonte pedida ao kernel NWD (ADR-009), sem abrir o app NWD. Demais: abre o app. */
    private void selectSource(String pkg) {
        if (Apps.NWD_RADIO.equals(pkg)) {   // rádio próprio (ADR-013): liga a fonte e abre a nossa tela
            if (!MediaHub.get(host).radioIsSource()) MediaHub.get(host).control().selectSource(br.os308.shell.media.NwdMediaGuard.SOURCE_RADIO);
            host.show("radio");
        }
        else if (Apps.NWD_BT_MUSIC.equals(pkg)) MediaHub.get(host).control().selectSource(br.os308.shell.media.NwdMediaGuard.SOURCE_ANDROID);
        else Apps.launch(host, pkg);
    }

    @Override public void onShow() {
        card.attach();
        MediaHub.get(host).addListener(this);   // entrega o estado atual (destaque correto ao reabrir a tela)
    }

    @Override public void onHide() {
        card.detach();
        MediaHub.get(host).removeListener(this);
    }
}
