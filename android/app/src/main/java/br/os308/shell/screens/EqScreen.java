package br.os308.shell.screens;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.audio.AudioEngine;
import br.os308.shell.audio.EqPresets;
import br.os308.shell.core.Apps;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;

/** 308 Audio — EQ de software (bandas do dispositivo), presets, graves e ajustes do amplificador. */
public final class EqScreen extends Screen {
    private AudioEngine engine;
    private LinearLayout bands;
    private TextView status;

    public EqScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Equalizador"; }

    @Override
    protected View build() {
        engine = new AudioEngine(host.prefs());
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);

        LinearLayout eq = ui.card();
        LinearLayout head = ui.row();
        head.addView(ui.title("Equalizador"), Ui.weight(1));
        head.addView(ui.button(engine.enabled() ? "Ligado" : "Desligado", engine.enabled(), v -> {
            engine.setEnabled(!engine.enabled());
            ((TextView) v).setText(engine.enabled() ? "Ligado" : "Desligado");
            v.setBackground(ui.round(engine.enabled() ? ui.p.accent : ui.p.surface2, 14));
            ((TextView) v).setTextColor(engine.enabled() ? ui.p.accentText : ui.p.text);
        }));
        eq.addView(head, ui.matchW());
        status = ui.label("");
        eq.addView(status, ui.margins(ui.matchW(), 0, 6, 0, 8));
        LinearLayout presets = null;
        int i = 0;
        for (String name : EqPresets.PRESETS.keySet()) {
            if (i++ % 4 == 0) {
                presets = ui.row();
                eq.addView(presets, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(56)), 0, 0, 0, 6));
            }
            android.widget.TextView b = ui.button(name, false, v -> { engine.applyPreset(name); refreshBands(); });
            b.setTextSize(16);
            b.setMinHeight(ui.dp(56));
            presets.addView(b, ui.margins(Ui.weight(1), 0, 0, 6, 0));
        }
        if (i % 4 != 0) presets.addView(new View(ui.ctx()), Ui.weight(4 - i % 4));
        bands = ui.row();
        bands.setGravity(Gravity.CENTER);
        eq.addView(bands, ui.margins(Ui.vweight(1), 0, 10, 0, 0));
        root.addView(eq, ui.margins(Ui.weight(1.6f), 0, 0, 12, 0));

        LinearLayout amp = ui.card();
        amp.addView(ui.title("Amplificador"));
        amp.addView(slider("Graves (efeito)", 0, 1000, engine.bassStrength(), v -> engine.setBass(v)));
        amp.addView(slider("Balanço  E ⟷ D", -10, 10, engine.amp("balance"), v -> engine.setAmp("balance", v)));
        amp.addView(slider("Fader  Tras ⟷ Diant", -10, 10, engine.amp("fader"), v -> engine.setAmp("fader", v)));
        amp.addView(slider("Graves (amp)", -7, 7, engine.amp("bass"), v -> engine.setAmp("bass", v)));
        amp.addView(slider("Agudos (amp)", -7, 7, engine.amp("treble"), v -> engine.setAmp("treble", v)));
        amp.addView(slider("Loudness", 0, 1, engine.amp("loudness"), v -> engine.setAmp("loudness", v)));
        TextView note = ui.text(AudioEngine.AMP_STATUS, 13, ui.p.warn, false);
        amp.addView(note, ui.margins(ui.matchW(), 0, 8, 0, 8));
        amp.addView(ui.button("Abrir áudio NWD", false, v -> Apps.launch(host, Apps.NWD_AUDIO)), ui.matchW());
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

    private void refreshBands() {
        bands.removeAllViews();
        if (!engine.available()) {
            status.setText("EQ de software indisponível neste dispositivo: " + engine.error());
            return;
        }
        short[] range = engine.range();
        status.setText("Preset: " + engine.preset() + " · " + engine.bands() + " bandas · sessão global (0)");
        for (short i = 0; i < engine.bands(); i++) {
            final short band = i;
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
    }

    @Override public void onShow() { engine.open(); refreshBands(); }

    @Override public void onHide() { if (!engine.enabled()) engine.close(); }
}
