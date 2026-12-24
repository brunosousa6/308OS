package br.os308.shell.widget;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import br.os308.shell.core.Ui;
import br.os308.shell.projection.AaArtState;

/**
 * Cartão de chamada da Home Cockpit V3 (C19): desenha o {@link CallCardModel.Ui} — fusão AA × Bluetooth em UMA chamada.
 * Só desenha: quem decide tudo (tipo, identidade, botões, dica) é o modelo, puro. Atender/Recusar saem pelos comandos
 * Bluetooth de sempre ({@code NwdMediaControl.btAnswer/btHangup} chegam pelas {@link Actions}) e só existem quando o
 * Bluetooth confirma a chamada; sem confirmação, a linha prescrita "atenda no Android Auto". Nome, número e foto NUNCA
 * vão para log, caixa-preta ou exportação: ficam só nesta view (a foto é um caminho no cache privado aa_phone do :aa,
 * com a mesma defesa de diretório da capa do álbum, decodificada fora da UI). A duração avança por tique de texto
 * (500 ms, só visível e em primeiro plano): nada anima — a mudança visível é o próprio conteúdo (regras da 1.1).
 */
public final class CallCard {
    /** Comandos Bluetooth existentes (a Home liga ao NwdMediaControl.btAnswer/btHangup). */
    public interface Actions { void answer(); void hangup(); }

    private static final long TICK_MS = 500;

    private final Ui ui;
    private final Actions actions;
    private final LinearLayout view;
    private final PhotoView photo;
    private final TextView titleTv, subTv, statusTv, hintTv, answerBtn, hangupBtn;
    private final LinearLayout buttons;
    private final File photoDir;
    /** Duração com a honestidade do mini-player: âncora na leitura do AA; sem relato, congela em 3 s (não inventa). */
    private final AaProgressClock clock = new AaProgressClock();
    private final Handler main = new Handler(Looper.getMainLooper());

    private CallCardModel.Ui last = CallCardModel.Ui.HIDDEN;
    private String photoPath = "";
    private int loadSeq;
    private boolean foreground = true, ticking;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            ticking = false;
            bindStatus(SystemClock.uptimeMillis());
            updateTick();
        }
    };

    public CallCard(Ui ui, Actions a) {
        this.ui = ui;
        this.actions = a;
        photoDir = new File(ui.ctx().getCacheDir(), "aa_phone");
        view = ui.col();
        view.setBackground(ui.cardBg(ui.p.surface));
        view.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
        view.setGravity(Gravity.CENTER_VERTICAL);

        // foto + textos (nome em destaque, número embaixo, estado/duração na linha do destaque)
        LinearLayout body = ui.row();
        photo = new PhotoView(ui);
        body.addView(photo, new LinearLayout.LayoutParams(ui.dp(64), ui.dp(64)));
        LinearLayout texts = ui.col();
        texts.setGravity(Gravity.CENTER_VERTICAL);
        titleTv = ui.text("", 20, ui.p.text, true);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(titleTv, ui.matchW());
        subTv = ui.text("", 14, ui.p.textDim, false);
        subTv.setSingleLine(true);
        subTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(subTv, ui.margins(ui.matchW(), 0, 2, 0, 0));
        statusTv = ui.text("", 16, ui.p.accent, true);
        statusTv.setSingleLine(true);
        statusTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(statusTv, ui.margins(ui.matchW(), 0, 3, 0, 0));
        body.addView(texts, ui.margins(new LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f), 12, 0, 0, 0));
        view.addView(body, ui.matchW());

        // atender/recusar (comandos Bluetooth existentes; só com a chamada confirmada pelo carro)
        buttons = ui.row();
        answerBtn = ui.button("Atender", true, v -> actions.answer());
        hangupBtn = ui.button("Recusar", false, v -> actions.hangup());
        answerBtn.setTextSize(17);
        hangupBtn.setTextSize(17);
        buttons.addView(answerBtn, new LinearLayout.LayoutParams(0, ui.dp(48), 1f));
        buttons.addView(hangupBtn, ui.margins(new LinearLayout.LayoutParams(0, ui.dp(48), 1f), 8, 0, 0, 0));
        view.addView(buttons, ui.margins(ui.matchW(), 0, 8, 0, 0));

        // sem confirmação Bluetooth: o texto prescrito, no lugar dos botões
        hintTv = ui.text(CallCardModel.ANSWER_IN_AA, 14, ui.p.warn, true);
        hintTv.setSingleLine(true);
        hintTv.setGravity(Gravity.CENTER_HORIZONTAL);
        hintTv.setVisibility(View.GONE);
        view.addView(hintTv, ui.matchW());

        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { updateTick(); }
            @Override public void onViewDetachedFromWindow(View v) { stopTick(); }
        });
        show(CallCardModel.Ui.HIDDEN);
    }

    public View view() { return view; }

    /** Home em primeiro plano? false para o tique da duração (nada agenda escondido). Main thread. */
    public void setForeground(boolean f) {
        if (foreground == f) return;
        foreground = f;
        if (!f) stopTick(); else updateTick();
    }

    /** Desenha o modelo fundido. Textos só trocam se mudaram (Mali-400); visibilidade guardada. Main thread. */
    public void show(CallCardModel.Ui m) {
        if (m == null) m = CallCardModel.Ui.HIDDEN;
        last = m;
        clock.sync(m.kind.name() + '|' + m.number, m.seconds, -1, m.visible(), SystemClock.uptimeMillis());
        Ui.setTextIfChanged(titleTv, m.title());
        Ui.setTextIfChanged(subTv, m.line2());
        setVisible(subTv, !m.line2().isEmpty());
        Ui.setTextIfChanged(hangupBtn, m.hangupLabel());
        setVisible(answerBtn, m.incoming());
        setVisible(buttons, m.commands);
        setVisible(hintTv, !m.hint().isEmpty());
        view.setContentDescription(m.contentDescription());
        bindPhoto(m);
        bindStatus(SystemClock.uptimeMillis());
        updateTick();
    }

    /** Linha de estado: rótulo (quando não é o próprio título) + duração; sem conteúdo, a linha some. */
    private void bindStatus(long now) {
        CallCardModel.Ui m = last;
        StringBuilder b = new StringBuilder();
        String label = m.statusText();
        if (!label.isEmpty() && !label.equals(m.title())) b.append(label);
        if (m.seconds > 0) {   // duração só quando o AA informou: 0 nunca vira relógio andando sozinho
            int sec = clock.seconds(now);
            if (sec >= 0) {
                if (b.length() > 0) b.append(" · ");
                b.append(AaProgressClock.timeText(sec));
            }
        }
        String s = b.toString();
        Ui.setTextIfChanged(statusTv, s);
        setVisible(statusTv, !s.isEmpty());
    }

    /** Tique da duração: só com o cartão visível, anexado, em primeiro plano e com duração para mostrar. */
    private void updateTick() {
        boolean want = foreground && last.visible() && last.seconds > 0 && view.isAttachedToWindow() && view.isShown();
        if (want && !ticking) { ticking = true; main.postDelayed(tick, TICK_MS); }
        else if (!want && ticking) { ticking = false; main.removeCallbacks(tick); }
    }

    private void stopTick() {
        ticking = false;
        main.removeCallbacks(tick);
    }

    // ---- foto --------------------------------------------------------------------------------------------------------

    private void bindPhoto(CallCardModel.Ui m) {
        String p = m.photoPath;
        if (p.equals(photoPath)) return;
        photoPath = p;
        loadSeq++;                        // decodificação em curso é da outra chamada: descartada
        photo.setBitmap(null);            // placeholder imediato, nunca a foto da chamada anterior
        if (p.isEmpty()) return;
        final int seq = loadSeq;
        final String path = p;
        io().execute(new Runnable() {
            @Override public void run() {
                final Bitmap b = AaArtState.insideDir(path, photoDir) ? decode(path) : null;   // só o cache privado aa_phone
                main.post(new Runnable() {
                    @Override public void run() {
                        if (seq != loadSeq || !path.equals(photoPath)) return;   // chamada mudou enquanto decodificava
                        if (b != null) photo.setBitmap(b);
                    }
                });
            }
        });
    }

    private static ExecutorService io;

    private static synchronized ExecutorService io() {
        if (io == null) io = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "call-photo");
            t.setDaemon(true);
            return t;
        });
        return io;
    }

    /** Miniatura do contato (PNG <= 256 KB gravado pelo :aa) -> Bitmap; null se ilegível. Fora da UI, nunca lança. */
    private static Bitmap decode(String path) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, o);
            if (o.outWidth <= 0 || o.outHeight <= 0 || o.outWidth > 4096 || o.outHeight > 4096) return null;
            int s = 1;
            while (Math.max(o.outWidth, o.outHeight) / s > 256) s <<= 1;
            BitmapFactory.Options d = new BitmapFactory.Options();
            d.inSampleSize = s;
            return BitmapFactory.decodeFile(path, d);
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    private static void setVisible(View v, boolean on) {
        int want = on ? View.VISIBLE : View.GONE;
        if (v.getVisibility() != want) v.setVisibility(want);
    }

    // ---- desenho -----------------------------------------------------------------------------------------------------

    /** Foto do contato 1:1 em círculo; sem foto, glifo neutro de pessoa em Canvas (onDraw sem alocação). */
    private static final class PhotoView extends View {
        private final Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG), gp = new Paint(Paint.ANTI_ALIAS_FLAG),
                bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF(), head = new RectF(), torso = new RectF();
        private final Matrix m = new Matrix();
        private final int c1, c2, cGlyph;
        private Bitmap cur;
        private BitmapShader shader;

        PhotoView(Ui ui) {
            super(ui.ctx());
            c1 = br.os308.shell.core.Palette.over(ui.p.surface2, ui.p.bgBottom);
            c2 = blend(c1, ui.p.accent, 0.28f);
            cGlyph = ui.p.textDim;
            gp.setColor(cGlyph);
            setContentDescription("Foto do contato");
        }

        @Override public boolean hasOverlappingRendering() { return false; }

        void setBitmap(Bitmap b) {
            cur = b;
            shader = b == null ? null : new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            fit();
            invalidate();
        }

        private void fit() {
            if (shader == null || cur == null || getWidth() <= 0 || getHeight() <= 0) return;
            float k = Math.max(getWidth() / (float) cur.getWidth(), getHeight() / (float) cur.getHeight());
            m.setScale(k, k);
            m.postTranslate((getWidth() - cur.getWidth() * k) / 2f, (getHeight() - cur.getHeight() * k) / 2f);
            shader.setLocalMatrix(m);
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            rect.set(0, 0, w, h);
            bg.setShader(new LinearGradient(0, 0, w, h, c1, c2, Shader.TileMode.CLAMP));   // fora do onDraw
            head.set(w * 0.38f, h * 0.20f, w * 0.62f, h * 0.44f);
            torso.set(w * 0.24f, h * 0.52f, w * 0.76f, h * 1.05f);   // o corte da view vira o "ombro"
            fit();
        }

        @Override protected void onDraw(Canvas c) {
            float r = Math.min(getWidth(), getHeight()) / 2f;
            if (shader != null) {
                bp.setShader(shader);
                c.drawRoundRect(rect, r, r, bp);
                return;
            }
            c.drawRoundRect(rect, r, r, bg);
            c.drawOval(head, gp);
            c.drawOval(torso, gp);
        }

        private static int blend(int a, int b, float k) {
            int r = (int) (((a >> 16) & 0xFF) * (1 - k) + ((b >> 16) & 0xFF) * k);
            int g = (int) (((a >> 8) & 0xFF) * (1 - k) + ((b >> 8) & 0xFF) * k);
            int bl = (int) ((a & 0xFF) * (1 - k) + (b & 0xFF) * k);
            return 0xFF000000 | r << 16 | g << 8 | bl;
        }
    }
}
