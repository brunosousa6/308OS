package br.os308.shell.widget;

import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import br.os308.shell.adas.RearHub;
import br.os308.shell.adas.RearWatch;
import br.os308.shell.core.Ui;

/**
 * K15: uma faixa em cada borda da tela, âmbar (vem alguém) ou vermelha (vem alguém e o pisca está ligado). Radar mudo: ponto
 * cinza. Sem verde e sem "livre". São Views estreitas, sem clique: o toque segue para a tela de baixo, inclusive a projeção do
 * Android Auto. Só redesenha quando o estado muda.
 */
public final class RearChip {
    static final int AMBER = 0xFFFFB300, RED = 0xFFE53935, GRAY = 0xFF8A8F98;
    private final View left, right, dot;
    private final TextView sim;

    public RearChip(Ui ui, FrameLayout root) {
        left = strip(ui, root, Gravity.START);
        right = strip(ui, root, Gravity.END);
        dot = new View(ui.ctx());
        dot.setBackground(ui.round(GRAY, 5));
        FrameLayout.LayoutParams dp = new FrameLayout.LayoutParams(ui.dp(10), ui.dp(10), Gravity.BOTTOM | Gravity.END);
        dp.rightMargin = dp.bottomMargin = ui.dp(6);
        add(root, dot, dp);
        sim = ui.chip("SIMULADO", 0xFFFFFFFF, 0xFF8E2DA8);
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        sp.bottomMargin = ui.dp(6);
        add(root, sim, sp);
    }

    private static View strip(Ui ui, FrameLayout root, int side) {
        View v = new View(ui.ctx());
        add(root, v, new FrameLayout.LayoutParams(ui.dp(16), FrameLayout.LayoutParams.MATCH_PARENT, side));
        return v;
    }

    private static void add(FrameLayout root, View v, FrameLayout.LayoutParams lp) {
        v.setClickable(false);
        v.setFocusable(false);
        v.setVisibility(View.GONE);
        root.addView(v, lp);
    }

    public void show(RearHub.State s) {
        paint(left, s.active ? s.left : RearWatch.Level.CLEAR);
        paint(right, s.active ? s.right : RearWatch.Level.CLEAR);
        dot.setVisibility(s.noData() ? View.VISIBLE : View.GONE);
        sim.setVisibility(s.active && s.simulated ? View.VISIBLE : View.GONE);
    }

    private static void paint(View v, RearWatch.Level l) {
        int c = color(l);
        if (c != 0) v.setBackgroundColor(c);
        v.setVisibility(c != 0 ? View.VISIBLE : View.GONE);
    }

    /** 0 = sem faixa. */
    static int color(RearWatch.Level l) { return l == RearWatch.Level.WARN ? RED : l == RearWatch.Level.PRESENT ? AMBER : 0; }
}
