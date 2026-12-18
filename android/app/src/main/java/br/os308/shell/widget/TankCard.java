package br.os308.shell.widget;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

import br.os308.shell.core.Ui;
import br.os308.shell.fuel.TankEstimator;
import br.os308.shell.vehicle.BoardFeed;

/**
 * Cartão do tanque CALCULADO (C36): mostra sempre FAIXA em litros com a palavra "calculado" — nunca um número seco,
 * nunca se apresenta como sensor. Sem tanque cheio conhecido: "—" e como criar o nível. Divergência da autonomia do
 * painel avisa e pede um tanque cheio (a conferência nunca corrige o nível em silêncio). Leitura real (BSI, C37/C38)
 * substituirá o cálculo quando existir; views criadas uma vez, {@link #bind} só troca textos/cores.
 */
public final class TankCard {
    public final LinearLayout view;
    private final Ui ui;
    private final TextView valueTv, originTv;

    public TankCard(Ui ui) {
        this.ui = ui;
        view = ui.card();
        view.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
        view.addView(ui.label("Tanque"), ui.matchW());
        LinearLayout row = ui.row();
        row.setGravity(Gravity.BOTTOM);
        valueTv = ui.text("—", 30, ui.p.text, true);
        row.addView(valueTv);
        TextView unit = ui.label("L");
        unit.setTextSize(15);
        unit.setPadding(ui.dp(6), 0, 0, ui.dp(3));
        row.addView(unit);
        view.addView(row, ui.margins(ui.matchW(), 0, 2, 0, 0));
        View fill = new View(ui.ctx());
        view.addView(fill, Ui.vweight(1));
        originTv = ui.text("", 12, ui.p.accent, true);
        originTv.setMaxLines(3);
        originTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        view.addView(originTv, ui.matchW());
    }

    /** Faixa + "calculado" (ou "—" sem tanque cheio conhecido); divergência do painel pede um tanque cheio. */
    @android.annotation.SuppressLint("SetTextI18n")   // app só em pt-BR, sem recursos de string (como o resto das telas)
    public void bind(BoardFeed.TankFeed tank) {
        TankEstimator.Level l = tank.level();
        if (l == null) {
            Ui.setTextIfChanged(valueTv, "—");
            valueTv.setTextColor(ui.p.textDim);
            Ui.setTextIfChanged(originTv, "sem tanque cheio conhecido · registre um abastecimento completo em Ajustes");
            originTv.setTextColor(ui.p.textDim);
            return;
        }
        Ui.setTextIfChanged(valueTv, l.measured
                ? String.format(Locale.ROOT, "%.0f", l.liters)
                : String.format(Locale.ROOT, "%.0f a %.0f", Math.floor(l.low), Math.ceil(l.high)));
        valueTv.setTextColor(ui.p.text);
        boolean diverge = tank.check() == TankEstimator.Check.DIVERGE;
        Ui.setTextIfChanged(originTv, (l.measured ? "lido do carro" : "calculado")
                + (diverge ? " · painel divergiu: abasteça até encher para realinhar" : ""));
        originTv.setTextColor(diverge ? ui.p.warn : ui.p.accent);
    }
}
