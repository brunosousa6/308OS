package br.os308.shell.widget;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.TripStats;

/**
 * UI01: bloco "DESDE A PARTIDA" da Home do Cockpit V2. Texto vem de {@link SinceStartPresenter}; todo setText passa por
 * {@link Ui#setTextIfChanged} (texto igual não invalida a view, então não há redraw de 1 Hz sem mudança). O toque na célula "Média"
 * troca km/L por L/100 km (alvo >= 48 dp); o toque no resto do cartão abre os detalhes (quem monta decide o destino).
 */
public final class SinceStartCard {
    public interface Actions { void toggleUnit(); void openDetails(); }

    public final LinearLayout view;
    private final Ui ui;
    private final TextView source, fresh, avgV, avgU, avgL, distV, costV, timeV, footer;

    public SinceStartCard(Ui ui, Actions a) {
        this.ui = ui;
        view = ui.card();
        view.setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(6));
        view.setClickable(true);
        view.setOnClickListener(v -> a.openDetails());
        view.setContentDescription("Desde a partida: detalhes da viagem");

        LinearLayout head = ui.row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = ui.text(SinceStartPresenter.TITLE, 13, ui.p.textDim, true);
        title.setSingleLine(true);
        head.addView(title);
        source = ui.text("", 13, ui.p.textDim, true);
        source.setSingleLine(true);
        source.setPadding(ui.dp(10), 0, 0, 0);
        head.addView(source);
        fresh = ui.text("", 13, ui.p.textDim, false);
        fresh.setSingleLine(true);
        fresh.setGravity(Gravity.END);
        head.addView(fresh, Ui.weight(1));
        view.addView(head, ui.matchW());

        LinearLayout row = ui.row();
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout avgBox = ui.col();   // célula tocável: alterna unidade
        avgBox.setClickable(true);
        avgBox.setMinimumHeight(ui.dp(52));
        avgBox.setGravity(Gravity.CENTER_VERTICAL);
        avgBox.setOnClickListener(v -> a.toggleUnit());
        LinearLayout vr = ui.row();
        vr.setGravity(Gravity.BOTTOM);
        avgV = ui.text("—", 28, ui.p.text, true);
        avgV.setSingleLine(true);
        avgU = ui.text("", 14, ui.p.accent, true);   // acento = "toque troca"
        avgU.setSingleLine(true);
        avgU.setPadding(ui.dp(4), 0, 0, ui.dp(4));
        vr.addView(avgV);
        vr.addView(avgU);
        avgL = ui.label("Média");
        avgL.setSingleLine(true);
        avgBox.addView(vr);
        avgBox.addView(avgL);
        row.addView(avgBox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.15f));
        distV = cell(row, "Distância", 1f);
        costV = cell(row, "Gasto", 1.35f);
        timeV = cell(row, "Tempo", 0.8f);
        view.addView(row, ui.matchW());

        footer = ui.text("", 13, ui.p.textDim, false);
        footer.setSingleLine(true);
        footer.setEllipsize(android.text.TextUtils.TruncateAt.END);
        view.addView(footer, ui.matchW());
        bind(SinceStartPresenter.of(null, false));
    }

    private TextView cell(LinearLayout row, String label, float w) {
        LinearLayout box = ui.col();
        box.setGravity(Gravity.CENTER_VERTICAL);
        TextView v = ui.text("—", 24, ui.p.text, true);
        v.setSingleLine(true);
        v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        TextView l = ui.label(label);
        l.setSingleLine(true);
        box.addView(v);
        box.addView(l);
        row.addView(box, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, w));
        return v;
    }

    /** Aplica o modelo; só mexe em view cujo texto mudou. */
    public void bind(SinceStartPresenter.Model m) {
        Ui.setTextIfChanged(source, m.source);
        source.setTextColor(!m.available ? ui.p.textDim : m.estimated ? ui.p.warn : ui.p.ok);   // estimativa em âmbar; OEM medido em verde
        Ui.setTextIfChanged(fresh, m.fresh);
        fresh.setTextColor(m.stale ? ui.p.warn : ui.p.textDim);
        Ui.setTextIfChanged(avgV, m.avg);
        Ui.setTextIfChanged(avgU, m.avgUnit);
        Ui.setTextIfChanged(avgL, m.avgLabel);
        Ui.setTextIfChanged(distV, m.distance);
        Ui.setTextIfChanged(costV, m.cost);
        Ui.setTextIfChanged(timeV, m.time);
        Ui.setTextIfChanged(footer, m.footer);
    }

    /** Conveniência: {@link TripStats.Current} direto (null = sem viagem). */
    public void bind(TripStats.Current c, boolean l100) { bind(SinceStartPresenter.of(c, l100)); }
}
