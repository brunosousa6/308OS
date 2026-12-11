package br.os308.shell.screens;

import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Palette;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.CalibrationLedger;
import br.os308.shell.vehicle.DailyEconomy;
import br.os308.shell.vehicle.EcoPolicy;
import br.os308.shell.vehicle.MyTrip;
import br.os308.shell.vehicle.MyTripService;
import br.os308.shell.vehicle.TripCsv;
import br.os308.shell.vehicle.TripRepository;
import br.os308.shell.vehicle.TripStats;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * "Viagens e Custos" (spec 14, UI02): filtro Hoje | 7 dias | 30 dias | Tudo, cartões de totais, 6 gráficos, lista ordenável,
 * detalhe com exclusão confirmada e CSV. Dados SOMENTE de {@link TripStats} (API pura) + {@link TripRepository}; a lógica de
 * apresentação fica em {@link TripCostModel} (testada na JVM). Litros e R$ são estimativas do OBD salvo "OEM (medido)";
 * "~" = estimado, "—" = sem dado/sem preço. Simulado nunca é gravado nem somado: o filtro "Simulado" mostra estado vazio.
 * Leitura do banco e agregação em thread própria; a UI só compara repo.version() a 1 Hz.
 */
public final class TripCostScreen extends Screen {
    private static final TripStats.Window[] WINS = {TripStats.Window.TODAY, TripStats.Window.DAYS_7, TripStats.Window.DAYS_30, TripStats.Window.ALL};
    private static final String[] PAGES = {"Diário", "Resumo", "Gráficos", "Viagens"};   // "Diário" (7 barras) não repete o período "7 dias"
    private static final int P_WEEK = 0, P_SUM = 1, P_CHARTS = 2, P_LIST = 3;
    /** Ordem de exibição dos 6 gráficos (índices de {@link #charts}): tendência e custo primeiro, uso por último. */
    private static final int[] CHART_ORDER = {0, 2, 1, 5, 3, 4};
    private static final String[] CHART_HEAD = {"Tendência e custo por período", "Custo detalhado por viagem", "Uso (complementar)"};
    private static final int[] CHART_H = {220, 200, 190};
    private static final String[] WK_LABELS = {"Consumo 7 dias", "Distância", "Combustível", "Custo conhecido", "Viagens"};
    private static final String WK_HINT = "Toque numa barra para ver km cobertos, litros, viagens, cobertura, origem e custo conhecido do dia.";
    private static final TripCostModel.SortKey[] SORTS = {TripCostModel.SortKey.DATE, TripCostModel.SortKey.KM, TripCostModel.SortKey.LITERS,
            TripCostModel.SortKey.KM_PER_L, TripCostModel.SortKey.COST};
    private static final String[] SORT_NAMES = {"Data", "km", "Litros", "km/L", "R$"};
    private static final float[] SORT_W = {1.9f, 1f, 1f, 1f, 1.4f};

    /** Resultado de uma leitura (montado fora da thread principal). */
    private static final class Loaded {
        String key = "";
        TripStats.Aggregate agg;
        DailyEconomy daily;
        List<TripCostModel.Row> rows = Collections.emptyList();
        List<CalibrationLedger.Entry> ledger = Collections.emptyList();
        String rErr, wErr, err;
        boolean noRepo;
    }

    private final ExecutorService bg = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "tripcost-read");
        t.setDaemon(true);
        return t;
    });
    private TripStats.Window win = TripStats.Window.DAYS_30;
    private int page = P_WEEK;
    private DailyConsumptionModel.Unit unit = DailyConsumptionModel.Unit.KMPL;
    private boolean sim;
    private TripCostModel.SortKey sortKey = TripCostModel.SortKey.DATE;
    private boolean desc = true;
    private String detailId;
    private volatile boolean loading;
    private int gen;
    private String loadedKey = "";
    private Loaded cur;

    private final TextView[] winBtn = new TextView[4], pageBtn = new TextView[4], sortBtn = new TextView[5];
    private TextView realBtn, simBtn, exportBtn, status, simStrip, notes, detTitle;
    private final TextView[] cardLabel = new TextView[5], cardValue = new TextView[5], cardSub = new TextView[5];
    private final TripCostChart[] charts = new TripCostChart[6];
    private LinearLayout listBox, detailBox;
    private View weekPanel, summaryPanel, chartsPanel, listPanel, detailPanel;
    private DailyConsumptionChart dayChart;
    private TextView unitKmL, unitL100, weekTrend, weekDetail;
    private View unitGap;
    private final TextView[] wkLabel = new TextView[5], wkValue = new TextView[5], wkSub = new TextView[5];
    private String exportMsg = "";

    public TripCostScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Viagens e Custos"; }

    // ---------------------------------------------------------------- construção

    private TextView seg(String label, View.OnClickListener l) {
        TextView b = ui.button(label, false, l);
        b.setTextSize(16);
        b.setMinHeight(ui.dp(48));
        b.setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(6));
        return b;
    }

    private LinearLayout.LayoutParams btnLp(int widthDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ui.dp(widthDp), ui.dp(48));
        lp.rightMargin = ui.dp(6);
        return lp;
    }

    /** Divisor vertical entre os 3 grupos do topo (período | visão | modo). */
    private View groupGap() {
        View d = new View(ui.ctx());
        d.setBackgroundColor(ui.p.line);
        return d;
    }

    private LinearLayout.LayoutParams gapLp() {
        return ui.margins(new LinearLayout.LayoutParams(Math.max(1, ui.dp(1)), ui.dp(30)), 8, 0, 14, 0);
    }

    private View scroll(View v) {
        ScrollView sv = new ScrollView(ui.ctx());
        sv.setFillViewport(true);   // painéis com peso (gráfico diário) esticam até a base da área útil
        sv.addView(v, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        return sv;
    }

    @Override protected View build() {
        LinearLayout root = ui.col();
        LinearLayout r1 = ui.row();
        r1.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < 4; i++) {
            final int w = i;
            winBtn[i] = seg(TripCostModel.windowLabel(WINS[i]), v -> { win = WINS[w]; detailId = null; applyUi(); poll(); });
            r1.addView(winBtn[i], btnLp(i == 1 || i == 2 ? 100 : 84));
        }
        r1.addView(groupGap(), gapLp());
        realBtn = seg("Real", v -> { sim = false; detailId = null; applyUi(); poll(); });
        simBtn = seg("Simulado", v -> { sim = true; detailId = null; applyUi(); poll(); });
        r1.addView(realBtn, btnLp(80));
        r1.addView(simBtn, btnLp(112));
        r1.addView(new View(ui.ctx()), Ui.weight(1f));
        exportBtn = seg("Exportar CSV", v -> export());
        LinearLayout.LayoutParams ex = new LinearLayout.LayoutParams(ui.dp(150), ui.dp(48));   // ação (não filtro): fica à direita do modo
        r1.addView(exportBtn, ex);
        root.addView(r1, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(48)));

        LinearLayout r2 = ui.row();
        r2.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < PAGES.length; i++) {
            final int pg = i;
            pageBtn[i] = seg(PAGES[i], v -> { page = pg; detailId = null; applyUi(); });
            r2.addView(pageBtn[i], btnLp(i == 2 ? 108 : 100));
        }
        unitKmL = seg("km/L", v -> setUnit(DailyConsumptionModel.Unit.KMPL));
        unitL100 = seg("L/100 km", v -> setUnit(DailyConsumptionModel.Unit.L100));
        unitGap = groupGap();
        r2.addView(unitGap, gapLp());
        r2.addView(unitKmL, btnLp(84));
        r2.addView(unitL100, btnLp(116));
        simStrip = ui.chip("SIMULADO", 0xFFFFFFFF, 0xFF8E2DA8);
        simStrip.setVisibility(View.GONE);
        r2.addView(simStrip, ui.wrap());
        status = ui.label("");
        status.setTextSize(14);   // só mensagens (exportação/exclusão); período e modo já estão nos botões
        status.setMaxLines(2);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        sl.leftMargin = ui.dp(8);
        r2.addView(status, sl);
        root.addView(r2, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(48)), 0, 2, 0, 0));

        FrameLayout content = new FrameLayout(ui.ctx());
        weekPanel = scroll(buildWeek());
        summaryPanel = scroll(buildSummary());
        chartsPanel = scroll(buildCharts());
        listPanel = buildList();
        detailPanel = scroll(buildDetail());
        for (View v : new View[] {weekPanel, summaryPanel, chartsPanel, listPanel, detailPanel}) content.addView(v, Ui.fill());
        root.addView(content, Ui.vweight(1));
        applyUi();
        return root;
    }

    /** Guia "7 dias": resumo ponderado + gráfico principal de 7 barras diárias (dias locais, linha da referência semanal). */
    private View buildWeek() {
        LinearLayout p = ui.col();
        LinearLayout row = ui.row();
        for (int i = 0; i < 5; i++) {
            LinearLayout t = ui.col();
            t.setBackground(ui.cardBg(ui.p.surface));
            t.setPadding(ui.dp(10), ui.dp(4), ui.dp(10), ui.dp(4));
            wkLabel[i] = ui.label(WK_LABELS[i]);
            wkLabel[i].setTextSize(14);
            wkLabel[i].setSingleLine(true);
            wkValue[i] = ui.text(TripCostModel.DASH, 22, ui.p.text, true);
            wkValue[i].setMaxLines(1);
            wkSub[i] = ui.label("");
            wkSub[i].setTextSize(13);   // microtexto de cobertura/origem
            wkSub[i].setMaxLines(2);
            t.addView(wkLabel[i]);
            t.addView(wkValue[i]);
            t.addView(wkSub[i]);
            row.addView(t, ui.margins(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f), 0, 0, i == 4 ? 0 : 8, 0));
        }
        weekTrend = ui.text("", 15, ui.p.text, false);
        weekTrend.setMaxLines(2);
        weekTrend.setMinLines(1);
        p.addView(weekTrend, ui.margins(ui.matchW(), 4, 2, 0, 0));
        dayChart = new DailyConsumptionChart(ui.ctx());
        dayChart.setOnSelect((i, bar) -> Ui.setTextIfChanged(weekDetail, bar.detail));
        p.addView(dayChart, ui.margins(Ui.vweight(1f), 0, 4, 0, 0));   // ocupa o que sobrar da área útil (mín. 150 dp no próprio gráfico); sem altura fixa
        weekDetail = ui.text(WK_HINT, 15, ui.p.text, false);
        weekDetail.setMinLines(2);
        weekDetail.setMaxLines(2);
        weekDetail.setEllipsize(android.text.TextUtils.TruncateAt.END);
        p.addView(weekDetail, ui.margins(ui.matchW(), 0, 6, 0, 0));
        p.addView(row, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(84)), 0, 6, 0, 0));   // 5 KPIs de mesma largura abaixo do gráfico
        TextView foot = ui.label("Dia sem viagem ou sem km coberto: caixa vazia, não é zero. Sempre os 7 últimos dias, qualquer período.");
        foot.setSingleLine(true);
        foot.setTextSize(13);
        p.addView(foot, ui.margins(ui.matchW(), 0, 6, 0, 8));   // nota de rodapé: abaixo da área crítica (rola se faltar altura)
        return p;
    }

    private void setUnit(DailyConsumptionModel.Unit u) {
        if (unit == u) return;
        unit = u;
        applyUi();
        bindWeek();
    }

    /** Recalcula resumo e barras a partir da última leitura (só ao carregar ou trocar a unidade; nunca por frame). */
    private void bindWeek() {
        if (cur == null) return;
        TimeZone tz = TimeZone.getDefault();
        DailyConsumptionModel m = DailyConsumptionModel.build(cur.daily, unit, tz);
        dayChart.bind(m, ui.p);
        TripCostModel.WeekSummary w = TripCostModel.weekSummary(cur.daily, unit);
        String[] v = {w.consumption, w.km, w.liters, w.cost, w.trips};
        String[] sub = {w.consumptionSub, w.kmSub, w.litersSub, w.costSub, w.tripsSub};
        for (int i = 0; i < 5; i++) {
            Ui.setTextIfChanged(wkValue[i], v[i]);
            Ui.setTextIfChanged(wkSub[i], sub[i]);
        }
        Ui.setTextIfChanged(wkLabel[3], w.costPartial ? "Custo (parcial)" : WK_LABELS[3]);
        Ui.setTextIfChanged(weekTrend, sim ? TripCostModel.SIM_EMPTY : cur.noRepo ? "Armazenamento de viagens não iniciado." : cur.err != null ? "Falha ao ler as viagens (" + cur.err + ")." : w.trend);
        int sel = dayChart.selectedIndex();
        Ui.setTextIfChanged(weekDetail, sel >= 0 ? m.bars[sel].detail : WK_HINT);
    }

    private View buildSummary() {
        LinearLayout p = ui.col();
        LinearLayout row = ui.row();
        for (int i = 0; i < 5; i++) {
            LinearLayout t = ui.col();
            t.setBackground(ui.cardBg(ui.p.surface));
            t.setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8));
            cardLabel[i] = ui.label("");
            cardLabel[i].setTextSize(14);
            cardValue[i] = ui.text(TripCostModel.DASH, 26, ui.p.text, true);
            cardValue[i].setMaxLines(1);
            cardSub[i] = ui.label("");
            cardSub[i].setTextSize(13);
            cardSub[i].setMaxLines(4);
            t.addView(cardLabel[i]);
            t.addView(cardValue[i]);
            t.addView(cardSub[i]);
            row.addView(t, ui.margins(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f), 0, 0, i == 4 ? 0 : 8, 0));
        }
        p.addView(row, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(170)));
        notes = ui.text("", 15, ui.p.text, false);
        notes.setLineSpacing(0, 1.15f);
        p.addView(notes, ui.margins(ui.matchW(), 0, 12, 0, 8));
        return p;
    }

    private View buildCharts() {
        LinearLayout p = ui.col();
        for (int r = 0; r < 3; r++) {
            TextView head = ui.text(CHART_HEAD[r], 15, ui.p.text, true);
            p.addView(head, ui.margins(ui.matchW(), 0, r == 0 ? 0 : 6, 0, 4));
            LinearLayout row = ui.row();
            for (int c = 0; c < 2; c++) {
                int i = CHART_ORDER[r * 2 + c];
                charts[i] = new TripCostChart(ui.ctx(), ui);
                row.addView(charts[i], ui.margins(new LinearLayout.LayoutParams(0, ui.dp(CHART_H[r]), 1f), 0, 0, c == 0 ? 8 : 0, 0));
            }
            p.addView(row, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT), 0, 0, 0, 8));
        }
        TextView foot = ui.label("Lacunas (sem barra/linha) = sem dado, não zero. Últimos " + TripCostModel.MAX_POINTS + " pontos. Médias móveis = Σkm cobertos ÷ Σlitros. O gráfico principal (7 barras por dia) fica na guia \"7 dias\".");
        foot.setTextSize(13);
        p.addView(foot, ui.matchW());
        return p;
    }

    private View buildList() {
        LinearLayout p = ui.col();
        LinearLayout head = ui.row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < SORTS.length; i++) {
            final int k = i;
            sortBtn[i] = seg(SORT_NAMES[i], v -> {
                if (sortKey == SORTS[k]) desc = !desc;
                else { sortKey = SORTS[k]; desc = true; }
                applySortUi();
                rebuildList();
            });
            sortBtn[i].setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            head.addView(sortBtn[i], new LinearLayout.LayoutParams(0, ui.dp(48), SORT_W[i]));
        }
        TextView conf = ui.label("Confiança");
        conf.setTextSize(14);
        conf.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(conf, new LinearLayout.LayoutParams(0, ui.dp(48), 1.5f));
        p.addView(head, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(48)));
        listBox = ui.col();
        p.addView(scroll(listBox), Ui.vweight(1));
        return p;
    }

    private View buildDetail() {
        LinearLayout p = ui.col();
        LinearLayout top = ui.row();
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = seg("Voltar", v -> { detailId = null; applyUi(); });
        top.addView(back, btnLp(110));
        detTitle = ui.text("", 18, ui.p.text, true);
        top.addView(detTitle, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView del = seg("Excluir viagem", v -> confirmDelete());
        top.addView(del, new LinearLayout.LayoutParams(ui.dp(170), ui.dp(48)));
        p.addView(top, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(52)));
        detailBox = ui.col();
        p.addView(detailBox, ui.margins(ui.matchW(), 0, 8, 0, 0));
        return p;
    }

    // ---------------------------------------------------------------- estado visual

    private void applyUi() {
        for (int i = 0; i < 4; i++) ui.setPrimary(winBtn[i], WINS[i] == win);
        for (int i = 0; i < PAGES.length; i++) ui.setPrimary(pageBtn[i], page == i);
        ui.setPrimary(unitKmL, unit == DailyConsumptionModel.Unit.KMPL);
        ui.setPrimary(unitL100, unit == DailyConsumptionModel.Unit.L100);
        int unitVis = page == P_WEEK ? View.VISIBLE : View.GONE;   // a unidade só vale para o gráfico diário
        unitKmL.setVisibility(unitVis);
        unitL100.setVisibility(unitVis);
        unitGap.setVisibility(unitVis);
        ui.setPrimary(realBtn, !sim);
        ui.setPrimary(simBtn, sim);
        simStrip.setVisibility(sim ? View.VISIBLE : View.GONE);
        boolean det = detailId != null && page == P_LIST;
        weekPanel.setVisibility(page == P_WEEK ? View.VISIBLE : View.GONE);
        summaryPanel.setVisibility(page == P_SUM ? View.VISIBLE : View.GONE);
        chartsPanel.setVisibility(page == P_CHARTS ? View.VISIBLE : View.GONE);
        listPanel.setVisibility(page == P_LIST && !det ? View.VISIBLE : View.GONE);
        detailPanel.setVisibility(det ? View.VISIBLE : View.GONE);
        applySortUi();
        refreshStatus();
    }

    private void applySortUi() {
        for (int i = 0; i < SORTS.length; i++) {
            String arrow = sortKey == SORTS[i] ? (desc ? " ▼" : " ▲") : "";
            Ui.setTextIfChanged(sortBtn[i], SORT_NAMES[i] + arrow);
            ui.setPrimary(sortBtn[i], sortKey == SORTS[i]);
        }
    }

    private void refreshStatus() {
        Ui.setTextIfChanged(status, exportMsg);   // período e modo já aparecem nos botões e na faixa SIMULADO
    }

    // ---------------------------------------------------------------- dados

    @Override public void onShow() {
        loadedKey = "";
        poll();
    }

    /** 1 Hz: só compara a versão do repositório e o filtro; recalcula somente se mudou. */
    @Override public void onVehicle(VehicleSnapshot s) { poll(); }

    private void poll() {
        if (loading) return;
        TripRepository repo = MyTripService.get().repo();
        long nowMs = System.currentTimeMillis();
        long localDay = (nowMs + TimeZone.getDefault().getOffset(nowMs)) / 86400000L;   // vira à meia-noite local: recalcula as 7 barras
        String key = win + ":" + (repo == null ? -1 : repo.version()) + ":" + sim + ":" + localDay;
        if (key.equals(loadedKey)) return;
        reload(key, repo);
    }

    private void reload(final String key, final TripRepository repo) {
        loading = true;
        final int g = ++gen;
        final TripStats.Window w = win;
        final boolean s = sim;
        final long now = System.currentTimeMillis();
        final TimeZone tz = TimeZone.getDefault();
        bg.execute(() -> {
            Loaded l = new Loaded();
            l.key = key;
            try {
                List<MyTrip> list = new ArrayList<>();
                if (repo == null) l.noRepo = true;
                else if (!s) {   // Simulado: nada é gravado, a lista fica vazia por desenho
                    list = repo.listClosed();
                    l.rErr = repo.readError();
                    l.wErr = repo.writeError();
                }
                l.ledger = CalibrationLedger.entries(host.prefs());
                l.agg = TripStats.aggregate(list, w, now, tz, l.ledger);
                l.rows = TripCostModel.rows(list, l.agg);
                l.daily = DailyEconomy.build(list, now, tz, l.ledger, EcoPolicy.DEFAULT);   // independe do filtro: sempre 7 dias locais
            } catch (RuntimeException e) {
                l.err = e.getClass().getSimpleName();
                l.agg = TripStats.aggregate(new ArrayList<MyTrip>(), w, now, tz, new ArrayList<CalibrationLedger.Entry>());
            }
            if (l.daily == null) l.daily = DailyEconomy.build(new ArrayList<MyTrip>(), now, tz, new ArrayList<CalibrationLedger.Entry>(), EcoPolicy.DEFAULT);
            final Loaded fl = l;
            view().post(() -> {
                loading = false;
                if (g == gen) apply(fl, tz, now);
            });
        });
    }

    private void apply(Loaded l, TimeZone tz, long now) {
        cur = l;
        loadedKey = l.key;
        List<TripCostModel.Card> cs = TripCostModel.cards(l.agg, l.rows);
        for (int i = 0; i < 5; i++) {
            Ui.setTextIfChanged(cardLabel[i], cs.get(i).label);
            Ui.setTextIfChanged(cardValue[i], cs.get(i).value);
            Ui.setTextIfChanged(cardSub[i], cs.get(i).sub);
        }
        charts[0].set(TripCostModel.kmPerLChart(l.agg, tz));
        charts[1].set(TripCostModel.costChart(l.agg, tz));
        charts[2].set(TripCostModel.costByPeriodChart(l.agg));
        charts[3].set(TripCostModel.kmPerDayChart(l.agg, now, tz));
        charts[4].set(TripCostModel.litersByPeriodChart(l.agg));
        charts[5].set(TripCostModel.costPerKmChart(l.agg, tz));
        Ui.setTextIfChanged(notes, notesText(l));
        bindWeek();
        rebuildList();
        if (detailId != null) {
            TripCostModel.Row r = find(detailId);
            if (r == null) { detailId = null; applyUi(); } else showDetail(r);
        }
        refreshStatus();
    }

    private String notesText(Loaded l) {
        if (sim) return TripCostModel.SIM_EMPTY;
        StringBuilder n = new StringBuilder();
        if (l.noRepo) return "Armazenamento de viagens não iniciado.";
        if (l.err != null) return "Falha ao ler as viagens (" + l.err + "). Nada foi alterado.";
        if (l.rErr != null && l.rows.isEmpty()) return "Histórico ilegível no momento (" + l.rErr + "). As viagens não foram apagadas por esta tela.";
        if (l.agg.trips == 0) {
            return "Nenhuma viagem no período (" + TripCostModel.windowLabel(win) + "). A viagem começa com o motor ligado e termina com a ignição desligada.";
        }
        n.append("Período: ").append(TripCostModel.windowLabel(win)).append(" · ").append(l.agg.periodDays).append(l.agg.periodDays == 1 ? " dia" : " dias");
        if (l.agg.kmPerDay != null) n.append(" · média ").append(TripCostModel.km(l.agg.kmPerDay)).append(" km/dia");
        n.append(" · tempo total ").append(TripCostModel.duration(l.agg.durationMs)).append(".\n");
        n.append("km/L e R$/km do período = soma dos km cobertos ÷ soma dos litros (e dos R$ das viagens com custo), nunca média de médias.\n");
        n.append("Litros e R$ são ESTIMATIVAS do OBD (vazão de ar) salvo \"OEM (medido)\". \"~\" = estimado; \"—\" = sem dado ou sem preço (nunca zero).");
        if (l.agg.confidence != TripStats.Confidence.MEDIUM) n.append("\nPrecisão não validada: sem calibração por abastecimento (cheio a cheio) a confiança fica baixa.");
        if (l.rErr != null) n.append("\nLeitura incompleta (").append(l.rErr).append(").");
        if (l.wErr != null) n.append("\nATENÇÃO: a última gravação falhou (").append(l.wErr).append("); a viagem atual pode não estar salva.");
        return n.toString();
    }

    private TripCostModel.Row find(String id) {
        if (cur == null) return null;
        for (TripCostModel.Row r : cur.rows) if (r.trip.id.equals(id)) return r;
        return null;
    }

    // ---------------------------------------------------------------- lista e detalhe

    private void rebuildList() {
        listBox.removeAllViews();
        if (cur == null || cur.rows.isEmpty()) {
            listBox.addView(ui.label(sim ? TripCostModel.SIM_EMPTY : "Sem viagens no período."), ui.margins(ui.matchW(), 8, 8, 0, 0));
            return;
        }
        TimeZone tz = TimeZone.getDefault();
        for (TripCostModel.Row r : TripCostModel.sorted(cur.rows, sortKey, desc)) listBox.addView(listRow(r, tz), ui.margins(ui.matchW(), 0, 0, 0, 4));
    }

    private TextView cell(String s, float w, boolean bold) {
        TextView t = ui.text(s, 16, ui.p.text, bold);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMaxLines(1);
        t.setSingleLine(true);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, w));
        return t;
    }

    private View listRow(final TripCostModel.Row r, TimeZone tz) {
        LinearLayout row = ui.row();
        row.setMinimumHeight(ui.dp(52));
        row.setPadding(ui.dp(10), 0, ui.dp(6), 0);
        row.setBackground(ui.round(Palette.withAlpha(ui.p.text, 14), 12));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> openDetail(r.trip.id));
        row.addView(cell(TripCostModel.shortDateTime(r.pt.startMs, tz), SORT_W[0], true));
        row.addView(cell(r.kmText(), SORT_W[1], false));
        row.addView(cell(r.litersText(), SORT_W[2], false));
        row.addView(cell(r.kmPerLText(), SORT_W[3], false));
        row.addView(cell(r.costText(), SORT_W[4], false));
        TextView c = cell(r.pt.idleOnly ? "marcha lenta" : TripCostModel.confidenceShort(r.pt.confidence), 1.5f, false);
        c.setTextColor(r.pt.confidence == TripStats.Confidence.MEDIUM ? ui.p.text : ui.p.textDim);
        row.addView(c);
        return row;
    }

    private void openDetail(String id) {
        detailId = id;
        TripCostModel.Row r = find(id);
        if (r != null) showDetail(r);
        applyUi();
    }

    private void showDetail(TripCostModel.Row r) {
        TimeZone tz = TimeZone.getDefault();
        Ui.setTextIfChanged(detTitle, "Viagem de " + TripCostModel.dateTime(r.pt.startMs, tz));
        detailBox.removeAllViews();
        for (String line : TripCostModel.detail(r, cur == null ? new ArrayList<CalibrationLedger.Entry>() : cur.ledger, tz)) {
            TextView t = ui.text(line, 16, ui.p.text, false);
            t.setLineSpacing(0, 1.1f);
            detailBox.addView(t, ui.margins(ui.matchW(), 0, 0, 0, 8));
        }
        TextView id = ui.label("ID " + r.trip.id.substring(0, Math.min(8, r.trip.id.length())) + " · valores são estimativas do OBD salvo OEM (medido)");
        id.setTextSize(13);
        detailBox.addView(id, ui.matchW());
    }

    private void confirmDelete() {
        final String id = detailId;
        if (id == null) return;
        new android.app.AlertDialog.Builder(host)
                .setTitle("Excluir viagem?")
                .setMessage("A viagem e seus trechos serão apagados deste aparelho. Isso não pode ser desfeito.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Excluir", (d, w) -> deleteTrip(id))
                .show();
    }

    private void deleteTrip(final String id) {
        final TripRepository repo = MyTripService.get().repo();
        if (repo == null) return;
        detailId = null;
        exportMsg = "Excluindo…";
        applyUi();
        bg.execute(() -> {
            repo.delete(id);
            view().postDelayed(() -> { exportMsg = "viagem excluída"; loadedKey = ""; applyUi(); poll(); }, 600);
        });
    }

    // ---------------------------------------------------------------- CSV

    private void export() {
        if (sim || cur == null || cur.rows.isEmpty()) {
            exportMsg = sim ? "simulado não é exportado" : "nenhuma viagem para exportar";
            refreshStatus();
            return;
        }
        final List<MyTrip> trips = TripCostModel.exportTrips(cur.rows);
        final long now = System.currentTimeMillis();
        final TimeZone tz = TimeZone.getDefault();
        final String name = TripCostModel.csvName(win, now, tz);
        final List<CalibrationLedger.Entry> ledger = cur.ledger;
        exportMsg = "exportando…";
        refreshStatus();
        final View v = view();
        new Thread(() -> {
            final String msg = writeCsv(TripCsv.build(trips, tz, ledger), name, trips.size());
            v.post(() -> { exportMsg = msg; refreshStatus(); });
        }, "tripcost-csv").start();
    }

    /** Mesma regra de {@code MyTripService.exportCsv}: /sdcard/308os/viagens se já gravável (sem pedir permissão), senão a pasta do app. */
    private String writeCsv(String csv, String name, int n) {
        File shared = new File(new File(android.os.Environment.getExternalStorageDirectory(), "308os"), "viagens");
        File own = host.getExternalFilesDir(null);
        File[] dirs = {shared, own == null ? null : new File(own, "viagens")};
        for (File d : dirs) {
            if (d == null) continue;
            try {
                if (!d.isDirectory() && !d.mkdirs()) continue;
                File f = new File(d, name);
                FileOutputStream o = new FileOutputStream(f);
                try {
                    o.write(new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF});   // BOM: o Excel abre em UTF-8
                    o.write(csv.getBytes(StandardCharsets.UTF_8));
                    o.getFD().sync();
                } finally {
                    o.close();
                }
                return n + " viagem(ns) exportadas para " + f.getAbsolutePath();
            } catch (IOException | SecurityException e) {
                // tenta a próxima pasta
            }
        }
        return "não foi possível gravar o CSV";
    }
}
