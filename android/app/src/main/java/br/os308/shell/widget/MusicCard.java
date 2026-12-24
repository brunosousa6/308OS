package br.os308.shell.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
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
    private final ArtView art;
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
    private final MediaHub hub;
    private final boolean compact;   // cartão do Início: sem espaço para a fileira de rádio nem o atalho (anterior/próxima viram seek)
    private final LinearLayout radioBox;
    private final TextView note, openNwd, radioHint;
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
        art = new ArtView(ui.ctx(), ui.p.accent, large);
        art.setBackground(ui.round(ui.p.surface2, large ? 80 : 10));   // grande: disco — a barra de som (C33) desenha sobre ele
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setClipToOutline(true);
        int s = ui.dp(large ? 104 : compact ? 52 * Math.max(1f, ui.p.fontScale) : 88);   // 104 dp: sobra altura para a fileira de rádio, a nota e o botão NWD (56 dp) a 1024x600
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
        meta.addView(artist, ui.margins(ui.matchW(), 0, compact ? 2 : 6, 0, 0));
        if (compact) app.setVisibility(View.GONE);   // a origem não cabe em 52 dp e empurrava o artista para fora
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
        playIcon = new Icon(Icon.Kind.PLAY, ui.onPrimary());
        pauseIcon = new Icon(Icon.Kind.PAUSE, ui.onPrimary());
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
        // por extenso só no cartão grande; na tela dividida não cabe
        String preset = large ? "Predefinida" : "Pred", tune = large ? "Sintonia" : "Sint";
        float wPreset = large ? 1.3f : 1f, wTune = large ? 1.1f : 1f, wBand = large ? 0.8f : 1f;
        rr.addView(radioBtn("‹ " + preset, v -> hub.control().radioPrefab(false), null), ui.margins(Ui.weight(wPreset), 0, 0, 4, 0));
        rr.addView(radioBtn("‹ " + tune, v -> hub.control().radioSeek(false), v -> { hub.control().radioSearch(false); return true; }),
                ui.margins(Ui.weight(wTune), 0, 0, 4, 0));
        rr.addView(radioBtn(tune + " ›", v -> hub.control().radioSeek(true), v -> { hub.control().radioSearch(true); return true; }),
                ui.margins(Ui.weight(wTune), 0, 0, 4, 0));
        rr.addView(radioBtn(preset + " ›", v -> hub.control().radioPrefab(true), null), ui.margins(Ui.weight(wPreset), 0, 0, 4, 0));
        rr.addView(radioBtn("Banda", v -> hub.control().radioChangeBand(), null), Ui.weight(wBand));
        radioBox.addView(rr, ui.matchW());
        radioHint = large ? ui.label("Sintonia: toque = passo; segurar = busca automática") : null;
        radioBox.setVisibility(View.GONE);
        view.addView(radioBox, ui.margins(ui.matchW(), 0, 8, 0, 0));

        note = ui.text("", 14, ui.p.textDim, false);
        note.setSingleLine(true);
        note.setEllipsize(android.text.TextUtils.TruncateAt.END);
        note.setVisibility(View.GONE);
        view.addView(note, ui.margins(ui.matchW(), 0, 6, 0, 0));

        openNwd = ui.text("Abrir app NWD", 17, ui.p.text, true);   // ativo: não pode parecer desabilitado
        openNwd.setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8));
        openNwd.setGravity(Gravity.CENTER);
        openNwd.setMinHeight(ui.dp(br.os308.shell.core.UiTokens.TOUCH_PRIMARY));
        openNwd.setBackground(ui.round(ui.p.surface2, 12));
        openNwd.setClickable(true);
        openNwd.setVisibility(View.GONE);
        openNwd.setOnClickListener(v -> { if (nwdPkg != null) br.os308.shell.core.Apps.launch(ui.ctx(), nwdPkg); });
        if (large) {   // dica e atalho na mesma linha: a altura poupada vai para os botões de rádio de 56 dp
            LinearLayout foot = ui.row();
            radioHint.setVisibility(View.GONE);
            foot.addView(radioHint, Ui.weight(1));
            foot.addView(openNwd, ui.margins(ui.wrap(), 8, 0, 0, 0));
            view.addView(foot, ui.margins(ui.matchW(), 0, 6, 0, 0));
        } else view.addView(openNwd, ui.margins(ui.wrap(), 0, 6, 0, 0));
    }

    private interface LongClick { boolean on(View v); }

    private TextView radioBtn(String label, View.OnClickListener click, LongClick lc) {
        TextView b = ui.button(label, false, click);
        b.setTextSize(17);
        b.setSingleLine(true);
        b.setMinHeight(ui.dp(br.os308.shell.core.UiTokens.DRIVE_TOUCH));
        b.setPadding(ui.dp(4), ui.dp(6), ui.dp(4), ui.dp(6));
        if (lc != null) b.setOnLongClickListener(v -> lc.on(v));
        return b;
    }

    private View control(Icon icon, String desc, boolean primary, View.OnClickListener l) {
        ImageView b = new ImageView(ui.ctx());
        b.setImageDrawable(icon);
        b.setContentDescription(desc);
        b.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16));
        b.setBackground(primary ? ui.primaryBg(16) : ui.round(ui.p.surface2, 16));
        b.setClickable(true);
        b.setOnClickListener(l);
        return b;
    }

    public void attach() {
        hub.addListener(this);
        // C33: janela nova da barra de som a cada entrada na tela (só no cartão grande; o disco girava sem parar)
        if (playStateKnown && lastPlaying) art.playStart();
    }

    public void detach() {
        hub.removeListener(this);
        art.stop();
    }

    @Override
    public void onMedia(MediaHub.NowPlaying np) {
        String t = MediaState.title(np.kind, np.title);
        String ar = np.artist == null ? "" : np.artist;
        String ap = np.app == null ? "" : np.app;
        // faixa nova (título/artista/fonte): reabre a janela da barra de som — a curta informa a troca (C33)
        boolean trackChanged = !t.equals(lastTitle) || !ar.equals(lastArtist) || !ap.equals(lastApp);
        if (!t.equals(lastTitle)) { title.setText(t); lastTitle = t; }
        boolean wrap = np.kind != MediaState.Kind.ACTIVE;   // o motivo de "sem mídia" é longo: quebra em até 3 linhas
        if (wrap != artistWrap) {
            artistWrap = wrap;
            artist.setSingleLine(!wrap);
            if (wrap) artist.setMaxLines(3);
        }
        if (!ar.equals(lastArtist)) { artist.setText(ar); lastArtist = ar; }
        if (!ap.equals(lastApp)) { app.setText(ap); lastApp = ap; }
        nwdPkg = np.nwdPackage;
        boolean showOpen = np.nwdPackage != null && !compact;
        if (showOpen != openShown) { openNwd.setVisibility(showOpen ? View.VISIBLE : View.GONE); openShown = showOpen; }
        boolean showRadio = np.radioControls && !compact;
        if (showRadio != radioShown) {
            radioBox.setVisibility(showRadio ? View.VISIBLE : View.GONE);
            if (radioHint != null) radioHint.setVisibility(showRadio ? View.VISIBLE : View.GONE);
            radioShown = showRadio;
        }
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
            if (np.playing) art.playStart(); else art.playStop();
            playStateKnown = true;
        } else if (trackChanged && np.playing) {
            art.trackChange();   // faixa trocou com o play já conhecido: janela nova da barra de som
        }
    }

    /**
     * Capa/disco do cartão grande (C33): o giro infinito do disco virou BARRA DE SOM sobre a capa — um filete escuro
     * com barrinhas que pulsam a {@link AnimBudget#SOUND_FRAME_MS 10 qps} enquanto toca, com teto de
     * {@link AnimBudget#SOUND_MAX_MS 10 s} por faixa/entrada de play (o disco girava na taxa máxima da tela, sem parar).
     * Fora da janela, pausado, em modo leve ou com o Android Auto na tela: nada desenha, nada agenda. O pulso é um
     * padrão FIXO (sem aleatório): barato, reproduzível e sem alocação em onDraw. Só o cartão grande (Mídia): o
     * compacto de Início/Dividido nunca animou e continua parado.
     */
    private static final class ArtView extends ImageView {
        /** Altura das barrinhas do padrão (0..1): sequência fixa, sem aleatório. */
        private static final float[] PULSE = {0.35f, 0.85f, 0.55f, 1f, 0.45f, 0.75f, 0.3f, 0.95f, 0.5f, 0.8f};
        private static final int BARS = 4;

        private final boolean large;
        private final Paint scrim = new Paint(), bar = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF strip = new RectF(), one = new RectF();
        private final float d;
        private boolean playing;
        private long startMs;   // início da janela (0 = barra fechada)
        private int frame;      // passo do padrão (avança 1 por quadro desenhado)

        ArtView(Context c, int accentColor, boolean large) {
            super(c);
            this.large = large;
            d = c.getResources().getDisplayMetrics().density;
            scrim.setColor(0x99000000);   // filete escuro sobre a capa: lê de dia e de noite
            bar.setColor(accentColor);
        }

        /** Começou a tocar (ou a tela entrou tocando): abre a janela de 10 s da barra. */
        void playStart() {
            playing = true;
            open();
        }

        /** Faixa nova com o play já em curso: reabre a janela (a troca é a informação). */
        void trackChange() {
            if (playing) open();
        }

        /** Parou de tocar: fecha a barra na hora. */
        void playStop() {
            playing = false;
            close();
        }

        /** View saiu da tela (detach): para tudo, sem deixar quadro agendado capaz de redesenhá-la. */
        void stop() {
            playing = false;
            close();
        }

        private void open() {
            startMs = android.os.SystemClock.uptimeMillis();
            invalidate();
        }

        private void close() {
            if (startMs == 0) return;
            startMs = 0;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            if (!large || !playing || startMs == 0 || br.os308.shell.core.Motion.light()) return;
            long now = android.os.SystemClock.uptimeMillis();
            if (!AnimBudget.soundLive(AnimBudget.projectionActive(), startMs, now)) return;   // teto de 10 s / AA: para
            drawSoundBar(c);
            if (isShown()) postInvalidateDelayed(AnimBudget.SOUND_FRAME_MS);   // 10 qps; o quadro fora da janela limpa e para
        }

        /** Filete na base da capa com {@link #BARS} barrinhas do padrão fixo. Sem alocação. */
        private void drawSoundBar(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0f || h <= 0f) return;
            float inset = 6f * d, gap = 3f * d, pad = 2f * d;
            float stripH = Math.max(12f * d, h * 0.2f);
            float top = h - inset - stripH;
            strip.set(inset, top, w - inset, top + stripH);
            c.drawRoundRect(strip, stripH / 4f, stripH / 4f, scrim);
            float bw = (strip.width() - gap * (BARS + 1)) / BARS;
            float x = strip.left + gap;
            for (int i = 0; i < BARS; i++) {
                float bh = Math.max(2f * d, PULSE[(frame + i * 2) % PULSE.length] * (stripH - 2 * pad));
                one.set(x, strip.top + pad + (stripH - 2 * pad - bh), x + bw, strip.bottom - pad);
                c.drawRoundRect(one, bw / 2f, bw / 2f, bar);
                x += bw + gap;
            }
            frame++;
        }
    }
}
