package br.os308.shell.screens.audio;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.audiodsp.DspConfig;
import br.os308.shell.core.Ui;
import br.os308.shell.widget.DspCurveView;

/**
 * Aba "Paramétrico": até 8 bandas (frequência, ganho, Q). Selecione a banda na lista ou no nó da curva; arraste o nó
 * (frequência e ganho) ou use os botões de passo (1/6 de oitava, 0,5 dB, Q em 0,1/0,5). Grava só ao soltar/tocar.
 */
public final class ParamPane implements DspCurveView.NodeListener {
    private final Ui ui;
    private final StudioHost host;
    private final LinearLayout root;
    private final DspCurveView curve;
    private final TextView[] chips = new TextView[DspConfig.MAX_PARAMETRIC];
    private TextView addBtn, removeBtn, freqV, gainV, qV, empty;
    private LinearLayout editor;
    private int sel;
    private final double[] nf = new double[DspConfig.MAX_PARAMETRIC], ng = new double[DspConfig.MAX_PARAMETRIC];

    public ParamPane(Ui ui, StudioHost host) {
        this.ui = ui;
        this.host = host;
        root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);
        LinearLayout cc = ui.card();
        cc.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(4));
        cc.addView(ui.text("Arraste os pontos da curva", 14, ui.p.textDim, true), ui.matchW());
        curve = new DspCurveView(ui.ctx(), ui.p);
        curve.setNodeListener(this);
        cc.addView(curve, Ui.vweight(1));
        root.addView(cc, ui.margins(Ui.weight(0.42f), 0, 0, 8, 0));

        LinearLayout rc = ui.card();
        rc.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(8));
        LinearLayout row = ui.row();
        for (int i = 0; i < chips.length; i++) {
            final int k = i;
            TextView b = StudioUi.button(ui, String.valueOf(i + 1), false, 17, v -> select(k));
            chips[i] = b;
            row.addView(b, ui.margins(new LinearLayout.LayoutParams(ui.dp(46), ui.dp(StudioUi.TOUCH)), 0, 0, 5, 0));
        }
        addBtn = StudioUi.button(ui, "+", true, 20, v -> host.commit(selectAfter(ParamEdit.add(host.cfg()))));
        row.addView(addBtn, new LinearLayout.LayoutParams(ui.dp(46), ui.dp(StudioUi.TOUCH)));
        removeBtn = StudioUi.button(ui, "Remover", false, 15, v -> {
            DspConfig n = ParamEdit.remove(host.cfg(), sel);
            sel = Math.max(0, Math.min(sel, n.parametricCount() - 1));
            host.commit(n);
        });
        removeBtn.setTextColor(ui.p.bad);
        row.addView(removeBtn, ui.margins(new LinearLayout.LayoutParams(0, ui.dp(StudioUi.TOUCH), 1f), 8, 0, 0, 0));
        rc.addView(row, ui.matchW());

        empty = ui.text("Nenhuma banda paramétrica. Toque em + para criar uma (começa em +3 dB).", 16, ui.p.textDim, false);
        rc.addView(empty, ui.margins(ui.matchW(), 0, 14, 0, 0));
        editor = ui.col();
        freqV = stepper("Frequência", 0);
        gainV = stepper("Ganho", 1);
        qV = stepper("Q (largura)", 2);
        rc.addView(editor, ui.margins(ui.matchW(), 0, 6, 0, 0));
        root.addView(rc, Ui.weight(0.58f));
    }

    /** Linha "nome | ‹ valor ›" para o campo {@code field} (0 f, 1 ganho, 2 Q). */
    private TextView stepper(String name, int field) {
        LinearLayout r = ui.row();
        r.addView(ui.text(name, 17, ui.p.textDim, true), Ui.weight(1));
        r.addView(StudioUi.button(ui, "‹", false, 24, v -> step(field, -1)), new LinearLayout.LayoutParams(ui.dp(64), ui.dp(54)));
        TextView val = ui.text("—", 20, ui.p.text, true);
        val.setGravity(Gravity.CENTER);
        r.addView(val, new LinearLayout.LayoutParams(ui.dp(120), ViewGroup.LayoutParams.WRAP_CONTENT));
        r.addView(StudioUi.button(ui, "›", false, 24, v -> step(field, +1)), new LinearLayout.LayoutParams(ui.dp(64), ui.dp(54)));
        editor.addView(r, ui.margins(ui.matchW(), 0, 4, 0, 0));
        return val;
    }

    private DspConfig selectAfter(DspConfig n) {
        sel = Math.max(0, n.parametricCount() - 1);
        return n;
    }

    private void select(int k) {
        if (k >= host.cfg().parametricCount()) return;
        sel = k;
        bind(host.cfg());
    }

    private void step(int field, int dir) {
        DspConfig c = host.cfg();
        if (sel < 0 || sel >= c.parametricCount()) return;
        double f = c.parametricFreq(sel), g = c.parametricGainDb(sel), q = c.parametricQ(sel);
        if (field == 0) f = StudioMath.stepFreq(f, dir);
        else if (field == 1) g = Math.max(-12, Math.min(12, g + dir * StudioMath.GAIN_STEP_DB));
        else q = StudioMath.stepQ(q, dir);
        host.commit(ParamEdit.set(c, sel, f, g, q));
    }

    public View view() { return root; }

    public DspCurveView curve() { return curve; }

    // ---- nós da curva

    @Override public void onNodeSelect(int index) { sel = index; bind(host.cfg()); }

    @Override public void onNodeMove(int index, double hz, double gainDb) {
        DspConfig c = host.cfg();
        host.preview(ParamEdit.set(c, index, hz, gainDb, c.parametricQ(index)));
        freqV.setText(StudioMath.hz(hz));
        gainV.setText(StudioMath.db(gainDb));
    }

    @Override public void onNodeRelease(int index) { host.commit(host.cfg()); }

    public void bind(DspConfig c) {
        int n = c.parametricCount();
        if (sel >= n) sel = Math.max(0, n - 1);
        for (int i = 0; i < chips.length; i++) {
            chips[i].setVisibility(i < n ? View.VISIBLE : View.GONE);
            if (i < n) ui.setPrimary(chips[i], i == sel);
        }
        addBtn.setVisibility(n < DspConfig.MAX_PARAMETRIC ? View.VISIBLE : View.GONE);
        removeBtn.setVisibility(n > 0 ? View.VISIBLE : View.INVISIBLE);
        empty.setVisibility(n == 0 ? View.VISIBLE : View.GONE);
        editor.setVisibility(n == 0 ? View.GONE : View.VISIBLE);
        for (int i = 0; i < n; i++) { nf[i] = c.parametricFreq(i); ng[i] = c.parametricGainDb(i); }
        curve.setNodes(n, nf, ng, n == 0 ? -1 : sel);
        if (n > 0) {
            freqV.setText(StudioMath.hz(c.parametricFreq(sel)));
            gainV.setText(StudioMath.db(c.parametricGainDb(sel)));
            qV.setText(StudioMath.q(c.parametricQ(sel)));
        }
    }
}
