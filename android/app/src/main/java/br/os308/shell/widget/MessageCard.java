package br.os308.shell.widget;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.core.Ui;
import br.os308.shell.core.UiTokens;

/**
 * Cartão do WhatsApp da Home Cockpit V3 (C14/C16): ocupa o lugar de "Minha viagem" só enquanto há conversa recente; "Viagem ›"
 * devolve o lugar na hora. Só desenha o {@link MessageCardModel.Ui}; quem decide o que pode aparecer é o modelo (política de texto
 * parado/em movimento/ré). Sem animação; texto só é trocado quando mudou (Mali-400); o avatar usa objetos pré-alocados no onDraw.
 * Não usa o logotipo do WhatsApp: inicial do contato e a palavra "WhatsApp". Nome e texto existem só nesta view, em memória.
 */
public final class MessageCard {
    /** Quem executa os toques. Os dois botões de resposta e o "Ouvir" chegam com o contexto que a Home já tem. */
    public interface Actions {
        void listen();
        void reply(int index);
        void voiceReply();
        void showTrip();
    }

    /** C32: letras da tela de dirigir (>= UiTokens.DRIVE_FONT_NOTE / DRIVE_FONT_TEXT); DrivingLegibilityTest e MessageCardModelTest varrem. */
    public static final int[] DRIVE_NOTE_SP = {UiTokens.DRIVE_FONT_NOTE, UiTokens.DRIVE_FONT_NOTE};   // cabeçalho, "Viagem ›"
    public static final int[] DRIVE_TEXT_SP = {20, 17, 17};                                           // nome, mensagem, botões
    /** Altura dos botões em dp (>= UiTokens.DRIVE_TOUCH). */
    public static final int BUTTON_DP = UiTokens.DRIVE_TOUCH;

    private final Ui ui;
    private final Actions actions;
    private final LinearLayout view;
    private final TextView header, trip, title, line, b0, b1, b2;
    private final Avatar avatar;
    private MessageCardModel.Ui last;   // null = ainda não desenhou (o primeiro show sempre pinta)

    public MessageCard(Ui ui, Actions a) {
        this.ui = ui;
        this.actions = a;
        view = ui.col();
        view.setBackground(ui.cardBg(ui.p.surface));
        view.setPadding(ui.dp(14), ui.dp(6), ui.dp(14), ui.dp(10));

        LinearLayout top = ui.row();
        header = ui.text("", DRIVE_NOTE_SP[0], ui.p.textDim, false);
        header.setSingleLine(true);
        header.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(header, new LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        trip = ui.text("Viagem ›", DRIVE_NOTE_SP[1], ui.p.accent, true);
        trip.setSingleLine(true);
        trip.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        trip.setPadding(ui.dp(12), 0, 0, 0);
        trip.setMinHeight(ui.dp(44));   // alvo de toque maior que a letra (>= 44 dp)
        trip.setClickable(true);
        trip.setOnClickListener(v -> actions.showTrip());
        top.addView(trip, ui.wrap());
        view.addView(top, ui.matchW());

        LinearLayout body = ui.row();
        avatar = new Avatar(ui);
        body.addView(avatar, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        LinearLayout texts = ui.col();
        texts.setGravity(Gravity.CENTER_VERTICAL);
        title = ui.text("", DRIVE_TEXT_SP[0], ui.p.text, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(title, ui.matchW());
        line = ui.text("", DRIVE_TEXT_SP[1], ui.p.text, false);
        line.setMaxLines(2);
        line.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(line, ui.margins(ui.matchW(), 0, 2, 0, 0));
        body.addView(texts, ui.margins(new LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f), 12, 0, 0, 0));
        view.addView(body, ui.margins(Ui.vweight(1f), 0, 0, 0, 0));

        LinearLayout buttons = ui.row();
        b0 = button(true, v -> actions.listen());
        b1 = button(false, null);
        b2 = button(false, null);
        buttons.addView(b0, btn(0));
        buttons.addView(b1, btn(8));
        buttons.addView(b2, btn(8));
        view.addView(buttons, ui.matchW());
        show(MessageCardModel.Ui.HIDDEN);
    }

    private TextView button(boolean primary, View.OnClickListener l) {
        TextView b = ui.button("", primary, l);
        b.setTextSize(DRIVE_TEXT_SP[2]);
        b.setMinHeight(0);
        b.setMaxLines(2);
        b.setEllipsize(TextUtils.TruncateAt.END);
        b.setPadding(ui.dp(6), 0, ui.dp(6), 0);
        return b;
    }

    private LinearLayout.LayoutParams btn(int leftDp) {
        return ui.margins(new LinearLayout.LayoutParams(0, ui.dp(BUTTON_DP), 1f), leftDp, 0, 0, 0);
    }

    public View view() { return view; }

    /** O espaço é dela? (o Home decide quem fica no slot: este cartão ou "Minha viagem"). */
    public boolean visible() { return last != null && last.visible; }

    /** Desenha o modelo. Chamar só quando mudou ou a cada tique barato: tudo é comparado antes de tocar na view. Main thread. */
    public void show(MessageCardModel.Ui m) {
        if (m == null) m = MessageCardModel.Ui.HIDDEN;
        if (last != null && m.equals(last)) return;
        last = m;
        // o texto é SEMPRE sobrescrito pelo modelo (em NAME_ONLY ele é só "N mensagens novas")
        Ui.setTextIfChanged(header, m.header);
        Ui.setTextIfChanged(title, m.title);
        Ui.setTextIfChanged(line, m.line);
        avatar.set(m.initial);
        boolean chat = m.hasChat();
        setVisible(b0, chat);
        String l0 = m.listen == MessageCardModel.Listen.STOP ? "Parar" : m.listen == MessageCardModel.Listen.OPEN_AA ? "Abrir no Android Auto" : "Ouvir";
        Ui.setTextIfChanged(b0, l0);
        bindReply(b1, 0, m);
        bindReply(b2, 1, m);
        view.setContentDescription(chat ? "WhatsApp: mensagem nova" : "WhatsApp");   // sem nome nem texto
    }

    private void bindReply(TextView b, final int i, MessageCardModel.Ui m) {
        boolean quick = i < m.quick.length;
        boolean voice = m.voiceReply && i == 0 && m.hasChat();
        setVisible(b, m.hasChat() && (quick || voice));
        if (quick) {
            Ui.setTextIfChanged(b, m.quick[i]);
            b.setOnClickListener(v -> actions.reply(i));
        } else if (voice) {
            Ui.setTextIfChanged(b, "Responder por voz");
            b.setOnClickListener(v -> actions.voiceReply());
        }
        boolean enabled = voice || m.repliesEnabled;
        if (b.isEnabled() != enabled) { b.setEnabled(enabled); b.setAlpha(enabled ? 1f : 0.45f); }
    }

    private static void setVisible(View v, boolean on) {
        int want = on ? View.VISIBLE : View.GONE;
        if (v.getVisibility() != want) v.setVisibility(want);
    }

    /** Círculo com a inicial do contato (sem logotipo). Pré-aloca tudo: onDraw não cria objeto. */
    private static final class Avatar extends View {
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG), fg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint.FontMetrics fm = new Paint.FontMetrics();
        private String initial = "";
        private float baseline;

        Avatar(Ui ui) {
            super(ui.ctx());
            bg.setColor(ui.p.accent);
            fg.setColor(ui.p.accentText);
            fg.setTextAlign(Paint.Align.CENTER);
            fg.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            fg.setTextSize(ui.dp(24));
        }

        void set(String s) {
            if (s.equals(initial)) return;
            initial = s;
            invalidate();
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            fg.getFontMetrics(fm);
            baseline = h / 2f - (fm.ascent + fm.descent) / 2f;
        }

        @Override protected void onDraw(Canvas c) {
            float r = Math.min(getWidth(), getHeight()) / 2f;
            c.drawCircle(getWidth() / 2f, getHeight() / 2f, r, bg);
            c.drawText(initial, getWidth() / 2f, baseline, fg);
        }
    }
}
