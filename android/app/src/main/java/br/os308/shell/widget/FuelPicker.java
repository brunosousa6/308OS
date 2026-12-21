package br.os308.shell.widget;

import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.core.Ui;
import br.os308.shell.core.UiTokens;
import br.os308.shell.vehicle.FuelChoice;

/** Seletor Gasolina / Etanol / Meio a meio usado em todo lugar que lança abastecimento. */
public final class FuelPicker {
    public final LinearLayout view;
    private final Ui ui;
    private final TextView[] buttons;
    private final int[] pcts = FuelChoice.pcts();
    private int selected;

    public FuelPicker(Ui ui, int pct) {
        this.ui = ui;
        selected = FuelChoice.index(pct);
        view = ui.row();
        buttons = new TextView[pcts.length];
        for (int i = 0; i < pcts.length; i++) {
            final int k = i;
            buttons[i] = ui.button(FuelChoice.NAMES[i], i == selected, v -> select(pcts[k]));
            buttons[i].setTextSize(16);
            buttons[i].setPadding(ui.dp(4), 0, ui.dp(4), 0);
            buttons[i].setMinHeight(ui.dp(UiTokens.DRIVE_TOUCH));
            view.addView(buttons[i], ui.margins(Ui.weight(1), 0, 0, i == pcts.length - 1 ? 0 : 8, 0));
        }
    }

    public void select(int pct) {
        selected = FuelChoice.index(pct);
        for (int j = 0; j < buttons.length; j++) ui.setPrimary(buttons[j], j == selected);
    }

    /** % de etanol do botão marcado. */
    public int pct() { return pcts[selected]; }
}
