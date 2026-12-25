package br.os308.shell.widget;

import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import br.os308.shell.core.Motion;
import br.os308.shell.core.Ui;

/**
 * Aviso curto dentro da própria tela, perto de onde o usuário tocou (C31) — no lugar do Toast flutuante do Android,
 * que nasce longe do toque. Uma instância por Activity, presa à raiz; mostra um texto por vez e some sozinha.
 * Movimento pelo plano do {@link Motion}: entra só com transparência e sai em 90 ms (modo leve: aparece/some direto).
 * Não é clicável: toques atravessam para o que está por baixo (o dock segue usável com o aviso na tela).
 */
public final class InlineNotice extends TextView {
    /** Quanto tempo o aviso fica visível: o mesmo tempo do Toast curto do Android. */
    private static final long VISIBLE_MS = 2600;

    private final Ui ui;
    private final Runnable hide = new Runnable() {
        @Override public void run() {
            if (getVisibility() != View.VISIBLE) return;
            Motion.exit(InlineNotice.this);   // saída: 90 ms de transparência (modo leve: sem fade)
            postDelayed(gone, Motion.Time.EXIT);
        }
    };
    private final Runnable gone = new Runnable() {
        @Override public void run() { setVisibility(View.GONE); }
    };

    public InlineNotice(Context c, Ui ui, ViewGroup root) {
        super(c);
        this.ui = ui;
        setTextColor(ui.p.text);
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 17 * ui.p.fontScale);
        setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        setIncludeFontPadding(false);
        setPadding(ui.dp(22), ui.dp(14), ui.dp(22), ui.dp(14));
        setGravity(Gravity.CENTER);
        setMaxLines(3);
        setMaxWidth(ui.dp(640));
        setBackground(ui.sheetBg());
        setElevation(ui.dp(20));   // acima de painel e popup
        setVisibility(View.GONE);
        root.addView(this, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /**
     * Mostra `text` perto da âncora (abaixo dela se a âncora está no topo da tela — segmentos; acima nos demais casos
     * — o dock fica embaixo). Sem âncora (tecla de volante, atalho): centro, um pouco acima da barra inferior.
     * Substitui um aviso em curso.
     */
    public void show(CharSequence text, View anchor) {
        if (text == null || text.length() == 0) return;
        removeCallbacks(hide);
        removeCallbacks(gone);
        Ui.setTextIfChanged(this, text);
        setVisibility(View.VISIBLE);
        Motion.enter(this, 0, 0);   // dir 0: entrada só com transparência, pelo plano do modo
        place(anchor);
        postDelayed(hide, VISIBLE_MS + 30L * Math.max(0, text.length() - 40));   // texto longo fica mais tempo
    }

    /** Posiciona o aviso na raiz, perto da âncora, sem vazar das bordas. */
    private void place(View anchor) {
        ViewGroup root = (ViewGroup) getParent();
        if (root == null || root.getWidth() == 0 || root.getHeight() == 0) return;   // ainda sem layout: mantém onde está
        int pad = ui.dp(10);
        measure(View.MeasureSpec.makeMeasureSpec(Math.min(ui.dp(640), root.getWidth() - 2 * pad), View.MeasureSpec.AT_MOST),
                View.MeasureSpec.UNSPECIFIED);
        int w = Math.max(getMeasuredWidth(), 1);
        int h = Math.max(getMeasuredHeight(), 1);
        int cx, y;
        if (anchor != null && anchor.isShown() && anchor.getWidth() > 0) {
            int[] a = new int[2], r = new int[2];
            root.getLocationInWindow(r);
            anchor.getLocationInWindow(a);
            int ax = a[0] - r[0], ay = a[1] - r[1];
            cx = ax + anchor.getWidth() / 2;
            y = ay + anchor.getHeight() / 2 < root.getHeight() / 2
                    ? ay + anchor.getHeight() + pad      // âncora no topo (segmentos): desce ao lado do toque
                    : ay - pad - h;                      // âncora embaixo (dock): sobe de encontro a ela
        } else {   // sem âncora: centro, um pouco acima da barra inferior
            cx = root.getWidth() / 2;
            y = root.getHeight() - h - ui.dp(150);
        }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
        lp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        lp.leftMargin = Math.max(pad, Math.min(cx - w / 2, root.getWidth() - w - pad));
        lp.topMargin = Math.max(pad, Math.min(y, root.getHeight() - h - pad));
        setLayoutParams(lp);
    }
}
