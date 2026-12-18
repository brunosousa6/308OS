package br.os308.shell.widget;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;
import br.os308.shell.core.Prefs;
import br.os308.shell.core.Ui;
import br.os308.shell.core.UiTokens;
import br.os308.shell.vehicle.BoardFeed;
import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.MyTrip;
import br.os308.shell.vehicle.MyTripRecorder;
import br.os308.shell.vehicle.HeroMetrics;
import br.os308.shell.vehicle.MyTripService;
import br.os308.shell.vehicle.ObdEngineView;
import br.os308.shell.vehicle.TripNowSource;
import br.os308.shell.vehicle.TripNowUiModel;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleSnapshot;

/** Coluna de leitura do AA dividido: Minha viagem (padrão; TripNowSource/TripNowPresenter, mesmo cálculo da Home), Computador original (BoardModel) ou Motor (OBD). */
public final class AaTripColumn {
    public interface Actions { void swap(); void expand(); void minimize(); }
    private static final BoardModel.Metric[] ROWS = {BoardModel.Metric.SPEED, BoardModel.Metric.AVG, BoardModel.Metric.INST,
            BoardModel.Metric.TRIP, BoardModel.Metric.RANGE};
    private static final int[] MOTOR_ROWS = {0, 2, 4}; // RPM, temperatura, tensão

    /** C32 (F18): letras da coluna lida dirigindo — o teste DrivingLegibilityTest varra; manter em sincronia com os
     *  tamanhos usados abaixo. nota >= UiTokens.DRIVE_FONT_NOTE; texto/botão >= UiTokens.DRIVE_FONT_TEXT. */
    public static final int[] DRIVE_NOTE_SP = {14, 15, 16};           // origem/estado, fonte, autonomia, rótulos (14/15), unidade km/L, linha ECO (secundária)
    public static final int[] DRIVE_TEXT_SP = {17, 24, 32, 34};       // botões do cabeçalho e do rodapé, células, valores do computador, consumo médio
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
    private int view_; // 0 computador, 1 minha viagem, 2 motor; persisted key aa_tc_view (padrão "viagem", migração única em core/AaTcView)
    private final LinearLayout tripBlocks;
    private final TextView tAvgValue, tAvgUnit, tEco, tSource, tDistance, tDuration, tLitersLabel, tLiters, tCostLabel, tCost, tRange;
    private final TripNowSource tripSource = TripNowSource.withSharedExecutor();
    private int shownView = -1;
    private final LiveDebounce[] deb = new LiveDebounce[ROWS.length + 1];
    private final TripPresenter.Cell[] lastLive = new TripPresenter.Cell[ROWS.length + 1];

    public AaTripColumn(Ui ui, Actions actions, Prefs prefs) {
        this.ui = ui; this.prefs = prefs;
        view_ = viewFor(prefs == null ? "viagem" : prefs.aaTcView());
        for (int i = 0; i < deb.length; i++) deb[i] = new LiveDebounce(2000, 1000);
        view = ui.col(); view.setBackgroundColor(ui.p.bg); view.setPadding(ui.dp(10), ui.dp(4), 0, 0);
        view.addOnAttachStateChangeListener(new android.view.View.OnAttachStateChangeListener() {   // coluna oculta/destruída: fecha o menu
            @Override public void onViewAttachedToWindow(android.view.View v) { }
            @Override public void onViewDetachedFromWindow(android.view.View v) { contentMenu.dismiss(); }
        });

        LinearLayout head = ui.row();
        contentButton = ui.button(contentLabel(view_), false, v -> showContentMenu());
        ui.scaleText(contentButton, UiTokens.DRIVE_FONT_TEXT); contentButton.setMinHeight(ui.dp(64));   // C32: 15 -> 17 sp
        contentButton.setContentDescription("Escolher conteúdo: " + contentLabel(view_));
        head.addView(contentButton, Ui.weight(1));
        TextView swap = ui.button("Inverter", false, v -> actions.swap());
        ui.scaleText(swap, UiTokens.DRIVE_FONT_TEXT); swap.setMinHeight(ui.dp(64)); swap.setMinWidth(ui.dp(72)); swap.setContentDescription("Inverter lados da tela dividida");   // C32: 14 -> 17 sp
        head.addView(swap, ui.margins(new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(64)), 6, 0, 0, 0));
        view.addView(head, new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(64)));

        for (int i = 0; i < cards.length; i++) {
            LinearLayout card = ui.row(); cards[i] = card;
            card.setBackground(ui.cardBg(ui.p.surface)); card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(ui.dp(10), 0, ui.dp(10), 0);
            LinearLayout left = ui.col();
            names[i] = ui.label(i < ROWS.length ? ROWS[i].label : "Duração");
            names[i].setSingleLine(true); names[i].setTextSize(15);
            tags[i] = ui.text("", UiTokens.DRIVE_FONT_NOTE, ui.p.warn, true); tags[i].setMaxLines(3);   // C32: origem/estado 13 -> 14 sp
            tags[i].setEllipsize(android.text.TextUtils.TruncateAt.END);
            left.addView(names[i]); left.addView(tags[i]); card.addView(left, Ui.weight(1));
            values[i] = ui.text("—", 24, ui.p.text, true); values[i].setSingleLine(true); card.addView(values[i]);
            view.addView(card, ui.margins(Ui.vweight(1), 0, 6, 0, 0));
        }
        // Minha viagem (padrão): 3 blocos compactos (consumo + ECO / distância + duração / litros + custo) e autonomia secundária
        tripBlocks = ui.col();
        LinearLayout b1 = block(), b2 = block(), b3 = block();
        LinearLayout h1 = ui.row();
        h1.setGravity(Gravity.CENTER_VERTICAL);
        TextView l1 = ui.label("Consumo médio");
        l1.setSingleLine(true); l1.setTextSize(14);
        tSource = ui.text("", UiTokens.DRIVE_FONT_NOTE, ui.p.textDim, false);   // C32: origem 12 -> 14 sp; o detalhe fica a um toque
        tSource.setSingleLine(true); tSource.setGravity(Gravity.END);
        tSource.setEllipsize(android.text.TextUtils.TruncateAt.END);
        h1.addView(l1); h1.addView(tSource, ui.margins(Ui.weight(1), 8, 0, 0, 0));
        b1.addView(h1, ui.matchW());
        LinearLayout vr = ui.row();
        vr.setGravity(Gravity.BOTTOM);
        tAvgValue = ui.text("—", 34, ui.p.text, true); tAvgValue.setSingleLine(true);
        tAvgUnit = ui.text("km/L", 15, ui.p.textDim, true); tAvgUnit.setSingleLine(true); tAvgUnit.setPadding(ui.dp(4), 0, 0, ui.dp(6));
        vr.addView(tAvgValue); vr.addView(tAvgUnit);
        b1.addView(vr);
        tEco = ui.text("—", 16, ui.p.textDim, true);
        tEco.setSingleLine(true); tEco.setEllipsize(android.text.TextUtils.TruncateAt.END);
        b1.addView(tEco, ui.matchW());
        LinearLayout r2 = ui.row();
        tDistance = cell(r2, "Distância");
        tDuration = cell(r2, "Duração");
        b2.addView(r2, ui.matchW());
        LinearLayout r3 = ui.row();
        tLiters = cell(r3, "Litros");
        tCost = cell(r3, "Custo");
        b3.addView(r3, ui.matchW());
        tLitersLabel = (TextView) ((LinearLayout) tLiters.getParent()).getChildAt(0);
        tCostLabel = (TextView) ((LinearLayout) tCost.getParent()).getChildAt(0);
        tripBlocks.addView(b1, ui.margins(Ui.vweight(1.3f), 0, 6, 0, 0));
        tripBlocks.addView(b2, ui.margins(Ui.vweight(1), 0, 6, 0, 0));
        tripBlocks.addView(b3, ui.margins(Ui.vweight(1), 0, 6, 0, 0));
        tRange = ui.text("", UiTokens.DRIVE_FONT_NOTE, ui.p.textDim, false);   // autonomia: secundária, some quando indisponível; C32: 13 -> 14 sp
        tRange.setSingleLine(true); tRange.setEllipsize(android.text.TextUtils.TruncateAt.END); tRange.setVisibility(View.GONE);
        tRange.setPadding(ui.dp(4), 0, 0, 0);
        tripBlocks.addView(tRange, ui.margins(new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT), 0, 4, 0, 0));
        view.addView(tripBlocks, Ui.vweight(ROWS.length + 1));   // mesma altura que os 6 cartões dos outros modos; um só visível por vez

        LinearLayout footer = ui.row();
        TextView expand = ui.button("Expandir", false, v -> actions.expand());
        TextView minimize = ui.button("Minimizar", false, v -> actions.minimize());
        for (TextView b : new TextView[] {expand, minimize}) { ui.scaleText(b, UiTokens.DRIVE_FONT_TEXT); b.setMinHeight(ui.dp(64)); b.setPadding(ui.dp(6), ui.dp(6), ui.dp(8), ui.dp(6)); }   // C32: 14 -> 17 sp
        footer.addView(expand, Ui.weight(1)); footer.addView(minimize, ui.margins(Ui.weight(1), 6, 0, 0, 0));
        view.addView(footer, ui.margins(new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(64)), 0, 6, 0, 0));
        applyLabels();
    }

    private final ImmersiveMenu contentMenu = new ImmersiveMenu();   // não focável: não devolve as barras do Android sobre a projeção

    private LinearLayout block() {
        LinearLayout b = ui.col();
        b.setBackground(ui.cardBg(ui.p.surface)); b.setGravity(Gravity.CENTER_VERTICAL);
        b.setPadding(ui.dp(10), ui.dp(4), ui.dp(10), ui.dp(4));
        return b;
    }

    /** Célula rótulo + valor em coluna, metade da linha (o rótulo é o filho 0 do pai do valor). */
    private TextView cell(LinearLayout row, String label) {
        LinearLayout box = ui.col();
        box.setGravity(Gravity.CENTER_VERTICAL);
        TextView l = ui.label(label); l.setSingleLine(true); l.setTextSize(14);
        TextView v = ui.text("—", 24, ui.p.text, true); v.setSingleLine(true); v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        box.addView(l); box.addView(v);
        row.addView(box, Ui.weight(1));
        return v;
    }

    /** Preferência -> modo: "motor" 2, "bordo" 0, qualquer outro (inclusive ausente) = "viagem" (padrão do Cockpit V3). */
    static int viewFor(String saved) { return "motor".equals(saved) ? 2 : "bordo".equals(saved) ? 0 : 1; }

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
        tripBlocks.setVisibility(view_ == 1 ? View.VISIBLE : View.GONE);
        List<ObdEngineView.Item> motor = view_ == 2 ? ObdEngineView.tcColumn(null, false) : null;
        for (int i = 0; i < cards.length; i++) {
            last[i] = null; lastTag[i] = null; lastLive[i] = null;
            ui.scaleText(values[i], 32f);
            boolean visible;
            if (view_ == 2) {
                int motorIndex = motorRowForDisplay(i);
                if (motor != null && motorIndex < motor.size()) names[i].setText(motor.get(motorIndex).label);
                visible = i < Math.min(3, ObdEngineView.tcSize());
            } else if (view_ == 1) {
                visible = false;   // Minha viagem usa os blocos próprios (tripBlocks)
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
        if (view_ == 1) { updateTrip(); return; }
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

    /** Minha viagem: mesmo cálculo da Home (TripNowSource -> TripStats.current + EcoWeekly); texto só muda se mudou. */
    private void updateTrip() {
        MyTripRecorder recorder = MyTripService.get().recorder();
        MyTrip trip = recorder == null ? null : recorder.current();
        BoardModel board = BoardFeed.get().model();
        long mono = android.os.SystemClock.elapsedRealtime();
        BoardModel.Reading sp = board.reading(BoardModel.Metric.SPEED);
        long age = sp.value != null && sp.ageMs >= 0 ? sp.ageMs : -1;   // sem leitura de velocidade = frescor desconhecido (vencido)
        VehicleSnapshot snap = VehicleApi.get().last();
        boolean simulated = snap != null && snap.simulated;
        bindTrip(tripSource.model(trip, age, prefs, MyTripService.get().repo(), HeroMetrics.rangePresenter(board, mono), simulated, System.currentTimeMillis()),
                recorder == null);
    }

    /** Aplica o modelo aos blocos (sem alocar além do texto; setTextIfChanged evita invalidar sem mudança). */
    void bindTrip(TripNowUiModel m, boolean recorderMissing) {
        int dim = m.stale || !m.available ? ui.p.textDim : ui.p.text;
        Ui.setTextIfChanged(tAvgValue, m.kmPerL);
        tAvgValue.setTextColor(dim);
        Ui.setTextIfChanged(tAvgUnit, m.consumptionUnit);
        Ui.setTextIfChanged(tSource, recorderMissing ? "indisponível" : m.simulated ? "SIMULADO" : m.stale && m.available ? "sem leitura recente" : m.source);
        tSource.setTextColor(m.simulated || m.stale ? ui.p.warn : ui.p.textDim);
        Ui.setTextIfChanged(tEco, m.eco);
        tEco.setTextColor("good".equals(m.ecoTone) ? ui.p.ok : "warn".equals(m.ecoTone) ? ui.p.warn : "normal".equals(m.ecoTone) ? ui.p.accent : ui.p.textDim);
        Ui.setTextIfChanged(tDistance, m.km.equals("—") ? "—" : m.km + " km");
        Ui.setTextIfChanged(tDuration, m.duration);
        Ui.setTextIfChanged(tLitersLabel, m.litersEstimated ? "Litros (estimado)" : "Litros");
        Ui.setTextIfChanged(tLiters, m.liters.equals("—") ? "—" : (m.litersEstimated ? "~" : "") + m.liters + " L");
        Ui.setTextIfChanged(tCostLabel, m.cost == null ? "Custo" : m.costPartial ? "Custo parcial" : m.litersEstimated ? "Custo estimado" : "Custo");
        Ui.setTextIfChanged(tCost, m.cost == null ? "Sem preço" : m.cost);
        tCost.setTextColor(m.cost == null ? ui.p.textDim : ui.p.text);
        boolean hasRange = m.range != null;
        Ui.setTextIfChanged(tRange, hasRange ? "Autonomia " + m.range : "");
        tRange.setVisibility(hasRange ? View.VISIBLE : View.GONE);
    }

    private void set(int i, String value, String tag) {
        if (!value.equals(last[i])) { last[i] = value; values[i].setText(value); }
        if (!tag.equals(lastTag[i])) { lastTag[i] = tag; tags[i].setText(tag); tags[i].setVisibility(tag.isEmpty() ? View.GONE : View.VISIBLE); }
    }
}
