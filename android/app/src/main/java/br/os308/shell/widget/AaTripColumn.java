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
import br.os308.shell.vehicle.MyTrip;
import br.os308.shell.vehicle.MyTripRecorder;
import br.os308.shell.vehicle.MyTripService;
import br.os308.shell.vehicle.ObdEngineView;

/** Coluna de leitura do AA dividido. Reutiliza BoardModel e TripPresenter, sem cálculos paralelos. */
public final class AaTripColumn {
    public interface Actions { void swap(); void expand(); void minimize(); }
    private static final BoardModel.Metric[] ROWS = {BoardModel.Metric.SPEED, BoardModel.Metric.AVG, BoardModel.Metric.INST,
            BoardModel.Metric.TRIP, BoardModel.Metric.RANGE};
    private static final String[] TRIP_NAMES = {"Distância", "Consumo médio", "", "", "", "Duração"};
    private static final int[] MOTOR_ROWS = {0, 2, 4}; // RPM, temperatura, tensão
    public static int motorRowForDisplay(int row) { return MOTOR_ROWS[row]; }
    private final LinearLayout view;
    private final TextView[] values = new TextView[ROWS.length + 1];
    private final TextView[] tags = new TextView[ROWS.length + 1];
    private final String[] last = new String[ROWS.length + 1], lastTag = new String[ROWS.length + 1];
    private final TextView[] names = new TextView[ROWS.length + 1];
    private final View[] cards = new View[ROWS.length + 1];
    private final TextView contentButton;
    private final Prefs prefs;
    private final Ui ui;
    private int view_; // 0 computador, 1 minha viagem, 2 motor; persisted key aa_tc_view is unchanged
    private int shownView = -1;
    private final LiveDebounce[] deb = new LiveDebounce[ROWS.length + 1];
    private final TripPresenter.Cell[] lastLive = new TripPresenter.Cell[ROWS.length + 1];

    public AaTripColumn(Ui ui, Actions actions, Prefs prefs) {
        this.ui = ui; this.prefs = prefs;
        String saved = prefs == null ? "bordo" : prefs.aaTcView();
        view_ = "motor".equals(saved) ? 2 : "viagem".equals(saved) ? 1 : 0;
        for (int i = 0; i < deb.length; i++) deb[i] = new LiveDebounce(2000, 1000);
        view = ui.col(); view.setBackgroundColor(ui.p.bg); view.setPadding(ui.dp(10), ui.dp(4), 0, 0);
        view.addOnAttachStateChangeListener(new android.view.View.OnAttachStateChangeListener() {   // coluna oculta/destruída: fecha o menu
            @Override public void onViewAttachedToWindow(android.view.View v) { }
            @Override public void onViewDetachedFromWindow(android.view.View v) { contentMenu.dismiss(); }
        });

        LinearLayout head = ui.row();
        contentButton = ui.button(contentLabel(view_), false, v -> showContentMenu());
        contentButton.setTextSize(18); contentButton.setMinHeight(ui.dp(64));
        contentButton.setContentDescription("Escolher conteúdo: " + contentLabel(view_));
        head.addView(contentButton, Ui.weight(1));
        TextView swap = ui.button("Inverter", false, v -> actions.swap());
        swap.setTextSize(16); swap.setMinHeight(ui.dp(64)); swap.setMinWidth(ui.dp(96)); swap.setContentDescription("Inverter lados da tela dividida");
        head.addView(swap, ui.margins(new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(64)), 6, 0, 0, 0));
        view.addView(head, new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(64)));

        for (int i = 0; i < cards.length; i++) {
            LinearLayout card = ui.row(); cards[i] = card;
            card.setBackground(ui.cardBg(ui.p.surface)); card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(ui.dp(14), 0, ui.dp(14), 0);
            LinearLayout left = ui.col();
            names[i] = ui.label(i < ROWS.length ? ROWS[i].label : "Duração");
            names[i].setSingleLine(true); names[i].setTextSize(18);
            tags[i] = ui.text("", 16, ui.p.warn, true); tags[i].setMaxLines(3);
            tags[i].setEllipsize(android.text.TextUtils.TruncateAt.END);
            left.addView(names[i]); left.addView(tags[i]); card.addView(left, Ui.weight(1));
            values[i] = ui.text("—", 32, ui.p.text, true); values[i].setSingleLine(true); card.addView(values[i]);
            view.addView(card, ui.margins(Ui.vweight(1), 0, 6, 0, 0));
        }
        LinearLayout footer = ui.row();
        TextView expand = ui.button("Expandir", false, v -> actions.expand());
        TextView minimize = ui.button("Minimizar", false, v -> actions.minimize());
        for (TextView b : new TextView[] {expand, minimize}) { b.setTextSize(16); b.setMinHeight(ui.dp(64)); b.setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(6)); }
        footer.addView(expand, Ui.weight(1)); footer.addView(minimize, ui.margins(Ui.weight(1), 6, 0, 0, 0));
        view.addView(footer, ui.margins(new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(64)), 0, 6, 0, 0));
        applyLabels();
    }

    private final ImmersiveMenu contentMenu = new ImmersiveMenu();   // não focável: não devolve as barras do Android sobre a projeção

    private void showContentMenu() {
        contentMenu.show(ui, contentButton, new String[] {"Minha viagem", "Computador original", "Motor"},
                new Runnable[] {() -> setView(1), () -> setView(0), () -> setView(2)});
    }

    private static String contentLabel(int value) { return value == 1 ? "Minha viagem" : value == 2 ? "Motor" : "Computador original"; }
    private void setView(int value) {
        if (value == view_) return;
        view_ = value;
        if (prefs != null) prefs.setAaTcView(value == 2 ? "motor" : value == 1 ? "viagem" : "bordo");
        contentButton.setText(contentLabel(view_));
        contentButton.setContentDescription("Escolher conteúdo: " + contentLabel(view_));
        applyLabels(); update(System.currentTimeMillis());
    }
    private void applyLabels() {
        shownView = view_;
        List<ObdEngineView.Item> motor = view_ == 2 ? ObdEngineView.tcColumn(null, false) : null;
        for (int i = 0; i < cards.length; i++) {
            last[i] = null; lastTag[i] = null; lastLive[i] = null;
            ui.scaleText(values[i], view_ == 1 ? 28f : 32f);
            boolean visible;
            if (view_ == 2) {
                int motorIndex = motorRowForDisplay(i);
                if (motor != null && motorIndex < motor.size()) names[i].setText(motor.get(motorIndex).label);
                visible = i < Math.min(3, ObdEngineView.tcSize());
            } else if (view_ == 1) {
                if (!TRIP_NAMES[i].isEmpty()) names[i].setText(TRIP_NAMES[i]);
                visible = i == 0 || i == 1 || i == 5;
            } else {
                if (i < ROWS.length) names[i].setText(ROWS[i].label);
                visible = i == 0 || i == 1 || i == 4;
            }
            cards[i].setVisibility(visible ? View.VISIBLE : View.GONE);
        }
    }

    public View view() { return view; }
    public static String duration(long ms) { return TripPresenter.duration(ms); }

    public void update(long nowMs) {
        if (shownView != view_) applyLabels();
        if (view_ == 2) {
            List<ObdEngineView.Item> items = ObdEngineView.tcColumn(ObdEngineView.currentRows(), ObdEngineView.paused());
            for (int i = 0; i < MOTOR_ROWS.length; i++) { ObdEngineView.Item item = items.get(motorRowForDisplay(i)); set(i, item.value + (item.unit.isEmpty() ? "" : " " + item.unit), item.note); }
            return;
        }
        if (view_ == 1) {
            MyTripRecorder recorder = MyTripService.get().recorder();
            MyTrip trip = recorder == null ? null : recorder.current();
            TripPresenter.MyTripView model = TripPresenter.myTrip(trip);
            if (model == null) {
                String why = recorder == null ? "indisponível" : "Aguardando início da viagem";
                set(0, "—", why); set(1, "—", "Sem dados de consumo"); set(5, "—", why); return;
            }
            String retention = TripPresenter.retentionShort(trip);
            set(0, model.distance, retention.isEmpty() ? "Viagem atual" : retention);
            set(1, model.avg + (model.avgUnit.isEmpty() ? "" : " " + model.avgUnit), model.quality);
            set(5, model.duration, "mesma viagem");
            return;
        }
        BoardModel model = BoardFeed.get().model();
        long mono = android.os.SystemClock.elapsedRealtime();
        for (int i = 0; i < ROWS.length; i++) {
            if (i != 0 && i != 1 && i != 4) continue;
            BoardModel.Reading reading = model.readingAt(ROWS[i], mono);
            if (ROWS[i] == BoardModel.Metric.RANGE) { BoardModel.Reading best = model.rangeBest(); if (best != null) reading = BoardModel.aged(best, model.sinceUpdate(mono)); }
            String label = TripPresenter.boardName(reading);
            if (label.startsWith("Consumo médio · ")) label = "Média · " + label.substring(16);   // coluna estreita (AVD 1024x600): mantém o escopo visível
            if (!label.contentEquals(names[i].getText())) names[i].setText(label);
            TripPresenter.Cell cell = TripPresenter.board(reading, model.raise());
            boolean live = cell.mark == TripPresenter.Mark.OK || cell.mark == TripPresenter.Mark.ESTIMATED || cell.mark == TripPresenter.Mark.SIMULATED;
            if (live) lastLive[i] = cell;
            else if (lastLive[i] != null && deb[i].update(false, mono) && cell.mark == TripPresenter.Mark.STALE)
                cell = new TripPresenter.Cell(cell.value, cell.unit, TripPresenter.heldTag(lastLive[i].tag), lastLive[i].mark);
            if (live) deb[i].update(true, mono);
            set(i, cell.text(), cell.tag);
        }
    }

    private void set(int i, String value, String tag) {
        if (!value.equals(last[i])) { last[i] = value; values[i].setText(value); }
        if (!tag.equals(lastTag[i])) { lastTag[i] = tag; tags[i].setText(tag); tags[i].setVisibility(tag.isEmpty() ? View.GONE : View.VISIBLE); }
    }
}
