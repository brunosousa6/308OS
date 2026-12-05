package br.os308.shell.screens.audio;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.core.Ui;
import br.os308.shell.widget.StepSliderView;

/** Pequenos construtores de UI do Audio Studio (alvos de toque >= 48 dp). */
final class StudioUi {
    private StudioUi() { }

    static final int TOUCH = 48;

    /** Botão compacto: altura fixa em dp (>= 48), fonte em sp. */
    static TextView button(Ui ui, CharSequence label, boolean primary, float sp, View.OnClickListener l) {
        TextView b = ui.button(label, primary, l);
        b.setTextSize(sp * ui.p.fontScale);
        b.setMinHeight(ui.dp(TOUCH));
        b.setMinimumHeight(ui.dp(TOUCH));
        b.setPadding(ui.dp(6), 0, ui.dp(6), 0);
        b.setSingleLine(true);
        return b;
    }

    static LinearLayout.LayoutParams h(int dpHeight, float weight) {
        return new LinearLayout.LayoutParams(0, dpHeight, weight);
    }

    /** Linha "nome ........ valor" com slider horizontal embaixo (altura total ~ 76 dp). */
    static final class SliderRow {
        final LinearLayout view;
        final TextView value;
        final StepSliderView slider;

        interface Fmt { String text(int step); }

        SliderRow(Ui ui, String name, int steps, int zero, int start, Fmt fmt, StepSliderView.Listener l) {
            view = ui.col();
            LinearLayout top = ui.row();
            top.addView(ui.text(name, 16, ui.p.textDim, true), Ui.weight(1));
            value = ui.text(fmt.text(start), 17, ui.p.text, true);
            top.addView(value, ui.wrap());
            view.addView(top, ui.matchW());
            slider = new StepSliderView(ui.ctx(), ui.p, false, steps, zero, start);
            slider.setListener(new StepSliderView.Listener() {
                @Override public void onMove(int s) { value.setText(fmt.text(s)); l.onMove(s); }
                @Override public void onRelease(int s) { l.onRelease(s); }
            });
            view.addView(slider, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(TOUCH)));
        }

        void set(int step, Fmt fmt) {
            slider.setValue(step);
            if (!slider.isDragging()) value.setText(fmt.text(step));
        }
    }
}
