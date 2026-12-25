package br.os308.shell.screens;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Palette;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.core.UiTokens;
import br.os308.shell.vehicle.BoardFeed;
import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.CalibrationLedger;
import br.os308.shell.vehicle.CarDiary;
import br.os308.shell.vehicle.DailyEconomy;
import br.os308.shell.vehicle.EcoPolicy;
import br.os308.shell.vehicle.FuelLog;
import br.os308.shell.vehicle.MyTrip;
import br.os308.shell.vehicle.MyTripRecorder;
import br.os308.shell.vehicle.MyTripService;
import br.os308.shell.vehicle.SqliteTripRepository;
import br.os308.shell.vehicle.TripBackup;
import br.os308.shell.vehicle.TripCsv;
import br.os308.shell.vehicle.TripHistory;
import br.os308.shell.vehicle.TripPurge;
import br.os308.shell.vehicle.TripRepository;
import br.os308.shell.vehicle.TripStats;
import br.os308.shell.vehicle.TripSummaries;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.Icon;
import br.os308.shell.widget.TripPresenter;

/**
 * "Viagens" (C34): a tela ÚNICA do app — as antigas "Minhas viagens" e "Viagens e Custos" mostravam quase o mesmo e
 * viraram uma, com as páginas Viagem atual | Lista | Resumo | Gráficos. A rota antiga "tripcost" continua valendo
 * ({@link #isOldRoute}): abre os Gráficos (no "Diário", o que ela mostrava ao abrir; o resto está a um toque). A Trip A/B do painel segue SEPARADA
 * (TripAbScreen: é do computador original, não do app).
 *
 * <p>Viagem atual: gravada pelo 308 OS (início com a ignição, detalhe com gráfico por trecho e CSV). Lista: histórico
 * com a purga do C29 (marcadas/data/mês/tudo, desfazer de 30 s) e ordenação por data/km/litros/km-L/custo. Resumo:
 * cartões do período (Hoje|7|30|Tudo), diário de abastecimentos (C24), KPIs dos últimos 7 dias e resumos por
 * dia/semana/mês. Gráficos: o diário de 7 barras (o toque mostra o dia: km, km/L e custo) e os 6 gráficos por
 * viagem/período — tocar numa barra mostra o que ela é; deslizar muda o período. Combustível e custo são ESTIMATIVAS
 * do OBD salvo "OEM (medido)"; "—" = sem dado suficiente; "~" = estimado. Dado simulado nunca é gravado nem somado.
 * Alvos de toque >= 48 dp.
 */
public final class HistoryScreen extends Screen {
    // ---------------------------------------------------------------- roteamento puro (JVM: ViagensRoutesTest)

    /** Páginas da tela única; Lista, Resumo e Gráficos carregam o conteúdo das duas telas antigas (C34). */
    public static final int PAGE_CURRENT = 0, PAGE_LIST = 1, PAGE_SUM = 2, PAGE_CHARTS = 3;
    public static final String[] PAGES = {"Viagem atual", "Lista", "Resumo", "Gráficos"};

    /** Rota que deixou de ser tela própria (C34): "Viagens e Custos" virou página desta tela. */
    public static boolean isOldRoute(String route) { return TripCostScreen.ROUTE.equals(route); }

    /** Tela que atende a rota: a antiga "Viagens e Custos" cai na tela única Viagens; as demais rotas seguem inalteradas. */
    public static String routeScreen(String route) { return isOldRoute(route) ? TripCostScreen.TARGET_SCREEN : route; }

    /** Página de abertura da rota (-1 = mantém a última): a antiga "Viagens e Custos" abria no Diário de 7 barras, hoje o 1º gráfico. */
    public static int routePage(String route) { return isOldRoute(route) ? PAGE_CHARTS : -1; }

    /** Página de abertura (JVM): pedido da Home ("Detalhes" -> Viagem atual) vence; senão a página da rota; senão a última usada. */
    public static int openingPage(boolean wantCurrent, int routePage, int fallback) {
        if (wantCurrent) return PAGE_CURRENT;
        return routePage >= 0 ? routePage : fallback;
    }

    /** Janela seguinte/anterior do deslize no gráfico (C34): Hoje | 7 dias | 30 dias | Tudo, SEM dar a volta nas pontas. */
    public static TripStats.Window stepWindow(TripStats.Window cur, int dir) {
        int at = -1;
        for (int i = 0; i < WINS.length; i++) if (WINS[i] == cur) { at = i; break; }
        int next = at + (dir > 0 ? 1 : -1);
        return at < 0 || next < 0 || next >= WINS.length ? cur : WINS[next];
    }

    /** Pedido da Home ("Detalhes" de Minha viagem): a próxima abertura vai direto para a página Viagem atual. */
    private static volatile boolean wantCurrent;
    private static String pendingRoute;   // rota antiga usada na abertura (só a thread principal escreve/lê)

    public static void requestCurrent() { wantCurrent = true; }

    /** Abertura vinda da rota antiga (MainActivity.show): decide a página inicial no próximo {@link #onShow}. */
    public static void openFromRoute(String route) { pendingRoute = route; }

    // ---------------------------------------------------------------- estado

    private static final TripStats.Window[] WINS = {TripStats.Window.TODAY, TripStats.Window.DAYS_7, TripStats.Window.DAYS_30, TripStats.Window.ALL};
    private static final TripCostModel.SortKey[] SORTS = {TripCostModel.SortKey.DATE, TripCostModel.SortKey.KM, TripCostModel.SortKey.LITERS,
            TripCostModel.SortKey.KM_PER_L, TripCostModel.SortKey.COST};
    private static final String[] SORT_NAMES = {"Data", "km", "Litros", "km/L", "R$"};
    private static final String[] WK_LABELS = {"Consumo 7 dias", "Distância", "Combustível", "Custo conhecido", "Viagens"};
    private static final int CHART_DAILY = -1;   // "Diário" no seletor de gráficos: as 7 barras diárias
    /** Ordem de exibição das pílulas: o diário primeiro, tendência e custo antes, uso por último. */
    private static final int[] CHART_ORDER = {CHART_DAILY, 0, 2, 1, 5, 3, 4};
    private static final String[] CHART_CHIP = {"km/L", "R$ viagem", "R$ período", "km/dia", "Litros", "R$/km"};
    private static final String TAP_HINT = "Toque numa barra para ver os detalhes; deslize para mudar o período (Hoje · 7 · 30 · Tudo).";
    private static final String DAILY_HINT = "Toque numa barra para ver os detalhes do dia.";
    private static final String DAILY_NOTE = "Caixa vazia = sem viagem ou sem km coberto, não zero. Sempre os 7 últimos dias.";
    private static final String SEG_HINT = "Toque numa barra para ver o trecho (km/L estimado e cobertura).";

    private final SimpleDateFormat dayFmt = new SimpleDateFormat("dd/MM HH:mm", Locale.ROOT), hourFmt = new SimpleDateFormat("HH:mm", Locale.ROOT),
            fullFmt = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ROOT);
    private final Date tmp = new Date();
    private int sub = PAGE_CURRENT, period;
    private String detailId;

    private Ui.Choice pageSel, perSel, winSel, simSel, unitSel;
    private TextView undoBtn, exportBtn, status, simStrip;
    private LinearLayout winRow;
    private FrameLayout content;
    private View curPanel, listPanel, sumPanel, chartsPanel, detailPanel;
    // viagem atual
    private final TextView[] cur = new TextView[8];
    private TextView curStatus, curQuality, endBtn;
    private View curEmpty, curBig, curRest;
    // lista (histórico + ordenação)
    private LinearLayout histBox;
    private TextView histInfo;
    private String histSig = "";
    private long histVer = -1;
    private List<CalibrationLedger.Entry> rowLedger = Collections.emptyList();   // confiança do consumo das linhas
    private final TextView[] sortBtn = new TextView[SORTS.length];
    private TripCostModel.SortKey sortKey = TripCostModel.SortKey.DATE;
    private boolean desc = true;
    // resumo (cartões, diário, notas, 7 dias) e resumos por dia/semana/mês
    private final TextView[] cardLabel = new TextView[5], cardValue = new TextView[5], cardSub = new TextView[5];
    private final TextView[] wkLabel = new TextView[5], wkValue = new TextView[5], wkSub = new TextView[5];
    private TextView diary, notes, weekTrend;
    private LinearLayout sumBox;
    private String sumSig = "", sumVerKey = "";
    // gráficos
    private final TripCostChart[] charts = new TripCostChart[6];
    private final boolean[] chartHas = new boolean[6];
    private final TextView[] chartChip = new TextView[CHART_ORDER.length];   // posição de CHART_ORDER (índice + 1)
    private FrameLayout chartBox;
    private LinearLayout chartPick;
    private DailyConsumptionChart dayChart;
    private TextView pointDetail, chartNote;
    private int chartSel = CHART_DAILY;
    // detalhe de uma viagem
    private final TextView[] det = new TextView[8];
    private TextView detTitle, detInfo, detExtra, detChartNote, segInfo, delBtn;
    private TripBarChart chart;
    private List<CalibrationLedger.Entry> segLedger = Collections.emptyList();

    // ---- apagar histórico (C29): marcar linhas e purgar por marcadas/data/mês/tudo, com desfazer de 30 s
    /** Segurar 1,5 s confirma; "Desfazer" fica por 30 s; a cópia de segurança espera até 8 s. */
    private static final long HOLD_MS = 1500, UNDO_MS = 30_000, BACKUP_TIMEOUT_MS = 8000;
    private boolean selMode;
    private final LinkedHashSet<String> marked = new LinkedHashSet<>();
    private volatile boolean lastMoving;   // carro em movimento no último snapshot: a purga só dispara parado
    private TextView selectBtn, markedBtn, beforeBtn, monthBtn, allBtn, exitBtn;
    /** Pacote de desfazer (viagem + trechos ANTES de apagar); a exclusão das cópias fica pendente até o fim dos 30 s. */
    private final ArrayList<UndoEntry> undoPkg = new ArrayList<>();
    private boolean undoDelCopies;
    private volatile int undoGen;   // geração do ciclo apagar/desfazer: invalida o fim dos 30 s de ciclos antigos
    private String histMsg = "";   // mensagem da purga: só no status da tela (nunca em log, caixa-preta ou exportação)
    private boolean histMsgWarn;

    /** Viagem + trechos tal como estavam antes da exclusão: o pacote de desfazer vive só na memória da UI. */
    private static final class UndoEntry {
        final MyTrip trip;
        final List<br.os308.shell.vehicle.TripSegment> segs;
        UndoEntry(MyTrip t, List<br.os308.shell.vehicle.TripSegment> s) { trip = t; segs = s; }
    }

    // ---- agregados por período (ex-tela "Viagens e Custos")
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

    private TripStats.Window win = TripStats.Window.DAYS_30;
    private DailyConsumptionModel.Unit unit = DailyConsumptionModel.Unit.KMPL;
    private boolean sim;
    private volatile boolean loading;
    private int gen;
    private String loadedKey = "";
    private Loaded stats;
    private String exportMsg = "";

    private static final String[] CUR_LABELS = {"Distância", "Duração", "Em movimento", "Parado", "Consumo médio", "Combustível", "Vel. média", "Custo"};
    private static final String[] CUR_UNITS = {"km", "", "", "", "km/L", "L", "km/h", ""};
    private static final String[] WEEKDAY = {"dom", "seg", "ter", "qua", "qui", "sex", "sáb"};

    public HistoryScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Viagens"; }

    // ---------------------------------------------------------------- construção

    private TextView seg(String label, View.OnClickListener l) {
        TextView b = ui.button(label, false, l);
        ui.scaleText(b, 16);
        b.setMinHeight(ui.dp(48));
        b.setPadding(ui.dp(14), ui.dp(6), ui.dp(14), ui.dp(6));
        return b;
    }

    private LinearLayout.LayoutParams btnLp(int widthDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(widthDp == 0 ? 0 : ui.dp(widthDp), ui.dp(48), widthDp == 0 ? 1f : 0f);
        lp.rightMargin = ui.dp(8);
        return lp;
    }

    private LinearLayout tile(String label, String unit, TextView[] out, int i) {
        LinearLayout t = ui.col();
        t.setBackground(ui.round(Palette.withAlpha(ui.p.text, 14), 12));
        t.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
        t.addView(ui.label(label + (unit.isEmpty() ? "" : " (" + unit + ")")));
        // na Viagem atual, distância, duração e consumo são os protagonistas
        float size = out != cur ? 32 : i == 0 || i == 1 || i == 4 ? 48 : 28;
        out[i] = ui.text("—", size, ui.p.text, true);
        t.addView(out[i]);
        return t;
    }

    private LinearLayout tilesRow(TextView[] out, int from) {
        return selectedTilesRow(out, from, from + 1, from + 2, from + 3);
    }

    private LinearLayout selectedTilesRow(TextView[] out, int... indexes) {
        LinearLayout r = ui.row();
        for (int n = 0; n < indexes.length; n++) {
            int i = indexes[n];
            r.addView(tile(CUR_LABELS[i], CUR_UNITS[i], out, i), ui.margins(Ui.weight(1f), 0, 0, n == indexes.length - 1 ? 0 : 8, 0));
        }
        return r;
    }

    /** Painel alto: rola em vez de cortar o texto em 1024x600. */
    private View scroll(View card) {
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(card, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        return sv;
    }

    @Override
    protected View build() {
        LinearLayout root = ui.col();
        LinearLayout top = ui.row();
        top.setGravity(Gravity.CENTER_VERTICAL);
        pageSel = ui.choice(PAGES, sub, this::setSub);
        top.addView(pageSel.view, new LinearLayout.LayoutParams(ui.dp(580), LinearLayout.LayoutParams.WRAP_CONTENT));
        top.addView(new View(ui.ctx()), Ui.weight(1f));
        undoBtn = seg("Desfazer", v -> undoPurge());
        undoBtn.setVisibility(View.GONE);   // aparece por 30 s depois de apagar histórico (C29)
        top.addView(undoBtn, ui.margins(new LinearLayout.LayoutParams(ui.dp(140), ui.dp(48)), 0, 0, 8, 0));
        exportBtn = seg("Exportar CSV", v -> export());
        top.addView(exportBtn, new LinearLayout.LayoutParams(ui.dp(170), ui.dp(48)));
        root.addView(top, ui.matchW());

        winRow = ui.row();   // período e modo: só valem para Resumo e Gráficos (a lista é o histórico inteiro)
        winRow.setGravity(Gravity.CENTER_VERTICAL);
        String[] wins = new String[WINS.length];
        for (int i = 0; i < WINS.length; i++) wins[i] = TripCostModel.windowLabel(WINS[i]);
        winSel = ui.choice(wins, -1, w -> { win = WINS[w]; detailId = null; applyUi(); pollTripStats(); });
        winRow.addView(winSel.view, new LinearLayout.LayoutParams(ui.dp(360), LinearLayout.LayoutParams.WRAP_CONTENT));
        simSel = ui.choice(new String[] {"Real", "Simulado"}, -1, i -> { sim = i == 1; detailId = null; applyUi(); pollTripStats(); });
        winRow.addView(simSel.view, ui.margins(new LinearLayout.LayoutParams(ui.dp(230), LinearLayout.LayoutParams.WRAP_CONTENT), 10, 0, 0, 0));
        simStrip = ui.simPill();
        simStrip.setVisibility(View.GONE);
        winRow.addView(simStrip, ui.margins(ui.wrap(), 8, 0, 0, 0));
        winRow.addView(new View(ui.ctx()), Ui.weight(1f));
        unitSel = ui.choice(new String[] {"km/L", "L/100 km"}, -1,   // a unidade só vale para o gráfico diário
                i -> setUnit(i == 0 ? DailyConsumptionModel.Unit.KMPL : DailyConsumptionModel.Unit.L100));
        winRow.addView(unitSel.view, new LinearLayout.LayoutParams(ui.dp(220), LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(winRow, ui.margins(ui.matchW(), 0, 4, 0, 0));

        status = ui.label("");
        ui.scaleText(status, 16);
        status.setMaxLines(2);
        root.addView(status, ui.margins(ui.matchW(), 4, 2, 0, 2));

        content = new FrameLayout(ui.ctx());
        curPanel = buildCurrent();
        listPanel = buildList();
        sumPanel = scroll(buildSummary());
        chartsPanel = buildCharts();
        detailPanel = buildDetail();
        for (View v : new View[] {curPanel, listPanel, sumPanel, chartsPanel, detailPanel}) content.addView(v, Ui.fill());
        root.addView(content, ui.margins(Ui.vweight(1), 0, 8, 0, 0));
        applyUi();
        return root;
    }

    private View buildCurrent() {
        LinearLayout card = ui.card();
        LinearLayout p = ui.col();
        curEmpty = ui.empty(Icon.Kind.ROUTE, "Nenhuma viagem em andamento", "A viagem começa quando a ignição é ligada.");
        p.addView(curEmpty, ui.matchW());
        curBig = selectedTilesRow(cur, 0, 1, 4);
        p.addView(curBig, ui.matchW());
        curStatus = ui.text("", 16, ui.p.text, true);
        p.addView(curStatus, ui.margins(ui.matchW(), 0, 10, 0, 0));
        LinearLayout rest = ui.col();
        curQuality = ui.text("", 16, ui.p.text, false);
        curQuality.setMaxLines(3);
        rest.addView(curQuality, ui.margins(ui.matchW(), 0, 4, 0, 0));
        LinearLayout head = ui.row();
        head.addView(ui.section("Detalhes da viagem"), Ui.weight(1f));
        endBtn = seg("Encerrar Minha viagem", v -> {
            MyTripRecorder r = MyTripService.get().recorder();
            if (r != null) r.finish(System.currentTimeMillis());
            refreshCurrent();
        });
        head.addView(endBtn, new LinearLayout.LayoutParams(ui.dp(260), ui.dp(48)));
        rest.addView(head, ui.margins(ui.matchW(), 0, 8, 0, 8));
        rest.addView(selectedTilesRow(cur, 2, 3, 5, 6, 7), ui.matchW());
        curRest = rest;
        p.addView(rest, ui.matchW());
        p.addView(ui.details("Como a viagem é gravada", () -> ui.label(
                "A viagem começa com a ignição ligada e termina com a ignição desligada (ou a queda de energia da central, "
                + "que fecha a viagem no último checkpoint). Parar no trânsito ou perder o OBD NÃO encerra. "
                + "Consumo = km com dado ÷ litros desses km (nunca média de instantâneos).")), ui.matchW());
        card.addView(scroll(p), Ui.vweight(1));
        return card;
    }

    /** Lista = o antigo Histórico: purga C29 + linhas com km/L, litros, custo, cobertura e confiança, ordenáveis. */
    private View buildList() {
        LinearLayout p = ui.card();
        histInfo = ui.label("");
        ui.scaleText(histInfo, 16);
        p.addView(histInfo, ui.margins(ui.matchW(), 0, 0, 0, 6));
        // fileira de controles do apagar histórico (C29): fora do modo só "Selecionar"; dentro, os atalhos e "Sair"
        LinearLayout ctl = ui.row();
        selectBtn = seg("Selecionar", v -> setSelMode(true));
        markedBtn = seg("Marcadas (0)", v -> purgeMarked());
        beforeBtn = seg("Antes de…", v -> pickBefore());
        monthBtn = seg("Um mês…", v -> pickMonth());
        allBtn = seg("Tudo", v -> confirmPlan(new TripPurge.Spec()));   // Spec padrão = ALL
        exitBtn = seg("Sair", v -> setSelMode(false));
        ctl.addView(selectBtn, btnLp(150));
        ctl.addView(markedBtn, btnLp(160));
        ctl.addView(beforeBtn, btnLp(140));
        ctl.addView(monthBtn, btnLp(140));
        ctl.addView(allBtn, btnLp(110));
        ctl.addView(exitBtn, btnLp(110));
        p.addView(ctl, ui.margins(ui.matchW(), 0, 0, 0, 6));
        layoutHistCtl();
        // ordenação da lista (ex-tela "Viagens e Custos"): mesmo toque repete invertendo
        LinearLayout srow = ui.row();
        for (int i = 0; i < SORTS.length; i++) {
            final int k = i;
            sortBtn[i] = seg(SORT_NAMES[i], v -> {
                if (sortKey == SORTS[k]) desc = !desc;
                else { sortKey = SORTS[k]; desc = true; }
                applySortUi();
                histVer = -1;   // a versão do banco não mudou, mas a ORDEM das linhas mudou: força reconstruir
                refreshHistory();
            });
            srow.addView(sortBtn[i], btnLp(i == 0 ? 110 : 90));
        }
        srow.addView(new View(ui.ctx()), Ui.weight(1f));
        p.addView(srow, ui.margins(ui.matchW(), 0, 0, 0, 6));
        applySortUi();
        histBox = ui.col();
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(histBox);
        p.addView(sv, Ui.vweight(1));
        return p;
    }

    /** Resumo = cartões do período + diário (C24) + notas + KPIs dos 7 dias + resumos por dia/semana/mês (ex-"Resumos"). */
    private View buildSummary() {
        LinearLayout p = ui.col();
        LinearLayout row = ui.row();
        for (int i = 0; i < 5; i++) {
            LinearLayout t = ui.col();
            t.setBackground(ui.cardBg(ui.p.surface));
            t.setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8));
            cardLabel[i] = ui.label("");
            ui.scaleText(cardLabel[i], 14);
            cardValue[i] = ui.text(TripCostModel.DASH, 34, ui.p.text, true);
            cardValue[i].setMaxLines(1);
            cardSub[i] = ui.label("");
            ui.scaleText(cardSub[i], 14);
            cardSub[i].setMaxLines(3);
            t.addView(cardLabel[i]);
            t.addView(cardValue[i]);
            t.addView(cardSub[i]);
            row.addView(t, ui.margins(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f), 0, 0, i == 4 ? 0 : 8, 0));
        }
        row.setMinimumHeight(ui.dp(120));
        p.addView(row, ui.matchW());
        diary = ui.text("", 15, ui.p.text, false);   // C24: diário do mês, antes das notas do período
        diary.setLineSpacing(0, 1.15f);
        p.addView(diary, ui.margins(ui.matchW(), 0, 12, 0, 4));
        notes = ui.text("", 15, ui.p.text, false);
        notes.setLineSpacing(0, 1.15f);
        p.addView(notes, ui.margins(ui.matchW(), 0, 12, 0, 8));
        // últimos 7 dias: os KPIs da antiga guia "Diário" (o gráfico das 7 barras ficou na página Gráficos)
        p.addView(ui.section("Últimos 7 dias"), ui.margins(ui.matchW(), 0, 4, 0, 8));
        LinearLayout kpi = ui.row();
        for (int i = 0; i < 5; i++) {
            LinearLayout t = ui.col();
            t.setBackground(ui.cardBg(ui.p.surface));
            t.setPadding(ui.dp(10), ui.dp(4), ui.dp(10), ui.dp(4));
            wkLabel[i] = ui.label(WK_LABELS[i]);
            ui.scaleText(wkLabel[i], 14);
            wkLabel[i].setSingleLine(true);
            wkValue[i] = ui.text(TripCostModel.DASH, 22, ui.p.text, true);
            wkValue[i].setMaxLines(1);
            wkSub[i] = ui.label("");
            ui.scaleText(wkSub[i], 14);
            wkSub[i].setMaxLines(2);
            t.addView(wkLabel[i]);
            t.addView(wkValue[i]);
            t.addView(wkSub[i]);
            kpi.addView(t, ui.margins(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f), 0, 0, i == 4 ? 0 : 8, 0));
        }
        kpi.setMinimumHeight(ui.dp(84));
        p.addView(kpi, ui.matchW());
        weekTrend = ui.text("", 15, ui.p.text, false);
        weekTrend.setMaxLines(2);
        weekTrend.setMinLines(1);
        p.addView(weekTrend, ui.margins(ui.matchW(), 4, 2, 0, 0));
        // por dia/semana/mês (ex-subaba "Resumos"): período próprio, separado da janela Hoje|7|30|Tudo
        perSel = ui.choice(new String[] {"Dia", "Semana", "Mês"}, period,
                i -> { period = i; sumSig = ""; sumVerKey = ""; applyUi(); refreshSummaries(); });
        p.addView(perSel.view, ui.margins(new LinearLayout.LayoutParams(ui.dp(300), LinearLayout.LayoutParams.WRAP_CONTENT), 0, 8, 0, 8));
        sumBox = ui.col();
        p.addView(sumBox, ui.matchW());
        return p;   // o painel inteiro rola (sumPanel é um ScrollView)
    }

    /** Gráficos = o diário de 7 barras + os 6 gráficos da antiga tela de custos; toque mostra a barra, deslize muda o período. */
    private View buildCharts() {
        LinearLayout p = ui.col();
        dayChart = new DailyConsumptionChart(ui.ctx());
        dayChart.setOnSelect((i, bar) -> Ui.setTextIfChanged(pointDetail, bar.detail));   // o diário já respondia ao toque
        for (int i = 0; i < charts.length; i++) {
            charts[i] = new TripCostChart(ui.ctx(), ui);
            charts[i].setOnTap((index, info) -> Ui.setTextIfChanged(pointDetail, info));
            charts[i].setOnSwipe(dir -> onChartSwipe(dir));
        }
        chartBox = new FrameLayout(ui.ctx());
        p.addView(chartBox, Ui.vweight(1f));
        pointDetail = ui.text(DAILY_HINT, 15, ui.p.text, false);
        pointDetail.setMinLines(1);
        pointDetail.setMaxLines(2);
        pointDetail.setEllipsize(android.text.TextUtils.TruncateAt.END);
        p.addView(pointDetail, ui.margins(ui.matchW(), 0, 6, 0, 0));
        chartNote = ui.label("");
        ui.scaleText(chartNote, 14);
        chartNote.setSingleLine(true);
        chartNote.setEllipsize(android.text.TextUtils.TruncateAt.END);
        p.addView(chartNote, ui.margins(ui.matchW(), 0, 6, 0, 0));
        chartPick = ui.row();
        chartPick.setGravity(Gravity.CENTER_VERTICAL);
        for (int k = 0; k < CHART_ORDER.length; k++) {   // pílulas na ordem de importância
            final int idx = CHART_ORDER[k];
            TextView chipBtn = seg(idx == CHART_DAILY ? "Diário" : CHART_CHIP[idx], v -> { chartSel = idx; layoutCharts(); });
            chipBtn.setSingleLine(true);
            chartChip[idx + 1] = chipBtn;
            chartPick.addView(chipBtn, ui.margins(new LinearLayout.LayoutParams(0, ui.dp(48), 1f), 0, 0, k == CHART_ORDER.length - 1 ? 0 : 6, 0));
        }
        p.addView(chartPick, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(48)), 0, 4, 0, 0));
        layoutCharts();
        return p;
    }

    private View buildDetail() {
        LinearLayout card = ui.card();   // cabeçalho fixo; só o conteúdo rola
        LinearLayout p = ui.col();
        LinearLayout head = ui.row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(seg("← Voltar", v -> { detailId = null; applyUi(); }), new LinearLayout.LayoutParams(ui.dp(130), ui.dp(48)));
        detTitle = ui.text("", 18, ui.p.text, true);
        head.addView(detTitle, ui.margins(Ui.weight(1f), 12, 0, 0, 0));
        delBtn = seg("Excluir viagem", v -> confirmDelete());   // ex-tela "Viagens e Custos": exclusão confirmada
        head.addView(delBtn, new LinearLayout.LayoutParams(ui.dp(170), ui.dp(48)));
        card.addView(head, ui.matchW());
        p.addView(tilesRow(det, 0), ui.margins(ui.matchW(), 0, 8, 0, 0));
        p.addView(tilesRow(det, 4), ui.margins(ui.matchW(), 0, 6, 0, 0));
        detInfo = ui.label("");
        ui.scaleText(detInfo, 14);
        p.addView(detInfo, ui.margins(ui.matchW(), 6, 0, 0, 0));
        detExtra = ui.label("");   // linhas do detalhe da antiga tela de custos (R$/km, preço, cobertura, parâmetros, calibração, OEM)
        ui.scaleText(detExtra, 14);
        p.addView(detExtra, ui.margins(ui.matchW(), 0, 6, 0, 0));
        chart = new TripBarChart(ui.ctx(), ui);
        chart.setOnSelect((index, info) -> Ui.setTextIfChanged(segInfo, info));   // C34: o toque no trecho responde aqui
        p.addView(chart, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(170)), 0, 6, 0, 0));
        segInfo = ui.label(SEG_HINT);
        ui.scaleText(segInfo, 14);
        p.addView(segInfo, ui.margins(ui.matchW(), 0, 4, 0, 0));
        detChartNote = ui.label("Consumo por trecho de 1 km, ESTIMADO pelo OBD (vazão de ar). Barra cheia = cobertura completa; hachurada = parcial; "
                + "tracejado vazio = sem dado.");
        ui.scaleText(detChartNote, UiTokens.FONT_NOTE);
        p.addView(detChartNote, ui.matchW());
        card.addView(scroll(p), Ui.vweight(1));
        return card;
    }

    // ---------------------------------------------------------------- navegação

    private void setSub(int s) {
        sub = s;
        detailId = null;
        applyUi();
        refreshAll();
    }

    private void applyUi() {
        pageSel.set(detailId == null ? sub : -1);
        perSel.set(period);
        for (int i = 0; i < WINS.length; i++) if (WINS[i] == win) winSel.set(i);
        simSel.set(sim ? 1 : 0);
        simStrip.setVisibility(sim ? View.VISIBLE : View.GONE);
        unitSel.set(unit == DailyConsumptionModel.Unit.KMPL ? 0 : 1);
        unitSel.view.setVisibility(sub == PAGE_CHARTS && chartSel == CHART_DAILY ? View.VISIBLE : View.GONE);
        boolean statsPages = sub == PAGE_SUM || sub == PAGE_CHARTS;
        winRow.setVisibility(statsPages && detailId == null ? View.VISIBLE : View.GONE);
        curPanel.setVisibility(sub == PAGE_CURRENT && detailId == null ? View.VISIBLE : View.GONE);
        listPanel.setVisibility(sub == PAGE_LIST && detailId == null ? View.VISIBLE : View.GONE);
        sumPanel.setVisibility(sub == PAGE_SUM && detailId == null ? View.VISIBLE : View.GONE);
        chartsPanel.setVisibility(sub == PAGE_CHARTS && detailId == null ? View.VISIBLE : View.GONE);
        detailPanel.setVisibility(detailId != null ? View.VISIBLE : View.GONE);
        exportBtn.setVisibility(View.VISIBLE);
        Ui.setTextIfChanged(exportBtn, statsPages ? "CSV do período" : "Exportar CSV");   // Resumo/Gráficos: a janela mostrada; senão, tudo
        applySortUi();
    }

    private void applySortUi() {
        for (int i = 0; i < SORTS.length; i++) {
            String arrow = sortKey == SORTS[i] ? (desc ? " ▼" : " ▲") : "";
            Ui.setTextIfChanged(sortBtn[i], SORT_NAMES[i] + arrow);
            ui.setPrimary(sortBtn[i], sortKey == SORTS[i]);
        }
    }

    @Override
    public void onShow() {
        String route = pendingRoute;
        pendingRoute = null;
        boolean toCurrent = wantCurrent;
        wantCurrent = false;
        sub = openingPage(toCurrent, routePage(route), sub);   // rota antiga abre no Resumo; Home "Detalhes" na Viagem atual
        if (toCurrent || routePage(route) >= 0) detailId = null;
        if (content == null) return;
        BoardFeed.get().attachMyTrips(ui.ctx().getApplicationContext());   // reforço: o gancho oficial é na MainActivity
        histSig = sumSig = "";
        histVer = -1;
        sumVerKey = "";
        loadedKey = "";   // agregados: relê ao (re)abrir
        applyUi();
        refreshAll();
    }

    @Override public void onVehicle(VehicleSnapshot s) {
        lastMoving = s != null && s.isMoving();   // a purga só dispara com o carro parado (checado no próprio disparo)
        if (content != null) refreshAll();
    }

    private void refreshAll() {
        MyTripService svc = MyTripService.get();
        if (!svc.ready()) {
            Ui.setTextIfChanged(status, "Gravador de viagens ainda não iniciado.");
            status.setTextColor(ui.p.warn);
        } else {
            boolean memOnly = !svc.persistent();
            if (!histMsg.isEmpty()) {   // apagar histórico/desfazer: a mensagem da purga tem prioridade no status
                Ui.setTextIfChanged(status, histMsg);
                status.setTextColor(histMsgWarn ? ui.p.warn : ui.p.textDim);
            } else if (memOnly) {
                Ui.setTextIfChanged(status, "Histórico não persistente: armazenamento indisponível (as viagens se perdem ao reiniciar).");
                status.setTextColor(ui.p.warn);
            } else if (!exportMsg.isEmpty()) {
                Ui.setTextIfChanged(status, exportMsg);
                status.setTextColor(ui.p.textDim);
            } else {
                Ui.setTextIfChanged(status, svc.migratedCount() > 0 ? svc.migratedCount() + " viagem(ns) do histórico antigo importadas." : "");
                status.setTextColor(ui.p.textDim);
            }
        }
        status.setVisibility(status.length() == 0 ? View.GONE : View.VISIBLE);
        if (detailId != null) return;
        if (sub == PAGE_CURRENT) refreshCurrent();
        else if (sub == PAGE_LIST) refreshHistory();
        else if (sub == PAGE_SUM) { bindDiary(); refreshSummaries(); pollTripStats(); }
        else pollTripStats();
    }

    /** Resumo e Gráficos exportam o PERÍODO que estão mostrando (como a antiga "Viagens e Custos"); Viagem atual e Lista, o histórico inteiro. */
    private void export() {
        if (sub == PAGE_SUM || sub == PAGE_CHARTS) { exportPeriod(); return; }
        exportMsg = "Exportando…";
        refreshAll();
        final View v = view();
        new Thread(() -> {
            final MyTripService.Export e = MyTripService.get().exportCsv();
            v.post(() -> { exportMsg = e.message; refreshAll(); });
        }, "mytrip-csv").start();
    }

    private void exportPeriod() {
        Loaded l = stats;
        if (sim || l == null || l.rows.isEmpty()) {
            exportMsg = sim ? "simulado não é exportado" : "nenhuma viagem para exportar";
            refreshAll();
            return;
        }
        final List<MyTrip> trips = TripCostModel.exportTrips(l.rows);
        final long now = System.currentTimeMillis();
        final TimeZone tz = TimeZone.getDefault();
        final String name = TripCostModel.csvName(win, now, tz);
        final List<CalibrationLedger.Entry> ledger = l.ledger;
        exportMsg = "exportando…";
        refreshAll();
        final View v = view();
        new Thread(() -> {
            final String msg = writeCsv(TripCsv.build(trips, tz, ledger), name, trips.size());
            v.post(() -> { exportMsg = msg; refreshAll(); });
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

    // ---------------------------------------------------------------- viagem atual

    private static String dur(long ms) {
        if (ms < 0) return "—";
        long m = Math.round(ms / 60000.0);
        return m >= 60 ? (m / 60) + " h " + String.format(Locale.ROOT, "%02d", m % 60) + " min" : m + " min";
    }

    private static String num(Double v, int dec) { return v == null ? "—" : BoardModel.formatDec(v, dec); }

    private String hour(long ms) {
        tmp.setTime(ms);
        return hourFmt.format(tmp);
    }

    private String cov(MyTrip t) {
        return t.hasFuel() ? "cobertura: medida " + Math.round(100 * t.coverageMeasured()) + "% · estimada " + Math.round(100 * t.coverageEstimated())
                + "% · sem dado " + Math.max(0, 100 - Math.round(100 * t.coverageTotal())) + "%" : "sem dado de combustível";
    }

    private void fillTiles(TextView[] v, MyTrip t) {
        Ui.setTextIfChanged(v[0], BoardModel.formatDec(t.distKm, 1));   // snapshot a 1-4 Hz: só redesenha o que mudou
        Ui.setTextIfChanged(v[1], dur(t.durationMs()));
        Ui.setTextIfChanged(v[2], dur(t.movingMs));
        Ui.setTextIfChanged(v[3], dur(t.stoppedMs));
        TripPresenter.MyTripView pv = TripPresenter.myTrip(t);   // mesma média/litros/marcas da Home e da coluna do AA
        Ui.setTextIfChanged(v[4], pv.avg);
        Ui.setTextIfChanged(v[5], pv.liters);
        Ui.setTextIfChanged(v[6], num(t.avgSpeedKmh(), 0));
        Ui.setTextIfChanged(v[7], t.cost() == null ? "—" : "~R$ " + BoardModel.formatDec(t.cost(), 2));   // custo é estimativa (litros × preço): sempre com ~
    }

    private void refreshCurrent() {
        MyTripService svc = MyTripService.get();
        MyTripRecorder rec = svc.recorder();
        MyTrip t = rec == null ? null : rec.current();

        endBtn.setVisibility(t != null ? View.VISIBLE : View.INVISIBLE);
        curEmpty.setVisibility(t == null ? View.VISIBLE : View.GONE);
        curBig.setVisibility(t == null ? View.GONE : View.VISIBLE);
        curRest.setVisibility(t == null ? View.GONE : View.VISIBLE);
        if (t == null) {
            for (TextView v : cur) Ui.setTextIfChanged(v, "—");
            MyTrip last = rec == null ? null : rec.lastClosed();
            Ui.setTextIfChanged(curStatus, "Aguardando a ignição ou o movimento" + (last == null ? "" : " · última: " + fullFmtOf(last.startMs) + ", "
                    + BoardModel.formatDec(last.distKm, 1) + " km"));
            Ui.setTextIfChanged(curQuality, "Base do consumo: sem dado  ·  Cobertura: desconhecida");
            return;
        }
        fillTiles(cur, t);
        boolean ign = t.ignitionSeen;
        Ui.setTextIfChanged(curStatus, "Gravando desde " + hour(t.startMs) + (ign ? " · ignição confiável" : " · SEM ignição confiável (fim por tempo parado, confiança baixa)")
                + (t.resumes > 0 ? " · retomada após queda" : ""));
        curStatus.setTextColor(ign ? ui.p.text : ui.p.warn);
        TripPresenter.MyTripView pv = TripPresenter.myTrip(t);
        Ui.setTextIfChanged(curQuality, "Base do consumo: " + pv.fuelBasis + "  ·  Cobertura: " + pv.coverageState
                + (pv.avgUnit.isEmpty() ? "  ·  Média indisponível" : "")
                + (t.hasFuel() && !t.fuelComplete() ? "  ·  litros parciais; custo indisponível" : "")
                + (t.cost() != null ? "  ·  preço: " + t.priceSrcText() : "")
                + (pv.estimated ? "  ·  ~ = estimado" : "")
                + (pv.retention.isEmpty() ? "" : "\n" + pv.retention));
    }

    private String fullFmtOf(long ms) {
        tmp.setTime(ms);
        return dayFmt.format(tmp);
    }

    // ---------------------------------------------------------------- lista (histórico)

    private final java.util.concurrent.ExecutorService bg = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "mytrip-ui-read");
        t.setDaemon(true);
        return t;
    });

    /** Assinatura de reconstrução: id, distância, litros, preço e fechamento (qualquer um muda a linha exibida). */
    private static String sig(List<MyTrip> list, String prefix) {
        StringBuilder sig = new StringBuilder(prefix).append(list.size());
        for (MyTrip t : list) {
            sig.append(t.id.hashCode()).append(':').append(Math.round(t.distKm * 10)).append(':').append(Math.round(t.fuelL() * 100))
               .append(':').append(t.pricePerL == null ? 0 : Math.round(t.pricePerL * 10000)).append(':').append(t.closed ? t.endMs : 0).append(';');
        }
        return sig.toString();
    }

    /** Valor de ordenação de uma viagem (null = "—" e vai para o fim nos dois sentidos). */
    private static Double sortValue(MyTrip t, TripCostModel.SortKey k) {
        switch (k) {
            case KM: return Double.valueOf(t.distKm);
            case LITERS: return t.hasFuel() ? Double.valueOf(t.fuelL()) : null;
            case KM_PER_L: return t.avgKmPerL();
            case COST: return t.cost();
            default: return Double.valueOf(t.startMs);
        }
    }

    /** Ordena (cópia). Nulos ("—") vão SEMPRE para o fim, nos dois sentidos; empate = mais recente primeiro. */
    private static List<MyTrip> sorted(List<MyTrip> in, final TripCostModel.SortKey key, final boolean descending) {
        List<MyTrip> out = new ArrayList<>(in);
        Collections.sort(out, (a, b) -> {
            Double x = sortValue(a, key), y = sortValue(b, key);
            if (x == null && y == null) return Long.compare(b.startMs, a.startMs);
            if (x == null) return 1;
            if (y == null) return -1;
            int c = Double.compare(x, y);
            if (c != 0) return descending ? -c : c;
            return Long.compare(b.startMs, a.startMs);
        });
        return out;
    }

    private void refreshHistory() {
        final TripRepository repo = MyTripService.get().repo();
        if (repo == null) {
            histInfo.setVisibility(View.VISIBLE);
            histInfo.setText("Histórico indisponível: armazenamento de viagens não iniciado.");
            histInfo.setTextColor(ui.p.warn);
            histBox.removeAllViews();
            return;
        }
        long ver = repo.version();
        if (ver == histVer) return;   // nenhuma escrita desde a última consulta: nem lê o banco
        histVer = ver;
        bg.execute(() -> {   // leitura do banco FORA da thread principal
            final List<MyTrip> list = repo.listClosed();
            // P2-10: lista vazia com erro de leitura = histórico ilegível (nunca "nenhuma viagem"); erro de escrita = não gravado
            final String rErr = repo.readError(), wErr = repo.writeError();
            final List<CalibrationLedger.Entry> ledger = CalibrationLedger.entries(host.prefs());   // confiança do consumo por linha
            final String sg = sig(list, sortKey + ":" + desc + ":" + (rErr == null ? "" : "R" + rErr) + (wErr == null ? "" : "W" + wErr));
            view().post(() -> applyHistory(list, sg, rErr, wErr, ledger));
        });
    }

    private void applyHistory(List<MyTrip> list, String sg, String rErr, String wErr, List<CalibrationLedger.Entry> ledger) {
        if (sg.equals(histSig)) return;   // nada mudou: não reconstruir (preserva a rolagem)
        histSig = sg;
        rowLedger = ledger;
        double km = 0;
        for (MyTrip t : list) km += t.distKm;
        String info = selMode && !list.isEmpty() ? marked.size() + " marcada(s) · toque para marcar"
                : rErr != null && list.isEmpty() ? "Histórico ilegível no momento (" + rErr + "). As viagens não foram apagadas por esta tela."
                : list.isEmpty() ? "Nenhuma viagem gravada ainda. A viagem começa com a ignição ligada e termina com a ignição desligada."
                : list.size() + " viagem(ns) · " + BoardModel.formatDec(km, 1) + " km no total · toque numa viagem para ver os detalhes";
        if (rErr != null && !list.isEmpty()) info += " · leitura incompleta (" + rErr + ")";
        if (wErr != null) info += " · ATENÇÃO: última gravação falhou (" + wErr + "), viagem atual pode não estar salva";
        histInfo.setText(info);
        histBox.removeAllViews();
        // só diz "nenhuma viagem" quando a leitura e a gravação não falharam; erro continua no texto acima
        boolean none = list.isEmpty() && rErr == null && wErr == null;
        histInfo.setVisibility(none ? View.GONE : View.VISIBLE);
        if (none) histBox.addView(ui.empty(Icon.Kind.ROUTE, "Nenhuma viagem gravada ainda",
                "A viagem começa com a ignição ligada e termina com a ignição desligada."), ui.matchW());
        addHistRows(sorted(list, sortKey, desc), 0);
    }

    private static final int HIST_PAGE = 60;

    /** Linhas em blocos: centenas de viagens de uma vez travavam a abertura da lista na central. */
    private void addHistRows(final List<MyTrip> rows, final int from) {
        final int to = Math.min(rows.size(), from + HIST_PAGE);
        for (int i = from; i < to; i++) histBox.addView(histRow(rows.get(i)), ui.margins(ui.matchW(), 0, 0, 0, 6));
        if (to == rows.size()) return;
        histBox.addView(ui.button("Mostrar mais (" + (rows.size() - to) + ")", false, v -> {
            histBox.removeView(v);
            addHistRows(rows, to);
        }), ui.margins(ui.matchW(), 0, 0, 0, 6));
    }

    private View histRow(final MyTrip t) {
        LinearLayout row = ui.row();   // horizontal: no modo de seleção cabe a célula de marcação à esquerda
        row.setMinimumHeight(ui.dp(88));
        row.setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(6));
        row.setBackground(ui.round(Palette.withAlpha(ui.p.text, 14), 12));
        row.setClickable(true);
        final TextView mark = ui.text(marked.contains(t.id) ? "✓" : "○", 22, ui.p.text, true);   // célula de marcação do modo de seleção
        if (selMode) {
            mark.setGravity(Gravity.CENTER);
            row.addView(mark, new LinearLayout.LayoutParams(ui.dp(48), LinearLayout.LayoutParams.MATCH_PARENT));
        }
        LinearLayout body = ui.col();
        tmp.setTime(t.startMs);
        body.addView(ui.text(dayFmt.format(tmp) + " → " + hour(t.endMs) + "  ·  " + BoardModel.formatDec(t.distKm, 1) + " km  ·  " + dur(t.durationMs()),
                18, ui.p.text, true), ui.matchW());
        TripPresenter.MyTripView pv = TripPresenter.myTrip(t);
        String avg = t.distKm < TripStats.IDLE_ONLY_KM ? "marcha lenta (sem km/L)" : pv.avgUnit.isEmpty() ? "Média indisponível" : pv.avg + " " + pv.avgUnit;
        Double c = t.cost();
        String cost = c != null ? TripCostModel.brl(c, TripCostModel.estimatedCost(t))   // "~" quando estimado, como a lista antiga
                : t.hasFuel() && t.costCovered() != null ? "~R$ " + BoardModel.formatDec(t.costCovered(), 2) + " (parcial)"
                : "custo " + TripCostModel.DASH;
        TextView l2 = ui.text(avg + "  ·  " + ("—".equals(pv.liters) ? "—" : pv.liters + " L") + "  ·  " + cost + "  ·  " + pv.fuelBasis
                + "  ·  Cobertura " + pv.coverageState + "  ·  conf. " + TripCostModel.confidenceShort(TripStats.confidence(t, rowLedger))
                + (MyTrip.ORIGIN_MIGRATED.equals(t.origin) ? "  ·  migrada" : ""), 16, ui.p.textDim, false);
        l2.setMaxLines(3);
        body.addView(l2, ui.matchW());
        row.addView(body, Ui.weight(1f));
        row.setOnClickListener(v -> {
            if (selMode) {   // dentro do modo, o toque marca/desmarca; fora, abre o detalhe (como antes)
                if (!marked.remove(t.id)) marked.add(t.id);
                Ui.setTextIfChanged(mark, marked.contains(t.id) ? "✓" : "○");
                updateMarkUi();
            } else openDetail(t.id);
        });
        return row;
    }

    private void openDetail(final String id) {
        final TripRepository repo = MyTripService.get().repo();
        if (repo == null) return;
        bg.execute(() -> {
            final MyTrip t = repo.get(id);
            final List<br.os308.shell.vehicle.TripSegment> segs = t == null ? null : repo.segments(id);
            final List<CalibrationLedger.Entry> ledger = CalibrationLedger.entries(host.prefs());
            final String more = t == null ? "" : tripLines(t, ledger);
            view().post(() -> { if (t != null) { segLedger = ledger; showDetail(t, segs, more); } });
        });
    }

    /**
     * As linhas completas do detalhe da antiga "Viagens e Custos" ({@link TripCostModel#detail}: período, distância, custo e
     * R$/km, preço, origem do combustível, cobertura por tempo e distância, parâmetros, calibração validada, comparação OEM,
     * fim). Montadas FORA da thread principal, com o mesmo agregado de uma viagem só; sem linha calculável, cai em {@link #extraDetail}.
     */
    private String tripLines(MyTrip t, List<CalibrationLedger.Entry> ledger) {
        try {
            TimeZone tz = TimeZone.getDefault();
            List<MyTrip> one = Collections.singletonList(t);
            List<TripCostModel.Row> rr = TripCostModel.rows(one, TripStats.aggregate(one, TripStats.Window.ALL, System.currentTimeMillis(), tz, ledger));
            if (!rr.isEmpty()) {
                StringBuilder b = new StringBuilder();
                for (String line : TripCostModel.detail(rr.get(0), ledger, tz)) b.append(b.length() == 0 ? "" : "\n").append(line);
                return b.toString();
            }
        } catch (RuntimeException e) {
            // cai no resumo curto abaixo: o detalhe nunca fica em branco
        }
        return extraDetail(t, ledger);
    }

    private void showDetail(MyTrip t, List<br.os308.shell.vehicle.TripSegment> segs, String more) {
        detailId = t.id;
        tmp.setTime(t.startMs);
        detTitle.setText(fullFmt.format(tmp) + " → " + hour(t.endMs));
        fillTiles(det, t);
        det[7].setText(t.cost() == null ? "—" : "~R$ " + BoardModel.formatDec(t.cost(), 2));
        detInfo.setText("Fontes: velocidade " + TripHistory.srcLabel(t.speedSrc) + "; combustível " + t.fuelSourceText()
                + (t.raiseTrip.isEmpty() ? "" : " (Trip " + t.raiseTrip + ")") + ". " + cov(t) + TripPresenter.retainedNote(t) + (TripPresenter.myTrip(t).total.isEmpty() ? "" : " · " + TripPresenter.myTrip(t).total)
                + ". Em movimento " + dur(t.movingMs)
                + ", parado " + dur(t.stoppedMs) + ", sem dado " + dur(t.gapMs) + ". Fim: " + t.reasonText() + ", confiança " + t.confidenceText()
                + (t.resumes > 0 ? ". Retomada " + t.resumes + "x após queda de energia" : "") + (t.pricePerL == null ? "" : ". Preço R$ " + BoardModel.formatDec(t.pricePerL, 2) + "/L (" + t.priceSrcText() + ")")
                + ". ID " + t.id.substring(0, Math.min(8, t.id.length())));
        detExtra.setText(more);
        Ui.setTextIfChanged(segInfo, SEG_HINT);
        chart.setData(segs);
        applyUi();
    }

    /**
     * Linhas do detalhe que só a antiga "Viagens e Custos" mostrava: R$/km, confiança do CONSUMO (não a do fim),
     * calibração validada, parâmetros do estimador e comparação com o OEM (Raise). Tudo do próprio MyTrip, nada inventado.
     */
    private String extraDetail(MyTrip t, List<CalibrationLedger.Entry> ledger) {
        StringBuilder x = new StringBuilder();
        if (t.cost() != null && t.distKm >= TripStats.IDLE_ONLY_KM)
            x.append("R$/km ").append(TripCostModel.brlPerKm(Double.valueOf(t.cost() / t.distKm), TripCostModel.estimatedCost(t))).append(" · ");
        x.append("Confiança do consumo: ").append(TripCostModel.confidenceLabel(TripStats.confidence(t, ledger)));
        if (t.hasFuel() && !TripStats.isCalibrated(t, ledger)) x.append(" · precisão não validada");
        if (t.priceChanges > 0) x.append(" · preço mudou ").append(t.priceChanges).append("x na viagem");
        x.append("\nParâmetros: ").append(t.fuelParams == null || t.fuelParams.isEmpty() ? "não registrados (viagem anterior ao CALC 4)" : t.fuelParams)
                .append(t.fuelMethod == null || t.fuelMethod.isEmpty() ? "" : " · método " + t.fuelMethod);
        if (t.raiseL > 0 && t.raiseKm >= MyTrip.MIN_FUEL_KM) {
            x.append("\nComparação OEM").append(t.raiseTrip.isEmpty() ? "" : " (Trip " + t.raiseTrip + ")").append(": medido pelo computador original ")
                    .append(TripCostModel.kmPerL(Double.valueOf(t.raiseKm / t.raiseL))).append(" km/L em ")
                    .append(TripCostModel.km(Double.valueOf(t.raiseKm))).append(" km (quantizado; só leitura)");
        }
        return x.toString();
    }

    /** Exclusão de UMA viagem pelo detalhe: confirmação e resultado REAL no status, nunca "excluída" no escuro. */
    private void confirmDelete() {
        final String id = detailId;
        if (id == null) return;
        new AlertDialog.Builder(host)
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
        refreshAll();
        bg.execute(() -> {
            TripPurge.Result r = repo.deleteClosed(Collections.singletonList(id));   // exclusão transacional de viagem FECHADA
            view().post(() -> {
                // resultado REAL (recusada pelo dono do banco, não encontrada ou em andamento): nunca "excluída" no escuro
                exportMsg = r.ok() && r.removed > 0 ? (r.removed == 1 ? "1 viagem apagada" : r.removed + " viagens apagadas")
                        : "Exclusão não concluída: " + (r.error != null ? r.error : "viagem não encontrada ou em andamento");
                refreshAll();   // a versão do repositório sobe: a tela recalcula sozinha
            });
        });
    }

    // ---------------------------------------------------------------- apagar histórico (C29)

    /** Entra/sai do modo de seleção: zera a assinatura para reconstruir as linhas (a célula de marcação entra/sai) e o histInfo. */
    private void setSelMode(boolean on) {
        if (selMode == on) return;
        selMode = on;
        if (!on) marked.clear();
        layoutHistCtl();
        histSig = "";
        histVer = -1;   // a versão do banco não mudou, mas as linhas precisam ser refeitas: força reler
        refreshHistory();
    }

    /** Botões do modo de seleção: fora → só "Selecionar"; dentro → atalhos de purga e "Sair". */
    private void layoutHistCtl() {
        selectBtn.setVisibility(selMode ? View.GONE : View.VISIBLE);
        for (TextView b : new TextView[] {markedBtn, beforeBtn, monthBtn, allBtn, exitBtn}) b.setVisibility(selMode ? View.VISIBLE : View.GONE);
        updateMarkUi();
    }

    /** Contagem de marcadas no botão "Marcadas (N)" e no histInfo (texto do modo de seleção). */
    private void updateMarkUi() {
        Ui.setTextIfChanged(markedBtn, "Marcadas (" + marked.size() + ")");
        if (selMode) Ui.setTextIfChanged(histInfo, marked.size() + " marcada(s) · toque para marcar");
    }

    /** Mensagem da purga no status da própria tela (nunca em log, caixa-preta, exportação ou toast). */
    private void setHistMsg(String msg, boolean warn) {
        histMsg = msg;
        histMsgWarn = warn;
        if (content != null) refreshAll();
    }

    /** Atalho "Marcadas": 0 marcadas → só o status; senão confirma a purga das marcadas. */
    private void purgeMarked() {
        if (marked.isEmpty()) { setHistMsg("Nenhuma viagem marcada.", false); return; }
        TripPurge.Spec s = new TripPurge.Spec();
        s.mode = TripPurge.Spec.MARKED;
        s.marked = new LinkedHashSet<>(marked);   // cópia: o plano é calculado no fundo, sem depender de a UI mudar depois
        confirmPlan(s);
    }

    /** Atalho "Antes de…": escolhe a data no calendário e apaga as viagens FECHADAS de antes daquele dia. */
    private void pickBefore() {
        Calendar hoje = Calendar.getInstance();
        new DatePickerDialog(host, (dp, year, month, day) -> {
            TripPurge.Spec s = new TripPurge.Spec();
            s.mode = TripPurge.Spec.BEFORE;
            s.beforeMs = TripPurge.dateStart(year, month + 1, day, TimeZone.getDefault());   // o DatePicker usa mês 0-based
            confirmPlan(s);
        }, hoje.get(Calendar.YEAR), hoje.get(Calendar.MONTH), hoje.get(Calendar.DAY_OF_MONTH)).show();
    }

    /** Atalho "Um mês…": meses com viagens fechadas (mais recente primeiro); ao escolher, confirma a purga daquele mês. */
    private void pickMonth() {
        final TripRepository repo = MyTripService.get().repo();
        if (repo == null) { setHistMsg("Histórico indisponível: armazenamento de viagens não iniciado.", true); return; }
        final TimeZone tz = TimeZone.getDefault();
        bg.execute(() -> {
            final List<TripSummaries.Bucket> bs = TripSummaries.group(repo.listClosed(), TripSummaries.Period.MONTH, tz);
            view().post(() -> showMonthPicker(bs));
        });
    }

    private void showMonthPicker(final List<TripSummaries.Bucket> bs) {
        if (bs.isEmpty()) { setHistMsg("Nada para apagar.", false); return; }
        final String[] items = new String[bs.size()];
        for (int i = 0; i < bs.size(); i++) {
            TripSummaries.Bucket b = bs.get(i);
            items[i] = TripSummaries.label(b.startMs, TripSummaries.Period.MONTH, TimeZone.getDefault()) + " · " + b.trips
                    + (b.trips == 1 ? " viagem" : " viagens") + " · " + BoardModel.formatDec(b.km, 1) + " km";
        }
        new AlertDialog.Builder(host).setTitle("Apagar um mês")
                .setSingleChoiceItems(items, -1, (d, w) -> {
                    d.dismiss();
                    TripPurge.Spec s = new TripPurge.Spec();
                    s.mode = TripPurge.Spec.MONTH;
                    s.monthStartMs = bs.get(w).startMs;
                    confirmPlan(s);
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    /** Calcula o plano no fundo (lista fresca + viagem em andamento) e abre a confirmação só com o plano pronto. */
    private void confirmPlan(final TripPurge.Spec spec) {
        final MyTripService svc = MyTripService.get();
        final TripRepository repo = svc.repo();
        if (repo == null) { setHistMsg("Histórico indisponível: armazenamento de viagens não iniciado.", true); return; }
        MyTripRecorder rec = svc.recorder();
        MyTrip ongoing = rec == null ? null : rec.current();
        final String ongoingId = ongoing != null ? ongoing.id : null;   // a viagem em andamento nunca entra no plano
        final TimeZone tz = TimeZone.getDefault();
        bg.execute(() -> {
            final TripPurge.Plan plan = TripPurge.select(repo.listClosed(), spec, tz, ongoingId);
            view().post(() -> {
                if (plan.trips == 0) { setHistMsg("Nada para apagar.", false); return; }
                showPurgeDialog(plan);
            });
        });
    }

    /** Confirmação: totais do plano + aviso fixo + cópias opcionais + botão que exige 1,5 s de toque, só com o carro parado. */
    private void showPurgeDialog(final TripPurge.Plan plan) {
        LinearLayout body = ui.col();
        body.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(8));
        TextView tot = ui.text(plan.trips + " viagem(ns) · " + BoardModel.formatDec(plan.km, 1) + " km · "
                + BoardModel.formatDec(plan.liters, 1) + " L serão apagadas.", 16, ui.p.text, true);
        tot.setMaxLines(2);
        body.addView(tot, ui.matchW());
        TextView keep = ui.text("Abastecimentos, calibração e manutenção ficam. A viagem em andamento nunca é apagada.", 14, ui.p.textDim, false);
        keep.setMaxLines(2);
        body.addView(keep, ui.margins(ui.matchW(), 6, 0, 0, 6));
        final CheckBox delCopies = new CheckBox(ui.ctx());
        delCopies.setText("Apagar também as cópias de segurança de viagens (todas, inclusive a feita agora)");
        ui.scaleText(delCopies, 14);
        delCopies.setTextColor(ui.p.text);
        body.addView(delCopies, ui.matchW());
        final TextView feedback = ui.label("Confirme segurando o botão por 1,5 s.");
        ui.scaleText(feedback, 14);
        feedback.setMaxLines(2);
        body.addView(feedback, ui.margins(ui.matchW(), 4, 0, 0, 6));
        final TextView confirm = ui.button("Segure 1,5 s para apagar", false, null);
        body.addView(confirm, ui.matchW());
        final AlertDialog dlg = new AlertDialog.Builder(host).setTitle("Apagar histórico?")
                .setView(body).setNegativeButton("Cancelar", null).create();
        final boolean[] pressed = {false};
        final Runnable fire = () -> {
            if (!pressed[0]) return;   // o dedo já saiu antes dos 1,5 s: o cancelamento já avisou
            if (!dlg.isShowing()) return;   // diálogo fechado (ex.: "Cancelar" com um segundo dedo): nada é apagado
            pressed[0] = false;   // o postDelayed que disparou o fire já se consumiu: nada a remover aqui
            if (lastMoving) {   // o carro pode ter começado a andar com o diálogo aberto: NÃO apaga
                feedback.setTextColor(ui.p.warn);
                Ui.setTextIfChanged(feedback, "Só com o carro parado.");
                return;
            }
            dlg.dismiss();
            runPurge(plan, delCopies.isChecked());
        };
        confirm.setOnTouchListener((v, ev) -> {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pressed[0] = true;
                    v.removeCallbacks(fire);
                    v.postDelayed(fire, HOLD_MS);
                    return true;
                case MotionEvent.ACTION_MOVE:   // dedo arrastado para fora do botão = cancela
                    if (pressed[0] && (ev.getX() < 0 || ev.getX() > v.getWidth() || ev.getY() < 0 || ev.getY() > v.getHeight())) cancelHold(v, pressed, feedback, fire);
                    return true;
                default:   // ACTION_UP e ACTION_CANCEL antes de 1,5 s = cancela
                    if (pressed[0]) cancelHold(v, pressed, feedback, fire);
                    return true;
            }
        });
        dlg.show();
    }

    /** Solta antes de 1,5 s: cancela o disparo pendente e avisa no próprio diálogo (nada é apagado). */
    private void cancelHold(View btn, boolean[] pressed, TextView feedback, Runnable fire) {
        pressed[0] = false;
        btn.removeCallbacks(fire);
        feedback.setTextColor(ui.p.warn);
        Ui.setTextIfChanged(feedback, "Solte antes de 1,5 s cancela.");
    }

    /**
     * Purga no executor de leitura, nesta ordem: cópia de segurança (pré-condição quando há mais de uma viagem e o
     * armazenamento é persistente), pacote de desfazer ANTES de apagar, exclusão transacional e, se deu certo, botão
     * "Desfazer" por 30 s. Mensagens só no status da tela.
     */
    private void runPurge(final TripPurge.Plan plan, final boolean delCopies) {
        setHistMsg("Apagando…", false);
        bg.execute(() -> {
            final MyTripService svc = MyTripService.get();
            final TripRepository repo = svc.repo();
            if (repo == null) {
                view().post(() -> setHistMsg("Histórico indisponível: armazenamento de viagens não iniciado.", true));
                return;
            }
            if (plan.trips > 1 && svc.onDisk()) {   // cópia de segurança é PRÉ-CONDIÇÃO: sem ela, nada é apagado
                Map<String, String> f = TripBackup.parse(MyTripService.backupForUpdate(host, BACKUP_TIMEOUT_MS));
                if (!"ok".equals(f.get("trip_backup"))) {
                    final String why = f.get("trip_err") != null ? f.get("trip_err") : f.get("trip_backup");
                    view().post(() -> setHistMsg("Nada foi apagado: a cópia de segurança falhou (" + why + ").", true));
                    return;
                }
            }
            final ArrayList<UndoEntry> pkg = new ArrayList<>();
            for (String id : plan.ids) {   // pacote de desfazer ANTES da exclusão
                MyTrip t = repo.get(id);
                if (t != null) pkg.add(new UndoEntry(t, repo.segments(id)));
            }
            final TripPurge.Result r = repo.deleteClosed(plan.ids);
            if (r.ok() && host.prefs().getBool(br.os308.shell.vehicle.TripMigration.FLAG, false))
                host.prefs().putString(TripHistory.KEY, null);   // lista antiga em texto, já migrada: ninguém lê, e guardava as viagens apagadas
            view().post(() -> {
                if (r.ok()) {
                    undoPkg.clear();
                    undoPkg.addAll(pkg);
                    undoDelCopies = delCopies;
                    final int g = ++undoGen;
                    marked.clear();
                    updateMarkUi();
                    setHistMsg(r.removed + " viagem(ns) apagada(s)", false);
                    if (!undoPkg.isEmpty()) undoBtn.setVisibility(View.VISIBLE);
                    view().postDelayed(() -> {
                        if (g != undoGen) return;   // desfeito ou purga nova já encerrou este ciclo
                        undoBtn.setVisibility(View.GONE);
                        if (undoDelCopies && !undoPkg.isEmpty()) {
                            bg.execute(() -> {
                                if (g != undoGen) return;   // desfazer entrou em corrida com o fim dos 30 s: o desfeito vence
                                deleteTripBackups(SqliteTripRepository.defaultBackupDir(host));
                                view().post(() -> setHistMsg(histMsg.isEmpty() ? "+ cópias de segurança apagadas"
                                        : histMsg + " · + cópias de segurança apagadas", false));
                            });
                        }
                    }, UNDO_MS);
                } else {
                    setHistMsg("Exclusão falhou: " + r.error, true);   // transação atômica: nada saiu pela metade
                }
                refreshHistory();   // a versão do repositório subiu: resumos e telas irmãs se atualizam sozinhas a 1 Hz
            });
        });
    }

    /** "Desfazer": regrava as viagens do pacote (com os trechos de antes) e vence a exclusão das cópias pendente. */
    private void undoPurge() {
        undoBtn.setVisibility(View.GONE);
        if (undoPkg.isEmpty()) return;
        final TripRepository repo = MyTripService.get().repo();
        final ArrayList<UndoEntry> pkg = new ArrayList<>(undoPkg);
        undoPkg.clear();
        undoGen++;   // cancela a exclusão das cópias agendada para o fim dos 30 s: o desfeito vence
        if (repo == null) { setHistMsg("Não foi possível restaurar: armazenamento de viagens não iniciado.", true); return; }
        bg.execute(() -> {
            int restored = 0;
            for (UndoEntry e : pkg) if (repo.commit(e.trip, e.segs)) restored++;
            final int okCount = restored;
            final int total = pkg.size();
            view().post(() -> {
                setHistMsg(okCount == total ? okCount + " viagem(ns) restauradas" : okCount + " de " + total + " restauradas", okCount != total);
                refreshHistory();
            });
        });
    }

    /** Apaga as cópias de segurança de viagens (mytrips-*.db e mytrips-*.manifest) da pasta padrão; só na thread de fundo. */
    private static void deleteTripBackups(java.io.File dir) {
        if (dir == null) return;
        String[] names = dir.list();
        if (names == null) return;
        for (String n : names) {
            if (n.startsWith("mytrips-") && (n.endsWith(".db") || n.endsWith(".manifest"))) new java.io.File(dir, n).delete();
        }
    }

    // ---------------------------------------------------------------- resumos por dia/semana/mês

    private void refreshSummaries() {
        final TripRepository repo = MyTripService.get().repo();
        if (repo == null) return;
        long ver = repo.version();
        String pk = period + ":" + ver;
        if (pk.equals(sumVerKey)) return;
        sumVerKey = pk;
        final int per = period;
        bg.execute(() -> {
            final List<MyTrip> list = repo.listClosed();
            final String sg = sig(list, per + "|");
            TripSummaries.Period p = per == 0 ? TripSummaries.Period.DAY : per == 1 ? TripSummaries.Period.WEEK : TripSummaries.Period.MONTH;
            final List<TripSummaries.Bucket> bs = TripSummaries.group(list, p, TimeZone.getDefault());
            view().post(() -> applySummaries(bs, sg));
        });
    }

    private void applySummaries(List<TripSummaries.Bucket> bs, String sg) {
        if (sg.equals(sumSig)) return;
        sumSig = sg;
        sumBox.removeAllViews();
        if (bs.isEmpty()) {
            sumBox.addView(ui.label("Sem viagens para resumir."), ui.matchW());
            return;
        }
        for (TripSummaries.Bucket b : bs) {
            LinearLayout row = ui.col();
            row.setMinimumHeight(ui.dp(56));
            row.setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(6));
            row.setBackground(ui.round(Palette.withAlpha(ui.p.text, 14), 12));
            Double c = b.avgKmPerL();
            row.addView(ui.text(b.label + "  ·  " + b.trips + (b.trips == 1 ? " viagem" : " viagens") + "  ·  " + BoardModel.formatDec(b.km, 1) + " km"
                    + (b.retainedKm > 0.05 ? " +" + BoardModel.formatDec(b.retainedKm, 1) + " km retidos (estimado)" : "") + "  ·  " + dur(b.durationMs),
                    16, ui.p.text, true), ui.matchW());
            TextView l2 = ui.label("Consumo " + (c == null ? "—" : BoardModel.formatDec(c, 1) + " km/L est.") + "  ·  " + (b.fuelL > 0 ? BoardModel.formatDec(b.fuelL, 1) + " L" : "— L")
                    + "  ·  " + (b.cost() == null ? "custo —" : "~R$ " + BoardModel.formatDec(b.cost(), 2) + (b.anyCostMissing ? " parcial (+viagens sem custo)" : ""))
                    + (b.incomplete ? "  ·  (!) cobertura incompleta em alguma viagem" : b.partial ? "  ·  parcial em alguma viagem" + (b.anyLegacy ? " (inclui legado)" : "") : ""));
            ui.scaleText(l2, 14);
            l2.setTextColor(ui.p.textDim);
            row.addView(l2, ui.matchW());
            sumBox.addView(row, ui.margins(ui.matchW(), 0, 0, 0, 6));
        }
        TextView foot = ui.label("Consumo do período = soma dos km cobertos ÷ soma dos litros (não é média dos km/L das viagens). "
                + "\"+\" no custo = há viagens sem custo (litros parciais ou sem preço), não somadas.");
        ui.scaleText(foot, 14);
        sumBox.addView(foot, ui.margins(ui.matchW(), 4, 0, 0, 0));
    }

    // ---------------------------------------------------------------- agregados e gráficos (ex-"Viagens e Custos")

    /** 1 Hz: só compara a versão do repositório e o filtro; recalcula somente se mudou. */
    private void pollTripStats() {
        if (loading) return;
        TripRepository repo = MyTripService.get().repo();
        long nowMs = System.currentTimeMillis();
        long localDay = (nowMs + TimeZone.getDefault().getOffset(nowMs)) / 86400000L;   // vira à meia-noite local: recalcula as 7 barras
        String key = win + ":" + (repo == null ? -1 : repo.version()) + ":" + sim + ":" + localDay;
        if (key.equals(loadedKey)) return;
        reloadTripStats(key, repo);
    }

    private void reloadTripStats(final String key, final TripRepository repo) {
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
                if (g == gen) applyStats(fl, tz, now);
            });
        });
    }

    private void applyStats(Loaded l, TimeZone tz, long now) {
        stats = l;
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
            charts[i].setPointInfo(pointInfo(i, l, specs[i].length(), tz, now));   // o texto do toque (C34)
            chartHas[i] = specs[i].hasData();
        }
        layoutCharts();
        Ui.setTextIfChanged(notes, notesText(l));
        bindWeek();
        bindDiary();   // C24: também no fim da leitura (abrir a tela mostra o mês sem esperar o tick de 1 s)
    }

    /** Texto de cada ponto do gráfico {@code idx} (C34): dia, km, km/L e custo quando existem; nunca inventa número. */
    private String[] pointInfo(int idx, Loaded l, int count, TimeZone tz, long now) {
        if (count <= 0 || l == null || l.agg == null) return null;
        String[] out = new String[count];
        if (idx == 0 || idx == 1 || idx == 5) {   // por viagem: o mesmo RABO da série (ordem e corte idênticos ao ChartSpec)
            List<TripCostModel.Row> p = l.rows;
            int from = Math.max(0, p.size() - count);
            for (int i = 0; i < count && from + i < p.size(); i++) {
                TripCostModel.Row r = p.get(from + i);
                out[i] = "Viagem de " + TripCostModel.shortDateTime(r.pt.startMs, tz) + "  ·  " + r.kmText() + " km  ·  "
                        + (r.pt.idleOnly ? "marcha lenta (sem km/L)" : r.kmPerLText() + " km/L") + "  ·  custo " + r.costText();
            }
            return out;
        }
        if (idx == 2 || idx == 4) {   // por período: as mesmas baldes do gráfico, em ordem cronológica
            List<TripSummaries.Bucket> b = chrono(l.agg);
            int from = Math.max(0, b.size() - count);
            for (int i = 0; i < count && from + i < b.size(); i++) {
                TripSummaries.Bucket k = b.get(from + i);
                Double avg = k.avgKmPerL();
                out[i] = k.label + "  ·  " + k.trips + (k.trips == 1 ? " viagem" : " viagens") + "  ·  " + TripCostModel.km(Double.valueOf(k.km)) + " km  ·  "
                        + (avg == null ? TripCostModel.DASH : TripCostModel.kmPerL(avg)) + " km/L  ·  "
                        + (k.cost() == null ? "custo " + TripCostModel.DASH : "custo " + TripCostModel.brl(k.cost(), true) + (k.anyCostMissing ? " (parcial)" : ""));
            }
            return out;
        }
        // idx == 3: km por dia — dias de calendário CONSECUTIVOS terminando hoje (a mesma série do ChartSpec)
        Map<Long, Double> kmByDay = new HashMap<>();
        for (TripStats.DayKm d : l.agg.kmPerDaySeries) kmByDay.put(d.dayStartMs, Double.valueOf(d.km));
        long today = TripSummaries.periodStart(now, TripSummaries.Period.DAY, tz);
        Calendar cal = Calendar.getInstance(tz, Locale.ROOT);
        for (int i = 0; i < count; i++) {
            cal.setTimeInMillis(today);
            cal.add(Calendar.DAY_OF_MONTH, -(count - 1 - i));   // dias de calendário (não 24 h): igual à série do ChartSpec
            long dayMs = cal.getTimeInMillis();
            Double v = kmByDay.get(Long.valueOf(dayMs));
            out[i] = dayLabel(dayMs, tz) + "  ·  " + (v == null ? "sem viagem" : TripCostModel.km(v) + " km");
        }
        return out;
    }

    /** Os agregados vêm do mais recente para o mais antigo; o gráfico é cronológico (o mesmo corte do TripCostModel). */
    private static List<TripSummaries.Bucket> chrono(TripStats.Aggregate a) {
        TripSummaries.Period bp = TripCostModel.bucketPeriod(a.window);
        List<TripSummaries.Bucket> src = bp == TripSummaries.Period.MONTH ? a.monthly : bp == TripSummaries.Period.WEEK ? a.weekly : a.daily;
        List<TripSummaries.Bucket> out = new ArrayList<>(src);
        Collections.reverse(out);
        return out;
    }

    /** "qui 18/12" (o mesmo estilo do gráfico diário; sem depender de nomes de dia do sistema). */
    private static String dayLabel(long ms, TimeZone tz) {
        Calendar c = Calendar.getInstance(tz, Locale.ROOT);
        c.setTimeInMillis(ms);
        return WEEKDAY[c.get(Calendar.DAY_OF_WEEK) - 1] + " " + two(c.get(Calendar.DAY_OF_MONTH)) + "/" + two(c.get(Calendar.MONTH) + 1);
    }

    private static String two(int v) { return v < 10 ? "0" + v : Integer.toString(v); }

    private void setUnit(DailyConsumptionModel.Unit u) {
        if (unit == u) return;
        unit = u;
        applyUi();
        bindWeek();
    }

    /** Recalcula KPIs e barras diárias a partir da última leitura (só ao carregar ou trocar a unidade; nunca por frame). */
    private void bindWeek() {
        if (stats == null) return;
        TimeZone tz = TimeZone.getDefault();
        DailyConsumptionModel m = DailyConsumptionModel.build(stats.daily, unit, tz);
        dayChart.bind(m, ui.p);
        TripCostModel.WeekSummary w = TripCostModel.weekSummary(stats.daily, unit);
        String[] v = {w.consumption, w.km, w.liters, w.cost, w.trips};
        String[] sub = {w.consumptionSub, w.kmSub, w.litersSub, w.costSub, w.tripsSub};
        for (int i = 0; i < 5; i++) {
            Ui.setTextIfChanged(wkValue[i], v[i]);
            Ui.setTextIfChanged(wkSub[i], sub[i]);
        }
        Ui.setTextIfChanged(wkLabel[3], w.costPartial ? "Custo (parcial)" : WK_LABELS[3]);
        Ui.setTextIfChanged(weekTrend, sim ? TripCostModel.SIM_EMPTY : stats.noRepo ? "Armazenamento de viagens não iniciado."
                : stats.err != null ? "Falha ao ler as viagens (" + stats.err + ")." : w.trend);
        if (chartSel == CHART_DAILY) {
            int sel = dayChart.selectedIndex();
            Ui.setTextIfChanged(pointDetail, sel >= 0 ? m.bars[sel].detail : DAILY_HINT);
        }
    }

    /** Gráfico a mostrar: o Diário (-1, sem posição no vetor) vale sempre; escolhido sem dado cai no primeiro com dado ou no Diário. */
    static int resolveChart(int wanted, boolean[] has) {
        if (wanted <= CHART_DAILY || wanted >= has.length) return CHART_DAILY;
        if (has[wanted]) return wanted;
        for (int idx : CHART_ORDER) if (idx != CHART_DAILY && has[idx]) return idx;
        return CHART_DAILY;
    }

    /** Mostra o gráfico escolhido (Diário ou um dos 6; sem dado, cai no Diário). Chamado só ao carregar/trocar de gráfico. */
    private void layoutCharts() {
        chartSel = resolveChart(chartSel, chartHas);
        View want = chartSel == CHART_DAILY ? dayChart : charts[chartSel];
        if (chartBox.getChildCount() != 1 || chartBox.getChildAt(0) != want) {   // já na tela: não reanexa (evita recrescer a barra)
            chartBox.removeAllViews();
            chartBox.addView(want, Ui.fill());
        }
        int n = 0;   // o Diário já entra na contagem do laço
        for (int idx : CHART_ORDER) {
            boolean has = idx == CHART_DAILY || chartHas[idx];
            chartChip[idx + 1].setVisibility(has ? View.VISIBLE : View.GONE);
            ui.setPrimary(chartChip[idx + 1], idx == chartSel);
            if (has) n++;
        }
        chartPick.setVisibility(n > 1 ? View.VISIBLE : View.GONE);   // um único gráfico: sem seletor
        unitSel.view.setVisibility(sub == PAGE_CHARTS && chartSel == CHART_DAILY ? View.VISIBLE : View.GONE);
        Ui.setTextIfChanged(chartNote, chartSel == CHART_DAILY ? DAILY_NOTE
                : "Sem barra/linha = sem dado, não zero. Últimos " + TripCostModel.MAX_POINTS + " pontos. Deslize muda o período.");
        Ui.setTextIfChanged(pointDetail, chartSel == CHART_DAILY ? DAILY_HINT : TAP_HINT);
    }

    /** Deslize no gráfico muda o período (C34): Hoje -> 7 dias -> 30 dias -> Tudo, sem dar a volta. */
    private void onChartSwipe(int dir) {
        TripStats.Window next = stepWindow(win, dir);
        if (next == win) return;
        win = next;
        applyUi();
        pollTripStats();
    }

    /**
     * C24: caderno de abastecimentos do mês corrente contra o mês anterior. Custo REAL dos preços DIGITADOS (nunca
     * estimado); a janela de km vem dos hodômetros dos lançamentos, esticada até o hodômetro REAL atual. Simulado não
     * é gravado: não há diário.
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
}
