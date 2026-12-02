package br.os308.shell.screens;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.audio.AudioEngine;
import br.os308.shell.audio.AudioPolicy;
import br.os308.shell.audio.EqPresets;
import br.os308.shell.audio.EqQueue;
import br.os308.shell.audio.EqScene;
import br.os308.shell.core.Apps;
import br.os308.shell.core.Motion;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.media.MediaHub;
import br.os308.shell.media.NwdEqBaseline;
import br.os308.shell.media.NwdMediaControl;
import br.os308.shell.media.NwdMediaGuard;
import br.os308.shell.media.NwdMediaOutcome;
import br.os308.shell.widget.EqCurveView;
import br.os308.shell.widget.FaderView;
import br.os308.shell.widget.SoundStageView;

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
        LinearLayout page = ui.col();
        final FrameLayout panes = new FrameLayout(ui.ctx());
        page.addView(panes, Ui.vweight(1));
        nwdBox = ui.col();   // console
        panes.addView(nwdBox, Ui.fill());
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);
        root.setVisibility(View.GONE);
        panes.addView(root, Ui.fill());
        advPane = root;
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
        amp.addView(ui.button("‹ Voltar ao som", true, v -> advanced(false)), ui.margins(ui.matchW(), 0, 0, 0, 8));
        amp.addView(ui.title("Processador de áudio NWD"));
        advBox = ui.col();
        amp.addView(advBox, ui.matchW());
        nwdStatusView = ui.text(AudioPolicy.nwdStatus(), 13, ui.p.textDim, false);
        amp.addView(nwdStatusView, ui.margins(ui.matchW(), 0, 12, 0, 12));
        amp.addView(ui.button("Abrir áudio NWD", false, v -> Apps.launch(host, Apps.NWD_AUDIO)), ui.matchW());
        sessionBox = ui.col();
        amp.addView(sessionBox, ui.margins(ui.matchW(), 0, 10, 0, 0));
        if (Apps.installed(host, Apps.VIPER)) amp.addView(ui.button("ViPER4Android", false, v -> Apps.launch(host, Apps.VIPER)), ui.margins(ui.matchW(), 0, 8, 0, 0));
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(amp);
        root.addView(sv, Ui.weight(1f));
        return page;
    }

    private void advanced(boolean on) {
        advPane.setVisibility(on ? View.VISIBLE : View.GONE);
        nwdBox.setVisibility(on ? View.GONE : View.VISIBLE);
        Motion.enter(on ? advPane : nwdBox, 0, 0);
    }

    // ---- Processador de áudio NWD (ADR-008): só com arm_ctrl_ic == 1; cada ajuste passa pelo NwdMediaGuard

    private static final String[] CH_NAMES = {"Bass Boost", "Graves", "Médios", "Agudos"};
    private static final long SEND_GAP_MS = 180;
    private final FaderView[] faders = new FaderView[4];
    private final TextView[] faderText = new TextView[4];
    private final int[] faderMax = new int[4];
    private EqCurveView curve;
    private TextView loudBtn;
    private boolean loud;
    private LinearLayout advBox;
    private View advPane;
    private final EqQueue queue = new EqQueue();
    private final Handler sender = new Handler(Looper.getMainLooper());
    private boolean sending;

    private final Runnable sendNext = new Runnable() {
        @Override public void run() {
            int[] c = queue.poll();
            sending = c != null;
            if (c == null) return;
            nwdControl.eqSet(c[0], c[1]);
            sender.postDelayed(this, SEND_GAP_MS);
        }
    };

    /** Um ajuste por vez: o guarda recusa rajadas. */
    private void send(int type, int value) {
        queue.put(type, value);
        if (!sending) { sending = true; sender.post(sendNext); }
    }

    private void stopSending() {
        queue.clear();
        sender.removeCallbacks(sendNext);
        sending = false;
    }

    private final NwdMediaControl.Listener nwdListener = new NwdMediaControl.Listener() {
        @Override public void onOutcome(NwdMediaOutcome o) {
            if (o != null && o.isWarn()) { stopSending(); buildNwd(); }   // recusado/falhou: relê o Settings e reposiciona os controles (e reexibe o motivo)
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
        stopSending();
        nwdBox.removeAllViews();
        advBox.removeAllViews();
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
                nwdBox.addView(r, ui.margins(ui.matchW(), 12, 8, 12, 0));
            }
            nwdBox.addView(ui.text("Motivo: " + block + ". Nada é enviado.", 14, ui.p.warn, false), ui.margins(ui.matchW(), 12, 10, 12, 0));
            nwdBox.addView(ui.button("Avançado", false, v -> advanced(true)), ui.margins(ui.matchW(), 12, 12, 12, 0));
            return;
        }
        NwdEqBaseline cur = nwdControl.readBaseline();
        LinearLayout line = ui.row();
        line.setGravity(Gravity.NO_GRAVITY);

        // esquerda: curva + mesa de quatro faders
        LinearLayout desk = ui.card();
        curve = new EqCurveView(ui.ctx(), ui.p);
        desk.addView(curve, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(60)));
        LinearLayout strip = ui.row();
        strip.setGravity(Gravity.NO_GRAVITY);
        for (int i = 0; i < 4; i++) {
            final int ch = i;
            int max = NwdMediaGuard.eqMax(EqScene.TYPES[i], snap);
            faderMax[i] = max;
            faders[i] = null;
            LinearLayout col = ui.col();
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            faderText[i] = ui.text("—", 20, ui.p.text, true);
            faderText[i].setGravity(Gravity.CENTER);
            col.addView(faderText[i]);
            if (max < 0) {
                col.addView(ui.text("faixa não lida", 13, ui.p.warn, false), Ui.vweight(1));
            } else {
                FaderView fv = new FaderView(ui.ctx(), ui.p, max, settingValue(cur, EqScene.TYPES[i]), i != 0);
                fv.setListener(new FaderView.Listener() {
                    @Override public void onMove(int v) { paintDesk(); }
                    @Override public void onRelease(int v) { paintDesk(); send(EqScene.TYPES[ch], v); }
                });
                faders[i] = fv;
                col.addView(fv, Ui.vweight(1));
            }
            TextView nm = ui.text(CH_NAMES[i], 15, i == 0 ? ui.p.accent : ui.p.textDim, true);
            nm.setGravity(Gravity.CENTER);
            col.addView(nm);
            strip.addView(col, Ui.weight(1));
        }
        desk.addView(strip, ui.margins(Ui.vweight(1), 0, 6, 0, 0));
        line.addView(desk, ui.margins(Ui.weight(1.45f), 0, 0, 10, 0));

        // direita: palco, loudness, cenas
        LinearLayout side = ui.col();
        LinearLayout stageCard = ui.card();
        stageCard.setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(6));
        int bf = NwdMediaGuard.eqMax(13, snap);
        LinearLayout sh = ui.row();
        sh.addView(ui.label("Posição do som"), Ui.weight(1));
        stageCard.addView(sh, ui.matchW());
        if (bf < 0) stageCard.addView(ui.text("faixa não lida (mcu_max_*)", 13, ui.p.warn, false));
        else {
            SoundStageView st = new SoundStageView(ui.ctx(), ui.p, bf, settingValue(cur, 13), settingValue(cur, 12),
                    host.prefs().getBool("eq_flip_x", false), host.prefs().getBool("eq_flip_y", false));
            st.setListener((ba, fa) -> { send(13, ba); send(12, fa); });
            stageCard.addView(st, Ui.vweight(1));
            TextView ctr = ui.button("Centro", false, v -> { st.setValues(EqScene.center(bf), EqScene.center(bf)); send(13, EqScene.center(bf)); send(12, EqScene.center(bf)); });
            ctr.setTextSize(15);
            sh.addView(ctr, new LinearLayout.LayoutParams(ui.dp(110), ui.dp(64)));
        }
        side.addView(stageCard, Ui.vweight(1));
        loud = settingValue(cur, 17) == 1;
        loudBtn = ui.button("", loud, v -> { loud = !loud; paintDesk(); send(17, loud ? 1 : 0); });
        side.addView(loudBtn, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(64)), 0, 8, 0, 0));
        line.addView(side, Ui.weight(1));
        nwdBox.addView(line, Ui.vweight(1));

        LinearLayout scenes = ui.row();
        for (int i = 0; i < EqScene.NAMES.length; i++) {
            final int sc = i;
            TextView b = ui.button(EqScene.NAMES[i], false, v -> applyScene(sc));
            b.setTextSize(16);
            b.setPadding(ui.dp(4), 0, ui.dp(4), 0);
            scenes.addView(b, ui.margins(Ui.weight(1), i == 0 ? 0 : 8, 0, 0, 0));
        }
        TextView more = ui.button("Avançado", true, v -> advanced(true));
        more.setTextSize(16);
        more.setPadding(ui.dp(4), 0, ui.dp(4), 0);
        scenes.addView(more, ui.margins(Ui.weight(1), 8, 0, 0, 0));
        nwdBox.addView(scenes, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(64)), 0, 8, 0, 0));
        nwdNote = ui.text("", 13, ui.p.textDim, false);
        nwdNote.setSingleLine(true);
        nwdBox.addView(nwdNote, ui.margins(ui.matchW(), 4, 4, 0, 0));
        paintDesk();

        // avançado: presets da NWD (nomes não verificados), sentido do palco e restauração
        LinearLayout pr = ui.row();
        pr.setGravity(Gravity.CENTER_VERTICAL);
        final int[] preset = {settingValue(cur, 5)};
        final TextView pl = ui.body("Preset da central: " + preset[0]);
        pr.addView(ui.button("‹", false, v -> sendPreset(pl, preset, -1)), ui.margins(new LinearLayout.LayoutParams(ui.dp(64), ui.dp(64)), 0, 0, 8, 0));
        pr.addView(pl, Ui.weight(1));
        pr.addView(ui.button("›", false, v -> sendPreset(pl, preset, +1)), new LinearLayout.LayoutParams(ui.dp(64), ui.dp(64)));
        advBox.addView(pr, ui.margins(ui.matchW(), 0, 6, 0, 4));
        advBox.addView(ui.text("Presets 1-5 recarregam agudos/médios/graves; a aba Som pode não refletir o preset.", 12, ui.p.textDim, false), ui.matchW());
        advBox.addView(ui.text("O sentido da posição do som não foi conferido no carro. Se sair trocado, inverta:", 13, ui.p.textDim, false), ui.margins(ui.matchW(), 0, 8, 0, 4));
        LinearLayout fl = ui.row();
        fl.addView(flip("Inverter lados", "eq_flip_x"), ui.margins(Ui.weight(1), 0, 0, 8, 0));
        fl.addView(flip("Inverter frente", "eq_flip_y"), Ui.weight(1));
        advBox.addView(fl, ui.matchW());
        advBox.addView(ui.button("Restaurar como estava", false, v -> { stopSending(); nwdControl.eqRestore(); }), ui.margins(ui.matchW(), 0, 8, 0, 0));
        showOutcome(nwdControl.last());
    }

    private TextView flip(String label, String key) {
        TextView b = ui.button(label, host.prefs().getBool(key, false), null);
        b.setTextSize(15);
        b.setOnClickListener(v -> { host.prefs().putBool(key, !host.prefs().getBool(key, false)); buildNwd(); });
        return b;
    }

    private void paintDesk() {
        float[] lv = new float[4];
        for (int i = 0; i < 4; i++) {
            if (faders[i] == null) continue;
            int v = faders[i].value(), max = faderMax[i];
            // Bass Boost: 0..max; os demais em torno do centro
            faderText[i].setText(i == 0 ? String.valueOf(v) : EqScene.offset(v, max));
            lv[i] = i == 0 ? v / (float) max * 0.7f : (v - EqScene.center(max)) / Math.max(1f, max / 2f);
        }
        curve.setLevels(lv[0], lv[1], lv[2], lv[3]);
        loudBtn.setText("Loudness: " + (loud ? "ligado" : "desligado"));
        ui.setPrimary(loudBtn, loud);
    }

    private void applyScene(int sc) {
        for (int i = 0; i < 4; i++) {
            if (faders[i] == null) continue;
            int v = EqScene.raw(sc, i, faderMax[i]);
            faders[i].setValue(v);
            send(EqScene.TYPES[i], v);
        }
        loud = EqScene.raw(sc, 4, 1) == 1;
        send(17, loud ? 1 : 0);
        paintDesk();
    }

    private void sendPreset(TextView label, int[] preset, int delta) {
        preset[0] = (preset[0] + delta + 6) % 6;
        label.setText("Preset da central: " + preset[0]);
        send(5, preset[0]);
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
        stopSending();
        if (nwdControl != null) nwdControl.removeListener(nwdListener);
        if (!engine.enabled()) engine.close();
    }
}
