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

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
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
import br.os308.shell.vehicle.MyTrip;
import br.os308.shell.vehicle.MyTripRecorder;
import br.os308.shell.vehicle.MyTripService;
import br.os308.shell.vehicle.SqliteTripRepository;
import br.os308.shell.vehicle.TripBackup;
import br.os308.shell.vehicle.TripHistory;
import br.os308.shell.vehicle.TripPurge;
import br.os308.shell.vehicle.TripRepository;
import br.os308.shell.vehicle.TripSummaries;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.TripPresenter;

/**
 * Viagens do carro: Trip A | Trip B (computador de bordo ORIGINAL da Peugeot, quadros Raise, SOMENTE leitura) | Minha viagem
 * (gravada pelo 308 OS: Viagem atual, Histórico, Resumos dia/semana/mês, detalhe com gráfico por trecho e CSV).
 * Combustível, litros e custo de "Minha viagem" são ESTIMATIVAS do OBD (vazão de ar) salvo onde o texto disser "medido (Raise)";
 * "—" = sem dado suficiente. Dado simulado nunca é gravado nem aparece aqui. Alvos de toque >= 48 dp.
 */
public final class HistoryScreen extends Screen {
    private static final int S_CUR = 0, S_HIST = 1, S_SUM = 2;

    private final SimpleDateFormat dayFmt = new SimpleDateFormat("dd/MM HH:mm", Locale.ROOT), hourFmt = new SimpleDateFormat("HH:mm", Locale.ROOT),
            fullFmt = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ROOT);
    private final Date tmp = new Date();
    private int sub = S_CUR, period;
    private String detailId;

    private TextView[] subBtn = new TextView[3], perBtn = new TextView[3];
    private LinearLayout subRow, perRow;
    private TextView exportBtn, status;
    private FrameLayout content;
    private View curPanel, histPanel, sumPanel, detailPanel;
    // viagem atual
    private final TextView[] cur = new TextView[8];
    private TextView curStatus, curQuality, endBtn, curNote;
    // listas
    private LinearLayout histBox, sumBox;
    private TextView histInfo;
    private String histSig = "", sumSig = "";
    private long histVer = -1;
    private String sumVerKey = "";

    // ---- apagar histórico (C29): marcar linhas e purgar por marcadas/data/mês/tudo, com desfazer de 30 s
    /** Segurar 1,5 s confirma; "Desfazer" fica por 30 s; a cópia de segurança espera até 8 s. */
    private static final long HOLD_MS = 1500, UNDO_MS = 30_000, BACKUP_TIMEOUT_MS = 8000;
    private boolean selMode;
    private final LinkedHashSet<String> marked = new LinkedHashSet<>();
    private volatile boolean lastMoving;   // carro em movimento no último snapshot: a purga só dispara parado
    private TextView selectBtn, markedBtn, beforeBtn, monthBtn, allBtn, exitBtn, undoBtn;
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
    // detalhe
    private final TextView[] det = new TextView[8];
    private TextView detTitle, detInfo, detChartNote;
    private TripBarChart chart;
    private static final String[] CUR_LABELS = {"Distância", "Duração", "Em movimento", "Parado", "Consumo médio", "Combustível", "Vel. média", "Custo"};
    private static final String[] CUR_UNITS = {"km", "", "", "", "km/L", "L", "km/h", ""};

    public HistoryScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Minhas viagens"; }

    // ---------------------------------------------------------------- construção

    private TextView seg(String label, View.OnClickListener l) {
        TextView b = ui.button(label, false, l);
        b.setTextSize(16);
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
        out[i] = ui.text("—", 32, ui.p.text, true);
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

    @Override
    protected View build() {
        LinearLayout root = ui.col();
        LinearLayout top = ui.row();
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(new View(ui.ctx()), Ui.weight(1f));
        TextView costBtn = seg("Viagens e Custos", v -> host.show("tripcost"));
        top.addView(costBtn, ui.margins(new LinearLayout.LayoutParams(ui.dp(190), ui.dp(48)), 0, 0, 8, 0));
        undoBtn = seg("Desfazer", v -> undoPurge());
        undoBtn.setVisibility(View.GONE);   // aparece por 30 s depois de apagar histórico (C29)
        top.addView(undoBtn, ui.margins(new LinearLayout.LayoutParams(ui.dp(140), ui.dp(48)), 0, 0, 8, 0));
        exportBtn = seg("Exportar CSV", v -> export());
        top.addView(exportBtn, new LinearLayout.LayoutParams(ui.dp(170), ui.dp(48)));
        root.addView(top, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(52)));

        subRow = ui.row();
        subRow.setGravity(Gravity.CENTER_VERTICAL);
        String[] sn = {"Viagem atual", "Histórico", "Resumos"};
        for (int i = 0; i < 3; i++) {
            final int s = i;
            subBtn[i] = seg(sn[i], v -> setSub(s));
            subRow.addView(subBtn[i], btnLp(140));
        }
        perRow = ui.row();
        String[] pn = {"Dia", "Semana", "Mês"};
        for (int i = 0; i < 3; i++) {
            final int p = i;
            perBtn[i] = seg(pn[i], v -> { period = p; sumSig = ""; sumVerKey = ""; applyUi(); refreshSummaries(); });
            perRow.addView(perBtn[i], btnLp(90));
        }
        subRow.addView(new View(ui.ctx()), ui.margins(Ui.weight(1f), 0, 0, 0, 0));
        subRow.addView(perRow);
        root.addView(subRow, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(52)), 0, 4, 0, 0));

        status = ui.label("");
        status.setTextSize(16);
        status.setMaxLines(2);
        root.addView(status, ui.margins(ui.matchW(), 4, 2, 0, 2));

        content = new FrameLayout(ui.ctx());
        curPanel = scroll(buildCurrent());
        histPanel = buildHistory();
        sumPanel = buildSummaries();
        detailPanel = scroll(buildDetail());
        for (View v : new View[] {curPanel, histPanel, sumPanel, detailPanel}) content.addView(v, Ui.fill());
        root.addView(content, Ui.vweight(1));
        applyUi();
        return root;
    }

    /** Painel alto: rola em vez de cortar o texto em 1024x600. */
    private View scroll(View card) {
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(card, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        return sv;
    }

    private View buildCurrent() {
        LinearLayout p = ui.card();
        p.addView(selectedTilesRow(cur, 0, 1, 4), ui.matchW());
        curStatus = ui.text("", 16, ui.p.text, true);
        p.addView(curStatus, ui.margins(ui.matchW(), 0, 10, 0, 0));
        curQuality = ui.text("", 18, ui.p.text, true);
        curQuality.setMaxLines(3);
        p.addView(curQuality, ui.margins(ui.matchW(), 0, 4, 0, 0));
        TextView detailHeading = ui.text("Detalhes da viagem", 18, ui.p.text, true);
        p.addView(detailHeading, ui.margins(ui.matchW(), 0, 10, 0, 0));
        p.addView(selectedTilesRow(cur, 2, 3, 5, 6), ui.matchW());
        p.addView(selectedTilesRow(cur, 7), ui.margins(ui.matchW(), 0, 8, 0, 0));
        endBtn = seg("Encerrar Minha viagem", v -> {
            MyTripRecorder r = MyTripService.get().recorder();
            if (r != null) r.finish(System.currentTimeMillis());
            refreshCurrent();
        });
        p.addView(endBtn, ui.margins(new LinearLayout.LayoutParams(ui.dp(260), ui.dp(48)), 0, 8, 0, 0));
        curNote = ui.label("A viagem começa com a ignição ligada e termina com a ignição desligada (ou a queda de energia da central, "
                + "que fecha a viagem no último checkpoint). Parar no trânsito ou perder o OBD NÃO encerra. "
                + "Consumo = km com dado ÷ litros desses km (nunca média de instantâneos).");
        curNote.setTextSize(12);
        p.addView(curNote, ui.margins(ui.matchW(), 6, 0, 0, 0));
        return p;
    }

    private View buildHistory() {
        LinearLayout p = ui.card();
        histInfo = ui.label("");
        histInfo.setTextSize(16);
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
        histBox = ui.col();
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(histBox);
        p.addView(sv, Ui.vweight(1));
        return p;
    }

    private View buildSummaries() {
        LinearLayout p = ui.card();
        sumBox = ui.col();
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(sumBox);
        p.addView(sv, Ui.vweight(1));
        return p;
    }

    private View buildDetail() {
        LinearLayout p = ui.card();
        LinearLayout head = ui.row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(seg("← Voltar", v -> { detailId = null; applyUi(); }), new LinearLayout.LayoutParams(ui.dp(130), ui.dp(48)));
        detTitle = ui.text("", 18, ui.p.text, true);
        head.addView(detTitle, ui.margins(Ui.weight(1f), 12, 0, 0, 0));
        p.addView(head, ui.matchW());
        p.addView(tilesRow(det, 0), ui.margins(ui.matchW(), 0, 8, 0, 0));
        p.addView(tilesRow(det, 4), ui.margins(ui.matchW(), 0, 6, 0, 0));
        detInfo = ui.label("");
        detInfo.setTextSize(12);
        p.addView(detInfo, ui.margins(ui.matchW(), 6, 0, 0, 0));
        chart = new TripBarChart(ui.ctx(), ui);
        p.addView(chart, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(170)), 0, 6, 0, 0));
        detChartNote = ui.label("Consumo por trecho de 1 km, ESTIMADO pelo OBD (vazão de ar). Barra cheia = cobertura completa; hachurada = parcial; "
                + "tracejado vazio = sem dado.");
        detChartNote.setTextSize(UiTokens.FONT_NOTE);
        p.addView(detChartNote, ui.matchW());
        return p;
    }

    // ---------------------------------------------------------------- navegação

    private void setSub(int s) {
        sub = s;
        detailId = null;
        applyUi();
        refreshAll();
    }

    private void applyUi() {
        for (int i = 0; i < 3; i++) {
            ui.setPrimary(subBtn[i], sub == i && detailId == null);
            ui.setPrimary(perBtn[i], period == i);
        }
        boolean mine = true;
        subRow.setVisibility(View.VISIBLE);
        perRow.setVisibility(mine && sub == S_SUM ? View.VISIBLE : View.GONE);
        exportBtn.setVisibility(mine ? View.VISIBLE : View.INVISIBLE);
        curPanel.setVisibility(mine && sub == S_CUR && detailId == null ? View.VISIBLE : View.GONE);
        histPanel.setVisibility(mine && sub == S_HIST && detailId == null ? View.VISIBLE : View.GONE);
        sumPanel.setVisibility(mine && sub == S_SUM && detailId == null ? View.VISIBLE : View.GONE);
        detailPanel.setVisibility(mine && detailId != null ? View.VISIBLE : View.GONE);
    }

    /** Pedido da Home ("Detalhes" de Minha viagem): a próxima abertura vai direto para Minha viagem > Viagem atual. */
    private static volatile boolean wantCurrent;

    public static void requestCurrent() { wantCurrent = true; }

    @Override
    public void onShow() {
        if (wantCurrent) { wantCurrent = false; sub = S_CUR; detailId = null; }
        if (content == null) return;
        BoardFeed.get().attachMyTrips(ui.ctx().getApplicationContext());   // reforço: o gancho oficial é na MainActivity
        histSig = sumSig = "";
        histVer = -1;
        sumVerKey = "";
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
            return;
        }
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
        if (detailId != null) return;
        if (sub == S_CUR) refreshCurrent();
        else if (sub == S_HIST) refreshHistory();
        else refreshSummaries();
    }

    private String exportMsg = "";

    private void export() {
        exportMsg = "Exportando…";
        refreshAll();
        final View v = view();
        new Thread(() -> {
            final MyTripService.Export e = MyTripService.get().exportCsv();
            v.post(() -> {
                exportMsg = e.message;
                refreshAll();
            });
        }, "mytrip-csv").start();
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



    // ---------------------------------------------------------------- histórico

    private final java.util.concurrent.ExecutorService bg = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "mytrip-ui-read");
        t.setDaemon(true);
        return t;
    });

    /** Assinatura de reconstrução: id, distância, litros e fechamento (qualquer um muda a linha exibida). */
    private static String sig(List<MyTrip> list, String prefix) {
        StringBuilder sig = new StringBuilder(prefix).append(list.size());
        for (MyTrip t : list) {
            sig.append(t.id.hashCode()).append(':').append(Math.round(t.distKm * 10)).append(':').append(Math.round(t.fuelL() * 100))
               .append(':').append(t.closed ? t.endMs : 0).append(';');
        }
        return sig.toString();
    }

    private void refreshHistory() {
        final TripRepository repo = MyTripService.get().repo();
        if (repo == null) {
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
            final String sg = sig(list, (rErr == null ? "" : "R" + rErr) + (wErr == null ? "" : "W" + wErr));
            view().post(() -> applyHistory(list, sg, rErr, wErr));
        });
    }

    private void applyHistory(List<MyTrip> list, String sg, String rErr, String wErr) {
        if (sg.equals(histSig)) return;   // nada mudou: não reconstruir (preserva a rolagem)
        histSig = sg;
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
        for (MyTrip t : list) histBox.addView(histRow(t), ui.margins(ui.matchW(), 0, 0, 0, 6));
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
        String avg = pv.avgUnit.isEmpty() ? "Média indisponível" : pv.avg + " " + pv.avgUnit;
        TextView l2 = ui.text(avg + "  ·  " + pv.fuelBasis + "  ·  Cobertura " + pv.coverageState
                + (MyTrip.ORIGIN_MIGRATED.equals(t.origin) ? "  ·  migrada" : ""), 16, ui.p.textDim, false);
        l2.setMaxLines(2);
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
            view().post(() -> { if (t != null) showDetail(t, segs); });
        });
    }

    private void showDetail(MyTrip t, List<br.os308.shell.vehicle.TripSegment> segs) {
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
        chart.setData(segs);
        applyUi();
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
        delCopies.setTextSize(14);
        delCopies.setTextColor(ui.p.text);
        body.addView(delCopies, ui.matchW());
        final TextView feedback = ui.label("Confirme segurando o botão por 1,5 s.");
        feedback.setTextSize(13);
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
            if (plan.trips > 1 && svc.persistent()) {   // cópia de segurança é PRÉ-CONDIÇÃO: sem ela, nada é apagado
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

    // ---------------------------------------------------------------- resumos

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
            l2.setTextSize(13);
            l2.setTextColor(b.incomplete || b.partial ? ui.p.warn : ui.p.textDim);
            row.addView(l2, ui.matchW());
            sumBox.addView(row, ui.margins(ui.matchW(), 0, 0, 0, 6));
        }
        TextView foot = ui.label("Consumo do período = soma dos km cobertos ÷ soma dos litros (não é média dos km/L das viagens). "
                + "\"+\" no custo = há viagens sem custo (litros parciais ou sem preço), não somadas.");
        foot.setTextSize(11);
        sumBox.addView(foot, ui.margins(ui.matchW(), 4, 0, 0, 0));
    }
}
