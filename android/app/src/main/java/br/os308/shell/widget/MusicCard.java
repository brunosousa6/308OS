package br.os308.shell.widget;

import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import br.os308.shell.core.Ui;
import br.os308.shell.media.MediaHub;
import br.os308.shell.media.MediaState;

/** Card "tocando agora" reutilizado em Início, Música e Tela dividida. */
public final class MusicCard implements MediaHub.Listener {
    public final LinearLayout view;
    private final Ui ui;
    private final ImageView art;
    private final TextView title, artist, app;
    private final ProgressBar progress;
    // Ícones criados uma única vez e reutilizados (sem alocar a cada onMedia).
    private final Icon playIcon, pauseIcon, musicIcon;
    private final ImageView playButton;
    private boolean playStateKnown, lastPlaying;
    private android.graphics.Bitmap lastArt;
    private boolean musicIconShown;
    private boolean artistWrap;
    private final MediaHub hub;

    public MusicCard(Ui ui, boolean large) { this(ui, large, false); }

    /** compact: capa menor, sem barra de progresso (cartão do Início). */
    public MusicCard(Ui ui, boolean large, boolean compact) {
        this.ui = ui;
        hub = MediaHub.get(ui.ctx());
        view = ui.card();
        LinearLayout top = ui.row();
        art = new ImageView(ui.ctx());
        art.setBackground(ui.round(ui.p.surface2, 10));
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setClipToOutline(true);
        int s = ui.dp(large ? 200 : compact ? 62 : 88);
        top.addView(art, new LinearLayout.LayoutParams(s, s));
        LinearLayout meta = ui.col();
        meta.setPadding(ui.dp(16), 0, 0, 0);
        title = ui.text("—", large ? 28 : compact ? 22 : 20, ui.p.text, true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        artist = ui.text("", large ? 20 : 16, ui.p.textDim, false);
        artist.setSingleLine(true);
        app = ui.label("");
        meta.addView(title);
        meta.addView(artist, ui.margins(ui.matchW(), 0, 6, 0, 0));
        meta.addView(app, ui.margins(ui.matchW(), 0, 6, 0, 0));
        top.addView(meta, Ui.weight(1));
        view.addView(top, ui.matchW());

        progress = new ProgressBar(ui.ctx(), null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(ui.p.accent));
        view.addView(progress, ui.margins(ui.matchW(), 0, 14, 0, 6));
        if (compact) progress.setVisibility(View.GONE);

        LinearLayout ctr = ui.row();
        ctr.setGravity(Gravity.CENTER);
        playIcon = new Icon(Icon.Kind.PLAY, ui.p.accentText);
        pauseIcon = new Icon(Icon.Kind.PAUSE, ui.p.accentText);
        musicIcon = new Icon(Icon.Kind.MUSIC, ui.p.textDim);
        ctr.addView(control(new Icon(Icon.Kind.PREV, ui.p.text), false, v -> hub.previous()), Ui.weight(1));
        playButton = (ImageView) control(playIcon, true, v -> hub.playPause());
        ctr.addView(playButton, ui.margins(Ui.weight(1.3f), 10, 0, 10, 0));
        ctr.addView(control(new Icon(Icon.Kind.NEXT, ui.p.text), false, v -> hub.next()), Ui.weight(1));
        view.addView(ctr, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(large ? 80 : compact ? 50 : 64)), 0, compact ? 10 : 0, 0, 0));
    }

    private View control(Icon icon, boolean primary, View.OnClickListener l) {
        ImageView b = new ImageView(ui.ctx());
        b.setImageDrawable(icon);
        b.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16));
        b.setBackground(ui.round(primary ? ui.p.accent : ui.p.surface2, 16));
        b.setClickable(true);
        b.setOnClickListener(l);
        return b;
    }

    public void attach() { hub.addListener(this); }
    public void detach() { hub.removeListener(this); }

    @Override
    public void onMedia(MediaHub.NowPlaying np) {
        title.setText(MediaState.title(np.kind, np.title));
        boolean wrap = np.kind != MediaState.Kind.ACTIVE;   // o motivo de "sem mídia" é longo: quebra em até 3 linhas
        if (wrap != artistWrap) {
            artistWrap = wrap;
            artist.setSingleLine(!wrap);
            if (wrap) artist.setMaxLines(3);
        }
        artist.setText(np.artist == null ? "" : np.artist);
        app.setText(np.app == null ? "" : np.app);
        if (np.art != null) {
            if (np.art != lastArt) { art.setImageBitmap(np.art); lastArt = np.art; }
            musicIconShown = false;
        } else if (lastArt != null || !musicIconShown) {
            art.setImageDrawable(musicIcon); lastArt = null; musicIconShown = true;
        }
        progress.setProgress(np.durationMs > 0 ? (int) (1000 * np.positionMs / np.durationMs) : 0);
        if (!playStateKnown || np.playing != lastPlaying) {
            playButton.setImageDrawable(np.playing ? pauseIcon : playIcon);
            lastPlaying = np.playing;
            playStateKnown = true;
        }
    }
}
