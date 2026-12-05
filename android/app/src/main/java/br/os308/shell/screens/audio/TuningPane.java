package br.os308.shell.screens.audio;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import br.os308.audiodsp.DspConfig;
import br.os308.shell.core.Ui;
import br.os308.shell.widget.StepSliderView;

/** Aba "Ajustes": pré-amp (e automática), limitador, bass boost, HPF e LPF. Grava só ao soltar o controle. */
public final class TuningPane {
    private static final double HPF_LO = 20, HPF_HI = 400, LPF_LO = 2000, LPF_HI = 20000;
    private static final int HPF_STEPS = 40, LPF_STEPS = 30, PRE_STEPS = 36, BASS_STEPS = 12, BASSF_STEPS = 21, CEIL_STEPS = 11;

    private final Ui ui;
    private final StudioHost host;
    private final ScrollView root;
    private final StudioUi.SliderRow pre, ceil, bass, bassF, hpf, lpf;
    private final TextView autoBtn, limBtn, hpfOrder, lpfOrder;
    private volatile double autoDb;
    private boolean autoKnown;

    public TuningPane(Ui ui, StudioHost host) {
        this.ui = ui;
        this.host = host;
        root = new ScrollView(ui.ctx());
        LinearLayout row = ui.row();
        row.setGravity(Gravity.NO_GRAVITY);
        LinearLayout left = ui.card();
        LinearLayout right = ui.card();
        row.addView(left, ui.margins(Ui.weight(1f), 0, 0, 8, 0));
        row.addView(right, Ui.weight(1f));
        root.addView(row);

        left.addView(ui.title("Ganho e proteção"));
        pre = new StudioUi.SliderRow(ui, "Pré-amp", PRE_STEPS, 24, 24, this::preText, new StepSliderView.Listener() {
            @Override public void onMove(int s) { host.preview(host.cfg().toBuilder().setPreampDb(preDb(s)).setName(ParamEdit.CUSTOM).build()); }
            @Override public void onRelease(int s) { host.commit(host.cfg()); }
        });
        left.addView(pre.view, ui.margins(ui.matchW(), 0, 6, 0, 0));
        autoBtn = StudioUi.button(ui, "", false, 16, v -> {
            DspConfig c = host.cfg();
            host.commit(c.toBuilder().setAutoPreamp(!c.autoPreamp()).setName(ParamEdit.CUSTOM).build());
        });
        left.addView(autoBtn, ui.margins(ui.matchW(), 0, 6, 0, 0));
        limBtn = StudioUi.button(ui, "", false, 16, v -> {
            DspConfig c = host.cfg();
            host.commit(c.toBuilder().setLimiter(!c.limiterOn(), c.ceilingDb()).setName(ParamEdit.CUSTOM).build());
        });
        left.addView(limBtn, ui.margins(ui.matchW(), 0, 6, 0, 0));
        ceil = new StudioUi.SliderRow(ui, "Teto do limitador", CEIL_STEPS, -1, 10, this::ceilText, new StepSliderView.Listener() {
            @Override public void onMove(int s) { host.preview(withCeil(s)); }
            @Override public void onRelease(int s) { host.commit(host.cfg()); }
        });
        left.addView(ceil.view, ui.margins(ui.matchW(), 0, 6, 0, 0));

        right.addView(ui.title("Graves e filtros"));
        bass = new StudioUi.SliderRow(ui, "Bass boost", BASS_STEPS, -1, 0, this::bassText, new StepSliderView.Listener() {
            @Override public void onMove(int s) { host.preview(withBass(s * 0.5, host.cfg().bassFreqHz())); }
            @Override public void onRelease(int s) { host.commit(host.cfg()); }
        });
        right.addView(bass.view, ui.margins(ui.matchW(), 0, 6, 0, 0));
        bassF = new StudioUi.SliderRow(ui, "Frequência do bass boost", BASSF_STEPS, -1, 5, this::bassFText, new StepSliderView.Listener() {
            @Override public void onMove(int s) { host.preview(withBass(host.cfg().bassBoostDb(), StudioMath.stepToLin(s, 40, 10))); }
            @Override public void onRelease(int s) { host.commit(host.cfg()); }
        });
        right.addView(bassF.view, ui.margins(ui.matchW(), 0, 6, 0, 0));
        hpf = new StudioUi.SliderRow(ui, "Filtro passa-altas (HPF)", HPF_STEPS, -1, 0, s -> offHz(s, HPF_LO, HPF_HI, HPF_STEPS), new StepSliderView.Listener() {
            @Override public void onMove(int s) { host.preview(withHpf(s)); }
            @Override public void onRelease(int s) { host.commit(host.cfg()); }
        });
        right.addView(hpf.view, ui.margins(ui.matchW(), 0, 6, 0, 0));
        hpfOrder = StudioUi.button(ui, "", false, 15, v -> {
            DspConfig c = host.cfg();
            host.commit(c.toBuilder().setHighPass(c.hpfHz(), c.hpfOrder() >= 4 ? 2 : 4).setName(ParamEdit.CUSTOM).build());
        });
        right.addView(hpfOrder, ui.margins(ui.matchW(), 0, 4, 0, 0));
        lpf = new StudioUi.SliderRow(ui, "Filtro passa-baixas (LPF)", LPF_STEPS, -1, 0, s -> offHz(s, LPF_LO, LPF_HI, LPF_STEPS), new StepSliderView.Listener() {
            @Override public void onMove(int s) { host.preview(withLpf(s)); }
            @Override public void onRelease(int s) { host.commit(host.cfg()); }
        });
        right.addView(lpf.view, ui.margins(ui.matchW(), 0, 6, 0, 0));
        lpfOrder = StudioUi.button(ui, "", false, 15, v -> {
            DspConfig c = host.cfg();
            host.commit(c.toBuilder().setLowPass(c.lpfHz(), c.lpfOrder() >= 4 ? 2 : 4).setName(ParamEdit.CUSTOM).build());
        });
        right.addView(lpfOrder, ui.margins(ui.matchW(), 0, 4, 0, 0));
    }

    public View view() { return root; }

    // ---- textos e mapeamentos

    private static double preDb(int s) { return StudioMath.stepToLin(s, DspConfig.PREAMP_MIN_DB, 0.5); }

    private String preText(int s) { return StudioMath.db(preDb(s)); }

    private String ceilText(int s) { return StudioMath.db(StudioMath.stepToLin(s, -6.0, 0.5)).replace(" dB", " dBFS"); }

    private String bassText(int s) { return s == 0 ? "desligado" : StudioMath.db(s * 0.5); }

    private String bassFText(int s) { return StudioMath.hz(StudioMath.stepToLin(s, 40, 10)); }

    private static String offHz(int s, double lo, double hi, int steps) {
        return s == 0 ? "desligado" : StudioMath.hz(StudioMath.stepToHz(s, lo, hi, steps));
    }

    private DspConfig withCeil(int s) {
        DspConfig c = host.cfg();
        return c.toBuilder().setLimiter(c.limiterOn(), StudioMath.stepToLin(s, -6.0, 0.5)).setName(ParamEdit.CUSTOM).build();
    }

    private DspConfig withBass(double gain, double freq) {
        return host.cfg().toBuilder().setBassBoost(freq, gain).setName(ParamEdit.CUSTOM).build();
    }

    private DspConfig withHpf(int s) {
        DspConfig c = host.cfg();
        return c.toBuilder().setHighPass(StudioMath.stepToHz(s, HPF_LO, HPF_HI, HPF_STEPS), c.hpfOrder()).setName(ParamEdit.CUSTOM).build();
    }

    private DspConfig withLpf(int s) {
        DspConfig c = host.cfg();
        return c.toBuilder().setLowPass(StudioMath.stepToHz(s, LPF_LO, LPF_HI, LPF_STEPS), c.lpfOrder()).setName(ParamEdit.CUSTOM).build();
    }

    /** Valor da pré-amp automática (dB, <= 0) calculado fora da main; null = ainda não calculado. */
    public void setAutoDb(Double db) {
        autoKnown = db != null;
        autoDb = db == null ? 0 : db;
        paintAuto(host.cfg());
    }

    private String autoShown = "";
    private int autoOn = -1;

    private void paintAuto(DspConfig c) {
        String v = !c.autoPreamp() ? "desligada" : (autoKnown ? StudioMath.db(autoDb) : "calculando…");
        String t = "Pré-amp automática: " + (c.autoPreamp() ? "ligada (" + v + ")" : v);
        if (!t.equals(autoShown)) { autoShown = t; autoBtn.setText(t); }
        int on = c.autoPreamp() ? 1 : 0;
        if (on != autoOn) { autoOn = on; ui.setPrimary(autoBtn, on == 1); }   // setPrimary cria drawables: só quando muda
    }

    public void bind(DspConfig c) {
        pre.set(StudioMath.linToStep(c.preampDb(), DspConfig.PREAMP_MIN_DB, 0.5, PRE_STEPS), this::preText);
        paintAuto(c);
        limBtn.setText("Limitador de pico: " + (c.limiterOn() ? "ligado" : "desligado"));
        ui.setPrimary(limBtn, c.limiterOn());
        ceil.set(StudioMath.linToStep(c.ceilingDb(), -6.0, 0.5, CEIL_STEPS), this::ceilText);
        bass.set(StudioMath.linToStep(c.bassBoostDb(), 0, 0.5, BASS_STEPS), this::bassText);
        bassF.set(StudioMath.linToStep(c.bassFreqHz(), 40, 10, BASSF_STEPS), this::bassFText);
        hpf.set(StudioMath.hzToStep(c.hpfHz(), HPF_LO, HPF_HI, HPF_STEPS), s -> offHz(s, HPF_LO, HPF_HI, HPF_STEPS));
        lpf.set(StudioMath.hzToStep(c.lpfHz(), LPF_LO, LPF_HI, LPF_STEPS), s -> offHz(s, LPF_LO, LPF_HI, LPF_STEPS));
        hpfOrder.setText("HPF: ordem " + (c.hpfOrder() >= 4 ? 4 : 2) + " (toque para alternar 2ª/4ª)");
        lpfOrder.setText("LPF: ordem " + (c.lpfOrder() >= 4 ? 4 : 2) + " (toque para alternar 2ª/4ª)");
    }
}
