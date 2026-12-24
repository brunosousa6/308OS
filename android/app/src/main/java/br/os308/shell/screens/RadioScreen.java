package br.os308.shell.screens;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.core.RadioServiceStarter;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.core.UiTokens;
import br.os308.shell.media.MediaHub;
import br.os308.shell.media.NwdMediaControl;
import br.os308.shell.media.NwdMediaGuard;
import br.os308.shell.media.RadioFavorites;
import br.os308.shell.media.RadioMath;
import br.os308.shell.widget.AskPanel;
import br.os308.shell.widget.RadioDial;

/**
 * Rádio próprio do 308 OS (ADR-013): substitui a tela do app de rádio da NWD. O sintonizador continua sendo o da
 * central (comandos do ADR-008 pelo guarda; troca de fonte do ADR-009). Frequência grande, dial FM com toque para
 * sintonizar, busca/ajuste fino e favoritas por perfil (tocar = sintoniza; segurar = renomear/remover/ordenar; ★ = salva a atual).
 * Frequência desconhecida aparece "—" (nunca inventada).
 */
public final class RadioScreen extends Screen implements MediaHub.Listener {
    private TextView freqTv, unitTv, bandTv, status, sourceBtn, starBtn;
    private RadioDial dial;
    private LinearLayout favRow, manage, foot;
    private String serviceError;   // falha ao iniciar o serviço da NWD: mantém "Ligar rádio" ao lado da mensagem
    private Integer errorFreq;     // frequência em memória no instante da falha (o hub guarda a última conhecida)
    private TextView manageLabel;
    private RadioFavorites favs = new RadioFavorites();
    private String favSig = "";
    private int selected = -1;   // favorita em edição (toque longo)
    private AskPanel askPanel;

    public RadioScreen(MainActivity h, Ui ui) { super(h, ui); }

    /** Painel de confirmação próprio (C35): criado na primeira pergunta; recriado junto com a tela (tema). */
    private AskPanel askPanel() {
        if (askPanel == null) askPanel = new AskPanel(host, ui);
        return askPanel;
    }

    @Override public String title() { return "Rádio"; }

    private MediaHub hub() { return MediaHub.get(host); }

    private NwdMediaControl ctl() { return hub().control(); }

    @Override
    protected View build() {
        LinearLayout root = ui.col();

        LinearLayout top = ui.card();   // ocupa a altura que sobra (o dial cresce junto)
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
        freqTv = ui.text("—", 68, ui.p.text, true);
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
        top.addView(dial, ui.margins(Ui.vweight(1), 0, 8, 0, 0));
        root.addView(top, Ui.vweight(1));

        android.widget.HorizontalScrollView favScroll = new android.widget.HorizontalScrollView(ui.ctx());
        favScroll.setHorizontalScrollBarEnabled(false);
        favRow = ui.row();
        favScroll.addView(favRow);
        root.addView(favScroll, ui.margins(ui.matchW(), 0, 8, 0, 0));

        manage = ui.row();
        manage.setGravity(Gravity.CENTER_VERTICAL);
        manageLabel = ui.text("", 17, ui.p.accent, true);
        manage.addView(manageLabel, Ui.weight(1));
        manage.addView(ui.button("Renomear", false, v -> rename()), ui.margins(new LinearLayout.LayoutParams(ui.dp(120), ui.dp(UiTokens.TOUCH_PRIMARY)), 6, 0, 0, 0));
        manage.addView(ui.button("Remover", false, v -> removeSel()), ui.margins(new LinearLayout.LayoutParams(ui.dp(110), ui.dp(UiTokens.TOUCH_PRIMARY)), 6, 0, 0, 0));
        manage.addView(Ui.labelIcon(ui.button("◀", false, v -> moveSel(-1)), "Mover para a esquerda"), ui.margins(new LinearLayout.LayoutParams(ui.dp(60), ui.dp(UiTokens.TOUCH_PRIMARY)), 6, 0, 0, 0));
        manage.addView(Ui.labelIcon(ui.button("▶", false, v -> moveSel(1)), "Mover para a direita"), ui.margins(new LinearLayout.LayoutParams(ui.dp(60), ui.dp(UiTokens.TOUCH_PRIMARY)), 6, 0, 0, 0));
        manage.addView(ui.button("OK", true, v -> { selected = -1; refresh(); }), ui.margins(new LinearLayout.LayoutParams(ui.dp(70), ui.dp(UiTokens.TOUCH_PRIMARY)), 6, 0, 0, 0));
        manage.setVisibility(View.GONE);
        root.addView(manage, ui.margins(ui.matchW(), 0, 8, 0, 0));

        foot = ui.row();   // divide o lugar com a edição de favorita (as duas faixas juntas não cabem)
        foot.setGravity(Gravity.CENTER_VERTICAL);
        status = ui.label("");
        ui.scaleText(status, 16);
        status.setMaxLines(3);
        foot.addView(status, Ui.weight(1));
        sourceBtn = ui.button("Ligar rádio", true, v -> ctl().selectSource(NwdMediaGuard.SOURCE_RADIO));
        foot.addView(sourceBtn, ui.margins(new LinearLayout.LayoutParams(ui.dp(170), ui.dp(56)), 8, 0, 0, 0));
        starBtn = ui.button("★ Salvar", false, v -> toggleCurrent());
        foot.addView(starBtn, ui.margins(new LinearLayout.LayoutParams(ui.dp(130), ui.dp(56)), 8, 0, 0, 0));
        foot.addView(ui.button("FM / AM", false, v -> ctl().radioChangeBand()), ui.margins(new LinearLayout.LayoutParams(ui.dp(130), ui.dp(56)), 8, 0, 0, 0));
        foot.addView(ui.button("Áudio", false, v -> host.show("eq")), ui.margins(new LinearLayout.LayoutParams(ui.dp(110), ui.dp(56)), 8, 0, 0, 0));
        root.addView(foot, ui.margins(ui.matchW(), 0, 8, 0, 0));
        return root;
    }

    private interface LongClick { boolean onLong(View v); }

    private TextView big(String label, View.OnClickListener click, LongClick lc) {
        TextView b = ui.button(label, false, click);
        b.setTextSize(28);
        if (lc != null) b.setOnLongClickListener(lc::onLong);
        return b;
    }

    private void say(String s) {
        if (status == null) return;
        status.setText(s);
        status.setTextColor(s.equals(serviceError) ? ui.p.warn : ui.p.textDim);
    }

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

    private void persist() { favs.save(host.prefs()); }

    /** ★: salva a frequência atual; se já é favorita, remove. */
    private void toggleCurrent() {
        Integer f = hub().radioFrequency();
        if (f == null || !RadioMath.inFm(f)) { say("Sem frequência FM atual para favoritar."); return; }
        if (!favs.contains(f) && favs.size() >= RadioFavorites.MAX) { say("Limite de " + RadioFavorites.MAX + " favoritas."); return; }
        boolean now = favs.toggle(f);
        persist();
        selected = -1;
        say(now ? RadioMath.fmText(f) + " MHz salva nas favoritas." : RadioMath.fmText(f) + " MHz removida das favoritas.");
        refresh();
    }

    private void rename() {
        if (selected < 0 || selected >= favs.size()) return;
        final int idx = selected;
        final android.widget.EditText et = new android.widget.EditText(host);
        et.setSingleLine(true);
        et.setText(favs.get(idx).name);
        et.setSelection(et.getText().length());
        et.setTextColor(ui.p.text);        // campo no tema do painel (o padrão do Android destoava à noite)
        et.setHintTextColor(ui.p.textDim);
        et.setFilters(new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(RadioFavorites.NAME_MAX)});
        askPanel().ask("Nome da estação " + RadioMath.fmText(favs.get(idx).freq), "Digite o novo nome da favorita.",
                "Salvar", "Cancelar", et, false, () -> {
                    favs.rename(idx, et.getText().toString());
                    persist();
                    refresh();
                });
    }

    private void removeSel() {
        if (favs.remove(selected)) { persist(); say("Favorita removida."); }
        selected = -1;
        refresh();
    }

    private void moveSel(int dir) {
        selected = favs.move(selected, dir);
        persist();
        refresh();
    }

    @Override public void onShow() {
        favs = RadioFavorites.load(host.prefs());
        selected = -1;
        favSig = "";
        serviceError = null;
        errorFreq = null;
        say("");
        hub().addListener(this);
        ensureRadioService();
        if (hub().radioIsSource() && hub().radioFrequency() == null) ctl().radioRequestFrequency();
        refresh();
    }

    /**
     * Ação explícita do usuário (abrir a tela): se o serviço da NWD não roda (a troca de fonte não o inicia), inicia-o UMA vez por
     * abertura (campo 12-06: com o 308 OS como HOME ninguém o iniciava). Depois o bind normal do controle o encontra.
     */
    private void ensureRadioService() {
        final android.content.Context app = host.getApplicationContext();
        new Thread(() -> {
            RadioServiceStarter.Decision d = RadioServiceStarter.decide(true, RadioServiceStarter.isRunning(app), false);
            if (d != RadioServiceStarter.Decision.START) return;
            host.runOnUiThread(() -> say("Iniciando o serviço do rádio da NWD…"));
            String err = RadioServiceStarter.start(app);
            if (err == null) {
                try { Thread.sleep(1500); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                if (!RadioServiceStarter.isRunning(app)) err = "o serviço do rádio da NWD não iniciou";
            }
            final String msg = err == null ? "Serviço do rádio da NWD iniciado." : err + ". Toque em Ligar rádio ou use o rádio da NWD.";
            final boolean failed = err != null;
            host.runOnUiThread(() -> {
                serviceError = failed ? msg : null;
                errorFreq = failed ? hub().radioFrequency() : null;
                say(msg);
                refresh();
            });
        }, "radio-start").start();
    }

    @Override public void onHide() { hub().removeListener(this); if (askPanel != null) askPanel.dismiss(); }   // C35: painel não sobrevive à tela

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
        if (serviceError != null && on && f != null && !f.equals(errorFreq)) { serviceError = null; say(""); }   // frequência nova: o serviço respondeu
        sourceBtn.setVisibility(on && serviceError == null ? View.GONE : View.VISIBLE);
        dial.setState(on && fm ? f : null, favs.freqs());
        starBtn.setText(f != null && favs.contains(f) ? "★ Salva" : "★ Salvar");
        ui.setPrimary(starBtn, f != null && favs.contains(f));
        boolean editing = selected >= 0 && selected < favs.size();
        manage.setVisibility(editing ? View.VISIBLE : View.GONE);
        foot.setVisibility(editing ? View.GONE : View.VISIBLE);
        if (selected >= 0 && selected < favs.size()) manageLabel.setText("Editando " + RadioMath.fmText(favs.get(selected).freq) + " MHz");
        String sig = favs.format() + "#" + selected + "#" + (on && f != null && favs.contains(f) ? f : -1);
        if (sig.equals(favSig)) return;   // só remonta os botões quando algo mudou (não engolir toques longos)
        favSig = sig;
        favRow.removeAllViews();
        if (favs.size() == 0) {
            TextView t = ui.text("Sem favoritas: sintonize e toque em ★ Salvar.", 16, ui.p.textDim, false);
            favRow.addView(t, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, ui.dp(72)), 4, 0, 0, 0));
            t.setGravity(Gravity.CENTER_VERTICAL);
        }
        for (int i = 0; i < favs.size(); i++) {
            final int idx = i;
            RadioFavorites.Fav fv = favs.get(i);
            boolean cur = on && f != null && fv.freq == f;
            TextView b = ui.button(fv.name.isEmpty() ? RadioMath.fmText(fv.freq) : fv.name + "\n" + RadioMath.fmText(fv.freq), cur || i == selected,
                    v -> { if (selected >= 0) { selected = idx; refresh(); } else tune(fv.freq); });
            b.setOnLongClickListener(v -> { selected = idx; refresh(); return true; });
            b.setTextSize(18);
            b.setMinWidth(ui.dp(120));
            favRow.addView(b, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, ui.dp(72)), i == 0 ? 0 : 4, 0, 4, 0));
        }
    }
}
