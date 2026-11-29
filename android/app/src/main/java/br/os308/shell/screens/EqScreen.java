package br.os308.shell.screens;

import android.os.SystemClock;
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
import br.os308.shell.media.MediaHub;
import br.os308.shell.media.NwdEqBaseline;
import br.os308.shell.media.NwdMediaControl;
import br.os308.shell.media.NwdMediaGuard;
import br.os308.shell.media.NwdMediaOutcome;

/**
 * 308 Audio — EQ de software por ID de sessão do próprio app (hoje sem sessão: indisponível), sessão global 0 só como
 * opção experimental desligada por padrão, e os controles do processador NWD como INDISPONÍVEIS (AudioPolicy).
 */
public final class EqScreen extends Screen {
    private AudioEngine engine;
    private LinearLayout eqBody, bands;
    private LinearLayout sessionBox;   // efeitos de sessão (graves): no card da direita, para não apertar as bandas
    private TextView status, expBtn, nwdNote, nwdStatusView;
    private LinearLayout nwdBox;
    private NwdMediaControl nwdControl;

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
        root.addView(eq, ui.margins(Ui.weight(1f), 0, 0, 12, 0));

        LinearLayout amp = ui.card();
        amp.addView(ui.title("Processador de áudio NWD"));
        nwdBox = ui.col();
        amp.addView(nwdBox, ui.matchW());
        nwdStatusView = ui.text(AudioPolicy.nwdStatus(), 13, ui.p.textDim, false);
        amp.addView(nwdStatusView, ui.margins(ui.matchW(), 0, 12, 0, 12));
        amp.addView(ui.button("Abrir áudio NWD", false, v -> Apps.launch(host, Apps.NWD_AUDIO)), ui.matchW());
        sessionBox = ui.col();
        amp.addView(sessionBox, ui.margins(ui.matchW(), 0, 10, 0, 0));
        if (Apps.installed(host, Apps.VIPER)) amp.addView(ui.button("ViPER4Android", false, v -> Apps.launch(host, Apps.VIPER)), ui.margins(ui.matchW(), 0, 8, 0, 0));
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(amp);
        root.addView(sv, Ui.weight(1.6f));
        return root;
    }

    // ---- Processador de áudio NWD (ADR-008): só com arm_ctrl_ic == 1; cada ajuste passa pelo NwdMediaGuard

    private static final int[][] SLIDERS = {{0}, {1}, {2}, {13}, {12}, {7}};
    private static final String[] SLIDER_NAMES = {"Agudos", "Médios", "Graves", "Balanço", "Fader", "Grave pesado (provável)"};

    private final NwdMediaControl.Listener nwdListener = new NwdMediaControl.Listener() {
        @Override public void onOutcome(NwdMediaOutcome o) {
            if (o != null && o.isWarn()) buildNwd();   // recusado/falhou: relê o Settings e reposiciona os controles (e reexibe o motivo)
            else showOutcome(o);
        }
    };

    private void showOutcome(NwdMediaOutcome o) {
        if (nwdNote == null || o == null) return;
        long now = SystemClock.elapsedRealtime();
        nwdNote.setText(o.message(now));
        nwdNote.setTextColor(o.isWarn() ? ui.p.warn : ui.p.textDim);
        if (o.waiting(now)) {   // reescreve quando a espera acabar ("sem confirmação")
            nwdNote.postDelayed(() -> { if (nwdNote != null && nwdControl.last() == o) showOutcome(o); }, NwdMediaOutcome.WAIT_MS + 100);
        }
    }

    private int settingValue(NwdEqBaseline cur, int type) {
        Integer v;
        switch (type) {
            case 0: v = cur.treble; break;
            case 1: v = cur.tenor; break;
            case 2: v = cur.bass; break;
            case 5: v = cur.eq; break;
            case 7: v = cur.heavy; break;
            case 12: v = cur.fader; break;
            case 13: v = cur.balance; break;
            default: v = cur.loudness; break;
        }
        return v == null ? 0 : v.intValue();
    }

    private void buildNwd() {
        nwdBox.removeAllViews();
        nwdControl = MediaHub.get(host).control();
        NwdMediaGuard.Snapshot snap = nwdControl.readSnapshot();
        String block = NwdMediaGuard.eqBlockReason(snap);
        nwdStatusView.setText(block == null ? AudioPolicy.nwdStatusActive() : AudioPolicy.nwdStatus());
        if (block != null) {
            nwdNote = null;
            for (String c : AudioPolicy.NWD_CONTROLS) {
                LinearLayout r = ui.row();
                r.addView(ui.body(c), Ui.weight(1));
                r.addView(ui.text("INDISPONÍVEL", 15, ui.p.warn, true));
                nwdBox.addView(r, ui.margins(ui.matchW(), 0, 8, 0, 0));
            }
            nwdBox.addView(ui.text("Motivo: " + block + ". Nada é enviado.", 14, ui.p.warn, false), ui.margins(ui.matchW(), 0, 10, 0, 0));
            return;
        }
        NwdEqBaseline cur = nwdControl.readBaseline();
        nwdBox.addView(ui.text("Controles ligados ao IC de áudio da central (arm_ctrl_ic = 1). Efeito sonoro: valide de ouvido.",
                13, ui.p.textDim, false), ui.margins(ui.matchW(), 0, 4, 0, 6));

        // preset 0..5 (0 = personalizado); os nomes dos presets da NWD não foram verificados
        LinearLayout pr = ui.row();
        pr.setGravity(Gravity.CENTER_VERTICAL);
        final int[] preset = {settingValue(cur, 5)};
        final TextView pl = ui.body("Preset " + preset[0] + (preset[0] == 0 ? " (personalizado)" : ""));
        pr.addView(ui.button("‹", false, v -> sendPreset(pl, preset, -1)), ui.margins(new LinearLayout.LayoutParams(ui.dp(64), ui.dp(48)), 0, 0, 8, 0));
        pr.addView(pl, Ui.weight(1));
        pr.addView(ui.button("›", false, v -> sendPreset(pl, preset, +1)), new LinearLayout.LayoutParams(ui.dp(64), ui.dp(48)));
        nwdBox.addView(pr, ui.margins(ui.matchW(), 0, 6, 0, 4));
        nwdBox.addView(ui.text("Presets 1-5 recarregam agudos/médios/graves; os valores abaixo vêm do Settings e podem não refletir o preset.",
                12, ui.p.textDim, false), ui.matchW());

        LinearLayout rowL = null;
        for (int i = 0; i < SLIDERS.length; i++) {
            int type = SLIDERS[i][0];
            int max = NwdMediaGuard.eqMax(type, snap);
            if (i % 2 == 0) {
                rowL = ui.row();
                nwdBox.addView(rowL, ui.matchW());
            }
            View cell;
            if (max < 0) {
                cell = ui.text(SLIDER_NAMES[i] + ": faixa não lida (mcu_max_*); ajuste recusado", 13, ui.p.warn, false);
            } else {
                cell = eqSlider(SLIDER_NAMES[i], type, max, Math.min(max, Math.max(0, settingValue(cur, type))));
            }
            rowL.addView(cell, ui.margins(Ui.weight(1), 0, 0, i % 2 == 0 ? 10 : 0, 0));
        }
        if (SLIDERS.length % 2 == 1) rowL.addView(new View(ui.ctx()), Ui.weight(1));

        final int[] loud = {settingValue(cur, 17)};
        final TextView lb = ui.button("", loud[0] == 1, null);
        lb.setText("Loudness: " + (loud[0] == 1 ? "ligado" : "desligado"));
        lb.setOnClickListener(v -> {
            loud[0] = loud[0] == 1 ? 0 : 1;
            nwdControl.eqSet(17, loud[0]);
            lb.setText("Loudness: " + (loud[0] == 1 ? "ligado" : "desligado"));
            ui.setPrimary(lb, loud[0] == 1);
        });
        nwdBox.addView(lb, ui.margins(ui.matchW(), 0, 8, 0, 0));
        nwdBox.addView(ui.button("Restaurar como estava", false, v -> nwdControl.eqRestore()), ui.margins(ui.matchW(), 0, 8, 0, 0));
        LinearLayout gain = ui.row();
        gain.addView(ui.body("Ganho / limitador"), Ui.weight(1));
        gain.addView(ui.text("INDISPONÍVEL", 15, ui.p.warn, true));
        nwdBox.addView(gain, ui.margins(ui.matchW(), 0, 8, 0, 0));
        nwdNote = ui.text("", 14, ui.p.textDim, false);
        nwdBox.addView(nwdNote, ui.margins(ui.matchW(), 0, 8, 0, 0));
        showOutcome(nwdControl.last());
    }

    private void sendPreset(TextView label, int[] preset, int delta) {
        preset[0] = (preset[0] + delta + 6) % 6;
        label.setText("Preset " + preset[0] + (preset[0] == 0 ? " (personalizado)" : ""));
        nwdControl.eqSet(5, preset[0]);
    }

    /** Slider 0..max; envia SÓ ao soltar (evita rajada contra o intervalo mínimo do guarda e perda do valor final). */
    private View eqSlider(final String label, final int type, int max, int value) {
        LinearLayout box = ui.col();
        final TextView t = ui.label(label + ": " + value);
        box.addView(t);
        SeekBar sb = new SeekBar(ui.ctx());
        sb.setMax(max);
        sb.setProgress(value);
        sb.setMinimumHeight(ui.dp(40));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) { t.setText(label + ": " + p); }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) { nwdControl.eqSet(type, s.getProgress()); }
        });
        box.addView(sb, ui.matchW());
        box.setPadding(0, ui.dp(4), 0, ui.dp(4));
        return box;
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

    @Override public void onShow() {
        refresh();
        buildNwd();
        nwdControl.addListener(nwdListener);
    }

    @Override public void onHide() {
        if (nwdControl != null) nwdControl.removeListener(nwdListener);
        if (!engine.enabled()) engine.close();
    }
}
