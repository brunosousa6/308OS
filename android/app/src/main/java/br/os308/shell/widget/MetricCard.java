package br.os308.shell.widget;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.BoardModel;

/**
 * Cartão de uma métrica do computador de bordo (PDF pág. 4): rótulo, valor grande com unidade e, embaixo, a ORIGEM da
 * leitura ("CAN • ao vivo", "OBD-II • ao vivo", "Estimado • ...", "SIMULADO ..."; "vencido há N s" quando perdeu
 * validade). Sem dado: "—" e o motivo. Views criadas uma vez; {@link #bind} só troca textos/cores (sem alocar layout).
 */
public final class MetricCard {
    /** Roxo do selo SIMULADO (mesmo do chip do Shell): escuro em tema claro, claro em tema escuro (legível nos dois). */
    public static final int SIM_ON_LIGHT = 0xFF7A1F94, SIM_ON_DARK = 0xFFD9A0F0;

    public final LinearLayout view;
    private final Ui ui;
    private final int simText;
    private final TextView labelTv, valueTv, unitTv, originTv;

    public MetricCard(Ui ui, String label, boolean compact) {
        this.ui = ui;
        this.simText = android.graphics.Color.luminance(ui.p.surface) > 0.5f ? SIM_ON_LIGHT : SIM_ON_DARK;
        view = ui.card();
        view.setPadding(ui.dp(compact ? 14 : 16), ui.dp(compact ? 10 : 12), ui.dp(compact ? 14 : 16), ui.dp(compact ? 10 : 12));
        labelTv = ui.label(label);
        labelTv.setTextSize(compact ? 13 : 15);
        view.addView(labelTv, ui.matchW());
        LinearLayout row = ui.row();
        row.setGravity(Gravity.BOTTOM);
        valueTv = ui.text("—", compact ? 30 : 38, ui.p.text, true);
        unitTv = ui.label("");
        unitTv.setTextSize(compact ? 15 : 18);
        unitTv.setPadding(ui.dp(6), 0, 0, ui.dp(compact ? 3 : 5));
        row.addView(valueTv);
        row.addView(unitTv);
        view.addView(row, ui.margins(ui.matchW(), 0, compact ? 2 : 4, 0, 0));
        View fill = new View(ui.ctx());
        view.addView(fill, Ui.vweight(1));
        originTv = ui.text("", compact ? 12 : 13, ui.p.accent, true);
        originTv.setMaxLines(3);                              // origem + estado vêm primeiro; 3 linhas p/ "Peugeot original (Raise) • restaurado há 3 min • provável" sem cortar o grau
        originTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        view.addView(originTv, ui.matchW());
    }

    /** Aplica a leitura: valor, unidade, rótulo de origem e cor (normal / vencido / SIMULADO / sem dado). */
    public void bind(BoardModel.Reading r) { bind(r, null); }

    /** Como {@link #bind(BoardModel.Reading)}; com o computador Raise, o rótulo traz estado (ao vivo/restaurado/vencido) e grau. */
    public void bind(BoardModel.Reading r, br.os308.shell.vehicle.RaiseTrip raise) {
        Ui.setTextIfChanged(valueTv, r.display());   // 1-4 Hz: texto igual não força novo layout/redesenho (Mali-400)
        Ui.setTextIfChanged(unitTv, r.unit());
        Ui.setTextIfChanged(originTv, RaiseNote.label(r, raise));
        boolean dim = r.state != BoardModel.State.LIVE;
        valueTv.setTextColor(dim ? ui.p.textDim : ui.p.text);
        originTv.setTextColor(r.isSimulated() ? simText : r.state == BoardModel.State.LIVE ? ui.p.accent
                : r.state == BoardModel.State.STALE ? ui.p.warn : ui.p.textDim);
    }

    public String valueText() { return valueTv.getText().toString(); }

    public String originText() { return originTv.getText().toString(); }
}
