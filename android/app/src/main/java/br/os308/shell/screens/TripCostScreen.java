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
import br.os308.shell.vehicle.BoardFeed;
import br.os308.shell.vehicle.CalibrationLedger;
import br.os308.shell.vehicle.CarDiary;
import br.os308.shell.vehicle.DailyEconomy;
import br.os308.shell.vehicle.EcoPolicy;
import br.os308.shell.vehicle.FuelLog;
import br.os308.shell.vehicle.MyTrip;
import br.os308.shell.vehicle.MyTripService;
import br.os308.shell.vehicle.TripCsv;
import br.os308.shell.vehicle.TripPurge;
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
    /** Rótulo curto da pílula de cada gráfico (mesmos índices de {@link #charts}). */
    private static final String[] CHART_CHIP = {"km/L", "R$ viagem", "R$ período", "km/dia", "Litros", "R$/km"};
    private static final String[] WK_LABELS = {"Consumo 7 dias", "Distância", "Combustível", "Custo conhecido", "Viagens"};
    private static final String WK_HINT = "Toque numa barra para ver os detalhes do dia.";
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
    private TextView diary;   // C24: caderno de abastecimentos do mês (preço manual) × mês anterior
    private final TextView[] cardLabel = new TextView[5], cardValue = new TextView[5], cardSub = new TextView[5];
    private final TripCostChart[] charts = new TripCostChart[6];
    private final boolean[] chartHas = new boolean[6];
    private final TextView[] chartChip = new TextView[6];
    private FrameLayout chartBox;
    private LinearLayout chartPick;
    private TextView chartEmpty;
    private int chartSel = -1;   // índice (de charts) do gráfico principal; -1 = ainda não escolhido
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

    private LinearLayout filterRow, pageRow;   // fileira de período/modo/CSV e fileira de visões/unidade
    private boolean modeInPageRow;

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
        filterRow = r1;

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
        r2.addView(unitKmL, btnLp(72));
        r2.addView(unitL100, btnLp(106));
        simStrip = ui.chip("SIMULADO", 0xFFFFFFFF, 0xFF8E2DA8);
        simStrip.setVisibility(View.GONE);
        r2.addView(simStrip, ui.wrap());
        status = ui.label("");
        status.setTextSize(14);   // só mensagens (exportação/exclusão); período e modo já estão nos botões
        status.setMaxLines(2);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        sl.leftMargin = ui.dp(8);
        r2.addView(status, sl);
        pageRow = r2;
        root.addView(r2, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(48)), 0, 2, 0, 0));

        FrameLayout content = new FrameLayout(ui.ctx());
        weekPanel = scroll(buildWeek());
        summaryPanel = scroll(buildSummary());
        chartsPanel = buildCharts();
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
        weekDetail.setMinLines(1);
        weekDetail.setMaxLines(2);
        weekDetail.setEllipsize(android.text.TextUtils.TruncateAt.END);
        p.addView(weekDetail, ui.margins(ui.matchW(), 0, 6, 0, 0));
        p.addView(row, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(84)), 0, 6, 0, 0));   // 5 KPIs de mesma largura abaixo do gráfico
        TextView foot = ui.label("Caixa vazia = sem viagem ou sem km coberto, não zero. Sempre os 7 últimos dias.");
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
            cardValue[i] = ui.text(TripCostModel.DASH, 34, ui.p.text, true);
            cardValue[i].setMaxLines(1);
            cardSub[i] = ui.label("");
            cardSub[i].setTextSize(13);
            cardSub[i].setMaxLines(3);
            t.addView(cardLabel[i]);
            t.addView(cardValue[i]);
            t.addView(cardSub[i]);
            row.addView(t, ui.margins(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f), 0, 0, i == 4 ? 0 : 8, 0));
        }
        p.addView(row, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(120)));
        diary = ui.text("", 15, ui.p.text, false);   // C24: diário do mês, antes das notas do período
        diary.setLineSpacing(0, 1.15f);
        p.addView(diary, ui.margins(ui.matchW(), 0, 12, 0, 4));
        notes = ui.text("", 15, ui.p.text, false);
        notes.setLineSpacing(0, 1.15f);
        p.addView(notes, ui.margins(ui.matchW(), 0, 12, 0, 8));
        return p;
    }

    /**
     * Um gráfico principal grande + seletor (uma fileira de pílulas, uma por gráfico com dado). Substitui a grade 2x2 ilegível:
     * o gráfico escolhido ocupa toda a área útil, com eixos e rótulos em tamanho de leitura.
     */
    private View buildCharts() {
        LinearLayout p = ui.col();
        for (int i = 0; i < charts.length; i++) charts[i] = new TripCostChart(ui.ctx(), ui);
        chartBox = new FrameLayout(ui.ctx());
        p.addView(chartBox, Ui.vweight(1f));
        chartEmpty = ui.label("Sem dados de gráfico no período.");
        chartEmpty.setTextSize(16);
        chartEmpty.setVisibility(View.GONE);
        p.addView(chartEmpty, ui.margins(ui.matchW(), 4, 4, 0, 0));
        TextView note = ui.label("Sem barra/linha = sem dado, não zero. Últimos " + TripCostModel.MAX_POINTS + " pontos.");
        note.setTextSize(13);
        note.setSingleLine(true);
        note.setEllipsize(android.text.TextUtils.TruncateAt.END);
        p.addView(note, ui.margins(ui.matchW(), 4, 4, 0, 0));
        chartPick = ui.row();
        chartPick.setGravity(Gravity.CENTER_VERTICAL);
        for (int k = 0; k < CHART_ORDER.length; k++) {   // pílulas na ordem de importância
            final int idx = CHART_ORDER[k];
            chartChip[idx] = seg(CHART_CHIP[idx], v -> { chartSel = idx; layoutCharts(); });
            chartChip[idx].setSingleLine(true);
            chartPick.addView(chartChip[idx], ui.margins(new LinearLayout.LayoutParams(0, ui.dp(48), 1f), 0, 0, k == CHART_ORDER.length - 1 ? 0 : 6, 0));
        }
        p.addView(chartPick, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(48)), 0, 4, 0, 0));
        return p;
    }

    /** Mostra o gráfico escolhido (ou o primeiro com dado, na ordem de {@link #CHART_ORDER}); chamado só ao carregar/trocar de gráfico. */
    private void layoutCharts() {
        int first = -1;
        for (int idx : CHART_ORDER) if (chartHas[idx]) { first = idx; break; }
        if (chartSel < 0 || chartSel >= charts.length || !chartHas[chartSel]) chartSel = first;   // escolhido sem dado: cai no primeiro com dado
        chartBox.removeAllViews();
        if (chartSel >= 0) chartBox.addView(charts[chartSel], Ui.fill());
        chartEmpty.setVisibility(chartSel < 0 ? View.VISIBLE : View.GONE);
        int n = 0;
        for (int idx : CHART_ORDER) {
            chartChip[idx].setVisibility(chartHas[idx] ? View.VISIBLE : View.GONE);
            ui.setPrimary(chartChip[idx], idx == chartSel);
            if (chartHas[idx]) n++;
        }
        chartPick.setVisibility(n > 1 ? View.VISIBLE : View.GONE);   // um único gráfico: sem seletor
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
        TextView conf = seg("Confiança", null);   // mesma pílula dos outros cabeçalhos; não ordena (só rótulo)
        conf.setClickable(false);
        conf.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        head.addView(conf, new LinearLayout.LayoutParams(0, ui.dp(48), 1.5f));
        p.addView(head, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(48)));
        listBox = ui.col();
        ScrollView ls = new ScrollView(ui.ctx());
        ls.addView(listBox, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        // inset inferior ≥ altura do degradê/selo "mais": a última linha rola para fora do degradê e fica inteira (clipToPadding=false)
        ls.setClipToPadding(false);
        ls.setPadding(0, 0, 0, ui.dp(56));
        p.addView(br.os308.shell.widget.ScrollHint.wrap(ui, ls), Ui.vweight(1));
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
        placeMode(page == P_WEEK);
        ui.setPrimary(realBtn, !sim);
        ui.setPrimary(simBtn, sim);
        simStrip.setVisibility(sim ? View.VISIBLE : View.GONE);
        boolean det = detailId != null && page == P_LIST;
        weekPanel.setVisibility(page == P_WEEK ? View.VISIBLE : View.GONE);
        summaryPanel.setVisibility(page == P_SUM ? View.VISIBLE : View.GONE);
        chartsPanel.setVisibility(page == P_CHARTS ? View.VISIBLE : View.GONE);
        listPanel.setVisibility(page == P_LIST && !det ? View.VISIBLE : View.GONE);
        detailPanel.setVisibility(det ? View.VISIBLE : View.GONE);
        if (page == P_SUM) bindDiary();   // C24: trocar para o Resumo mostra o mês imediatamente
        applySortUi();
        refreshStatus();
    }

    /**
     * Guia Diário: o período não se aplica (sempre 7 dias locais) e o CSV é da lista; então a fileira de filtros some e Real/Simulado
     * sobe para a fileira das visões. Um só nível de botões, mais altura para o gráfico. Move as mesmas views (nada de recriar).
     */
    private void placeMode(boolean inPageRow) {
        filterRow.setVisibility(inPageRow ? View.GONE : View.VISIBLE);
        if (inPageRow == modeInPageRow) return;
        modeInPageRow = inPageRow;
        ((LinearLayout) realBtn.getParent()).removeView(realBtn);
        ((LinearLayout) simBtn.getParent()).removeView(simBtn);
        if (inPageRow) {
            int at = pageRow.indexOfChild(simStrip);   // antes do selo SIMULADO
            pageRow.addView(realBtn, at, btnLp(76));   // larguras enxutas: a fileira única tem de caber em ~996 dp com o selo SIMULADO
            pageRow.addView(simBtn, at + 1, btnLp(108));
        } else {
            int at = filterRow.indexOfChild(exportBtn) - 1;   // antes do espaçador que empurra o CSV à direita
            filterRow.addView(realBtn, at, btnLp(80));
            filterRow.addView(simBtn, at + 1, btnLp(112));
        }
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
        if (page == P_SUM) bindDiary();   // C24: o mês corrente segue o hodômetro real ao vivo (barato: <= 120 lançamentos)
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
        TripCostModel.ChartSpec[] specs = {TripCostModel.kmPerLChart(l.agg, tz), TripCostModel.costChart(l.agg, tz), TripCostModel.costByPeriodChart(l.agg),
                TripCostModel.kmPerDayChart(l.agg, now, tz), TripCostModel.litersByPeriodChart(l.agg), TripCostModel.costPerKmChart(l.agg, tz)};
        for (int i = 0; i < 6; i++) {
            charts[i].set(specs[i]);
            chartHas[i] = specs[i].hasData();
        }
        layoutCharts();
        Ui.setTextIfChanged(notes, notesText(l));
        bindWeek();
        bindDiary();   // C24: também no fim da leitura (abrir a tela mostra o mês sem esperar o tick de 1 s)
        rebuildList();
        if (detailId != null) {
            TripCostModel.Row r = find(detailId);
            if (r == null) { detailId = null; applyUi(); } else showDetail(r);
        }
        refreshStatus();
    }

    /**
     * C24: caderno de abastecimentos do mês corrente contra o mês anterior. Custo REAL dos preços DIGITADOS (nunca
     * estimado; o card "Custo por km" acima vem das viagens, este do que foi pago no posto); a janela de km vem dos
     * hodômetros dos lançamentos, esticada até o hodômetro REAL atual. Simulado não é gravado: não há diário.
     */
    private void bindDiary() {
        if (diary == null) return;
        if (sim) { Ui.setTextIfChanged(diary, TripCostModel.SIM_EMPTY); return; }
        FuelLog log = BoardFeed.get().fuelLog();
        if (log == null) { Ui.setTextIfChanged(diary, "Abastecimentos: armazenamento não iniciado."); return; }
        long now = System.currentTimeMillis();
        Ui.setTextIfChanged(diary, CarDiary.month(log.entries(), now, TimeZone.getDefault(),
                BoardFeed.get().model().odometerKm(now)).text());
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
        n.append("Período: ").append(TripCostModel.windowLabel(win));
        if (win == TripStats.Window.ALL) n.append(" (").append(l.agg.periodDays).append(l.agg.periodDays == 1 ? " dia)" : " dias)");
        if (l.agg.kmPerDay != null) n.append(" · média ").append(TripCostModel.km(l.agg.kmPerDay)).append(" km/dia");
        n.append(" · tempo total ").append(TripCostModel.duration(l.agg.durationMs)).append(".\n");
        n.append("km/L = Σkm cobertos ÷ Σlitros · litros e R$ estimados pelo OBD (salvo OEM) · ~ estimado · — sem dado.");
        if (l.agg.confidence != TripStats.Confidence.MEDIUM) n.append(" Confiança baixa: falta calibração por abastecimento.");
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
                .setMessage("A viagem e seus trechos serão apagados deste aparelho. Isso não pode ser desfeito. "
                        + "A viagem em andamento nunca é apagada.")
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
            TripPurge.Result r = repo.deleteClosed(Collections.singletonList(id));   // exclusão transacional de viagem FECHADA
            view().post(() -> {
                // resultado REAL (recusada pelo dono do banco, não encontrada ou em andamento): nunca "excluída" no escuro
                exportMsg = r.ok() && r.removed > 0 ? (r.removed == 1 ? "1 viagem apagada" : r.removed + " viagens apagadas")
                        : "Exclusão não concluída: " + (r.error != null ? r.error : "viagem não encontrada ou em andamento");
                refreshStatus();
                poll();   // a versão do repositório sobe: a tela recalcula sozinha
            });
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
