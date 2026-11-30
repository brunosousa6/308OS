package br.os308.nwdsim.can;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import br.os308.nwdsim.SimBus;
import br.os308.nwdsim.SimGuard;
import br.os308.nwdsim.SimLog;
import br.os308.nwdsim.sim.BtModel;
import br.os308.nwdsim.sim.SimMaps;
import br.os308.nwdsim.sim.SimState;

/**
 * Painel de controle do simulador NWD (1024x600, paisagem). Tudo SINTÉTICO; só roda em emulador (trava no onCreate).
 * Abas: Corpo, Motor/CarInfo, Mídia, Sistema/falhas, Replay. À direita: log dos comandos que o Shell enviou.
 * Os controles são gerados a partir do catálogo {@link SimState#DEFS}.
 */
public class PanelActivity extends Activity {
    private static final int BG = Color.rgb(16, 20, 26), PANEL = Color.rgb(28, 34, 44), ACC = Color.rgb(0, 150, 200),
            ON = Color.rgb(0, 130, 90), TXT = Color.rgb(230, 235, 240), DIM = Color.rgb(150, 160, 170);
    private static final String[] TABS = {"Corpo", "Motor/CarInfo", "Mídia", "Sistema/falhas", "Replay"};

    private interface Refresh { void run(SimState s); }

    private CanHub hub;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<Refresh> refreshers = new ArrayList<>();
    private LinearLayout content;
    private TextView status, logView, replayInfo;
    private ScrollView logScroll;
    private float dp;
    private final SimpleDateFormat fmt = new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT);
    private final Runnable stateCb = new Runnable() {
        @Override public void run() { refreshAll(); }
    };
    private final SimLog.Listener logCb = new SimLog.Listener() {
        @Override public void onLine() { ui.removeCallbacks(logRefresh); ui.postDelayed(logRefresh, 150); }
    };
    private final Runnable logRefresh = new Runnable() {
        @Override public void run() { renderLog(); }
    };
    private final Runnable tickUi = new Runnable() {
        @Override public void run() {
            refreshAll();
            ui.postDelayed(this, 1000);
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (SimGuard.blocked(this)) {          // trava: nada é iniciado nem registrado fora do emulador
            Toast.makeText(this, "NWD Sim bloqueado: este não é um emulador.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        dp = getResources().getDisplayMetrics().density;
        hub = CanHub.get(this);
        startAll();
        setContentView(build());
        select(0);
    }

    @Override protected void onResume() {
        super.onResume();
        if (hub == null) return;
        hub.addStateListener(stateCb);
        SimLog.addListener(logCb);
        refreshAll();
        renderLog();
        ui.postDelayed(tickUi, 1000);
    }

    @Override protected void onPause() {
        if (hub != null) {
            hub.removeStateListener(stateCb);
            SimLog.removeListener(logCb);
        }
        ui.removeCallbacks(tickUi);
        super.onPause();
    }

    private int px(int d) { return (int) (d * dp + 0.5f); }

    /** Inicia os 4 serviços (o Shell liga com flags 0 e só encontra serviço já em execução). */
    private void startAll() {
        startService(new Intent(this, com.nwd.can.service.CanService.class));
        for (String[] s : SimBus.MEDIA_SERVICES) {
            boolean ok = SimBus.start(this, s[0], s[1], new Intent().setAction(SimBus.ACTION_CONTROL));
            if (!ok) SimLog.add(SimLog.WARN, "painel", "serviço " + s[0] + " não iniciou (APK instalado?)");
        }
    }

    // ---- construção da UI

    private View build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        LinearLayout top = row();
        top.setBackgroundColor(Color.rgb(60, 20, 20));
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(px(8), px(2), px(8), px(2));
        TextView t = text("NWD SIM  |  SINTÉTICO  |  só emulador", 16, Color.WHITE);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(t);
        status = text("", 13, Color.rgb(255, 220, 160));
        status.setPadding(px(16), 0, 0, 0);
        top.addView(status, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        top.addView(button("Iniciar serviços", new View.OnClickListener() {
            @Override public void onClick(View v) { startAll(); }
        }));
        root.addView(top, new LinearLayout.LayoutParams(-1, px(48)));

        LinearLayout body = row();
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        LinearLayout tabs = row();
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            Button tb = button(TABS[i], new View.OnClickListener() {
                @Override public void onClick(View v) { select(idx); }
            });
            tabs.addView(tb, new LinearLayout.LayoutParams(0, px(44), 1));
        }
        left.addView(tabs, new LinearLayout.LayoutParams(-1, px(44)));
        ScrollView sv = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(px(8), px(4), px(8), px(4));
        sv.addView(content);
        left.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        body.addView(left, new LinearLayout.LayoutParams(0, -1, 1));

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setBackgroundColor(Color.BLACK);
        TextView lt = text("Comandos do Shell / eventos", 13, DIM);
        lt.setPadding(px(6), px(2), 0, px(2));
        right.addView(lt);
        logScroll = new ScrollView(this);
        logView = text("", 11, TXT);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setPadding(px(6), 0, px(6), 0);
        logScroll.addView(logView);
        right.addView(logScroll, new LinearLayout.LayoutParams(-1, 0, 1));
        body.addView(right, new LinearLayout.LayoutParams(px(380), -1));
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        return root;
    }

    private void select(int tab) {
        content.removeAllViews();
        refreshers.clear();
        switch (tab) {
            case 0: addGroup(SimState.G_BODY, 2); break;
            case 1: addGroup(SimState.G_ENGINE, 1); break;
            case 2: addGroup(SimState.G_MEDIA, 1); addMediaExtras(); break;
            case 3: addGroup(SimState.G_SYSTEM, 1); addSystemTab(); break;
            default: addReplayTab();
        }
        refreshAll();
    }

    private void addGroup(int group, int cols) {
        LinearLayout line = null;
        int n = 0;
        for (final SimState.Def d : SimState.DEFS) {
            if (d.group != group) continue;
            if (d.kind == SimState.Kind.BOOL) {
                if (line == null || n % cols == 0) {
                    line = row();
                    content.addView(line, new LinearLayout.LayoutParams(-1, px(52)));
                }
                n++;
                line.addView(boolControl(d), new LinearLayout.LayoutParams(0, -1, 1));
            } else {
                line = null;
                n = 0;
                content.addView(d.kind == SimState.Kind.ENUM ? enumControl(d) : numControl(d), new LinearLayout.LayoutParams(-1, px(52)));
            }
        }
    }

    private View boolControl(final SimState.Def d) {
        final CheckBox c = new CheckBox(this);
        c.setText(d.label);
        c.setTextColor(TXT);
        c.setTextSize(16);
        c.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { hub.set(d.id, c.isChecked() ? 1 : 0); }
        });
        refreshers.add(new Refresh() {
            @Override public void run(SimState s) { c.setChecked(s.bool(d.id)); }
        });
        return c;
    }

    private View numControl(final SimState.Def d) {
        LinearLayout r = row();
        r.setGravity(Gravity.CENTER_VERTICAL);
        TextView l = text(d.label, 15, TXT);
        r.addView(l, new LinearLayout.LayoutParams(0, -2, 1));
        final TextView val = text("", 18, Color.rgb(255, 220, 120));
        val.setGravity(Gravity.CENTER);
        val.setTypeface(Typeface.DEFAULT_BOLD);
        r.addView(stepButton("<<", d, -d.bigStep), new LinearLayout.LayoutParams(px(56), px(46)));
        r.addView(stepButton("<", d, -d.step), new LinearLayout.LayoutParams(px(56), px(46)));
        r.addView(val, new LinearLayout.LayoutParams(px(120), -2));
        r.addView(stepButton(">", d, d.step), new LinearLayout.LayoutParams(px(56), px(46)));
        r.addView(stepButton(">>", d, d.bigStep), new LinearLayout.LayoutParams(px(56), px(46)));
        refreshers.add(new Refresh() {
            @Override public void run(SimState s) { val.setText(String.format(Locale.ROOT, "%." + d.decimals + "f %s", s.get(d.id), d.unit)); }
        });
        return r;
    }

    private Button stepButton(String label, final SimState.Def d, final double delta) {
        Button bt = button(label, new View.OnClickListener() {
            @Override public void onClick(View v) { hub.set(d.id, hub.snapshot().get(d.id) + delta); }
        });
        bt.setPadding(0, 0, 0, 0);
        return bt;
    }

    private View enumControl(final SimState.Def d) {
        LinearLayout r = row();
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(text(d.label, 15, TXT), new LinearLayout.LayoutParams(0, -2, 1));
        final List<Button> bs = new ArrayList<>();
        for (final int o : d.options) {
            Button bt = button(String.valueOf(o), new View.OnClickListener() {
                @Override public void onClick(View v) { hub.set(d.id, o); }
            });
            bs.add(bt);
            r.addView(bt, new LinearLayout.LayoutParams(px(60), px(46)));
        }
        refreshers.add(new Refresh() {
            @Override public void run(SimState s) {
                for (int i = 0; i < bs.size(); i++) bs.get(i).setBackgroundColor(d.options[i] == s.intVal(d.id) ? ON : PANEL);
            }
        });
        return r;
    }

    private void addMediaExtras() {
        content.addView(text("Faixa fictícia (ID3 enviado pelo simulador BT, só com A2DP >= 2)", 14, DIM));
        LinearLayout tracks = row();
        for (int i = 0; i < BtModel.TRACKS.length; i++) {
            final int idx = i;
            tracks.addView(button("Faixa " + (i + 1), new View.OnClickListener() {
                @Override public void onClick(View v) {
                    SimBus.toMedia(PanelActivity.this, SimBus.PKG_BT, SimBus.CLS_BT, new Intent().putExtra(SimBus.X_CMD, "track").putExtra(SimBus.X_NUM, idx));
                }
            }), new LinearLayout.LayoutParams(0, px(46), 1));
        }
        content.addView(tracks);
        final EditText title = edit("Título fictício"), artist = edit("Artista fictício");
        content.addView(title);
        content.addView(artist);
        LinearLayout r = row();
        r.addView(button("Enviar ID3 com este texto", new View.OnClickListener() {
            @Override public void onClick(View v) {
                SimBus.toMedia(PanelActivity.this, SimBus.PKG_BT, SimBus.CLS_BT, new Intent().putExtra(SimBus.X_CMD, "title")
                        .putExtra(SimBus.X_TITLE, title.getText().toString()).putExtra(SimBus.X_ARTIST, artist.getText().toString()));
            }
        }), new LinearLayout.LayoutParams(0, px(46), 1));
        r.addView(button("Reenviar ID3", new View.OnClickListener() {
            @Override public void onClick(View v) {
                SimBus.toMedia(PanelActivity.this, SimBus.PKG_BT, SimBus.CLS_BT, new Intent().putExtra(SimBus.X_CMD, "resend"));
            }
        }), new LinearLayout.LayoutParams(0, px(46), 1));
        r.addView(button("Reemitir frequência", new View.OnClickListener() {
            @Override public void onClick(View v) {
                SimState s = hub.snapshot();
                SimBus.toMedia(PanelActivity.this, SimBus.PKG_RADIO, SimBus.CLS_RADIO, new Intent().putExtra(SimBus.X_CMD, "emit")
                        .putExtra(SimBus.X_KEY, s.intVal("radio_band")).putExtra(SimBus.X_NUM, s.intVal("radio_freq")));
            }
        }), new LinearLayout.LayoutParams(0, px(46), 1));
        content.addView(r);
        content.addView(text("Dica: a banda FM exige 8750..10800 (unid. 10 kHz); AM exige 520..1710 (kHz).", 12, DIM));
    }

    private void addSystemTab() {
        content.addView(checkbox("Enviar CarInfo (desligar para ver dados DESATUALIZADOS no Shell)", new boolean[] {hub.carInfoOn()},
                new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton b, boolean on) { hub.setCarInfoOn(on); }
                }));
        content.addView(checkbox("Enviar quadro de portas ao inscrever (conveniência; NÃO VERIFICADO na NWD)", new boolean[] {hub.doorsOnRegister()},
                new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton b, boolean on) { hub.setDoorsOnRegister(on); }
                }));
        LinearLayout r = row();
        r.addView(button("Reenviar quadro de portas", new View.OnClickListener() {
            @Override public void onClick(View v) { hub.resendDoors(); }
        }), new LinearLayout.LayoutParams(0, px(46), 1));
        r.addView(button("Portas INVÁLIDO (falha)", new View.OnClickListener() {
            @Override public void onClick(View v) { hub.sendBadDoorFrame(); }
        }), new LinearLayout.LayoutParams(0, px(46), 1));
        r.addView(button("CarInfo TRUNCADO (falha)", new View.OnClickListener() {
            @Override public void onClick(View v) { hub.sendBadCarInfo(); }
        }), new LinearLayout.LayoutParams(0, px(46), 1));
        content.addView(r);
        content.addView(button("Limpar log", new View.OnClickListener() {
            @Override public void onClick(View v) { SimLog.clear(); }
        }), new LinearLayout.LayoutParams(px(200), px(46)));
        content.addView(text("Chaves de Settings.System escritas pelo simulador (para limpar no AVD: settings delete system <chave>):", 12, DIM));
        StringBuilder k = new StringBuilder();
        for (String s : SimMaps.allKeys()) k.append(s).append("  ");
        content.addView(text(k.toString(), 11, DIM));
    }

    private void addReplayTab() {
        content.addView(text("Replay SINTÉTICO (assets/replay/*.json): aplica o roteiro ao estado a cada 500 ms.", 14, DIM));
        for (final String n : hub.replayNames()) {
            content.addView(button("Iniciar: " + n, new View.OnClickListener() {
                @Override public void onClick(View v) { hub.startReplay(n, false); }
            }), new LinearLayout.LayoutParams(-1, px(50)));
            content.addView(button("Iniciar em laço: " + n, new View.OnClickListener() {
                @Override public void onClick(View v) { hub.startReplay(n, true); }
            }), new LinearLayout.LayoutParams(-1, px(50)));
        }
        content.addView(button("Parar replay", new View.OnClickListener() {
            @Override public void onClick(View v) { hub.stopReplay(); }
        }), new LinearLayout.LayoutParams(-1, px(50)));
        replayInfo = text("", 16, Color.rgb(255, 220, 120));
        content.addView(replayInfo);
        refreshers.add(new Refresh() {
            @Override public void run(SimState s) { replayInfo.setText("Replay: " + hub.replayStatus()); }
        });
    }

    // ---- helpers de view

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        return r;
    }

    private TextView text(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    private Button button(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(TXT);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setBackgroundColor(PANEL);
        b.setOnClickListener(l);
        return b;
    }

    private EditText edit(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(DIM);
        e.setTextColor(TXT);
        e.setSingleLine(true);
        return e;
    }

    private CheckBox checkbox(String label, boolean[] init, CompoundButton.OnCheckedChangeListener l) {
        CheckBox c = new CheckBox(this);
        c.setText(label);
        c.setTextColor(TXT);
        c.setChecked(init[0]);
        c.setOnCheckedChangeListener(l);
        return c;
    }

    private void refreshAll() {
        if (hub == null) return;
        SimState s = hub.snapshot();
        for (Refresh r : refreshers) r.run(s);
        if (status != null) status.setText(hub.status() + "   viol=" + SimLog.violations());
    }

    private void renderLog() {
        if (logView == null) return;
        List<SimLog.Line> lines = SimLog.last(90);
        SpannableStringBuilder sb = new SpannableStringBuilder();
        for (SimLog.Line l : lines) {
            int st = sb.length();
            sb.append(fmt.format(new Date(l.t))).append(' ').append(l.src).append(": ").append(l.text).append('\n');
            int c = l.level == SimLog.VIOL ? Color.rgb(255, 90, 90) : l.level == SimLog.WARN ? Color.rgb(255, 170, 60)
                    : l.level == SimLog.CMD ? Color.rgb(90, 220, 255) : Color.rgb(170, 175, 180);
            sb.setSpan(new ForegroundColorSpan(c), st, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        logView.setText(sb);
        logScroll.post(new Runnable() {
            @Override public void run() { logScroll.fullScroll(View.FOCUS_DOWN); }
        });
    }
}
