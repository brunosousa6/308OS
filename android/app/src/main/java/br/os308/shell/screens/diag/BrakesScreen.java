package br.os308.shell.screens.diag;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.core.UiTokens;
import br.os308.shell.kit.BrakeStatus;
import br.os308.shell.kit.KitHub;
import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.ScrollHint;

/** K12: Freios. Só leitura do que o kit já ouviu; não cria o hub nem abre rede. */
public final class BrakesScreen extends Screen {
    private static BrakeStatus.History history;
    private static boolean installed;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            handler.postDelayed(this, 1000);
        }
    };
    /** Rodas na posição real, na ordem DE, DD, TE, TD; o kit só ouve os sensores de trás. */
    private static final String[] WHEELS = {"Dianteira esquerda", "Dianteira direita", "Traseira esquerda", "Traseira direita"};
    private final TextView[] wheelValue = new TextView[2], wheelState = new TextView[2];
    private final TextView[] rows = new TextView[BrakeStatus.Item.values().length];
    private TextView message, simChip, historyText;

    public BrakesScreen(MainActivity h, Ui ui) {
        super(h, ui);
        if (KitHub.peek() != null) install(h.getApplicationContext());   // kit desligado: nenhum ouvinte
    }

    /** Um alimentador por processo (como em Saúde elétrica): conta também com outra tela ou app na frente. */
    private static synchronized void install(Context app) {
        if (installed) return;
        installed = true;
        VehicleApi.get().addListener(snapshot -> feed(app));
    }

    /** Uma instância por processo, para a tela e o alimentador não se sobrescreverem. */
    private static synchronized BrakeStatus.History history(Context context) {
        if (history == null) {
            SharedPreferences prefs = context.getApplicationContext()
                    .getSharedPreferences("brake_history", Context.MODE_PRIVATE);
            history = new BrakeStatus.History(new BrakeStatus.History.Persistence() {
                @Override public String load() { return prefs.getString("state", null); }
                @Override public void save(String text) { prefs.edit().putString("state", text).apply(); }
            });
        }
        return history;
    }

    /** Barato; sem hub não grava nada. */
    private static BrakeStatus feed(Context context) {
        KitHub hub = KitHub.peek();
        long mono = MonoClock.ELAPSED.nowMs();
        BrakeStatus status = BrakeStatus.read(hub == null ? null : hub.store(), mono);
        history(context).observe(status, System.currentTimeMillis(), mono);
        return status;
    }

    @Override public String title() { return "Freios"; }

    @Override
    protected View build() {
        LinearLayout root = ui.col();
        LinearLayout chips = ui.row();
        chips.addView(ui.pill("SOMENTE LEITURA · diagnóstico", ui.p.textDim), ui.wrap());
        chips.addView(ui.pill("A CONFIRMAR NO CARRO", ui.p.textDim), ui.margins(ui.wrap(), 8, 0, 0, 0));
        simChip = ui.simPill();
        ui.scaleText(simChip, UiTokens.FONT_NOTE);
        simChip.setVisibility(View.GONE);
        chips.addView(simChip, ui.margins(ui.wrap(), 8, 0, 0, 0));
        root.addView(chips, ui.matchW());
        root.addView(ui.label("O que o kit ouve dos freios. Ele só vê os sensores de trás."), ui.margins(ui.matchW(), 0, 6, 0, 0));

        LinearLayout split = ui.row();
        split.setGravity(Gravity.NO_GRAVITY);
        LinearLayout grid = ui.col();
        LinearLayout line = null;
        for (int i = 0; i < WHEELS.length; i++) {
            if (i % 2 == 0) {
                line = ui.row();
                line.setGravity(Gravity.NO_GRAVITY);
                grid.addView(line, ui.margins(ui.matchW(), 0, i == 0 ? 0 : 8, 0, 0));
            }
            LinearLayout card = ui.card();
            card.setMinimumHeight(ui.dp(132));
            card.addView(ui.label(WHEELS[i]), ui.matchW());
            if (i < 2) {
                card.addView(ui.big("—", 34), ui.margins(ui.matchW(), 0, 6, 0, 0));
                card.addView(ui.pill("o kit não vê", ui.p.textDim), ui.margins(ui.wrap(), 0, 8, 0, 0));
            } else {
                wheelValue[i - 2] = ui.big("—", 34);
                card.addView(wheelValue[i - 2], ui.margins(ui.matchW(), 0, 6, 0, 0));
                wheelState[i - 2] = ui.pill("sensor: sem dado", ui.p.textDim);
                card.addView(wheelState[i - 2], ui.margins(ui.wrap(), 0, 8, 0, 0));
            }
            line.addView(card, ui.margins(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1), 0, 0, 8, 0));
        }
        split.addView(grid, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f));

        LinearLayout general = ui.card();
        general.addView(ui.section("Avisos gerais"), ui.matchW());
        boolean first = true;
        for (BrakeStatus.Item item : BrakeStatus.Item.values()) {
            if (item == BrakeStatus.Item.SENSOR_TE || item == BrakeStatus.Item.SENSOR_TD) continue;
            if (!first) general.addView(ui.divider());
            first = false;
            Ui.DataRow row = ui.dataRow(item.label);
            rows[item.ordinal()] = row.value;
            general.addView(row.view, ui.matchW());
        }
        message = ui.text("", 16, ui.p.text, true);
        general.addView(message, ui.margins(ui.matchW(), 0, 8, 0, 0));
        split.addView(general, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        root.addView(split, ui.margins(ui.matchW(), 0, 8, 0, 0));

        LinearLayout log = ui.card();
        historyText = ui.body("");
        log.addView(historyText, ui.matchW());
        root.addView(log, ui.margins(ui.matchW(), 0, 8, 0, 0));
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(root);
        View wrapped = ScrollHint.wrap(ui, sv);
        refresh();
        return wrapped;
    }

    private void refresh() {
        if (historyText == null) return;
        BrakeStatus status = feed(ui.ctx());
        for (BrakeStatus.Item item : BrakeStatus.Item.values()) {
            BrakeStatus.State state = status.state(item);
            int color = state == BrakeStatus.State.DEFEITO ? ui.p.bad : ui.p.textDim;   // sem aviso é neutro: os sinais ainda não foram confirmados neste carro
            TextView row = rows[item.ordinal()];
            if (row != null) {
                Ui.setTextIfChanged(row, state.label);
                color(row, color);
                continue;
            }
            int w = item == BrakeStatus.Item.SENSOR_TE ? 0 : 1;
            Ui.setTextIfChanged(wheelValue[w], state == BrakeStatus.State.SEM_DADO ? "—" : state.label);
            color(wheelValue[w], color);
            Ui.setTextIfChanged(wheelState[w], "sensor: " + state.label);
            ui.setPill(wheelState[w], color);
        }
        Ui.setTextIfChanged(message, status.message());
        simChip.setVisibility(status.simulated ? View.VISIBLE : View.GONE);
        Ui.setTextIfChanged(historyText, "Histórico (só dado real do carro)\n" + history(ui.ctx()).describe());
    }

    private static void color(TextView v, int color) {
        if (v.getCurrentTextColor() != color) v.setTextColor(color);
    }

    @Override public void onVehicle(VehicleSnapshot s) { refresh(); }

    /** O dado do kit vence sozinho: sem este tique um "ok" velho ficaria na tela se o carro parasse de publicar. */
    @Override public void onShow() {
        if (KitHub.peek() != null) install(host.getApplicationContext());
        handler.removeCallbacks(tick);
        tick.run();
    }

    @Override public void onHide() { handler.removeCallbacks(tick); }
}
