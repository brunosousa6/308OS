package br.os308.shell.widget;

import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.function.IntConsumer;

import br.os308.shell.MainActivity;
import br.os308.shell.connections.ConnectionDashboardPresenter;
import br.os308.shell.core.Motion;
import br.os308.shell.core.Palette;
import br.os308.shell.core.Ui;
import br.os308.shell.core.UiTokens;
import br.os308.shell.diagnostics.DiagnosticsHub;
import br.os308.shell.media.CallStateHub;
import br.os308.shell.vehicle.MonoClock;

/**
 * C35 — painel de confirmação do PRÓPRIO 308 OS, no lugar da janela padrão do Android (AlertDialog): título,
 * UMA frase e botões de 56 dp ou mais, no tema do dia/noite. Um painel único para todas as telas (Ajustes,
 * Conexões, Carro, Rádio, Caixa-preta). Vive na JANELA do Shell (Activity.addContentView), não abre janela
 * nova: o modo imersivo e o foco da Activity ficam intactos (o diálogo do framework tirava o foco e reexibia
 * as barras do sistema) e nada sobrepõe apps externos (câmera de ré, Android Auto).
 *
 * <p>Contrato: "Voltar" e toque no véu SEMPRE cancelam; ré confirmada e chamada HFP fecham o painel como
 * "cancelar" (amostragem de 500 ms apenas enquanto aberto; fechado, nada roda — a ré vem do
 * {@link DiagnosticsHub}, alimentado pela ponte de carroceria mesmo com o Shell pausado, e a chamada do
 * {@link CallStateHub} com o mesmo TTL da tela Conexões); ação que NÃO volta usa "segure para confirmar"
 * ({@link Model#HOLD_MS} com barra de progresso); abre e fecha em 160 ms; dirigindo só transparência (100 ms,
 * C31); modo leve sem animação. A tela que abriu o painel o fecha no onHide ({@link #dismiss()}) — ele nunca
 * sobrevive a uma troca de tela.
 *
 * <p>A decisão é do {@link Model} (puro, sem android.*; testado na JVM em AskPanelModelTest). Esta classe só
 * traduz o modelo em Views. Nome, número e texto de mensagem NUNCA vão para log, caixa-preta ou exportação:
 * ficam só nesta View, e o modelo guarda apenas estados.
 */
public final class AskPanel {
    private static final long POLL_MS = 500L;             // amostra de ré/chamada apenas enquanto aberto
    private static final int LIST_ROWS_BEFORE_SCROLL = 5; // acima disso a lista rola em altura fixa
    private static final int LIST_SCROLL_DP = 330;
    private static final DecelerateInterpolator EASE = new DecelerateInterpolator(2.4f);
    private static final LinearInterpolator LINEAR = new LinearInterpolator();

    private final MainActivity host;
    private final Ui ui;
    private final Model model = new Model();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private FrameLayout layer, confirmSlot;
    private View scrim, holdBar, content;
    private LinearLayout card, buttons;
    private TextView titleView, messageView, holdHint, confirmBtn, cancelBtn;
    private Runnable onConfirm;
    private boolean attached, closing, swallowBackUp;
    private View resumeFocus;

    /** Ré confirmada (DiagnosticsHub) e chamada HFP (CallStateHub, com TTL da tela Conexões) fecham como cancelar. */
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!model.isOpen()) return;
            DiagnosticsHub hub = DiagnosticsHub.peek();
            CallStateHub.Snapshot call = CallStateHub.shared().snapshot();
            long now = MonoClock.SYSTEM.nowMs();
            boolean inCall = call.known && call.state.isCall() && now >= call.observedAtMs
                    && now - call.observedAtMs <= ConnectionDashboardPresenter.CALL_TTL_MS;
            if (model.interrupt(hub != null && hub.reversing(), inCall)) {
                closeVisual();
                return;
            }
            handler.postDelayed(this, POLL_MS);
        }
    };

    public AskPanel(MainActivity host, Ui ui) {
        this.host = host;
        this.ui = ui;
    }

    /** Painel aberto agora (a tela do Raio-X consulta antes de preencher a lista em fundo). */
    public boolean isOpen() { return model.isOpen(); }

    /**
     * Pergunta padrão: título, UMA frase, conteúdo opcional (campo/lista) e botões. {@code confirmLabel} ou
     * {@code cancelLabel} nulos escondem o botão correspondente (o véu e o Voltar continuam cancelando).
     * {@code holdToConfirm} = ação que não volta: só dispara segurando {@link Model#HOLD_MS}.
     */
    public void ask(String title, String message, String confirmLabel, String cancelLabel,
                    View contentView, boolean holdToConfirm, Runnable confirm) {
        if (host.isFinishing() || host.isDestroyed()) return;
        dismissNow();   // no máximo um painel: um pedido novo substitui o aberto sem animação
        ensureLayer();
        model.open(holdToConfirm);
        onConfirm = confirm;
        titleView.setText(title);
        messageView.setText(message);
        bindContent(contentView);
        boolean hasConfirm = confirmLabel != null, hasCancel = cancelLabel != null;
        confirmBtn.setVisibility(hasConfirm ? View.VISIBLE : View.GONE);
        confirmSlot.setVisibility(hasConfirm ? View.VISIBLE : View.GONE);
        if (hasConfirm) confirmBtn.setText(confirmLabel);
        cancelBtn.setVisibility(hasCancel ? View.VISIBLE : View.GONE);
        if (hasCancel) cancelBtn.setText(cancelLabel);
        buttons.setVisibility(hasConfirm || hasCancel ? View.VISIBLE : View.GONE);
        boolean hold = holdToConfirm && hasConfirm;
        holdHint.setVisibility(hold ? View.VISIBLE : View.GONE);
        if (hold) holdHint.setText("Segure o botão \"" + confirmLabel + "\" para confirmar.");
        openVisual();
    }

    /** Lista de escolha (uma ação por linha, 56 dp ou mais): tocar na linha confirma; Cancelar/véu/Voltar cancelam. */
    public void choose(String title, String message, List<String> labels, IntConsumer onPick) {
        LinearLayout rows = ui.col();
        for (int i = 0; i < labels.size(); i++) {
            final int index = i;
            TextView row = ui.button(labels.get(i), false, v -> {
                if (model.confirmDirect()) {
                    closeVisual();
                    onPick.accept(index);
                }
            });
            row.setMinHeight(ui.dp(UiTokens.TOUCH_PRIMARY));
            row.setGravity(Gravity.CENTER_VERTICAL);
            ui.scaleText(row, UiTokens.FONT_BODY);
            row.setSingleLine(true);
            row.setEllipsize(android.text.TextUtils.TruncateAt.END);
            rows.addView(row, ui.margins(ui.matchW(), 0, i == 0 ? 0 : 6, 0, 0));
        }
        View list = rows;
        if (labels.size() > LIST_ROWS_BEFORE_SCROLL) {   // lista longa: rola dentro de altura fixa
            ScrollView scroll = new ScrollView(host);
            scroll.addView(rows);
            FrameLayout box = new FrameLayout(host);
            box.addView(scroll, Ui.fill());
            box.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(LIST_SCROLL_DP)));
            list = box;
        }
        ask(title, message, null, "Cancelar", list, false, null);
    }

    /** Fecha como confirmação (a ação corrente — ex.: linha da lista — já foi executada por quem chamou). */
    public void close() {
        if (model.confirmDirect()) closeVisual();
    }

    /** A tela que abriu o painel saiu: fecha como cancelar (sem animar por cima da tela nova). */
    public void dismiss() {
        if (model.gone()) closeVisual();
    }

    // ------------------------------------------------------------------ Views (construídas uma vez por tema)

    private void ensureLayer() {
        if (layer != null) return;
        layer = new FrameLayout(host);
        layer.setFocusable(true);
        layer.setFocusableInTouchMode(true);
        layer.setOnKeyListener((v, code, ev) -> onPanelKey(code, ev));
        scrim = new View(host);
        scrim.setBackgroundColor(0x66000000);   // mesmo véu do popup de aberturas
        scrim.setOnClickListener(v -> {
            if (model.outside()) closeVisual();
        });
        layer.addView(scrim, Ui.fill());

        card = ui.col();
        card.setBackground(ui.cardBg(Palette.opaque(ui.p.bgTop)));   // opaco (como o popup de aberturas)
        card.setPadding(ui.dp(24), ui.dp(18), ui.dp(24), ui.dp(18));
        card.setClickable(true);   // o toque não vaza para a tela atrás
        titleView = ui.text("", UiTokens.FONT_TITLE, ui.p.text, true);
        card.addView(titleView, ui.matchW());
        messageView = ui.text("", UiTokens.FONT_BODY, ui.p.text, false);
        messageView.setMaxLines(3);
        messageView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        card.addView(messageView, ui.margins(ui.matchW(), 0, 6, 0, 0));

        buttons = ui.row();
        cancelBtn = ui.button("", false, v -> {
            if (model.cancelButton()) closeVisual();
        });
        buttons.addView(cancelBtn, Ui.weight(1));
        confirmSlot = new FrameLayout(host);
        confirmBtn = ui.button("", true, null);
        confirmSlot.addView(confirmBtn, Ui.fill());
        holdBar = new View(host);
        holdBar.setBackgroundColor(ui.p.accent);
        confirmSlot.addView(holdBar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(4), Gravity.BOTTOM));
        confirmBtn.setOnTouchListener((v, ev) -> onConfirmTouch(v, ev));
        confirmBtn.setOnClickListener(v -> {
            if (model.confirmTap()) {
                closeVisual();
                runConfirm();
            }
        });
        buttons.addView(confirmSlot, ui.margins(Ui.weight(1), 8, 0, 0, 0));
        card.addView(buttons, ui.margins(ui.matchW(), 0, 10, 0, 0));

        holdHint = ui.text("", UiTokens.FONT_NOTE, ui.p.text, false);   // textDim não dá 4,5 no Cockpit V2 dia
        card.addView(holdHint, ui.margins(ui.matchW(), 0, 6, 0, 0));

        layer.addView(card, new FrameLayout.LayoutParams(ui.dp(520), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        wireBack(card);
    }

    /** Conteúdo opcional entra entre a frase e os botões (índice fixo; Views do painel nunca são recriadas). */
    private void bindContent(View view) {
        if (content != null) card.removeView(content);
        content = view;
        if (view == null) return;
        LinearLayout.LayoutParams lp = view.getLayoutParams() instanceof LinearLayout.LayoutParams
                ? (LinearLayout.LayoutParams) view.getLayoutParams() : ui.matchW();
        card.addView(view, 2, ui.margins(lp, 0, 10, 0, 0));
        wireBack(view);
    }

    /** Botão de confirmar: sem segurar = toque normal; com segurar, o toque é todo daqui (o click nunca chega). */
    private boolean onConfirmTouch(View v, MotionEvent ev) {
        if (!model.isHoldRequired() || !model.isOpen()) return false;
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                v.setPressed(true);
                model.beginHold(MonoClock.SYSTEM.nowMs());
                startHoldBar();
                return true;
            case MotionEvent.ACTION_UP:
                if (!v.isPressed()) return true;
                v.setPressed(false);
                boolean inside = ev.getX() >= 0 && ev.getX() <= v.getWidth() && ev.getY() >= 0 && ev.getY() <= v.getHeight();
                boolean fire = inside && model.endHold(MonoClock.SYSTEM.nowMs());
                stopHoldBar();
                if (fire) {
                    closeVisual();
                    runConfirm();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                v.setPressed(false);
                model.abortHold();
                stopHoldBar();
                return true;
            default:
                return true;
        }
    }

    private void startHoldBar() {
        holdBar.animate().cancel();
        holdBar.setPivotX(0f);
        holdBar.setScaleX(0f);
        if (Motion.light()) return;   // modo leve: sem animação; o estado de pressionado segue visível
        holdBar.animate().scaleX(1f).setDuration(Model.HOLD_MS).setInterpolator(LINEAR).start();
    }

    private void stopHoldBar() {
        holdBar.animate().cancel();
        if (holdBar.getScaleX() <= 0f) return;
        if (Motion.light()) holdBar.setScaleX(0f);
        else holdBar.animate().scaleX(0f).setDuration(Motion.Time.TOUCH).setInterpolator(EASE).start();
    }

    private void runConfirm() {
        Runnable act = onConfirm;
        onConfirm = null;
        if (act != null) act.run();
    }

    // ------------------------------------------------------------------ voltar: o foco decide (sem editar a Activity)

    /** Volta com o foco em qualquer view do painel: consumido aqui, a Activity nunca navega por baixo. */
    private boolean onPanelKey(int keyCode, KeyEvent event) {
        if (keyCode != KeyEvent.KEYCODE_BACK) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            if (!model.isOpen()) return false;
            swallowBackUp = true;
            if (model.back()) closeVisual();
            return true;
        }
        if (event.getAction() == KeyEvent.ACTION_UP && swallowBackUp) {
            swallowBackUp = false;
            return true;   // o UP do voltar que fechou o painel não vira navegação
        }
        return false;
    }

    /** O Voltar tem que funcionar de qualquer foco do painel (inclusive o campo de texto do conteúdo). */
    private void wireBack(View v) {
        if (v == null) return;
        if (v.isFocusable() || v instanceof EditText) v.setOnKeyListener((w, code, ev) -> onPanelKey(code, ev));
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) wireBack(g.getChildAt(i));
        }
    }

    // ------------------------------------------------------------------ abre/fecha (Motion: 160 ms; dirigindo 100; leve nada)

    private void openVisual() {
        Model.Plan p = Model.openPlan(host.driveActive(), Motion.light());
        resumeFocus = host.getCurrentFocus();
        attachLayer();
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, POLL_MS);   // só enquanto aberto: ré/chamada
        holdBar.setPivotX(0f);
        holdBar.setScaleX(0f);
        if (!p.animated) {
            scrim.setAlpha(1f);
            card.setAlpha(1f);
            card.setTranslationY(0f);
            return;
        }
        scrim.animate().cancel();
        card.animate().cancel();
        scrim.setAlpha(0f);
        scrim.animate().alpha(1f).setDuration(p.durationMs).setInterpolator(EASE).start();
        card.setAlpha(0f);
        card.setTranslationY(p.slide ? ui.dp(Motion.Time.SLIDE_DP) : 0f);
        card.animate().alpha(1f).translationY(0f).setDuration(p.durationMs).setInterpolator(EASE).start();
    }

    private void closeVisual() {
        if (!attached || closing) return;
        closing = true;
        handler.removeCallbacks(tick);
        Model.Plan p = Model.closePlan(host.driveActive(), Motion.light());
        if (!p.animated) {
            detachLayer();
            return;
        }
        scrim.animate().cancel();
        card.animate().cancel();
        scrim.animate().alpha(0f).setDuration(p.durationMs).setInterpolator(EASE).start();
        card.animate().alpha(0f).setDuration(p.durationMs).setInterpolator(EASE)
                .withEndAction(() -> detachLayer()).start();
    }

    private void attachLayer() {
        if (attached) return;
        attached = true;
        closing = false;
        host.addContentView(layer, Ui.fill());
        layer.requestFocus();
    }

    private void detachLayer() {
        closing = false;
        if (!attached) return;
        attached = false;
        ViewGroup parent = (ViewGroup) layer.getParent();
        if (parent != null) parent.removeView(layer);
        scrim.animate().cancel();
        card.animate().cancel();
        scrim.setAlpha(1f);
        card.setAlpha(1f);
        card.setTranslationY(0f);
        holdBar.animate().cancel();
        holdBar.setPivotX(0f);
        holdBar.setScaleX(0f);
        confirmBtn.setPressed(false);
        swallowBackUp = false;
        View back = resumeFocus;
        resumeFocus = null;
        if (back != null) back.requestFocus();   // devolve o foco (se a view já saiu, é um no-op)
    }

    /** Retira o painel AGORA (pedido novo chegou ou a tela fechou sem animar): cancela sem disparar nada. */
    private void dismissNow() {
        handler.removeCallbacks(tick);
        if (model.gone()) detachLayer();
        else if (attached) detachLayer();   // saía animando: o próximo pedido começa de zero
    }

    // ------------------------------------------------------------------ modelo puro (testável na JVM)

    /**
     * Modelo do painel — SEM android.* (AskPanelModelTest roda na JVM). Regras:
     * <ul>
     *   <li>Voltar, toque fora, botão Cancelar, ré, chamada e a tela que saiu fecham SEMPRE como cancelar;
     *       nada é disparado no cancelamento (nem um segurar em curso).</li>
     *   <li>Ação que não volta ({@code holdToConfirm}): o toque curto não dispara; só {@link #endHold} após
     *       {@link #HOLD_MS} de segurar contínuo, uma única vez.</li>
     *   <li>Ação reversível: {@link #confirmTap()} dispara na hora.</li>
     *   <li>Movimento: abre e fecha em 160 ms ({@link Motion.Time#ENTER}); dirigindo só transparência em
     *       100 ms ({@link Motion.Time#DRIVE}); modo leve sem animação.</li>
     * </ul>
     * Estado mínimo: aberto, por-que fechou, segurar em curso. Nenhum texto/nome/número passa por aqui.
     */
    public static final class Model {
        /** "Segure para confirmar": tempo civilizado no tranco da estrada (0,5–1,5 s na validação do teste). */
        public static final long HOLD_MS = 900L;
        /** C35: abre em 160 ms — a entrada única do padrão C31. */
        public static final int OPEN_MS = Motion.Time.ENTER;
        /** C35: fecha em 160 ms (o cruzamento de TELA do C31 usa 90 ms; o painel não é cruzamento). */
        public static final int CLOSE_MS = 160;
        /** C31: dirigindo, só transparência em 100 ms. */
        public static final int DRIVE_MS = Motion.Time.DRIVE;

        /** Por-que fechou (para o teste e para o contrato "fecha como cancelar"). */
        public enum Why { NONE, BACK, OUTSIDE, CANCEL, REVERSE, CALL, CONFIRM, GONE }

        /** Plano de movimento puro (C31/C35): o que animar e por quanto tempo. */
        public static final class Plan {
            public final boolean animated, slide;
            public final long durationMs;

            private Plan(boolean animated, boolean slide, long durationMs) {
                this.animated = animated;
                this.slide = slide;
                this.durationMs = durationMs;
            }
        }

        private boolean open, holdRequired, holding;
        private long holdSince;
        private Why why = Why.NONE;

        public boolean isOpen() { return open; }
        public boolean isHoldRequired() { return holdRequired; }
        public Why why() { return why; }

        public void open(boolean holdToConfirm) {
            open = true;
            holdRequired = holdToConfirm;
            holding = false;
            holdSince = 0L;
            why = Why.NONE;
        }

        public boolean back() { return close(Why.BACK); }
        public boolean outside() { return close(Why.OUTSIDE); }
        public boolean cancelButton() { return close(Why.CANCEL); }
        public boolean gone() { return close(Why.GONE); }

        /** Ré confirmada ou chamada em andamento: fecha como cancelar (false quando nada mudou). */
        public boolean interrupt(boolean reverse, boolean call) {
            if (!open) return false;
            if (reverse) return close(Why.REVERSE);
            if (call) return close(Why.CALL);
            return false;
        }

        /** Toque no botão de confirmar de ação REVERSÍVEL: dispara na hora. Ação que não volta: recusa. */
        public boolean confirmTap() {
            if (!open || holdRequired) return false;
            return close(Why.CONFIRM);
        }

        /** Confirmação direta (linha da lista escolhida, fechamento programático): dispara uma vez. */
        public boolean confirmDirect() { return close(Why.CONFIRM); }

        public void beginHold(long nowMs) {
            if (!open) return;
            holding = true;
            holdSince = nowMs;
        }

        /** Soltou o botão: true = segurar completo, dispara a ação (e fecha). Antes do tempo: nada acontece. */
        public boolean endHold(long nowMs) {
            boolean fire = holding && nowMs >= holdSince && nowMs - holdSince >= HOLD_MS;
            holding = false;
            return fire && close(Why.CONFIRM);
        }

        /** O gesto foi interrompido (ACTION_CANCEL): descarta o segurar sem disparar. */
        public void abortHold() { holding = false; }

        private boolean close(Why w) {
            if (!open) return false;
            open = false;
            holding = false;
            holdSince = 0L;
            why = w;
            return true;
        }

        /** Entrada: alpha + deslize (160 ms); dirigindo só transparência (100 ms); modo leve, nada. */
        public static Plan openPlan(boolean driving, boolean light) {
            if (light) return new Plan(false, false, 0L);
            return driving ? new Plan(true, false, DRIVE_MS) : new Plan(true, true, OPEN_MS);
        }

        /** Saída: só transparência (160 ms); dirigindo 100 ms; modo leve, nada. */
        public static Plan closePlan(boolean driving, boolean light) {
            if (light) return new Plan(false, false, 0L);
            return driving ? new Plan(true, false, DRIVE_MS) : new Plan(true, false, CLOSE_MS);
        }
    }
}
