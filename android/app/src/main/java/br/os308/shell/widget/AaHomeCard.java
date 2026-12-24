package br.os308.shell.widget;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import br.os308.shell.core.Motion;
import br.os308.shell.media.HomeMediaCardMode;
import br.os308.shell.media.MediaCommand;
import br.os308.shell.media.MediaCommandRouter;
import br.os308.shell.core.Ui;
import br.os308.shell.core.UiTokens;
import br.os308.shell.projection.AaArtState;
import br.os308.shell.projection.EmbeddedAaProjection;

/**
 * Cartão do Android Auto na Home: mini-player (Cockpit V3). Desenha um {@link AaMediaUi}: capa real da faixa (miniatura do :aa,
 * decodificada fora da UI, crossfade de 250 ms; sem capa = placeholder em Canvas), título, artista, progresso que avança entre as
 * leituras de ~1 Hz só enquanto PLAYING, anterior/tocar-pausar/próxima (mesmo caminho de mídia de sempre: roteador, alvo AA) e os
 * botões discretos Expandir/Dividir. Sem sessão (DISCONNECTED/CONNECTING): estado + ação de conectar. Pensado para uma coluna de
 * ~330 dp x ~230 dp; abaixo de 205 dp de altura degrada (sem rótulos de tempo; abaixo de 150 dp, sem capa).
 *
 * <p>Animações (capa, progresso, play/pause, troca de estado) param com {@link #setForeground(boolean) setForeground(false)}, com
 * o cartão fora da janela, com a faixa pausada ou com {@link Motion#light()}. Sem alocação em onDraw.
 */
public final class AaHomeCard {
    private boolean navLineOn = true;

    public interface Actions { void openAuto(); void split(); void open(); }

    private static final int FADE_MS = 250;
    private static final long TICK_MS = 200;

    /** C32 (F18): letras do cartão lido dirigindo — o teste DrivingLegibilityTest varra; manter em sincronia com os
     *  tamanhos usados abaixo. nota >= UiTokens.DRIVE_FONT_NOTE; texto >= UiTokens.DRIVE_FONT_TEXT. */
    public static final int[] DRIVE_NOTE_SP = {14};   // estado, artista, tempos, selo SIMULADO
    public static final int[] DRIVE_TEXT_SP = {17};   // título da faixa, linhas de navegação e de viagem, "Android Auto", Conectar

    private final Ui ui;
    private final Actions actions;
    private final Root view;
    private final TextView stateTv, nav, tripTv, titleTv, subTv, noticeLine, elapsed, total, simChip;
    private final LinearLayout content, navRow, tripRow, playerGroup, idleGroup, progressRow;
    private final LaneStripView laneStrip;
    private final CoverView cover;
    private final Bar bar;
    private final ImageView playBtn, prevBtn, nextBtn, splitBtn, expandBtn;
    private final TextView connectBtn;
    private final Icon iconPlay, iconPause, iconAuto, iconMusic, iconBt;
    private final ImageView headIc;
    private final TextView headName;
    private final File artDir;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AaProgressClock clock = new AaProgressClock();

    private EmbeddedAaProjection emb;
    private AaMediaUi demo;                 // build eval: faixa SIMULADA do menu de demonstração (sempre simulated)
    private AaMediaUi last;
    private String lastNav = "", lastTrip = "", notice;
    private br.os308.shell.navigation.NavigationUiPolicy.LaneStripModel lastLanes =
            br.os308.shell.navigation.NavigationUiPolicy.LaneStripModel.HIDDEN;
    private boolean liveShown, foreground = true, shownPlaying, ticking, bucketKnown, idleNow = true;
    private int bucket;
    private int shownSec = Integer.MIN_VALUE, shownTotal = Integer.MIN_VALUE;
    private String coverKey = "", coverPath;   // capa pedida/exibida (par chave+caminho)
    private int loadSeq;
    // Modo fonte (pedido 2026-12-15): com outra fonte de som em execução o cartão controla essa fonte; AA = comportamento de sempre.
    private HomeMediaCardMode.Mode srcMode = HomeMediaCardMode.Mode.AA;
    private String srcName = "", srcTitle = "", srcSub = "";
    private boolean srcPlaying, sourceShown, forceAa;
    private AaMediaUi pendingAa = AaMediaUi.DISCONNECTED;   // último estado do AA (voltamos a ele ao sair do modo fonte)
    private String pendingSub = "";

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            ticking = false;
            applyProgress(SystemClock.uptimeMillis());
            updateTick();
        }
    };

    public AaHomeCard(Ui ui, Actions a) {
        this.ui = ui;
        this.actions = a;
        artDir = new File(ui.ctx().getCacheDir(), "aa_art");
        view = new Root(ui.ctx());
        view.setOrientation(LinearLayout.VERTICAL);
        view.setBackground(ui.cardBg(ui.p.surface));
        view.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
        view.setGravity(Gravity.CENTER_VERTICAL);

        // cabeçalho: ícone + nome + (SIMULADO) + estado
        LinearLayout head = ui.row();
        headIc = new ImageView(ui.ctx());
        iconAuto = new Icon(Icon.Kind.AUTO, ui.p.accent);
        iconMusic = new Icon(Icon.Kind.MUSIC, ui.p.accent);
        iconBt = new Icon(Icon.Kind.BT, ui.p.accent);
        headIc.setImageDrawable(iconAuto);
        head.addView(headIc, new LinearLayout.LayoutParams(ui.dp(24), ui.dp(24)));
        headName = ui.text("Android Auto", UiTokens.DRIVE_FONT_TEXT, ui.p.text, true);   // C32: 16 -> 17 sp
        headName.setSingleLine(true);
        headName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        head.addView(headName, ui.margins(ui.wrap(), 10, 0, 0, 0));
        simChip = ui.simPill();
        ui.scaleText(simChip, UiTokens.DRIVE_FONT_NOTE);   // C32: selo 13 -> 14 sp
        simChip.setVisibility(View.GONE);
        head.addView(simChip, ui.margins(ui.wrap(), 8, 0, 0, 0));
        stateTv = ui.label("");
        stateTv.setSingleLine(true);
        stateTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        stateTv.setGravity(Gravity.END);
        head.addView(stateTv, ui.margins(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f), 8, 0, 0, 0));
        view.addView(head, ui.matchW());

        // C20: linha de cima da navegação — chegada e distância total da viagem (só com dado do telefone; nada deduzido)
        tripRow = ui.row();
        tripTv = ui.text("", UiTokens.DRIVE_FONT_TEXT, ui.p.accent, true);   // C32: linha de viagem lida dirigindo, 15 -> 17 sp
        tripTv.setSingleLine(true);
        tripTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tripRow.addView(tripTv, Ui.weight(1));
        tripRow.setVisibility(View.GONE);
        view.addView(tripRow, ui.margins(ui.matchW(), 0, 4, 0, 0));

        navRow = ui.row();
        nav = ui.text("", UiTokens.DRIVE_FONT_TEXT, ui.p.accent, true);   // C32: instrução de navegação lida dirigindo, 15 -> 17 sp
        nav.setSingleLine(true);
        nav.setEllipsize(android.text.TextUtils.TruncateAt.END);
        navRow.addView(nav, Ui.weight(1));
        navRow.setVisibility(View.GONE);
        view.addView(navRow, ui.margins(ui.matchW(), 0, 4, 0, 0));

        // C20: faixas da manobra corrente (a política só libera abaixo de 1 km e com faixas do telefone)
        laneStrip = new LaneStripView(ui.ctx(), ui.p);
        laneStrip.setVisibility(View.GONE);
        view.addView(laneStrip, ui.margins(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(30)), 0, 4, 0, 0));

        content = ui.col();
        content.setGravity(Gravity.CENTER_VERTICAL);
        view.addView(content, ui.margins(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f), 0, 6, 0, 0));

        // capa + textos
        LinearLayout body = ui.row();
        cover = new CoverView(ui);
        body.addView(cover, new LinearLayout.LayoutParams(ui.dp(80), ui.dp(80)));
        LinearLayout texts = ui.col();
        texts.setGravity(Gravity.CENTER_VERTICAL);
        titleTv = ui.text("", 17, ui.p.text, true);
        titleTv.setMaxLines(2);
        titleTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(titleTv, ui.matchW());
        subTv = ui.text("", 14, ui.p.textDim, false);
        subTv.setMaxLines(3);
        subTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(subTv, ui.margins(ui.matchW(), 0, 3, 0, 0));
        body.addView(texts, ui.margins(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f), 12, 0, 0, 0));
        content.addView(body, ui.matchW());

        // progresso + controles (live)
        playerGroup = ui.col();
        progressRow = ui.row();
        elapsed = ui.text("0:00", UiTokens.DRIVE_FONT_NOTE, ui.p.textDim, false);   // C32: 12 -> 14 sp
        total = ui.text("--:--", UiTokens.DRIVE_FONT_NOTE, ui.p.textDim, false);   // C32
        elapsed.setSingleLine(true);
        total.setSingleLine(true);
        bar = new Bar(ui);
        progressRow.addView(elapsed, ui.wrap());
        progressRow.addView(bar, ui.margins(new LinearLayout.LayoutParams(0, ui.dp(16), 1f), 8, 0, 8, 0));
        progressRow.addView(total, ui.wrap());
        playerGroup.addView(progressRow, ui.margins(ui.matchW(), 0, 6, 0, 0));
        LinearLayout ctl = ui.row();
        iconPlay = new Icon(Icon.Kind.PLAY, ui.onPrimary());
        iconPause = new Icon(Icon.Kind.PAUSE, ui.onPrimary());
        prevBtn = iconButton(new Icon(Icon.Kind.PREV, ui.p.text), "Anterior", KeyEvent.KEYCODE_MEDIA_PREVIOUS, false);
        playBtn = iconButton(iconPlay, "Tocar ou pausar", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, true);
        nextBtn = iconButton(new Icon(Icon.Kind.NEXT, ui.p.text), "Próxima", KeyEvent.KEYCODE_MEDIA_NEXT, false);
        ctl.addView(prevBtn, new LinearLayout.LayoutParams(ui.dp(52), ui.dp(48)));
        ctl.addView(playBtn, ui.margins(new LinearLayout.LayoutParams(ui.dp(56), ui.dp(48)), 6, 0, 0, 0));
        ctl.addView(nextBtn, ui.margins(new LinearLayout.LayoutParams(ui.dp(52), ui.dp(48)), 6, 0, 0, 0));
        ctl.addView(new View(ui.ctx()), Ui.weight(1));
        splitBtn = glyphButton(new Icon(Icon.Kind.SPLIT, ui.p.textDim), "Tela dividida", v -> actions.split());
        expandBtn = glyphButton(new Corners(ui.p.textDim, ui.dp(2)), "Abrir projeção", v -> actions.open());
        ctl.addView(splitBtn, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        ctl.addView(expandBtn, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        playerGroup.addView(ctl, ui.margins(ui.matchW(), 0, 4, 0, 0));
        content.addView(playerGroup, ui.matchW());

        // ação de conectar (sem sessão)
        idleGroup = ui.col();
        connectBtn = ui.button("Conectar", true, v -> actions.openAuto());
        ui.scaleText(connectBtn, UiTokens.DRIVE_FONT_TEXT);   // C32: 16 -> 17 sp
        connectBtn.setMinHeight(ui.dp(UiTokens.DRIVE_TOUCH));   // C32: sem sessão há folga: 48 -> 56 dp
        connectBtn.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(4));
        idleGroup.addView(connectBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(UiTokens.DRIVE_TOUCH)));
        content.addView(idleGroup, ui.margins(ui.matchW(), 0, 10, 0, 0));

        noticeLine = ui.label("");
        noticeLine.setMaxLines(2);
        noticeLine.setVisibility(View.GONE);
        view.addView(noticeLine, ui.margins(ui.matchW(), 0, 4, 0, 0));

        view.setClickable(true);
        view.setOnClickListener(v -> { if (!liveShown && !sourceShown) actions.openAuto(); });
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { updateTick(); }
            @Override public void onViewDetachedFromWindow(View v) { stopMotion(); }
        });
        playerGroup.setVisibility(View.GONE);
        show(AaMediaUi.DISCONNECTED, "");
    }

    // ---- API pública ---------------------------------------------------------------------------------------------------------

    public View view() { return view; }

    /** Há sessão viva (a Home dá mais altura ao cartão). */
    public boolean liveShown() { return liveShown; }

    /** Liga o cartão ao backend (null = motor embutido indisponível). */
    public void bind(EmbeddedAaProjection e) { emb = e; }

    /** Home em primeiro plano? false para toda animação (capa, progresso, play/pause); true a retoma se ainda cabe. Main thread. */
    public void setForeground(boolean f) {
        if (foreground == f) return;
        foreground = f;
        if (!f) stopMotion(); else updateTick();
    }

    /**
     * Build eval (menu de demonstração): mostra [m] no lugar do estado real. Quem chama deve passar {@code simulated = true}; o cartão
     * então exibe a faixa SIMULADO. null volta ao estado real. Os botões de mídia ficam sem efeito enquanto há demonstração.
     */
    public void setDemo(AaMediaUi m) { demo = m; }

    private String notice() { return notice; }

    /** Motivo de um pedido de modo bloqueado (ré/suspensão) a exibir no cartão; null/vazio = nenhum (AA-01). */
    public void setNotice(String n) { notice = n; }

    /** Texto de navegação "300 m · Vire à direita · Av. X" (função pura; vazio sem instrução). */
    public static String navText(String action, int distanceMeters, String road) {
        if ((action == null || action.isEmpty()) && (road == null || road.isEmpty())) return "";
        StringBuilder sb = new StringBuilder();
        if (distanceMeters >= 0) sb.append(distanceMeters >= 1000 ? (distanceMeters / 100) / 10f + " km" : distanceMeters + " m").append(" · ");
        if (action != null && !action.isEmpty()) sb.append(action);
        if (road != null && !road.isEmpty()) sb.append(sb.length() > 0 && action != null && !action.isEmpty() ? " · " : "").append(road);
        return sb.toString();
    }

    /** Liga/desliga a linha de navegação do cartão (V3: desligada, o palco do carro já mostra a orientação). */
    public void setNavLine(boolean on) { navLineOn = on; }

    /** "Em 320 m · Vire à esquerda · Rua" a partir do modelo da política (função pura; vazio quando oculto). */
    public static String navLine(br.os308.shell.navigation.NavigationUiPolicy.Model m) {
        if (m == null || !m.visible()) return "";
        StringBuilder sb = new StringBuilder();
        if (!m.distanceText.isEmpty()) sb.append(m.distanceText);
        if (!m.title.isEmpty()) sb.append(sb.length() > 0 ? " · " : "").append(m.title);
        if (!m.road.isEmpty()) sb.append(sb.length() > 0 ? " · " : "").append(m.road);
        return sb.toString();
    }

    /** Linha de mídia "Título · Artista" (função pura); sem título, aviso honesto. */
    public static String mediaLine(String title, String artist) {
        if (title == null || title.isEmpty()) return "Nenhuma mídia no telefone";
        return artist == null || artist.isEmpty() ? title : title + " · " + artist;
    }

    /** O motivo do bloqueio é exibido em linha própria para permanecer legível. */
    public static String stateLine(br.os308.shell.projection.AaMode mode, String notice) { return "conectado · " + mode.label(); }
    public static String noticeLine(String notice) { if (notice == null || notice.isEmpty()) return ""; return notice.startsWith("Bloqueado:") ? notice : "Bloqueado: " + notice; }

    private boolean oneLineIdle;

    /** Início clássico: sem telefone o cartão é baixo e a terceira linha saía cortada; estado e motivo vão juntos. */
    public void setOneLineIdle(boolean on) { oneLineIdle = on; }

    /** Repinta. [subtitle] é o texto de estado de sempre (UsbPhone.embeddedSubtitle). Main thread. */
    public void refresh(String subtitle) {
        AaMediaUi m = demo != null ? demo : emb != null ? emb.mediaUi() : AaMediaUi.DISCONNECTED;
        show(m, subtitle);
        String reason = noticeLine(notice());
        boolean showNotice = liveShown && demo == null && !sourceShown && !reason.isEmpty();
        Ui.setTextIfChanged(noticeLine, reason);
        setVisible(noticeLine, showNotice);
        // linha vinda da orientação tipada (mesma política do palco); no V3 fica escondida porque o palco já mostra
        br.os308.shell.navigation.NavigationUiPolicy.Model nm =
                liveShown && demo == null && !sourceShown && emb != null ? emb.navigationUi() : null;
        String n = navLineOn && nm != null ? navLine(nm) : "";
        if (!n.equals(lastNav)) { lastNav = n; nav.setText(n); setVisible(navRow, !n.isEmpty()); }
        // C20: chegada/distância total na linha de cima e faixas abaixo — a política oculta sem dado do telefone,
        // longe do giro (> 1 km) ou com a manobra trocada; nenhum valor é deduzido aqui
        String trip = nm != null ? nm.tripText : "";
        if (!trip.equals(lastTrip)) { lastTrip = trip; tripTv.setText(trip); }
        setVisible(tripRow, !trip.isEmpty());
        br.os308.shell.navigation.NavigationUiPolicy.LaneStripModel lanes =
                nm != null ? nm.lanes : br.os308.shell.navigation.NavigationUiPolicy.LaneStripModel.HIDDEN;
        if (!lanes.equals(lastLanes)) { lastLanes = lanes; laneStrip.setModel(lanes); }
        setVisible(laneStrip, lanes.visible());
    }

    /** Desenha [m]. Público para a Home V3/testes visuais; o estado real chega por {@link #refresh(String)}. */
    public void show(AaMediaUi m, String subtitle) {
        pendingAa = m;
        pendingSub = subtitle;
        liveShown = m.state != AaMediaUi.State.DISCONNECTED && m.state != AaMediaUi.State.CONNECTING;
        if (effectiveMode() != HomeMediaCardMode.Mode.AA) { renderSource(); return; }   // outra fonte em execução: o cartão a controla
        if (sourceShown) leaveSource();
        long now = SystemClock.uptimeMillis();
        AaMediaUi.State s = m.state;
        boolean idle = s == AaMediaUi.State.DISCONNECTED || s == AaMediaUi.State.CONNECTING;
        boolean first = last == null;
        boolean forced = forceAa;
        forceAa = false;
        boolean stateChanged = first || forced || last.state != s;
        liveShown = !idle;
        if (stateChanged) {
            idleNow = idle;
            applyGroups();
            connectBtn.setText(s == AaMediaUi.State.CONNECTING ? "Ver conexão" : "Conectar");
            cover.setPlaceholderIcon(m.hasTrack() || s == AaMediaUi.State.NO_MEDIA ? Icon.Kind.MUSIC : Icon.Kind.AUTO);
            if (!first && !forced) fadeIn(content);
        }
        // textos (só trocam se mudaram: Mali-400)
        String head = idle ? "" : demo != null ? "demonstração" : stateLine(br.os308.shell.projection.AaModeController.get().mode(), notice());
        Ui.setTextIfChanged(stateTv, head);
        setVisible(simChip, m.simulated);
        String title, sub;
        if (m.hasTrack()) { title = m.title; sub = m.artist; }
        else if (s == AaMediaUi.State.NO_MEDIA) { title = "Nenhuma mídia"; sub = "Nada tocando no telefone"; }
        else if (s == AaMediaUi.State.CONNECTING) { title = "Conectando..."; sub = subtitle == null ? "" : subtitle; }
        else { title = "Desconectado"; sub = subtitle == null || subtitle.isEmpty() ? "Conecte o telefone por USB" : subtitle; }
        if (idle && oneLineIdle && br.os308.shell.projection.UsbPhone.TXT_NOT_INSTALLED.equals(sub)) { title = "Receptor não instalado"; sub = ""; }
        else if (s == AaMediaUi.State.CONNECTING && oneLineIdle) sub = "";   // o detalhe repetia "Conectando"
        else if (idle && oneLineIdle && !sub.isEmpty()) { title += " · " + sub; sub = ""; }
        Ui.setTextIfChanged(titleTv, title);
        Ui.setTextIfChanged(subTv, sub);
        setVisible(subTv, !sub.isEmpty());
        setVisible(progressRow, m.hasTrack() && m.durationSec > 0);
        showCover(m);
        // play/pause: troca o ícone com uma pequena transição; botões de mídia sem efeito sem backend real
        boolean playing = s == AaMediaUi.State.PLAYING;
        if (playing != shownPlaying || first || forced) {
            shownPlaying = playing;
            playBtn.setImageDrawable(playing ? iconPause : iconPlay);
            if (!first && !forced) popIn(playBtn);
        }
        clock.sync(m.hasTrack() ? m.artKey : "", m.hasTrack() ? m.positionSec : -1, m.hasTrack() ? m.durationSec : -1, playing, now);
        last = m;
        applyProgress(now);
        updateTick();
    }

    // ---- modo fonte ----------------------------------------------------------------------------------------------------------

    private HomeMediaCardMode.Mode effectiveMode() { return demo != null ? HomeMediaCardMode.Mode.AA : srcMode; }

    /**
     * Fonte de som em execução (rádio NWD, Bluetooth, player): o cartão mostra nome/título e controla essa fonte. {@code mode = AA}
     * (ou null) volta ao cartão do Android Auto. Ignorado enquanto há demonstração SIMULADA. Main thread; só repinta se algo mudou.
     */
    public void setSource(HomeMediaCardMode.Mode mode, String name, String title, String sub, boolean playing) {
        HomeMediaCardMode.Mode m = mode == null ? HomeMediaCardMode.Mode.AA : mode;
        if (m == HomeMediaCardMode.Mode.AA) { name = ""; title = ""; sub = ""; playing = false; }
        if (name == null) name = "";
        if (title == null) title = "";
        if (sub == null) sub = "";
        if (m == srcMode && playing == srcPlaying && name.equals(srcName) && title.equals(srcTitle) && sub.equals(srcSub)) return;
        srcMode = m;
        srcName = name;
        srcTitle = title;
        srcSub = sub;
        srcPlaying = playing;
        show(pendingAa, pendingSub);
    }

    /** Modo atual do cartão (AA ou a fonte controlada). */
    public HomeMediaCardMode.Mode sourceMode() { return effectiveMode(); }

    private void renderSource() {
        HomeMediaCardMode.Mode m = effectiveMode();
        boolean entering = !sourceShown;
        sourceShown = true;
        if (entering) {
            coverKey = "";
            coverPath = null;
            loadSeq++;
            cover.setBitmap(null, false);
            cover.setPlaceholderIcon(Icon.Kind.MUSIC);
            fadeIn(content);
        }
        headIc.setImageDrawable(m == HomeMediaCardMode.Mode.BLUETOOTH ? iconBt : iconMusic);
        Ui.setTextIfChanged(headName, HomeMediaCardMode.sourceName(m, srcName));
        Ui.setTextIfChanged(stateTv, m == HomeMediaCardMode.Mode.RADIO ? (br.os308.shell.media.MediaHub.NO_FREQUENCY.equals(srcSub) ? "" : "ouvindo") : srcPlaying ? "tocando" : "pausado");
        setVisible(simChip, false);
        String title = srcTitle.isEmpty() ? HomeMediaCardMode.sourceName(m, srcName) : srcTitle;
        Ui.setTextIfChanged(titleTv, title);
        Ui.setTextIfChanged(subTv, srcSub);
        setVisible(subTv, !srcSub.isEmpty());
        setVisible(progressRow, false);
        setVisible(noticeLine, false);
        setVisible(navRow, false);
        lastNav = "";
        // C20: no modo fonte não há navegação do AA na tela
        setVisible(tripRow, false);
        setVisible(laneStrip, false);
        lastTrip = "";
        lastLanes = br.os308.shell.navigation.NavigationUiPolicy.LaneStripModel.HIDDEN;
        boolean aaLive = liveShown;   // com sessão do AA viva em segundo plano os atalhos Dividir/Abrir continuam à mão
        setVisible(splitBtn, aaLive);
        setVisible(expandBtn, aaLive);
        boolean showPause = srcPlaying && HomeMediaCardMode.playIsDirect(m);
        if (showPause != shownPlaying || entering) {
            shownPlaying = showPause;
            playBtn.setImageDrawable(showPause ? iconPause : iconPlay);
        }
        playBtn.setContentDescription(HomeMediaCardMode.playDescription(m));
        applyGroups();
        updateTick();
    }

    private void leaveSource() {
        sourceShown = false;
        forceAa = true;
        headIc.setImageDrawable(iconAuto);
        Ui.setTextIfChanged(headName, "Android Auto");
        playBtn.setContentDescription("Tocar ou pausar");
        setVisible(splitBtn, true);
        setVisible(expandBtn, true);
        cover.setPlaceholderIcon(Icon.Kind.AUTO);
        last = null;   // repinta o AA do zero (estado, textos, capa, ícone de play); `first` suprime animações
    }

    // ---- progresso -----------------------------------------------------------------------------------------------------------

    private void applyProgress(long now) {
        AaMediaUi m = last;
        if (m == null || !m.hasTrack()) { bar.set(-1f); return; }
        bar.set(clock.fraction(now));
        int sec = clock.seconds(now);
        if (sec != shownSec) { shownSec = sec; elapsed.setText(AaProgressClock.timeText(sec)); }
        if (m.durationSec != shownTotal) { shownTotal = m.durationSec; total.setText(AaProgressClock.timeText(m.durationSec)); }
    }

    private boolean animating() {
        return foreground && !Motion.light() && view.isAttachedToWindow() && view.isShown();   // isShown: Home oculta (outra tela) também para
    }

    /** Liga/desliga o tique de 200 ms: só PLAYING, em primeiro plano, janela anexada e sem modo leve. Nada agenda fora disso. */
    private void updateTick() {
        boolean want = animating() && !sourceShown && last != null && last.state == AaMediaUi.State.PLAYING;
        if (want && !ticking) { ticking = true; main.postDelayed(tick, TICK_MS); }
        else if (!want && ticking) { ticking = false; main.removeCallbacks(tick); }
    }

    private void stopMotion() {
        ticking = false;
        main.removeCallbacks(tick);
        cover.endFade();
        content.animate().cancel();
        content.setAlpha(1f);
        playBtn.animate().cancel();
        playBtn.setAlpha(1f);
        playBtn.setScaleX(1f);
        playBtn.setScaleY(1f);
        if (last != null) applyProgress(SystemClock.uptimeMillis());
    }

    // ---- capa ----------------------------------------------------------------------------------------------------------------

    private void showCover(AaMediaUi m) {
        String key = m.hasTrack() ? m.artKey : "";
        String path = m.hasTrack() ? m.artPath : null;
        if (path == null) {
            // sem capa para ESTA faixa: placeholder imediato (nunca a capa da faixa anterior)
            if (coverPath != null || !key.equals(coverKey)) { coverKey = key; coverPath = null; loadSeq++; cover.setBitmap(null, false); }
            return;
        }
        if (path.equals(coverPath) && key.equals(coverKey)) return;
        if (!key.equals(coverKey)) cover.setBitmap(null, false);   // outra faixa: a anterior sai já; a nova entra com fade
        coverKey = key;
        coverPath = path;
        final int seq = ++loadSeq;
        final String p = path, k = key;
        io().execute(new Runnable() {
            @Override public void run() {
                final Bitmap b = AaArtState.insideDir(p, artDir) ? decode(p) : null;   // IO e decodificação fora da UI
                main.post(new Runnable() {
                    @Override public void run() {
                        if (seq != loadSeq || !k.equals(coverKey) || !p.equals(coverPath)) return;   // faixa mudou enquanto decodificava
                        if (b != null) cover.setBitmap(b, animating());
                    }
                });
            }
        });
    }

    private static ExecutorService io;

    private static synchronized ExecutorService io() {
        if (io == null) io = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "aa-cover"); t.setDaemon(true); return t; });
        return io;
    }

    /** Miniatura (<= 256 px, já reduzida pelo :aa) -> Bitmap; null se ilegível. Defesa: reduz de novo se vier grande. */
    private static Bitmap decode(String path) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, o);
            if (o.outWidth <= 0 || o.outHeight <= 0 || o.outWidth > 4096 || o.outHeight > 4096) return null;
            int s = 1;
            while (Math.max(o.outWidth, o.outHeight) / s > 384) s <<= 1;
            BitmapFactory.Options d = new BitmapFactory.Options();
            d.inSampleSize = s;
            return BitmapFactory.decodeFile(path, d);
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    // ---- animações curtas ----------------------------------------------------------------------------------------------------

    private void fadeIn(View v) {
        v.animate().cancel();
        if (!animating()) { v.setAlpha(1f); return; }
        v.setAlpha(0f);
        v.animate().alpha(1f).setStartDelay(0).setDuration(220);
    }

    private void popIn(View v) {
        v.animate().cancel();
        if (!animating()) { v.setAlpha(1f); v.setScaleX(1f); v.setScaleY(1f); return; }
        v.setAlpha(0.35f);
        v.setScaleX(0.75f);
        v.setScaleY(0.75f);
        v.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(160);
    }

    private static void setVisible(View v, boolean on) {
        int want = on ? View.VISIBLE : View.GONE;
        if (v.getVisibility() != want) v.setVisibility(want);
    }

    // ---- layout por altura ---------------------------------------------------------------------------------------------------

    private void applyBucket(int heightPx) {
        if (heightPx <= 0) return;
        int b = AaProgressClock.layoutBucket(heightPx / (float) ui.dp(1));
        if (bucketKnown && b == bucket) return;
        bucketKnown = true;
        bucket = b;
        int side = b == 0 ? 80 : 56;
        ViewGroup.LayoutParams lp = cover.getLayoutParams();
        lp.width = lp.height = ui.dp(side);
        cover.setLayoutParams(lp);
        setVisible(cover, b < 2);
        setVisible(elapsed, b == 0);
        setVisible(total, b == 0);
        View texts = (View) titleTv.getParent();
        ((ViewGroup.MarginLayoutParams) texts.getLayoutParams()).leftMargin = b < 2 ? ui.dp(12) : 0;
        texts.requestLayout();
        applyGroups();
    }

    /** Grupos e linhas por estado e altura: sem sessão e sem folga (< 150 dp) o botão sai (o cartão inteiro abre a tela Auto). */
    private void applyGroups() {
        boolean idle = idleNow && !sourceShown;   // modo fonte: sempre com controles
        setVisible(playerGroup, !idle);
        setVisible(idleGroup, idle && bucket < 2);
        titleTv.setMaxLines(bucket == 0 ? 2 : 1);
        subTv.setMaxLines(!idle ? 1 : bucket == 0 ? 3 : bucket == 1 ? 2 : 1);
    }

    private final class Root extends LinearLayout {
        Root(Context c) { super(c); }
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            applyBucket(h);
        }
    }

    // ---- botões --------------------------------------------------------------------------------------------------------------

    private ImageView iconButton(Drawable d, String desc, final int key, boolean primary) {
        ImageView b = new ImageView(ui.ctx());
        b.setImageDrawable(d);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        b.setBackground(primary ? ui.primaryBg(Math.max(8, ui.p.radiusDp - 4)) : ui.cardBg(ui.p.surface2));
        b.setContentDescription(desc);
        b.setClickable(true);
        b.setFocusable(true);
        b.setOnClickListener(v -> onMediaKey(key));
        Ui.press(b);
        return b;
    }

    /** Botão de mídia: modo fonte = comando explícito à fonte mostrada (roteador); senão o caminho do AA de sempre. */
    private void onMediaKey(int key) {
        if (demo != null) return;
        if (sourceShown) {
            MediaCommand.Action a = key == KeyEvent.KEYCODE_MEDIA_PREVIOUS ? MediaCommand.Action.PREVIOUS
                    : key == KeyEvent.KEYCODE_MEDIA_NEXT ? MediaCommand.Action.NEXT : MediaCommand.Action.PLAY_PAUSE;
            MediaCommand c = HomeMediaCardMode.command(srcMode, a);
            if (c != null) MediaCommandRouter.shared().dispatch(c);
            return;
        }
        if (emb != null) emb.sendMediaKey(key);
    }

    private ImageView glyphButton(Drawable d, String desc, View.OnClickListener l) {
        ImageView b = new ImageView(ui.ctx());
        b.setImageDrawable(d);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));   // glifo discreto (20 dp) em área de toque de 48 dp
        b.setContentDescription(desc);
        b.setClickable(true);
        b.setFocusable(true);
        b.setOnClickListener(l);
        Ui.press(b);
        return b;
    }

    /** Glifo "expandir": quatro cantos. Sem alocação em draw. */
    private static final class Corners extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float stroke;
        Corners(int color, int strokePx) {
            stroke = Math.max(2, strokePx);
            p.setColor(color);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(stroke);
        }
        @Override public void draw(Canvas c) {
            float l = getBounds().left + stroke, t = getBounds().top + stroke, r = getBounds().right - stroke, b = getBounds().bottom - stroke;
            float a = Math.min(r - l, b - t) * 0.38f;
            c.drawLine(l, t, l + a, t, p); c.drawLine(l, t, l, t + a, p);
            c.drawLine(r, t, r - a, t, p); c.drawLine(r, t, r, t + a, p);
            c.drawLine(l, b, l + a, b, p); c.drawLine(l, b, l, b - a, p);
            c.drawLine(r, b, r - a, b, p); c.drawLine(r, b, r, b - a, p);
        }
        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    // ---- views de desenho ----------------------------------------------------------------------------------------------------

    /** Barra de progresso fina e arredondada (sem alocação em onDraw; só invalida quando a largura preenchida muda em pixels). */
    private static final class Bar extends View {
        private final Paint back = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final float h;
        private float frac = -1f;
        private int px = -1;
        Bar(Ui ui) {
            super(ui.ctx());
            h = ui.dp(4);
            back.setColor(ui.p.surface2);
            fill.setColor(ui.p.accent);
        }
        void set(float f) {
            int w = getWidth();
            int p = f < 0 ? -1 : Math.round(w * f);
            if (p == px && (f < 0) == (frac < 0)) { frac = f; return; }
            px = p;
            frac = f;
            invalidate();
        }
        @Override protected void onSizeChanged(int w, int hh, int ow, int oh) { px = -2; }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), top = (getHeight() - h) / 2f, rad = h / 2f;
            r.set(0, top, w, top + h);
            c.drawRoundRect(r, rad, rad, back);
            if (frac >= 0f) {
                r.set(0, top, Math.max(h, w * frac), top + h);
                c.drawRoundRect(r, rad, rad, fill);
            }
        }
    }

    /** Capa 1:1 com cantos arredondados; placeholder desenhado em Canvas; crossfade de 250 ms entre capas. */
    private static final class CoverView extends View {
        private final Paint prevP = new Paint(Paint.ANTI_ALIAS_FLAG), curP = new Paint(Paint.ANTI_ALIAS_FLAG), bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Matrix m = new Matrix();
        private final Icon music, auto;
        private final int c1, c2;
        private final float radius;
        private Icon icon;
        private Bitmap prevB, curB;
        private BitmapShader prevS, curS;
        private float t = 1f;
        private final ValueAnimator fade = ValueAnimator.ofFloat(0f, 1f);

        CoverView(Ui ui) {
            super(ui.ctx());
            radius = ui.dp(Math.max(8, ui.p.radiusDp - 4));
            c1 = br.os308.shell.core.Palette.over(ui.p.surface2, ui.p.bgBottom);   // cor translúcida: forçar opaco virava branco
            c2 = blend(c1, ui.p.accent, 0.28f);
            music = new Icon(Icon.Kind.MUSIC, ui.p.textDim);
            auto = new Icon(Icon.Kind.AUTO, ui.p.textDim);
            icon = music;
            fade.setDuration(FADE_MS);
            fade.addUpdateListener(a -> { t = a.getAnimatedFraction(); invalidate(); });
            fade.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator a) { t = 1f; prevB = null; prevS = null; invalidate(); }
            });
            setContentDescription("Capa do álbum");
        }

        private static int blend(int a, int b, float k) {
            int r = (int) (((a >> 16) & 0xFF) * (1 - k) + ((b >> 16) & 0xFF) * k);
            int g = (int) (((a >> 8) & 0xFF) * (1 - k) + ((b >> 8) & 0xFF) * k);
            int bl = (int) ((a & 0xFF) * (1 - k) + (b & 0xFF) * k);
            return 0xFF000000 | r << 16 | g << 8 | bl;
        }

        void setPlaceholderIcon(Icon.Kind k) { icon = k == Icon.Kind.AUTO ? auto : music; invalidate(); }

        void endFade() { if (fade.isRunning()) fade.cancel(); }

        /** [b] null = placeholder. animate = crossfade de 250 ms a partir do que estava na tela. */
        void setBitmap(Bitmap b, boolean animate) {
            endFade();
            prevB = curB;
            prevS = curS;
            curB = b;
            curS = b == null ? null : new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            fit(curS, curB);
            fit(prevS, prevB);
            if (animate && (prevB != null || curB != null) && getWidth() > 0) { t = 0f; fade.start(); }
            else { t = 1f; prevB = null; prevS = null; invalidate(); }
        }

        private void fit(BitmapShader s, Bitmap b) {
            if (s == null || b == null || getWidth() <= 0) return;
            float k = Math.max(getWidth() / (float) b.getWidth(), getHeight() / (float) b.getHeight());
            m.setScale(k, k);
            m.postTranslate((getWidth() - b.getWidth() * k) / 2f, (getHeight() - b.getHeight() * k) / 2f);
            s.setLocalMatrix(m);
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            rect.set(0, 0, w, h);
            bg.setShader(new LinearGradient(0, 0, w, h, c1, c2, Shader.TileMode.CLAMP));
            int in = Math.round(Math.min(w, h) * 0.27f);
            music.setBounds(in, in, w - in, h - in);
            auto.setBounds(in, in, w - in, h - in);
            curP.setShader(curS);
            prevP.setShader(prevS);
            fit(curS, curB);
            fit(prevS, prevB);
        }

        @Override protected void onDraw(Canvas c) {
            if (t >= 1f) { layer(c, curB != null ? curP : null, curS, 255); return; }
            layer(c, prevB != null ? prevP : null, prevS, 255);
            layer(c, curB != null ? curP : null, curS, (int) (255 * t));
        }

        private void layer(Canvas c, Paint p, BitmapShader s, int alpha) {
            if (p != null) {
                p.setShader(s);
                p.setAlpha(alpha);
                c.drawRoundRect(rect, radius, radius, p);
            } else {
                bg.setAlpha(alpha);
                c.drawRoundRect(rect, radius, radius, bg);
                icon.setAlpha(alpha);
                icon.draw(c);
            }
        }
    }
}
