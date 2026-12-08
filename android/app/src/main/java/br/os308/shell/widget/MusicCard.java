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
    private final boolean large;
    private android.animation.ObjectAnimator disc;
    private final MediaHub hub;
    private final boolean compact;   // cartão do Início: sem espaço para a fileira de rádio nem o atalho (anterior/próxima viram seek)
    private final LinearLayout radioBox;
    private final TextView note, openNwd;
    private String nwdPkg;
    // últimos valores aplicados à UI: só toca nas Views quando algo mudou (evita requestLayout/invalidate a cada tick)
    private String lastTitle, lastArtist, lastApp, lastNote;
    private boolean noteShown, radioShown, openShown, lastNoteWarn, lastNoteWarnSet;
    private int lastProgress = -1;

    public MusicCard(Ui ui, boolean large) { this(ui, large, false); }

    /** compact: capa menor, sem barra de progresso (cartão do Início). */
    public MusicCard(Ui ui, boolean large, boolean compact) {
        this.ui = ui;
        this.compact = compact;
        this.large = large;
        hub = MediaHub.get(ui.ctx());
        view = ui.card();
        LinearLayout top = ui.row();
        art = new ImageView(ui.ctx());
        art.setBackground(ui.round(ui.p.surface2, large ? 80 : 10));   // grande: disco
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setClipToOutline(true);
        int s = ui.dp(large ? 120 : compact ? 52 : 88);   // 120 dp: sobra altura para a fileira de rádio, a nota e o botão NWD (56 dp) a 1024x600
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
        ctr.addView(control(new Icon(Icon.Kind.PREV, ui.p.text), "Anterior", false, v -> hub.previous()), Ui.weight(1));
        playButton = (ImageView) control(playIcon, "Tocar ou pausar", true, v -> hub.playPause());
        ctr.addView(playButton, ui.margins(Ui.weight(1.3f), 10, 0, 10, 0));
        ctr.addView(control(new Icon(Icon.Kind.NEXT, ui.p.text), "Próxima", false, v -> hub.next()), Ui.weight(1));
        view.addView(ctr, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(large ? 72 : compact ? 52 : 64)), 0, compact ? 6 : 0, 0, 0));

        // Rádio (ADR-008): só aparece com a fonte rádio exibida; cada toque passa pelo NwdMediaGuard.
        radioBox = ui.col();
        LinearLayout rr = ui.row();
        rr.setGravity(Gravity.CENTER);
        rr.addView(radioBtn("‹ Pred", v -> hub.control().radioPrefab(false), null), ui.margins(Ui.weight(1), 0, 0, 4, 0));
        rr.addView(radioBtn("‹ Sint", v -> hub.control().radioSeek(false), v -> { hub.control().radioSearch(false); return true; }),
                ui.margins(Ui.weight(1), 0, 0, 4, 0));
        rr.addView(radioBtn("Sint ›", v -> hub.control().radioSeek(true), v -> { hub.control().radioSearch(true); return true; }),
                ui.margins(Ui.weight(1), 0, 0, 4, 0));
        rr.addView(radioBtn("Pred ›", v -> hub.control().radioPrefab(true), null), ui.margins(Ui.weight(1), 0, 0, 4, 0));
        rr.addView(radioBtn("Banda", v -> hub.control().radioChangeBand(), null), Ui.weight(1));
        radioBox.addView(rr, ui.matchW());
        if (large) radioBox.addView(ui.label("Sint: toque = passo; segurar = busca automática"), ui.margins(ui.matchW(), 0, 4, 0, 0));
        radioBox.setVisibility(View.GONE);
        view.addView(radioBox, ui.margins(ui.matchW(), 0, 8, 0, 0));

        note = ui.text("", 13, ui.p.textDim, false);
        note.setSingleLine(true);
        note.setEllipsize(android.text.TextUtils.TruncateAt.END);
        note.setVisibility(View.GONE);
        view.addView(note, ui.margins(ui.matchW(), 0, 6, 0, 0));

        openNwd = ui.text("Abrir app NWD", 14, ui.p.textDim, true);
        openNwd.setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8));
        openNwd.setGravity(Gravity.CENTER);
        openNwd.setMinHeight(ui.dp(br.os308.shell.core.UiTokens.TOUCH_PRIMARY));
        openNwd.setBackground(ui.round(ui.p.surface2, 12));
        openNwd.setClickable(true);
        openNwd.setVisibility(View.GONE);
        openNwd.setOnClickListener(v -> { if (nwdPkg != null) br.os308.shell.core.Apps.launch(ui.ctx(), nwdPkg); });
        view.addView(openNwd, ui.margins(ui.wrap(), 0, 6, 0, 0));
    }

    private interface LongClick { boolean on(View v); }

    private TextView radioBtn(String label, View.OnClickListener click, LongClick lc) {
        TextView b = ui.button(label, false, click);
        b.setTextSize(14);
        b.setMinHeight(ui.dp(48));
        b.setPadding(ui.dp(4), ui.dp(6), ui.dp(4), ui.dp(6));
        if (lc != null) b.setOnLongClickListener(v -> lc.on(v));
        return b;
    }

    private View control(Icon icon, String desc, boolean primary, View.OnClickListener l) {
        ImageView b = new ImageView(ui.ctx());
        b.setImageDrawable(icon);
        b.setContentDescription(desc);
        b.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16));
        b.setBackground(ui.round(primary ? ui.p.accent : ui.p.surface2, 16));
        b.setClickable(true);
        b.setOnClickListener(l);
        return b;
    }

    /** Disco gira só com música tocando, tela visível e fora do modo leve. */
    private void spin(boolean on) {
        if (disc == null) return;
        if (!on || br.os308.shell.core.Motion.light()) { disc.cancel(); art.setRotation(0f); }
        else if (!disc.isStarted()) disc.start();
    }

    public void attach() {
        hub.addListener(this);
        if (disc == null && large) {
            disc = android.animation.ObjectAnimator.ofFloat(art, "rotation", 0f, 360f);
            disc.setDuration(12_000);
            disc.setInterpolator(new android.view.animation.LinearInterpolator());
            disc.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        }
        spin(playStateKnown && lastPlaying);
    }

    public void detach() {
        hub.removeListener(this);
        spin(false);
    }

    @Override
    public void onMedia(MediaHub.NowPlaying np) {
        String t = MediaState.title(np.kind, np.title);
        if (!t.equals(lastTitle)) { title.setText(t); lastTitle = t; }
        boolean wrap = np.kind != MediaState.Kind.ACTIVE;   // o motivo de "sem mídia" é longo: quebra em até 3 linhas
        if (wrap != artistWrap) {
            artistWrap = wrap;
            artist.setSingleLine(!wrap);
            if (wrap) artist.setMaxLines(3);
        }
        String ar = np.artist == null ? "" : np.artist;
        if (!ar.equals(lastArtist)) { artist.setText(ar); lastArtist = ar; }
        String ap = np.app == null ? "" : np.app;
        if (!ap.equals(lastApp)) { app.setText(ap); lastApp = ap; }
        nwdPkg = np.nwdPackage;
        boolean showOpen = np.nwdPackage != null && !compact;
        if (showOpen != openShown) { openNwd.setVisibility(showOpen ? View.VISIBLE : View.GONE); openShown = showOpen; }
        boolean showRadio = np.radioControls && !compact;
        if (showRadio != radioShown) { radioBox.setVisibility(showRadio ? View.VISIBLE : View.GONE); radioShown = showRadio; }
        boolean showNote = np.note != null && !np.note.isEmpty();
        if (showNote != noteShown) { note.setVisibility(showNote ? View.VISIBLE : View.GONE); noteShown = showNote; }
        if (showNote && (!np.note.equals(lastNote) || np.noteWarn != lastNoteWarn || !lastNoteWarnSet)) {
            note.setText(np.note);
            note.setTextColor(np.noteWarn ? ui.p.warn : ui.p.textDim);
            lastNote = np.note;
            lastNoteWarn = np.noteWarn;
            lastNoteWarnSet = true;
        }
        if (np.art != null) {
            if (np.art != lastArt) { art.setImageBitmap(np.art); lastArt = np.art; }
            musicIconShown = false;
        } else if (lastArt != null || !musicIconShown) {
            art.setImageDrawable(musicIcon); lastArt = null; musicIconShown = true;
        }
        int prog = np.durationMs > 0 ? (int) (1000 * np.positionMs / np.durationMs) : 0;
        if (prog != lastProgress) { progress.setProgress(prog); lastProgress = prog; }
        if (!playStateKnown || np.playing != lastPlaying) {
            playButton.setImageDrawable(np.playing ? pauseIcon : playIcon);
            lastPlaying = np.playing;
            spin(np.playing);
            playStateKnown = true;
        }
    }
}
