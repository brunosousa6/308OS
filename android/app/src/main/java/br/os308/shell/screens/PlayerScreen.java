package br.os308.shell.screens;

import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.List;

import br.os308.shell.MainActivity;
import br.os308.shell.audio.AudioPriority;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.core.UiTokens;
import br.os308.shell.media.MediaHub;
import br.os308.shell.media.NwdMediaGuard;
import br.os308.shell.player.AudioFiles;
import br.os308.shell.player.LocalPlayer;
import br.os308.shell.player.PlayQueue;

/**
 * Player local/USB (onda 4a). Esquerda: faixa atual, barra de posição, anterior/tocar/próximo, aleatório/repetir, volume
 * da fonte e nível de ducking. Direita: lista (interno/USB) varrida em fundo. Só áudio dos formatos nativos do Android 7.1.
 * O volume aqui é do player próprio; o do rádio/Bluetooth é da central. Sem pendrive/arquivos a tela diz isso (nada simulado).
 */
public final class PlayerScreen extends Screen implements LocalPlayer.Listener {
    public static final int REQ_STORAGE = 30841;
    private static final String STORAGE = android.Manifest.permission.READ_EXTERNAL_STORAGE;
    private static final long TICK_MS = 1000;

    private final Handler h = new Handler(Looper.getMainLooper());
    private TextView title, sub, time, status, playBtn, shuffleBtn, repeatBtn, filterBtn, volTv, duckTv, permBtn;
    private SeekBar pos, vol, duck;
    private ListView list;
    private BaseAdapter adapter;
    private boolean shown, dragging;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!shown) return;
            updatePosition();
            h.postDelayed(this, TICK_MS);
        }
    };

    public PlayerScreen(MainActivity host, Ui ui) { super(host, ui); }

    @Override public String title() { return "Arquivos"; }

    private LocalPlayer lp() { return LocalPlayer.get(host); }

    @Override
    protected View build() {
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);

        LinearLayout left = ui.card();
        left.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        title = ui.text("Nenhuma faixa", 24, ui.p.text, true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        left.addView(title, ui.matchW());
        sub = ui.label("");
        sub.setSingleLine(true);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout info = ui.row();
        info.addView(sub, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        time = ui.label("0:00 / —");
        info.addView(time, ui.margins(ui.wrap(), 12, 0, 0, 0));
        left.addView(info, ui.margins(ui.matchW(), 0, 4, 0, 0));
        pos = new SeekBar(ui.ctx());
        tint(pos);
        pos.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) { if (user) time.setText(AudioFiles.clock(p) + " / " + AudioFiles.clock(lp().durationMs())); }
            @Override public void onStartTrackingTouch(SeekBar s) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar s) { dragging = false; lp().seekTo(s.getProgress()); }
        });
        left.addView(pos, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(UiTokens.TOUCH_PRIMARY)), 0, 4, 0, 0));

        LinearLayout tr = ui.row();
        tr.addView(big("⏮", v -> lp().previous()), ui.margins(Ui.weight(1), 0, 0, 4, 0));
        playBtn = big("▶", v -> play());
        ui.setPrimary(playBtn, true);
        tr.addView(playBtn, ui.margins(Ui.weight(1), 4, 0, 4, 0));
        tr.addView(big("⏭", v -> lp().next()), ui.margins(Ui.weight(1), 4, 0, 0, 0));
        left.addView(tr, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(64)), 0, 4, 0, 0));

        LinearLayout md = ui.row();
        shuffleBtn = ui.button("Aleatório: não", false, v -> lp().setShuffle(!lp().queue().shuffle()));
        repeatBtn = ui.button("Repetir: não", false, v -> lp().cycleRepeat());
        md.addView(shuffleBtn, ui.margins(Ui.weight(1), 0, 0, 4, 0));
        md.addView(repeatBtn, ui.margins(Ui.weight(1), 4, 0, 0, 0));
        left.addView(md, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(UiTokens.TOUCH_PRIMARY)), 0, 8, 0, 0));

        LinearLayout levels = ui.row();   // volume e aviso lado a lado, cada um com o próprio rótulo
        levels.setGravity(Gravity.BOTTOM);
        LinearLayout volCol = ui.col();
        volTv = ui.label("");
        volCol.addView(volTv, ui.matchW());
        vol = new SeekBar(ui.ctx());
        vol.setMax(100);
        tint(vol);
        vol.setOnSeekBarChangeListener(sink(p -> { lp().setVolume(p); volTv.setText("Volume do player: " + p + "%"); }));
        volCol.addView(vol, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(UiTokens.TOUCH_PRIMARY)));
        levels.addView(volCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout duckCol = ui.col();
        duckTv = ui.label("");
        duckCol.addView(duckTv, ui.matchW());
        duck = new SeekBar(ui.ctx());
        duck.setMax(100);
        tint(duck);
        duck.setOnSeekBarChangeListener(sink(p -> { lp().setDuckPercent(p); duckTv.setText("Ao tocar aviso/navegação: " + p + "% do volume"); }));
        duckCol.addView(duck, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(UiTokens.TOUCH_PRIMARY)));
        levels.addView(duckCol, ui.margins(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f), 8, 0, 0, 0));
        left.addView(levels, ui.margins(ui.matchW(), 0, 6, 0, 0));
        root.addView(left, ui.margins(Ui.weight(1), 0, 0, 6, 0));

        LinearLayout right = ui.card();
        right.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        LinearLayout hd = ui.row();
        hd.setGravity(Gravity.CENTER_VERTICAL);
        hd.addView(ui.text("Faixas", 17, ui.p.text, true), Ui.weight(1));
        filterBtn = ui.button("Todos", false, v -> lp().setFilter((lp().filter() + 1) % 3));
        hd.addView(filterBtn, new LinearLayout.LayoutParams(ui.dp(110), ui.dp(UiTokens.TOUCH_PRIMARY)));
        hd.addView(ui.button("Atualizar", false, v -> rescan()), ui.margins(new LinearLayout.LayoutParams(ui.dp(120), ui.dp(UiTokens.TOUCH_PRIMARY)), 6, 0, 0, 0));
        right.addView(hd, ui.matchW());
        status = ui.label("");   // fala da biblioteca: fica junto da lista, onde há espaço para duas linhas
        right.addView(status, ui.margins(ui.matchW(), 0, 6, 0, 0));
        permBtn = ui.button("Permitir acesso aos arquivos", true, v -> askPermission());
        right.addView(permBtn, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(UiTokens.TOUCH_PRIMARY)), 0, 6, 0, 0));
        list = new ListView(ui.ctx());
        list.setDivider(null);
        adapter = new TrackAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> { prepareAudioSource(); lp().playIndex(i); });
        right.addView(list, ui.margins(Ui.vweight(1), 0, 6, 0, 0));
        root.addView(right, ui.margins(Ui.weight(1.2f), 6, 0, 0, 0));
        return root;
    }

    private TextView big(String t, View.OnClickListener l) {
        TextView b = ui.button(t, false, l);
        b.setTextSize(26);
        return b;
    }

    private void tint(SeekBar s) {
        ColorStateList c = ColorStateList.valueOf(ui.p.accent);
        s.setProgressTintList(c);
        s.setThumbTintList(c);
        s.setProgressBackgroundTintList(ColorStateList.valueOf(ui.p.textDim));   // no modo dia o trilho padrão sumia
    }

    private interface IntSink { void on(int p); }

    private static SeekBar.OnSeekBarChangeListener sink(final IntSink s) {
        return new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int p, boolean user) { if (user) s.on(p); }
            @Override public void onStartTrackingTouch(SeekBar b) { }
            @Override public void onStopTrackingTouch(SeekBar b) { }
        };
    }

    private boolean granted() { return host.checkSelfPermission(STORAGE) == PackageManager.PERMISSION_GRANTED; }

    private void askPermission() { host.requestPermissions(new String[] {STORAGE}, REQ_STORAGE); }

    /** Chamado pelo MainActivity com o resultado da permissão. */
    public void onPermissionsResult() { rescan(); refresh(); }

    private void rescan() { if (granted()) lp().scan(); refresh(); }

    /** Para o áudio sair pelo Android a fonte da central precisa ser 0; o rádio é trocado pelo comando já validado (ADR-009). */
    private void prepareAudioSource() {
        MediaHub hub = MediaHub.get(host);
        if (hub.radioIsSource()) hub.control().selectSource(NwdMediaGuard.SOURCE_ANDROID);
    }

    private void play() {
        LocalPlayer p = lp();
        if (!p.isPlaying()) prepareAudioSource();
        p.toggle();
    }

    @Override public void onShow() {
        shown = true;
        lp().init(MediaHub.get(host).control(), host.prefs());
        lp().addListener(this);
        vol.setProgress(lp().volume());
        duck.setProgress(lp().duckPercent());
        volTv.setText("Volume do player: " + lp().volume() + "%");
        duckTv.setText("Ao tocar aviso/navegação: " + lp().duckPercent() + "% do volume");
        if (granted() && lp().libraryCount() == 0 && !lp().isScanning()) lp().scan();
        refresh();
        h.removeCallbacks(tick);
        h.post(tick);
    }

    @Override public void onHide() {
        shown = false;
        h.removeCallbacks(tick);
        lp().removeListener(this);
    }

    @Override public void onPlayerChanged() { if (shown) refresh(); }

    private void updatePosition() {
        LocalPlayer p = lp();
        int d = p.durationMs(), c = p.positionMs();
        if (dragging) return;
        pos.setMax(Math.max(d, 1));
        pos.setProgress(Math.max(0, Math.min(c, Math.max(d, 1))));
        time.setText(AudioFiles.clock(c) + " / " + AudioFiles.clock(d));
    }

    private void refresh() {
        if (title == null) return;
        LocalPlayer p = lp();
        boolean ok = granted();
        permBtn.setVisibility(ok ? View.GONE : View.VISIBLE);
        LocalPlayer.Track t = p.current();
        title.setText(t == null ? "Nenhuma faixa" : t.title);
        sub.setText(t == null ? "Escolha uma faixa da lista" : t.folder + (t.usb ? " · USB" : " · interno"));
        playBtn.setText(p.isPlaying() ? "⏸" : "▶");
        PlayQueue q = p.queue();
        shuffleBtn.setText("Aleatório: " + (q.shuffle() ? "sim" : "não"));
        ui.setPrimary(shuffleBtn, q.shuffle());
        repeatBtn.setText("Repetir: " + (q.repeat() == PlayQueue.Repeat.OFF ? "não" : q.repeat() == PlayQueue.Repeat.ALL ? "tudo" : "uma"));
        ui.setPrimary(repeatBtn, q.repeat() != PlayQueue.Repeat.OFF);
        filterBtn.setText(p.filter() == 0 ? "Todos" : p.filter() == 1 ? "Interno" : "USB");
        String s;
        if (!ok) s = "Sem permissão de leitura de arquivos.";
        else if (p.isScanning()) s = "Procurando músicas…";
        else if (p.error() != null) s = p.error();
        else if (p.tracks().isEmpty()) s = p.libraryCount() == 0 ? "Nenhum áudio encontrado (interno ou pendrive). Conecte o pendrive e toque em Atualizar." : "Nenhuma faixa neste filtro.";
        else if (p.action() == AudioPriority.Action.PAUSE && p.queue().current() != null) s = "Pausado por telefone/outro áudio; retoma sozinho.";
        else if (p.action() == AudioPriority.Action.DUCK) s = "Volume reduzido por aviso/navegação.";
        else s = p.tracks().size() + " faixas.";
        status.setText(s);
        adapter.notifyDataSetChanged();
        updatePosition();
    }

    private final class TrackAdapter extends BaseAdapter {
        @Override public int getCount() { return lp().tracks().size(); }
        @Override public Object getItem(int i) { return lp().tracks().get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int i, View convert, ViewGroup parent) {
            TextView v = convert instanceof TextView ? (TextView) convert : null;
            if (v == null) {
                v = ui.text("", 17, ui.p.text, false);
                v.setSingleLine(true);
                v.setEllipsize(android.text.TextUtils.TruncateAt.END);
                v.setGravity(Gravity.CENTER_VERTICAL);
                v.setPadding(ui.dp(12), 0, ui.dp(12), 0);
                v.setLayoutParams(new ListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(UiTokens.TOUCH_PRIMARY)));
            }
            List<LocalPlayer.Track> ts = lp().tracks();
            LocalPlayer.Track t = ts.get(i);
            boolean cur = t.path.equals(lp().queue().current());
            v.setText((cur ? "▶ " : "") + t.title);
            v.setTextColor(cur ? ui.p.accent : ui.p.text);
            return v;
        }
    }
}
