package br.os308.shell.screens;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.audio.AudioEngine;
import br.os308.shell.audio.AudioPolicy;
import br.os308.shell.audio.EqPresets;
import br.os308.shell.core.Apps;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;

/**
 * 308 Audio — EQ de software por ID de sessão do próprio app (hoje sem sessão: indisponível), sessão global 0 só como
 * opção experimental desligada por padrão, e os controles do processador NWD como INDISPONÍVEIS (AudioPolicy).
 */
public final class EqScreen extends Screen {
    private AudioEngine engine;
    private LinearLayout eqBody, bands;
    private LinearLayout sessionBox;   // efeitos de sessão (graves): no card da direita, para não apertar as bandas
    private TextView status, expBtn;

    public EqScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Equalizador"; }

    @Override
    protected View build() {
        engine = new AudioEngine(host.prefs());
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);

        LinearLayout eq = ui.card();
        eq.addView(ui.title("Equalizador (software)"));
        status = ui.text("", 15, ui.p.textDim, false);
        eq.addView(status, ui.margins(ui.matchW(), 0, 6, 0, 8));
        expBtn = ui.button("", false, v -> {
            engine.setExperimentalGlobal(!engine.experimentalGlobal());
            refresh();
        });
        expBtn.setTextSize(15);
        expBtn.setMinHeight(ui.dp(44));
        expBtn.setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(6));
        eq.addView(expBtn, ui.matchW());
        eqBody = ui.col();    // controles reais do EQ: só existem quando há sessão-alvo
        eq.addView(eqBody, ui.margins(Ui.vweight(1), 0, 10, 0, 0));
        root.addView(eq, ui.margins(Ui.weight(1.6f), 0, 0, 12, 0));

        LinearLayout amp = ui.card();
        amp.addView(ui.title("Processador de áudio NWD"));
        for (String c : AudioPolicy.NWD_CONTROLS) {
            LinearLayout r = ui.row();
            r.addView(ui.body(c), Ui.weight(1));
            r.addView(ui.text("INDISPONÍVEL", 15, ui.p.warn, true));
            amp.addView(r, ui.margins(ui.matchW(), 0, 8, 0, 0));
        }
        amp.addView(ui.text(AudioPolicy.nwdStatus(), 13, ui.p.textDim, false), ui.margins(ui.matchW(), 0, 12, 0, 12));
        amp.addView(ui.button("Abrir áudio NWD", false, v -> Apps.launch(host, Apps.NWD_AUDIO)), ui.matchW());
        sessionBox = ui.col();
        amp.addView(sessionBox, ui.margins(ui.matchW(), 0, 10, 0, 0));
        if (Apps.installed(host, Apps.VIPER)) amp.addView(ui.button("ViPER4Android", false, v -> Apps.launch(host, Apps.VIPER)), ui.margins(ui.matchW(), 0, 8, 0, 0));
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(amp);
        root.addView(sv, Ui.weight(1));
        return root;
    }

    private interface IntSink { void set(int v); }

    private View slider(String label, int min, int max, int value, IntSink sink) {
        LinearLayout box = ui.col();
        final TextView t = ui.label(label + ": " + value);
        box.addView(t);
        SeekBar sb = new SeekBar(ui.ctx());
        sb.setMax(max - min);
        sb.setProgress(value - min);
        sb.setMinimumHeight(ui.dp(40));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                t.setText(label + ": " + (p + min));
                if (fromUser) sink.set(p + min);
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        box.addView(sb, ui.matchW());
        box.setPadding(0, ui.dp(6), 0, ui.dp(6));
        return box;
    }

    private void refresh() {
        AudioPolicy.EqMode mode = engine.mode();
        boolean exp = mode == AudioPolicy.EqMode.EXPERIMENTAL_GLOBAL;
        status.setText(AudioPolicy.eqStatus(mode));
        status.setTextColor(exp || !AudioPolicy.eqAvailable(mode) ? ui.p.warn : ui.p.textDim);
        expBtn.setText("Sessão global 0 (experimental): " + (exp ? "LIGADA" : "desligada"));
        expBtn.setBackground(ui.round(exp ? ui.p.warn : ui.p.surface2, 14));
        expBtn.setTextColor(exp ? ui.p.accentText : ui.p.text);
        eqBody.removeAllViews();
        sessionBox.removeAllViews();
        if (!AudioPolicy.eqAvailable(mode)) return;
        if (!engine.open()) {
            eqBody.addView(ui.text("EQ de software indisponível neste dispositivo" + (engine.error() == null ? "." : ": " + engine.error()), 15, ui.p.warn, false));
            return;
        }
        LinearLayout head = ui.row();
        head.addView(ui.label("Preset: " + engine.preset() + " · " + engine.bands() + " bandas"), Ui.weight(1));
        head.addView(ui.button(engine.enabled() ? "Ligado" : "Desligado", engine.enabled(), v -> {
            engine.setEnabled(!engine.enabled());
            ((TextView) v).setText(engine.enabled() ? "Ligado" : "Desligado");
            v.setBackground(ui.round(engine.enabled() ? ui.p.accent : ui.p.surface2, 14));
            ((TextView) v).setTextColor(engine.enabled() ? ui.p.accentText : ui.p.text);
        }));
        eqBody.addView(head, ui.matchW());
        LinearLayout presets = null;
        int i = 0;
        for (String name : EqPresets.PRESETS.keySet()) {
            if (i++ % 4 == 0) {
                presets = ui.row();
                eqBody.addView(presets, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(48)), 0, 6, 0, 4));
            }
            TextView b = ui.button(name, false, v -> { engine.applyPreset(name); refresh(); });
            b.setTextSize(16);
            b.setMinHeight(ui.dp(44));
            presets.addView(b, ui.margins(Ui.weight(1), 0, 0, 6, 0));
        }
        if (i % 4 != 0) presets.addView(new View(ui.ctx()), Ui.weight(4 - i % 4));
        bands = ui.row();
        bands.setGravity(Gravity.CENTER);
        eqBody.addView(bands, ui.margins(Ui.vweight(1), 0, 10, 0, 0));
        short[] range = engine.range();
        for (short k = 0; k < engine.bands(); k++) {
            final short band = k;
            LinearLayout col = ui.col();
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            final TextView db = ui.label(String.format(java.util.Locale.US, "%+.0f dB", engine.level(band) / 100f));
            col.addView(db);
            SeekBar sb = new SeekBar(ui.ctx());
            sb.setMax(range[1] - range[0]);
            sb.setProgress(engine.level(band) - range[0]);
            sb.setRotation(270);
            sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                    if (!fromUser) return;
                    short mb = (short) (p + range[0]);
                    engine.setLevel(band, mb);
                    db.setText(String.format(java.util.Locale.US, "%+.0f dB", mb / 100f));
                }
                @Override public void onStartTrackingTouch(SeekBar s) {}
                @Override public void onStopTrackingTouch(SeekBar s) {}
            });
            col.addView(sb, new LinearLayout.LayoutParams(ui.dp(200), 0, 1));
            int hz = engine.centerHz(band);
            col.addView(ui.label(hz >= 1000 ? (hz / 1000) + "k" : String.valueOf(hz)));
            bands.addView(col, Ui.weight(1));
        }
        sessionBox.addView(slider("Graves (efeito de sessão)", 0, 1000, engine.bassStrength(), v -> engine.setBass(v)), ui.matchW());
    }

    @Override public void onShow() { refresh(); }

    @Override public void onHide() { if (!engine.enabled()) engine.close(); }
}
