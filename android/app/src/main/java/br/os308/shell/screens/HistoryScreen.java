package br.os308.shell.screens;

import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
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
import br.os308.shell.vehicle.TripHistory;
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

    @Override public void onVehicle(VehicleSnapshot s) { if (content != null) refreshAll(); }

    private void refreshAll() {
        MyTripService svc = MyTripService.get();
        if (!svc.ready()) {
            Ui.setTextIfChanged(status, "Gravador de viagens ainda não iniciado.");
            status.setTextColor(ui.p.warn);
            return;
        }
        boolean memOnly = !svc.persistent();
        if (memOnly) {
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
        String info = rErr != null && list.isEmpty() ? "Histórico ilegível no momento (" + rErr + "). As viagens não foram apagadas por esta tela."
                : list.isEmpty() ? "Nenhuma viagem gravada ainda. A viagem começa com a ignição ligada e termina com a ignição desligada."
                : list.size() + " viagem(ns) · " + BoardModel.formatDec(km, 1) + " km no total · toque numa viagem para ver os detalhes";
        if (rErr != null && !list.isEmpty()) info += " · leitura incompleta (" + rErr + ")";
        if (wErr != null) info += " · ATENÇÃO: última gravação falhou (" + wErr + "), viagem atual pode não estar salva";
        histInfo.setText(info);
        histBox.removeAllViews();
        for (MyTrip t : list) histBox.addView(histRow(t), ui.margins(ui.matchW(), 0, 0, 0, 6));
    }

    private View histRow(final MyTrip t) {
        LinearLayout row = ui.col();
        row.setMinimumHeight(ui.dp(88));
        row.setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(6));
        row.setBackground(ui.round(Palette.withAlpha(ui.p.text, 14), 12));
        row.setClickable(true);
        row.setOnClickListener(v -> openDetail(t.id));
        tmp.setTime(t.startMs);
        row.addView(ui.text(dayFmt.format(tmp) + " → " + hour(t.endMs) + "  ·  " + BoardModel.formatDec(t.distKm, 1) + " km  ·  " + dur(t.durationMs()),
                18, ui.p.text, true), ui.matchW());
        TripPresenter.MyTripView pv = TripPresenter.myTrip(t);
        String avg = pv.avgUnit.isEmpty() ? "Média indisponível" : pv.avg + " " + pv.avgUnit;
        TextView l2 = ui.text(avg + "  ·  " + pv.fuelBasis + "  ·  Cobertura " + pv.coverageState
                + (MyTrip.ORIGIN_MIGRATED.equals(t.origin) ? "  ·  migrada" : ""), 16, ui.p.textDim, false);
        l2.setMaxLines(2);
        row.addView(l2, ui.matchW());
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
