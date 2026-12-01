package br.os308.shell.screens;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.media.MediaHub;
import br.os308.shell.media.NwdMediaControl;
import br.os308.shell.media.NwdMediaGuard;
import br.os308.shell.media.RadioMath;
import br.os308.shell.widget.RadioDial;

/**
 * Rádio próprio do 308 OS (ADR-013): substitui a tela do app de rádio da NWD. O sintonizador continua sendo o da
 * central (comandos do ADR-008 pelo guarda; troca de fonte do ADR-009). Frequência grande, dial FM com toque para
 * sintonizar, busca/ajuste fino e 6 favoritas por perfil (tocar = sintoniza; segurar = grava a atual).
 * Frequência desconhecida aparece "—" (nunca inventada).
 */
public final class RadioScreen extends Screen implements MediaHub.Listener {
    private static final String KEY_PRESETS = "radio_presets";

    private TextView freqTv, unitTv, bandTv, status, sourceBtn;
    private RadioDial dial;
    private final TextView[] favs = new TextView[RadioMath.PRESETS];
    private Integer[] presets = new Integer[RadioMath.PRESETS];

    public RadioScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Rádio"; }

    private MediaHub hub() { return MediaHub.get(host); }

    private NwdMediaControl ctl() { return hub().control(); }

    @Override
    protected View build() {
        LinearLayout root = ui.col();

        LinearLayout top = ui.card();
        top.setPadding(ui.dp(18), ui.dp(10), ui.dp(18), ui.dp(10));
        LinearLayout head = ui.row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(big("◀◀", v -> ctl().radioSeek(false), v -> { ctl().radioSearch(false); return true; }),
                new LinearLayout.LayoutParams(ui.dp(110), ui.dp(84)));
        head.addView(big("−", v -> fine(-1), null), ui.margins(new LinearLayout.LayoutParams(ui.dp(76), ui.dp(84)), 10, 0, 0, 0));

        LinearLayout mid = ui.col();
        mid.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout fr = ui.row();
        fr.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        freqTv = ui.text("—", 60, ui.p.text, true);
        fr.addView(freqTv);
        unitTv = ui.label("MHz");
        unitTv.setTextSize(24);
        unitTv.setPadding(ui.dp(8), 0, 0, ui.dp(12));
        fr.addView(unitTv);
        mid.addView(fr);
        bandTv = ui.label("");
        bandTv.setGravity(Gravity.CENTER);
        mid.addView(bandTv, ui.matchW());
        head.addView(mid, Ui.weight(1));

        head.addView(big("+", v -> fine(1), null), ui.margins(new LinearLayout.LayoutParams(ui.dp(76), ui.dp(84)), 0, 0, 10, 0));
        head.addView(big("▶▶", v -> ctl().radioSeek(true), v -> { ctl().radioSearch(true); return true; }),
                new LinearLayout.LayoutParams(ui.dp(110), ui.dp(84)));
        top.addView(head, ui.matchW());

        dial = new RadioDial(ui.ctx(), ui.p);
        dial.setListener(f -> tune(f));
        top.addView(dial, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(96)), 0, 8, 0, 0));
        root.addView(top, ui.matchW());

        LinearLayout favRow = ui.row();
        for (int i = 0; i < favs.length; i++) {
            final int slot = i;
            favs[i] = ui.button("", false, v -> { if (presets[slot] != null) tune(presets[slot]); else say("Segure para gravar a estação atual aqui."); });
            favs[i].setOnLongClickListener(v -> { save(slot); return true; });
            favs[i].setTextSize(20);
            favRow.addView(favs[i], ui.margins(new LinearLayout.LayoutParams(0, ui.dp(84), 1f), i == 0 ? 0 : 4, 0, i == favs.length - 1 ? 0 : 4, 0));
        }
        root.addView(favRow, ui.margins(ui.matchW(), 0, 10, 0, 0));

        LinearLayout foot = ui.row();
        foot.setGravity(Gravity.CENTER_VERTICAL);
        status = ui.label("");
        status.setTextSize(13);
        foot.addView(status, Ui.weight(1));
        sourceBtn = ui.button("Ligar rádio", true, v -> ctl().selectSource(NwdMediaGuard.SOURCE_RADIO));
        foot.addView(sourceBtn, ui.margins(new LinearLayout.LayoutParams(ui.dp(170), ui.dp(56)), 8, 0, 0, 0));
        foot.addView(ui.button("FM / AM", false, v -> ctl().radioChangeBand()), ui.margins(new LinearLayout.LayoutParams(ui.dp(130), ui.dp(56)), 8, 0, 0, 0));
        foot.addView(ui.button("Áudio", false, v -> host.show("eq")), ui.margins(new LinearLayout.LayoutParams(ui.dp(110), ui.dp(56)), 8, 0, 0, 0));
        root.addView(foot, ui.margins(ui.matchW(), 0, 10, 0, 0));
        return root;
    }

    private interface LongClick { boolean onLong(View v); }

    private TextView big(String label, View.OnClickListener click, LongClick lc) {
        TextView b = ui.button(label, false, click);
        b.setTextSize(28);
        if (lc != null) b.setOnLongClickListener(lc::onLong);
        return b;
    }

    private void say(String s) { if (status != null) status.setText(s); }

    private void fine(int dir) {
        Integer f = hub().radioFrequency();
        if (f == null || !RadioMath.isFm(hub().radioBand())) { say("Ajuste fino só no FM com a frequência conhecida."); return; }
        tune(RadioMath.step(f, dir));
    }

    private void tune(int f) {
        if (!hub().radioIsSource()) { say("Ligue o rádio primeiro."); return; }
        ctl().radioTune(f);
        freqTv.setText(RadioMath.fmText(f));   // eco imediato; a NWD confirma pelo broadcast de frequência
        say("Sintonizando " + RadioMath.fmText(f) + " MHz…");
    }

    private void save(int slot) {
        Integer f = hub().radioFrequency();
        if (f == null || !RadioMath.inFm(f)) { say("Sem frequência FM atual para gravar."); return; }
        presets = RadioMath.setPreset(presets, slot, f);
        host.prefs().putString(KEY_PRESETS, RadioMath.formatPresets(presets));
        say("Favorita " + (slot + 1) + " gravada: " + RadioMath.fmText(f) + " MHz.");
        refresh();
    }

    @Override public void onShow() {
        presets = RadioMath.parsePresets(host.prefs().getString(KEY_PRESETS, ""));
        hub().addListener(this);
        if (hub().radioIsSource() && hub().radioFrequency() == null) ctl().radioRequestFrequency();
        refresh();
    }

    @Override public void onHide() { hub().removeListener(this); }

    @Override public void onMedia(MediaHub.NowPlaying np) { refresh(); }

    private void refresh() {
        if (freqTv == null) return;
        boolean on = hub().radioIsSource();
        Integer f = hub().radioFrequency(), band = hub().radioBand();
        boolean fm = band == null || RadioMath.isFm(band);
        freqTv.setText(!on ? "—" : fm ? RadioMath.fmText(f) : (f == null ? "—" : String.valueOf(f)));
        unitTv.setText(fm ? "MHz" : "kHz");
        bandTv.setText(!on ? "Rádio desligado — toque em Ligar rádio" : band == null ? "FM" : fm ? "FM" + (band + 1) : "AM" + (band - 2));
        freqTv.setTextColor(on ? ui.p.text : ui.p.textDim);
        sourceBtn.setVisibility(on ? View.GONE : View.VISIBLE);
        dial.setState(on && fm ? f : null, presets);
        for (int i = 0; i < favs.length; i++) {
            boolean cur = on && presets[i] != null && presets[i].equals(f);
            favs[i].setText(presets[i] == null ? "+" : RadioMath.fmText(presets[i]));
            ui.setPrimary(favs[i], cur);
        }
    }
}
