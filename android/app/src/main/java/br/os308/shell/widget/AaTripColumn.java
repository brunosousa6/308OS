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
    private final TextView tabBordo, tabViagem, tabMotor;
    private final Prefs prefs;
    private final Ui ui;
    private int view_;              // 0 = Bordo (computador de bordo, Trip A), 1 = Minha viagem, 2 = Motor (OBD); guardada em Prefs (aa_tc_view)
    private int shownView = -1;     // aba cujos rótulos estão aplicados agora
    private final LiveDebounce[] deb = new LiveDebounce[ROWS.length + 1];   // sem piscar vencido/ao vivo em cruzeiro
    private final TripPresenter.Cell[] lastLive = new TripPresenter.Cell[ROWS.length + 1];

    public AaTripColumn(Ui ui, Actions a, Prefs prefs) {
        this.ui = ui;
        this.prefs = prefs;
        String pv = prefs == null ? "bordo" : prefs.aaTcView();
        view_ = "motor".equals(pv) ? 2 : "viagem".equals(pv) ? 1 : 0;
        for (int i = 0; i < deb.length; i++) deb[i] = new LiveDebounce(2000, 1000);
        view = ui.col();
        view.setBackgroundColor(ui.p.bg);   // opaco: o excesso do vídeo recortado nunca aparece por trás
        view.setPadding(ui.dp(10), ui.dp(4), 0, 0);
        LinearLayout tabs = ui.row();   // Bordo | Motor (OBD): alvos >= 48 dp
        tabBordo = ui.button("Bordo", false, v -> setView(0));
        tabViagem = ui.button("Minha viagem", false, v -> setView(1));
        tabMotor = ui.button("Motor", false, v -> setView(2));
        for (TextView b : new TextView[] {tabBordo, tabViagem, tabMotor}) { b.setTextSize(14); b.setMinHeight(ui.dp(48)); b.setPadding(ui.dp(4), ui.dp(6), ui.dp(4), ui.dp(6)); b.setSingleLine(true); }
        tabs.addView(tabBordo, ui.margins(Ui.weight(1), 0, 0, 0, 0));
        tabs.addView(tabViagem, ui.margins(Ui.weight(1), 4, 0, 0, 0));
        tabs.addView(tabMotor, ui.margins(Ui.weight(1), 4, 0, 0, 0));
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
            tags[i].setMaxLines(2);
            tags[i].setEllipsize(android.text.TextUtils.TruncateAt.END);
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

    private void setView(int v) {
        if (v == view_) return;
        view_ = v;
        if (prefs != null) prefs.setAaTcView(v == 2 ? "motor" : v == 1 ? "viagem" : "bordo");
        styleTabs();
        update(System.currentTimeMillis());
    }

    private void styleTabs() {
        ui.setPrimary(tabBordo, view_ == 0);
        ui.setPrimary(tabViagem, view_ == 1);
        ui.setPrimary(tabMotor, view_ == 2);
    }

    private static final String[] TRIP_NAMES = {"Distância · Minha viagem", "Consumo médio · Minha viagem", "Duração · Minha viagem",
            "Litros · Minha viagem", "Cobertura · Minha viagem", "Velocidade média · Minha viagem"};

    /** Rótulos de cada linha conforme a aba; Bordo e Motor usam 5 linhas e escondem a 6ª. Zera o cache para repintar. */
    private void applyLabels() {
        shownView = view_;
        for (int i = 0; i <= ROWS.length; i++) {
            last[i] = null;
            lastTag[i] = null;
            lastLive[i] = null;
            boolean vis = true;
            if (view_ == 2) {
                if (i < ObdEngineView.tcSize()) names[i].setText(ObdEngineView.tcColumn(null, false).get(i).label);
                vis = i < ObdEngineView.tcSize();
            } else if (view_ == 1) {
                names[i].setText(TRIP_NAMES[i]);
            } else {
                names[i].setText(ROWS[Math.min(i, ROWS.length - 1)].label);
                vis = i < ROWS.length;
            }
            cards[i].setVisibility(vis ? View.VISIBLE : View.GONE);
        }
    }

    public View view() { return view; }

    /** Duração "1h05" / "12 min" (função pura). */
    public static String duration(long ms) { return TripPresenter.duration(ms); }

    /** Rótulo de origem de uma leitura (função pura; igual ao das demais telas): vencido/estimado/sem dado/SIMULADO. */
    public static String tagOf(BoardModel.Reading r) { return TripPresenter.board(r, null).tag; }

    /** Repinta só o que mudou. Chamar na main (snapshot do veículo e tique de 1 s). */
    public void update(long nowMs) {
        if (shownView != view_) applyLabels();
        if (view_ == 2) {
            List<ObdEngineView.Item> it = ObdEngineView.tcColumn(ObdEngineView.currentRows(), ObdEngineView.paused());
            for (int i = 0; i < it.size(); i++) set(i, it.get(i).value + (it.get(i).unit.isEmpty() ? "" : " " + it.get(i).unit), it.get(i).note);
            return;
        }
        if (view_ == 1) {
            MyTripRecorder rec = MyTripService.get().recorder();
            MyTrip t = rec == null ? null : rec.current();   // UM só MyTrip: distância, média, duração e litros do mesmo id/intervalo
            TripPresenter.MyTripView v = TripPresenter.myTrip(t);
            if (v == null) {
                String why = rec == null ? "indisponível" : "sem viagem gravando";
                for (int i = 0; i <= ROWS.length; i++) set(i, "—", why);
                return;
            }
            String age = TripPresenter.savedAge(t, nowMs);
            String ret = TripPresenter.retentionShort(t);
            set(0, v.distance, (ret.isEmpty() ? "" : ret + " · ") + "gravando desde " + String.format(java.util.Locale.ROOT, "%tH:%<tM", t.startMs) + (age.isEmpty() ? "" : " · " + age));
            set(1, v.avg + (v.avgUnit.isEmpty() ? "" : " " + v.avgUnit), v.quality);
            set(2, v.duration, "mesma viagem");
            set(3, v.liters, v.partial ? "parcial: litros só de parte" : v.estimated ? "estimado" : "");
            set(4, t.hasFuel() ? Math.round(100 * t.coverageTotal()) + "%" : "—", v.coverage);
            set(5, v.speed, v.total);
            return;
        }
        BoardModel m = BoardFeed.get().model();
        long mono = android.os.SystemClock.elapsedRealtime();
        for (int i = 0; i < ROWS.length; i++) {
            BoardModel.Reading r = m.reading(ROWS[i]);
            if (ROWS[i] == BoardModel.Metric.RANGE) {
                BoardModel.Reading best = m.rangeBest();
                if (best != null) r = best;
            }
            String nm = TripPresenter.boardName(r);
            if (!nm.contentEquals(names[i].getText())) names[i].setText(nm);
            TripPresenter.Cell c = TripPresenter.board(r, m.raise());
            boolean live = c.mark == TripPresenter.Mark.OK || c.mark == TripPresenter.Mark.ESTIMATED || c.mark == TripPresenter.Mark.SIMULATED;
            if (live) lastLive[i] = c;
            else if (lastLive[i] != null && deb[i].update(false, mono) && c.mark == TripPresenter.Mark.STALE) c = new TripPresenter.Cell(c.value, c.unit, lastLive[i].tag, lastLive[i].mark);   // histerese: só texto
            if (live) deb[i].update(true, mono);
            set(i, c.text(), c.tag);
        }
    }

    private void set(int i, String v, String tag) {
        if (!v.equals(last[i])) { last[i] = v; values[i].setText(v); }
        if (!tag.equals(lastTag[i])) { lastTag[i] = tag; tags[i].setText(tag); tags[i].setVisibility(tag.isEmpty() ? View.GONE : View.VISIBLE); }
    }
}
