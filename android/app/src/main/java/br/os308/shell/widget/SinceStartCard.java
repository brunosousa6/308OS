package br.os308.shell.widget;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.TripStats;

/**
 * UI01 (R2): faixa "DESDE A PARTIDA" da Home do Cockpit V2, em largura total: Média | Distância | Litros | Tempo | Gasto | "Viagens e Custos".
 * Texto vem de {@link SinceStartPresenter}; todo setText passa por {@link Ui#setTextIfChanged} (texto igual não invalida a view, então não há
 * redraw de 1 Hz sem mudança). O toque na célula "Média" troca km/L por L/100 km (alvo >= 48 dp; em marcha lenta a célula mostra L/h e o toque
 * não troca nada); o toque no resto da faixa e no botão abre os detalhes (quem monta decide o destino). Nenhum onDraw próprio.
 */
public final class SinceStartCard {
    public interface Actions { void toggleUnit(); void openDetails(); }

    public final LinearLayout view;
    private final Ui ui;
    private final TextView source, fresh, avgV, avgU, avgL, distV, litersV, costV, costL, timeV, footer;
    private boolean idle;
    /** Largura do CTA "Viagens e Custos"; o espaço reservado na linha do cabeçalho segue este valor. */
    private static final int CTA_W_DP = 140, ROW_H_DP = 52;

    public SinceStartCard(Ui ui, Actions a) {
        this.ui = ui;
        view = ui.card();
        view.setPadding(ui.dp(14), ui.dp(6), ui.dp(10), ui.dp(6));
        view.setClickable(true);
        view.setOnClickListener(v -> a.openDetails());
        view.setContentDescription("Desde a partida: detalhes da viagem");

        LinearLayout head = ui.row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = ui.text(SinceStartPresenter.TITLE, 14, ui.p.textDim, true);
        title.setSingleLine(true);
        head.addView(title);
        source = ui.text("", 14, ui.p.textDim, true);
        source.setSingleLine(true);
        source.setPadding(ui.dp(12), 0, 0, 0);
        head.addView(source);
        footer = ui.text("", 13, ui.p.textDim, false);   // preço e origem do preço: na linha do cabeçalho (poupa uma linha de altura)
        footer.setSingleLine(true);
        footer.setEllipsize(android.text.TextUtils.TruncateAt.END);
        footer.setPadding(ui.dp(12), 0, ui.dp(8), 0);
        head.addView(footer, Ui.weight(1));
        fresh = ui.text("", 14, ui.p.textDim, false);
        fresh.setSingleLine(true);
        fresh.setGravity(Gravity.END);
        fresh.setPadding(0, 0, ui.dp(CTA_W_DP + 8), 0);   // não passa por cima do botão "Viagens e Custos"
        head.addView(fresh);
        view.addView(head, ui.matchW());

        LinearLayout row = ui.row();
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout avgBox = ui.col();   // célula tocável: alterna unidade
        avgBox.setClickable(true);
        avgBox.setMinimumHeight(ui.dp(ROW_H_DP));
        avgBox.setGravity(Gravity.CENTER_VERTICAL);
        avgBox.setOnClickListener(v -> { if (!idle) a.toggleUnit(); });
        LinearLayout vr = ui.row();
        vr.setGravity(Gravity.BOTTOM);
        avgV = ui.text("—", 30, ui.p.text, true);   // a média desde a partida é o número de consumo dominante da Home
        avgV.setSingleLine(true);
        avgU = ui.text("", 14, ui.p.textDim, true);   // sublinhado = "toque troca" (amarelo fica para foco/estado/CTA)
        avgU.setPaintFlags(avgU.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);
        avgU.setSingleLine(true);
        avgU.setPadding(ui.dp(4), 0, 0, ui.dp(5));
        vr.addView(avgV);
        vr.addView(avgU);
        avgL = ui.label("Média");
        avgL.setSingleLine(true);
        avgBox.addView(vr);
        avgBox.addView(avgL);
        row.addView(avgBox, new LinearLayout.LayoutParams(0, ui.dp(ROW_H_DP), 1f));   // 5 células de mesma largura
        distV = cell(row, "Distância", null);
        litersV = cell(row, "Litros", null);
        timeV = cell(row, "Tempo", null);
        TextView[] lbl = new TextView[1];
        costV = cell(row, "Gasto", lbl);
        costL = lbl[0];
        TextView go = ui.button("Viagens e Custos ›", true, v -> a.openDetails());
        go.setTextSize(15);
        go.setSingleLine(false);
        go.setMaxLines(2);
        go.setMinHeight(ui.dp(48));
        go.setPadding(ui.dp(8), 0, ui.dp(8), 0);
        row.addView(go, ui.margins(new LinearLayout.LayoutParams(ui.dp(CTA_W_DP), ui.dp(ROW_H_DP)), 8, 0, 0, 0));
        view.addView(row, ui.matchW());

        bind(SinceStartPresenter.of(null, false));
    }

    private TextView cell(LinearLayout row, String label, TextView[] labelOut) {
        LinearLayout box = ui.col();
        box.setGravity(Gravity.CENTER_VERTICAL);
        TextView v = ui.text("—", 26, ui.p.text, true);
        v.setSingleLine(true);
        v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        TextView l = ui.label(label);
        l.setSingleLine(true);
        box.addView(v);
        box.addView(l);
        row.addView(box, new LinearLayout.LayoutParams(0, ui.dp(ROW_H_DP), 1f));
        if (labelOut != null) labelOut[0] = l;
        return v;
    }

    /** "(parcial)" sai do valor para o rótulo: o número cabe e a ressalva continua visível. */
    static String costValue(String cost) { return cost.replace(" (parcial)", ""); }

    /** Aplica o modelo; só mexe em view cujo texto mudou. */
    public void bind(SinceStartPresenter.Model m) {
        idle = m.idle;
        Ui.setTextIfChanged(source, m.source);
        source.setTextColor(!m.available ? ui.p.textDim : m.estimated ? ui.p.warn : ui.p.ok);   // estimativa em âmbar; OEM medido em verde
        Ui.setTextIfChanged(fresh, m.fresh);
        fresh.setTextColor(m.stale ? ui.p.warn : ui.p.textDim);
        Ui.setTextIfChanged(avgV, m.avg);
        Ui.setTextIfChanged(avgU, m.avgUnit);
        Ui.setTextIfChanged(avgL, m.avgLabel);
        Ui.setTextIfChanged(distV, m.distance);
        Ui.setTextIfChanged(litersV, m.liters);
        Ui.setTextIfChanged(costV, costValue(m.cost));
        Ui.setTextIfChanged(costL, m.cost.contains("(parcial)") ? "Gasto (parcial)" : "Gasto");
        Ui.setTextIfChanged(timeV, m.time);
        Ui.setTextIfChanged(footer, footerShort(m.footer));
        if (!m.footer.equals(lastFull)) {   // ressalvas (origem do preço, precisão não validada) ficam na descrição/toque
            lastFull = m.footer;
            view.setContentDescription("Desde a partida: detalhes da viagem. " + m.source + ". " + m.footer.replace(" · ", ", "));
        }
    }

    private String lastFull = "";

    /** No máx. 2 rótulos no cabeçalho (origem + preço): corta as ressalvas depois de "/L". */
    static String footerShort(String f) {
        int i = f.indexOf("/L");
        return f.startsWith("R$") && i > 0 ? f.substring(0, i + 2) : f;
    }

    /** Conveniência: {@link TripStats.Current} direto (null = sem viagem). */
    public void bind(TripStats.Current c, boolean l100) { bind(SinceStartPresenter.of(c, l100)); }
}
