package br.os308.shell.widget;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.core.Ui;
import br.os308.shell.projection.EmbeddedAaProjection;

/**
 * Cartão do Android Auto na Home (0.6.0, modo minimizado): estado, próxima instrução de navegação (se o AA enviar), mídia
 * (título/artista/progresso, anterior/tocar-pausar/próxima) e os botões Dividir / Abrir. Sem sessão: só o estado, e tocar abre a
 * tela Auto. Nada é decodificado aqui: vem tudo do Binder (texto). Sem alocação além do texto quando muda.
 */
public final class AaHomeCard {
    public interface Actions { void openAuto(); void split(); void open(); }

    private final Ui ui;
    private final LinearLayout view;
    private final TextView state, nav, title, noticeLine;
    private final Bar bar;
    private final LinearLayout live;     // navegação + mídia + botões: só com sessão
    private final LinearLayout navRow;
    private final ImageView playIcon;
    private final android.graphics.drawable.Drawable iconPlay, iconPause;
    private EmbeddedAaProjection emb;
    private String lastNav = "", lastTitle = "";
    private boolean liveShown;
    private TextView stateWide;

    public AaHomeCard(Ui ui, Actions a) {
        this.ui = ui;
        view = ui.col();
        view.setBackground(ui.cardBg(ui.p.surface));
        view.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(8));
        view.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout head = ui.row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView ic = new ImageView(ui.ctx());
        ic.setImageDrawable(new Icon(Icon.Kind.AUTO, ui.p.accent));
        head.addView(ic, new LinearLayout.LayoutParams(ui.dp(30), ui.dp(30)));
        TextView name = ui.text("Android Auto", 20, ui.p.text, true);
        head.addView(name, ui.margins(new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT), 12, 0, 0, 0));
        state = ui.label("");
        state.setMaxLines(2);
        state.setEllipsize(android.text.TextUtils.TruncateAt.END);
        state.setGravity(Gravity.END);
        head.addView(state, ui.margins(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f), 10, 0, 0, 0));
        view.addView(head, ui.matchW());
        stateWide = ui.label("");   // sem sessão: o motivo é longo; usa a largura toda do cartão (2 linhas) em vez da coluna estreita ao lado do nome
        stateWide.setMaxLines(3);   // cartão inativo é mais estreito (cede largura a Navegação/Mídia): o motivo ganha uma linha, não é cortado
        stateWide.setEllipsize(android.text.TextUtils.TruncateAt.END);
        view.addView(stateWide, ui.margins(ui.matchW(), 0, 2, 0, 0));
        noticeLine = ui.label("");
        noticeLine.setMaxLines(2);
        noticeLine.setVisibility(View.GONE);
        view.addView(noticeLine, ui.margins(ui.matchW(), 0, 4, 0, 0));
        view.setClickable(true);
        view.setOnClickListener(v -> { if (emb == null || !emb.sessionLive()) a.openAuto(); });

        live = ui.col();
        navRow = ui.row();
        navRow.setGravity(Gravity.CENTER_VERTICAL);
        nav = ui.text("", 17, ui.p.accent, true);
        nav.setSingleLine(true);
        nav.setEllipsize(android.text.TextUtils.TruncateAt.END);
        navRow.addView(nav, Ui.weight(1));
        live.addView(navRow, ui.margins(ui.matchW(), 0, 4, 0, 0));
        title = ui.text("", 17, ui.p.text, true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        live.addView(title, ui.margins(ui.matchW(), 0, 4, 0, 0));   // "Título · Artista" numa linha (altura do cartão a 1024x600)
        bar = new Bar(ui);
        live.addView(bar, ui.margins(new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(4)), 0, 4, 0, 0));

        LinearLayout ctl = ui.row();
        ctl.setGravity(Gravity.CENTER_VERTICAL);
        iconPlay = new Icon(Icon.Kind.PLAY, ui.p.text);
        iconPause = new Icon(Icon.Kind.PAUSE, ui.p.text);
        ctl.addView(iconButton(new Icon(Icon.Kind.PREV, ui.p.text), "Anterior", KeyEvent.KEYCODE_MEDIA_PREVIOUS), new LinearLayout.LayoutParams(ui.dp(52), ui.dp(48)));
        playIcon = iconButton(iconPlay, "Tocar ou pausar", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
        ctl.addView(playIcon, ui.margins(new LinearLayout.LayoutParams(ui.dp(52), ui.dp(48)), 6, 0, 0, 0));
        ctl.addView(iconButton(new Icon(Icon.Kind.NEXT, ui.p.text), "Próxima", KeyEvent.KEYCODE_MEDIA_NEXT), ui.margins(new LinearLayout.LayoutParams(ui.dp(52), ui.dp(48)), 6, 0, 0, 0));
        ctl.addView(new View(ui.ctx()), Ui.weight(1));
        TextView split = ui.button("Dividir", false, v -> a.split());
        TextView open = ui.button("Abrir", true, v -> a.open());
        for (TextView b : new TextView[] {split, open}) { b.setTextSize(15); b.setMinHeight(ui.dp(48)); b.setPadding(ui.dp(12), ui.dp(4), ui.dp(12), ui.dp(4)); b.setSingleLine(true); }
        split.setContentDescription("Tela dividida");
        open.setContentDescription("Abrir projeção");
        ctl.addView(split, new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(48)));
        ctl.addView(open, ui.margins(new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(48)), 8, 0, 0, 0));
        live.addView(ctl, ui.margins(ui.matchW(), 0, 6, 0, 0));
        live.setVisibility(View.GONE);
        view.addView(live, ui.matchW());
    }

    private ImageView iconButton(android.graphics.drawable.Drawable d, String desc, int key) {
        ImageView b = new ImageView(ui.ctx());
        b.setImageDrawable(d);
        b.setScaleType(ImageView.ScaleType.CENTER);
        b.setBackground(ui.cardBg(ui.p.surface2));
        b.setContentDescription(desc);
        b.setClickable(true);
        b.setFocusable(true);
        b.setOnClickListener(v -> { if (emb != null) emb.sendMediaKey(key); });
        Ui.press(b);
        return b;
    }

    public View view() { return view; }

    /** Há sessão viva (a Home dá mais altura ao cartão). */
    public boolean liveShown() { return liveShown; }

    /** Liga o cartão ao backend (null = motor embutido indisponível). */
    public void bind(EmbeddedAaProjection e) { emb = e; }

    /** Texto de navegação "300 m · Vire à direita · Av. X" (função pura; vazio sem instrução). */
    public static String navText(String action, int distanceMeters, String road) {
        if ((action == null || action.isEmpty()) && (road == null || road.isEmpty())) return "";
        StringBuilder sb = new StringBuilder();
        if (distanceMeters >= 0) sb.append(distanceMeters >= 1000 ? (distanceMeters / 100) / 10f + " km" : distanceMeters + " m").append(" · ");
        if (action != null && !action.isEmpty()) sb.append(action);
        if (road != null && !road.isEmpty()) sb.append(sb.length() > 0 && action != null && !action.isEmpty() ? " · " : "").append(road);
        return sb.toString();
    }

    /** Linha de mídia "Título · Artista" (função pura); sem título, aviso honesto. */
    public static String mediaLine(String title, String artist) {
        if (title == null || title.isEmpty()) return "Nenhuma mídia no telefone";
        return artist == null || artist.isEmpty() ? title : title + " · " + artist;
    }

    private String notice;

    /** Motivo de um pedido de modo bloqueado (ré/suspensão) a exibir no cartão; null/vazio = nenhum (AA-01). */
    public void setNotice(String n) { notice = n; }

    /** O motivo do bloqueio é exibido em linha própria para permanecer legível. */
    public static String stateLine(br.os308.shell.projection.AaMode mode, String notice) { return "conectado · " + mode.label(); }
    public static String noticeLine(String notice) { if (notice == null || notice.isEmpty()) return ""; return notice.startsWith("Bloqueado:") ? notice : "Bloqueado: " + notice; }

    /** Repinta. [subtitle] é o texto de estado de sempre (UsbPhone.embeddedSubtitle). Main thread. */
    public void refresh(String subtitle) {
        boolean on = emb != null && emb.sessionLive();
        if (on != liveShown) { liveShown = on; live.setVisibility(on ? View.VISIBLE : View.GONE); }
        state.setText(on ? stateLine(br.os308.shell.projection.AaModeController.get().mode(), notice) : "");
        state.setVisibility(on ? View.VISIBLE : View.GONE);
        stateWide.setText(on ? "" : subtitle);
        stateWide.setVisibility(on ? View.GONE : View.VISIBLE);
        String reason = noticeLine(notice);
        noticeLine.setText(reason);
        noticeLine.setVisibility(on && !reason.isEmpty() ? View.VISIBLE : View.GONE);
        if (!on) return;
        String n = navText(emb.navAction(), emb.navDistance(), emb.navRoad());
        if (!n.equals(lastNav)) { lastNav = n; nav.setText(n); navRow.setVisibility(n.isEmpty() ? View.GONE : View.VISIBLE); }
        String t = emb.mediaTitle(), ar = emb.mediaArtist();
        String shownTitle = mediaLine(t, ar);
        if (!shownTitle.equals(lastTitle)) { lastTitle = shownTitle; title.setText(shownTitle); }
        playIcon.setImageDrawable(emb.mediaState() == 1 ? iconPause : iconPlay);
        bar.set(emb.mediaPosition(), emb.mediaDuration());
    }

    /** Barra de progresso fina (sem alocação em onDraw). */
    private static final class Bar extends View {
        private final Paint back = new Paint(), fill = new Paint();
        private float frac = -1f;
        Bar(Ui ui) { super(ui.ctx()); back.setColor(ui.p.surface2); fill.setColor(ui.p.accent); }
        void set(int pos, int dur) {
            float f = pos >= 0 && dur > 0 ? Math.min(1f, pos / (float) dur) : -1f;
            if (f != frac) { frac = f; invalidate(); }
        }
        @Override protected void onDraw(Canvas c) {
            c.drawRect(0, 0, getWidth(), getHeight(), back);
            if (frac >= 0) c.drawRect(0, 0, getWidth() * frac, getHeight(), fill);
        }
    }
}
