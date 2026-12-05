package br.os308.shell.screens.audio;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.audiodsp.DspConfig;
import br.os308.audiodsp.DspPresets;
import br.os308.shell.core.Ui;
import br.os308.shell.widget.DspCurveView;
import br.os308.shell.widget.StepSliderView;

/** Aba "Gráfico": presets, curva de resposta e 10 sliders verticais (31 Hz–16 kHz, +-12 dB em passos de 0,5 dB). */
public final class GraphicPane {
    private final Ui ui;
    private final StudioHost host;
    private final LinearLayout root;
    private final DspCurveView curve;
    private final StepSliderView[] sliders = new StepSliderView[DspConfig.GRAPHIC_BANDS];
    private final TextView[] values = new TextView[DspConfig.GRAPHIC_BANDS];
    /** Presets exibidos (sem "Plano": o botão "Restaurar plano" cumpre esse papel). */
    private static final int[] PRESETS = {DspPresets.GRAVES_SUAVES, DspPresets.VOZ, DspPresets.ROCK, DspPresets.CLASSICO, DspPresets.LOUDNESS_LEVE};
    private final TextView[] presetBtns = new TextView[PRESETS.length + 1];
    private String boundName = "\u0000";

    public GraphicPane(Ui ui, StudioHost host) {
        this.ui = ui;
        this.host = host;
        root = ui.col();
        LinearLayout presets = ui.row();
        for (int i = 0; i < presetBtns.length; i++) {
            final int k = i;
            String label = i < PRESETS.length ? DspPresets.name(PRESETS[i]) : "Restaurar plano";
            TextView b = StudioUi.button(ui, label, false, 15, v -> applyPreset(k));
            presetBtns[i] = b;
            presets.addView(b, ui.margins(StudioUi.h(ui.dp(StudioUi.TOUCH), 1f), i == 0 ? 0 : 6, 0, 0, 0));
        }
        root.addView(presets, ui.matchW());

        LinearLayout body = ui.row();
        body.setGravity(Gravity.NO_GRAVITY);
        LinearLayout cc = ui.card();
        cc.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(4));
        cc.addView(ui.text("Resposta do EQ (forma)", 14, ui.p.textDim, true), ui.matchW());
        curve = new DspCurveView(ui.ctx(), ui.p);
        cc.addView(curve, Ui.vweight(1));
        body.addView(cc, ui.margins(Ui.weight(0.42f), 0, 0, 8, 0));

        LinearLayout sc = ui.card();
        sc.setPadding(ui.dp(6), ui.dp(8), ui.dp(6), ui.dp(6));
        LinearLayout cols = ui.row();
        cols.setGravity(Gravity.NO_GRAVITY);
        for (int i = 0; i < DspConfig.GRAPHIC_BANDS; i++) {
            final int band = i;
            LinearLayout col = ui.col();
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView v = ui.text("0", 15, ui.p.text, true);
            v.setGravity(Gravity.CENTER);
            values[i] = v;
            col.addView(v, ui.matchW());
            StepSliderView s = new StepSliderView(ui.ctx(), ui.p, true, StudioMath.GAIN_STEPS, StudioMath.GAIN_STEPS / 2, StudioMath.GAIN_STEPS / 2);
            s.setListener(new StepSliderView.Listener() {
                @Override public void onMove(int step) { move(band, step); }
                @Override public void onRelease(int step) { host.commit(host.cfg()); }
            });
            sliders[i] = s;
            col.addView(s, Ui.vweight(1));
            TextView f = ui.text(StudioMath.bandLabel(DspConfig.GRAPHIC_FREQS[i]), 15, ui.p.textDim, true);
            f.setGravity(Gravity.CENTER);
            col.addView(f, ui.matchW());
            cols.addView(col, Ui.weight(1));
        }
        sc.addView(cols, Ui.vweight(1));
        body.addView(sc, Ui.weight(0.58f));
        root.addView(body, ui.margins(Ui.vweight(1), 0, 6, 0, 0));
    }

    public View view() { return root; }

    public DspCurveView curve() { return curve; }

    private void move(int band, int step) {
        double g = StudioMath.stepToGain(step);
        values[band].setText(StudioMath.dbShort(g));
        host.preview(host.cfg().toBuilder().setGraphicDb(band, g).setName(ParamEdit.CUSTOM).build());
    }

    private void applyPreset(int k) {
        DspConfig base = k < PRESETS.length ? DspPresets.get(PRESETS[k]) : DspConfig.defaults();   // defaults(): JSON idêntico ao padrão (o AA trata como bypass)
        DspConfig n = base.toBuilder().setBypass(host.cfg().bypass()).build();
        host.commit(n);
    }

    public void bind(DspConfig c) {
        for (int i = 0; i < sliders.length; i++) {
            double g = c.graphicDb(i);
            sliders[i].setValue(StudioMath.gainToStep(g));
            if (!sliders[i].isDragging()) values[i].setText(StudioMath.dbShort(g));
        }
        String name = c.name();
        if (!name.equals(boundName)) {
            boundName = name;
            for (int i = 0; i < presetBtns.length; i++) {
                boolean on = i < PRESETS.length ? DspPresets.name(PRESETS[i]).equals(name) : (name.isEmpty() || "Plano".equals(name));
                ui.setPrimary(presetBtns[i], on);
            }
        }
    }
}
