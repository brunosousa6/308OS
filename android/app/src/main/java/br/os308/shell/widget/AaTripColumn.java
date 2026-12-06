package br.os308.shell.widget;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

import br.os308.shell.core.Prefs;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.BoardFeed;
import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.ObdEngineView;

/**
 * Computador de bordo da tela dividida do Android Auto (0.6.0): velocidade, consumo médio, instantâneo, distância, autonomia e
 * duração da viagem, SOMENTE LEITURA do BoardModel (mesma fonte da aba Carro: rótulos de origem/simulado preservados). Fundo
 * opaco (cobre o que há por baixo da SurfaceView recortada). Nenhuma alocação por repintura além do texto formatado quando muda.
 */
public final class AaTripColumn {
    public interface Actions { void swap(); void expand(); void minimize(); }

    private static final BoardModel.Metric[] ROWS = {BoardModel.Metric.SPEED, BoardModel.Metric.AVG, BoardModel.Metric.INST,
            BoardModel.Metric.TRIP, BoardModel.Metric.RANGE};
    private final LinearLayout view;
    private final TextView[] values = new TextView[ROWS.length + 1];   // +1 = duração
    private final TextView[] tags = new TextView[ROWS.length + 1];
    private final String[] last = new String[ROWS.length + 1];
    private final String[] lastTag = new String[ROWS.length + 1];
    private final TextView[] names = new TextView[ROWS.length + 1];
    private final View[] cards = new View[ROWS.length + 1];
    private final TextView tabBordo, tabMotor;
    private final Prefs prefs;
    private final Ui ui;
    private boolean motor;          // alternância Bordo | Motor (OBD); guardada em Prefs (aa_tc_view)
    private boolean shownMotor;     // modo cujos rótulos estão aplicados agora

    public AaTripColumn(Ui ui, Actions a, Prefs prefs) {
        this.ui = ui;
        this.prefs = prefs;
        motor = prefs != null && prefs.aaTcMotor();
        view = ui.col();
        view.setBackgroundColor(ui.p.bg);   // opaco: o excesso do vídeo recortado nunca aparece por trás
        view.setPadding(ui.dp(10), ui.dp(4), 0, 0);
        LinearLayout tabs = ui.row();   // Bordo | Motor (OBD): alvos >= 48 dp
        tabBordo = ui.button("Bordo", false, v -> setMotor(false));
        tabMotor = ui.button("Motor (OBD)", false, v -> setMotor(true));
        for (TextView b : new TextView[] {tabBordo, tabMotor}) { b.setTextSize(15); b.setMinHeight(ui.dp(48)); b.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6)); b.setSingleLine(true); }
        tabs.addView(tabBordo, ui.margins(Ui.weight(1), 0, 0, 0, 0));
        tabs.addView(tabMotor, ui.margins(Ui.weight(1), 6, 0, 0, 0));
        view.addView(tabs, ui.margins(new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48)), 0, 0, 0, 0));
        for (int i = 0; i <= ROWS.length; i++) {
            LinearLayout card = ui.row();
            cards[i] = card;
            card.setBackground(ui.cardBg(ui.p.surface));
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(ui.dp(14), 0, ui.dp(14), 0);
            LinearLayout left = ui.col();
            TextView name = ui.label(i < ROWS.length ? ROWS[i].label : "Duração da viagem");
            names[i] = name;
            name.setSingleLine(true);
            tags[i] = ui.text("", 11, ui.p.warn, true);
            tags[i].setSingleLine(true);
            left.addView(name);
            left.addView(tags[i]);
            card.addView(left, Ui.weight(1));
            values[i] = ui.text("—", 26, ui.p.text, true);
            values[i].setSingleLine(true);
            card.addView(values[i]);
            view.addView(card, ui.margins(Ui.vweight(1), 0, 6, 0, 0));
        }
        LinearLayout btns = ui.row();
        TextView swap = ui.button("Inverter", false, v -> a.swap());
        TextView expand = ui.button("Expandir", false, v -> a.expand());
        TextView min = ui.button("Minimizar", false, v -> a.minimize());
        for (TextView b : new TextView[] {swap, expand, min}) { b.setTextSize(15); b.setMinHeight(ui.dp(48)); b.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6)); b.setSingleLine(true); }
        btns.addView(swap, ui.margins(Ui.weight(1), 0, 0, 0, 0));
        btns.addView(expand, ui.margins(Ui.weight(1), 6, 0, 0, 0));
        btns.addView(min, ui.margins(Ui.weight(1), 6, 0, 0, 0));
        view.addView(btns, ui.margins(new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(52)), 0, 6, 0, 0));
        styleTabs();
        applyLabels();
    }

    private void setMotor(boolean m) {
        if (m == motor) return;
        motor = m;
        if (prefs != null) prefs.setAaTcMotor(m);
        styleTabs();
        update(System.currentTimeMillis());
    }

    private void styleTabs() {
        ui.setPrimary(tabBordo, !motor);
        ui.setPrimary(tabMotor, motor);
    }

    /** Rótulos de cada linha conforme o modo; Motor usa 5 linhas e esconde a 6ª. Zera o cache para repintar. */
    private void applyLabels() {
        shownMotor = motor;
        for (int i = 0; i <= ROWS.length; i++) {
            last[i] = null;
            lastTag[i] = null;
            if (motor) {
                if (i < ObdEngineView.tcSize()) names[i].setText(ObdEngineView.tcColumn(null, false).get(i).label);
                cards[i].setVisibility(i < ObdEngineView.tcSize() ? View.VISIBLE : View.GONE);
            } else {
                names[i].setText(i < ROWS.length ? ROWS[i].label : "Duração da viagem");
                cards[i].setVisibility(View.VISIBLE);
            }
        }
    }

    public View view() { return view; }

    /** Duração "1h05" / "12 min" (função pura). */
    public static String duration(long ms) {
        long m = Math.max(ms, 0L) / 60000L;
        return m >= 60 ? (m / 60) + "h" + (m % 60 < 10 ? "0" : "") + (m % 60) : m + " min";
    }

    /** Rótulo de origem de uma leitura: honesto com simulado/estimativa/sem dado (função pura sobre o Reading). */
    static String tagOf(BoardModel.Reading r) {
        if (r.isSimulated()) return "SIMULADO";
        if (r.value == null) return "sem dado";
        return r.estimated ? "estimado" : "";
    }

    /** Repinta só o que mudou. Chamar na main (snapshot do veículo e tique de 1 s). */
    public void update(long nowMs) {
        if (shownMotor != motor) applyLabels();
        if (motor) {
            List<ObdEngineView.Item> it = ObdEngineView.tcColumn(ObdEngineView.currentRows(), ObdEngineView.paused());
            for (int i = 0; i < it.size(); i++) set(i, it.get(i).value + (it.get(i).unit.isEmpty() ? "" : " " + it.get(i).unit), it.get(i).note);
            return;
        }
        BoardModel m = BoardFeed.get().model();
        for (int i = 0; i < ROWS.length; i++) {
            BoardModel.Reading r = m.reading(ROWS[i]);
            if (ROWS[i] == BoardModel.Metric.RANGE) {
                BoardModel.Reading best = m.rangeBest();
                if (best != null) r = best;
            }
            set(i, r.display() + (r.unit().isEmpty() ? "" : " " + r.unit()), tagOf(r));
        }
        long startMs = m.recorder().startMs();
        long dur = startMs > 0 ? nowMs - startMs : m.localTrip().timeMs();
        set(ROWS.length, dur > 0 ? duration(dur) : "—", dur > 0 ? "" : "sem viagem");
    }

    private void set(int i, String v, String tag) {
        if (!v.equals(last[i])) { last[i] = v; values[i].setText(v); }
        if (!tag.equals(lastTag[i])) { lastTag[i] = tag; tags[i].setText(tag); tags[i].setVisibility(tag.isEmpty() ? View.GONE : View.VISIBLE); }
    }
}
