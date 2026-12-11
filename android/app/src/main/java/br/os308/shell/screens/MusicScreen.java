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
    private static final String[][] SOURCES = {{"Bluetooth", Apps.NWD_BT_MUSIC}, {"Rádio FM", Apps.NWD_RADIO},
            {"Spotify", Apps.SPOTIFY}, {"YouTube Music", Apps.YT_MUSIC}};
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
        // grade de 2 colunas: 5 fontes (+ permissão) cabem na altura útil sem rolagem
        LinearLayout pair = null;
        int n = 0;
        for (int i = 0; i < SOURCES.length; i++) {
            final String pkg = SOURCES[i][1];
            buttons[i] = ui.button(SOURCES[i][0], false, v -> selectSource(pkg));
            // toque longo: abre o app de origem (ex.: app de rádio/BT da NWD), como alternativa
            buttons[i].setOnLongClickListener(v -> { Apps.launch(host, pkg); return true; });
            pair = addCell(src, pair, n++, buttons[i]);
        }
        pair = addCell(src, pair, n++, ui.button("Arquivos", false, v -> host.show("player")));
        br.os308.shell.media.NotificationAccess.State ns = MediaHub.get(host).notificationState();
        if (ns != br.os308.shell.media.NotificationAccess.State.CONNECTED) {
            boolean granted = ns == br.os308.shell.media.NotificationAccess.State.GRANTED_WAITING;
            addCell(src, pair, n++, ui.button(granted ? "Reconectar" : "Permitir player", false,
                    v -> {
                        if (granted) MediaHub.get(host).rebindListener();
                        else Apps.start(host, new android.content.Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
                    }));
        }
        root.addView(src, Ui.weight(1));
        return root;
    }

    /** Põe o botão em células de 2 por linha (compactas); devolve a linha corrente. */
    private LinearLayout addCell(LinearLayout parent, LinearLayout pair, int n, TextView b) {
        b.setTextSize(16);
        b.setPadding(ui.dp(6), ui.dp(8), ui.dp(6), ui.dp(8));
        b.setSingleLine(true);
        b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if (n % 2 == 0) {
            pair = ui.row();
            parent.addView(pair, ui.margins(ui.matchW(), 0, 8, 0, 0));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ui.dp(64), 1f);
        lp.setMargins(n % 2 == 0 ? 0 : ui.dp(4), 0, n % 2 == 0 ? ui.dp(4) : 0, 0);
        pair.addView(b, lp);
        return pair;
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
        else if (Apps.NWD_BT_MUSIC.equals(pkg)) MediaHub.get(host).control().btMusicPlay();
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
