package br.os308.shell.screens.diag;

import android.util.AtomicFile;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.WeakHashMap;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.core.UiTokens;
import br.os308.shell.screens.TripAbScreen;
import br.os308.shell.vehicle.CalibrationLedger;
import br.os308.shell.vehicle.DailyEconomy;
import br.os308.shell.vehicle.EcoPolicy;
import br.os308.shell.vehicle.MyTrip;
import br.os308.shell.vehicle.MyTripRecorder;
import br.os308.shell.vehicle.MyTripService;
import br.os308.shell.vehicle.TripRepository;
import br.os308.shell.vehicle.TripSegment;
import br.os308.shell.vehicle.TripXrayModel;
import br.os308.shell.vehicle.TripXrayModel.Tipo;
import br.os308.shell.vehicle.TripXrayModel.Trecho;
import br.os308.shell.vehicle.VehicleSnapshot;

public final class TripXrayScreen extends Screen {
    private static final Locale PT_BR = new Locale("pt", "BR");
    // MainActivity.show entrega o pedido sincronicamente a onShow, na thread da UI.
    private static final WeakHashMap<MainActivity, String> REQUESTS = new WeakHashMap<>();
    private final TripAbScreen tripAb;
    private Ui.Choice tabs;
    private final View[] pages = new View[3];
    private final TextView[] kpis = new TextView[5];
    private final TextView[] filters = new TextView[Tipo.values().length + 1];
    private TextView summary, detail, coverageLegend, status, axis, axisNote, csv, json, calibration;
    private LinearLayout coverage, controls;
    private boolean exportOn;
    private ScrollView overview;
    private TripXrayTimelineView timeline;
    private TripXrayModel model;
    private MyTrip trip;
    private Tipo filter;
    private Trecho selected;
    private boolean time;
    private int tab;
    private int visit;

    public TripXrayScreen(MainActivity host, Ui ui) {
        super(host, ui);
        tripAb = new TripAbScreen(host, ui);
    }

    public static void open(MainActivity host, String id) {
        REQUESTS.put(host, id);
        try {
            host.show("tripxray");
        } finally {
            REQUESTS.remove(host);
        }
    }

    @Override public String title() { return "Raio-X da viagem"; }

    @Override protected View build() {
        LinearLayout root = ui.col();
        tabs = ui.choice(new String[] {"Viagem", "Calibração", "Trip A"}, -1, this::selectTab);
        root.addView(tabs.view, ui.matchW());

        overview = new ScrollView(ui.ctx());
        LinearLayout body = ui.card();
        summary = ui.body("");
        body.addView(summary, ui.matchW());

        boolean narrow = narrowLayout();   // UX-12: 800x480 — as colunas viram pilha dentro da rolagem
        LinearLayout metrics = ui.col();   // 3 + 2: cinco colunas não comportavam valores grandes
        LinearLayout line = null;
        String[] labels = {"Distância", "Consumo est.", "Custo", "Tempo parado", "Delta semanal (km/L)"};
        for (int i = 0; i < labels.length; i++) {
            LinearLayout cell = ui.col();
            cell.setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(6));
            cell.setBackground(ui.cardBg(ui.p.surface2));
            cell.addView(ui.label(labels[i]), ui.matchW());
            kpis[i] = ui.text("—", 28, ui.p.text, true);
            cell.addView(kpis[i], ui.matchW());
            if (narrow) metrics.addView(cell, ui.margins(ui.matchW(), 0, 0, 0, 4));
            else {
                if (i == 0 || i == 3) {
                    line = ui.row();
                    line.setGravity(Gravity.NO_GRAVITY);
                    metrics.addView(line, ui.margins(ui.matchW(), 0, 0, 0, 4));
                }
                addWeighted(line, cell);
            }
        }
        addBlock(body, metrics);

        controls = narrow ? ui.col() : ui.row();
        axis = action("Por distância", v -> {
            time = !time;
            renderTimeline();
        });
        if (narrow) controls.addView(axis, ui.margins(ui.matchW(), 0, 0, 0, 4));
        else addWeighted(controls, axis);
        filters[0] = action("Todos", v -> setFilter(null));
        if (narrow) controls.addView(filters[0], ui.margins(ui.matchW(), 0, 0, 0, 4));
        else addWeighted(controls, filters[0]);
        for (Tipo type : Tipo.values()) {
            TextView chip = action(typeLabel(type), v -> setFilter(type));
            View swatch = new View(ui.ctx());
            swatch.setBackgroundColor(TripXrayTimelineView.color(ui, type));
            LinearLayout key = ui.col();
            key.addView(chip, ui.matchW());
            key.addView(swatch, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(3)));
            filters[type.ordinal() + 1] = chip;
            if (narrow) controls.addView(key, ui.margins(ui.matchW(), 0, 0, 0, 4));
            else addWeighted(controls, key);
        }
        addBlock(body, controls);
        axisNote = ui.label("");
        body.addView(axisNote, ui.matchW());
        timeline = new TripXrayTimelineView(ui);
        addBlock(body, timeline, ui.dp(122));
        detail = ui.body("");
        addBlock(body, detail);

        coverage = ui.row();
        addBlock(body, coverage, ui.dp(10));
        coverageLegend = ui.label("");
        body.addView(coverageLegend, ui.matchW());

        csv = null;
        json = null;
        body.addView(ui.details("Exportar viagem (CSV ou JSON)", () -> {
            LinearLayout exports = ui.row();
            csv = action("Exportar CSV", v -> export(false));
            json = action("Exportar JSON", v -> export(true));
            addWeighted(exports, csv);
            addWeighted(exports, json);
            setExportEnabled(exportOn);
            return exports;
        }), ui.matchW());
        status = ui.body("");
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status, ui.matchW());
        overview.addView(body);
        pages[0] = overview;

        ScrollView ledgerScroll = new ScrollView(ui.ctx());
        LinearLayout ledger = ui.card();
        ledger.addView(ui.title("Histórico de calibração"));
        calibration = ui.body("");
        addBlock(ledger, calibration);
        ledgerScroll.addView(ledger);
        pages[1] = ledgerScroll;

        ScrollView tripAScroll = new ScrollView(ui.ctx());
        tripAScroll.addView(tripAb.view());
        pages[2] = tripAScroll;
        for (View page : pages) root.addView(page, Ui.vweight(1));
        selectTab(0);
        return root;
    }

    private TextView action(String text, View.OnClickListener click) {
        TextView button = ui.button(text, false, click);
        ui.scaleText(button, 15);
        button.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        button.setMinHeight(ui.dp(UiTokens.TOUCH_PRIMARY));
        button.setMinWidth(ui.dp(48));
        return button;
    }

    private void addWeighted(LinearLayout row, View child) {
        row.addView(child, ui.margins(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1), 0, 0, 4, 0));
    }

    /** UX-12: telas estreitas (fallback 800x480) empilham KPIs e filtros em vez de espremer — a página já rola na vertical. */
    private boolean narrowLayout() {
        return ui.ctx().getResources().getConfiguration().screenWidthDp < 900;
    }

    private void addBlock(LinearLayout parent, View child) {
        addBlock(parent, child, LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private void addBlock(LinearLayout parent, View child, int height) {
        parent.addView(child, ui.margins(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, height), 0, 8, 0, 0));
    }

    private void selectTab(int index) {
        if (tab == 2 && index != 2) tripAb.onHide();
        tab = index;
        tabs.set(index);
        for (int i = 0; i < pages.length; i++) pages[i].setVisibility(i == index ? View.VISIBLE : View.GONE);
        if (index == 1) renderCalibration();
        if (index == 2) tripAb.onShow();
    }

    @Override public void onVehicle(VehicleSnapshot snapshot) {
        if (tab == 2) tripAb.onVehicle(snapshot);
    }

    @Override public void onShow() {
        String id = REQUESTS.get(host);
        int request = ++visit;
        trip = null;
        model = null;
        selected = null;
        filter = null;
        time = false;
        selectTab(0);
        overview.scrollTo(0, 0);
        status.setText("");
        render("Carregando viagem…");
        new Thread(() -> load(id, request), "308-raio-x").start();
    }

    @Override public void onHide() {
        visit++;
        if (tab == 2) tripAb.onHide();
    }

    private void load(String id, int request) {
        MyTripService service = MyTripService.get();
        MyTripRecorder recorder = service.recorder();
        TripRepository repo = service.repo();
        MyTrip active = null;
        List<TripSegment> segments = Collections.emptyList();
        if (recorder != null) {
            synchronized (recorder) {
                active = recorder.current();
                if (active != null && (id == null || active.id.equals(id))) segments = recorder.currentSegments();
            }
        }
        MyTrip loaded = id == null || (active != null && id.equals(active.id))
                ? active : repo == null ? null : repo.get(id);
        if (loaded != null && loaded != active && repo != null) segments = repo.segments(loaded.id);
        String error = repo == null ? null : repo.readError();
        DailyEconomy.WeekRef week = null;
        if (loaded != null && repo != null && !loaded.simulated) {
            List<MyTrip> history = repo.listClosed();
            week = DailyEconomy.build(history, loaded.startMs, TimeZone.getDefault(),
                    CalibrationLedger.entries(host.prefs()), EcoPolicy.DEFAULT).weekRef;
        }
        TripXrayModel result = loaded == null || loaded.simulated ? null
                : new TripXrayModel(segments, loaded.avgPricePerL(), week, loaded);
        host.runOnUiThread(() -> {
            if (request != visit) return;
            trip = loaded;
            model = result;
            String message = error != null ? "Falha ao ler o histórico."
                    : loaded == null ? "Viagem indisponível."
                    : loaded.simulated ? "SIMULADO · sem trechos registrados pelo gravador real." : "";
            render(message);
        });
    }

    private void render(String message) {
        boolean hasSegments = model != null && !model.trechos.isEmpty();
        String identity = trip == null ? "" : (trip.simulated ? "SIMULADO · " : "")
                + date(trip.startMs) + "\n";
        summary.setText(identity + (model == null ? message : model.resumo()
                + (message.isEmpty() ? "" : "\n" + message)));
        kpis[0].setText(trip == null ? "—" : number(trip.totalKm(), 2, " km"));
        kpis[1].setText(number(model == null ? null : model.litrosPor100Km, 2, " L/100 km"));
        Double cost = trip == null ? null : trip.cost();
        Double partialCost = trip == null ? null : trip.costCovered();
        kpis[2].setText(cost != null ? "R$ " + number(cost, 2, "")
                : partialCost != null ? "R$ " + number(partialCost, 2, "") + " (parcial)" : "—");
        kpis[3].setText(duration(model == null ? null : model.tempoParadoMs));
        Double delta = model == null ? null : model.deltaSemanalPct;
        kpis[4].setText(delta == null ? "—" : String.format(PT_BR, "%+.1f%%", delta));
        controls.setVisibility(hasSegments ? View.VISIBLE : View.GONE);
        axis.setEnabled(hasSegments);
        for (TextView chip : filters) chip.setEnabled(hasSegments);
        setExportEnabled(hasSegments);
        renderTimeline();
        renderCoverage();
    }

    private void renderCoverage() {
        coverage.removeAllViews();
        boolean available = model != null && model.distanciaKm > 0;
        coverage.setVisibility(available ? View.VISIBLE : View.GONE);
        if (available) {
            addCoverage(model.percentualOem, ui.p.ok);
            addCoverage(model.percentualEstimado, ui.p.accent);
            addCoverage(model.percentualSemSinal, ui.p.textDim);
        }
        String label = available ? "Cobertura dos trechos por km · OEM " + number(model.percentualOem, 1, "%")
                + " · Estimado " + number(model.percentualEstimado, 1, "%")
                + " · Sem sinal " + number(model.percentualSemSinal, 1, "%")
                : "Cobertura por km dos trechos indisponível.";
        if (model != null) label += "\nLitros nos trechos: " + number(model.litros, 2, " L estimados");
        if (trip != null && trip.raiseKm > 0) {
            label += "\nOEM no total da viagem: " + number(trip.raiseKm, 2, " km") + " · "
                    + number(trip.raiseL, 2, " L") + " (sem atribuição aos trechos)";
        }
        coverageLegend.setText(label);
    }

    private void addCoverage(double percent, int color) {
        if (percent <= 0) return;
        View fill = new View(ui.ctx());
        fill.setBackgroundColor(color);
        coverage.addView(fill, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, (float) percent));
    }

    private void renderCalibration() {
        List<CalibrationLedger.Entry> entries = CalibrationLedger.entries(host.prefs());
        StringBuilder text = new StringBuilder();
        for (int i = entries.size() - 1; i >= 0; i--) {
            CalibrationLedger.Entry entry = entries.get(i);
            text.append(date(entry.atMs)).append(" · Versão ").append(entry.version)
                    .append(" · Fator ").append(number(entry.factor, 4, ""))
                    .append(" · Janelas válidas ").append(entry.intervals).append("\n\n");
        }
        calibration.setText(entries.isEmpty() ? "Nenhuma calibração registrada."
                : "Fatores aplicados e quantidade de janelas por versão.\n\n" + text.toString().trim());
    }

    private void setFilter(Tipo type) {
        filter = type;
        renderTimeline();
    }

    private void renderTimeline() {
        int activeFilter = filter == null ? 0 : filter.ordinal() + 1;
        for (int i = 0; i < filters.length; i++) {
            filters[i].setSelected(i == activeFilter);
            ui.setPrimary(filters[i], i == activeFilter);
        }
        axis.setText(time ? "Por tempo" : "Por distância");
        List<Trecho> shown = filtered(model, filter);
        selected = select(shown, selected == null ? null : selected.segmento.idx);
        timeline.setVisibility(shown.isEmpty() ? View.GONE : View.VISIBLE);
        String caption = shown.isEmpty() ? "Nenhum trecho neste recorte."
                : (time ? "Largura por duração" : "Largura por distância")
                + " · Altura em L/100 km · Pontos: três maiores taxas da viagem · Hachura: lacuna";
        axisNote.setText(caption);
        timeline.setData(shown, model == null ? Collections.emptyList() : model.maioresConsumos, time, selected, t -> {
            selected = t;
            renderDetail();
        });
        timeline.scrollTo(0, 0);
        renderDetail();
    }

    private void renderDetail() {
        if (selected == null) {
            detail.setText("");
            detail.setVisibility(View.GONE);
            return;
        }
        detail.setVisibility(View.VISIBLE);
        TripSegment s = selected.segmento;
        String source = s.fuelL > 0 || selected.kmEstimados > 0 ? "Estimativa OBD" : "Sem dado de combustível";
        String quality = selected.litrosPor100Km == null ? "taxa indisponível"
                : s.partial() ? "cobertura parcial" : "cobertura suficiente";
        detail.setText(typeLabel(selected.tipo) + " · Trecho " + (s.idx + 1) + " · " + date(s.startMs)
                + " · Duração " + duration(selected.duracaoMs) + "\n"
                + number(s.km, 2, " km") + " · " + (s.fuelL > 0 ? number(s.fuelL, 2, " L") : "— L")
                + " · " + number(selected.litrosPor100Km, 2, " L/100 km")
                + " · " + source + " · " + quality
                + " · " + number(selected.kmEstimados, 2, " km cobertos"));
    }

    private void setExportEnabled(boolean enabled) {
        exportOn = enabled;
        if (csv == null) return;   // botões só existem depois de abrir o bloco de exportação
        csv.setEnabled(enabled);
        json.setEnabled(enabled);
    }

    private void export(boolean asJson) {
        TripXrayModel snapshot = model;
        String id = trip.id;
        int request = visit;
        status.setText("Exportando…");
        setExportEnabled(false);
        new Thread(() -> {
            String message;
            try {
                File folder = host.getExternalFilesDir("exports");
                if (folder == null) throw new IOException("Armazenamento externo indisponível");
                File file = new File(folder, exportName(id, asJson));
                AtomicFile atomic = new AtomicFile(file);
                byte[] data = (asJson ? snapshot.exportJson() : snapshot.exportCsv()).getBytes(StandardCharsets.UTF_8);
                synchronized (TripXrayScreen.class) {
                    FileOutputStream stream = atomic.startWrite();
                    try {
                        stream.write(data);
                        stream.getFD().sync();
                        atomic.finishWrite(stream);
                    } catch (IOException | RuntimeException e) {
                        atomic.failWrite(stream);
                        throw e;
                    }
                }
                message = "Exportado para " + file.getAbsolutePath();
            } catch (IOException | IllegalArgumentException | SecurityException e) {
                message = "Falha na exportação: " + e.getMessage();
            }
            String result = message;
            host.runOnUiThread(() -> {
                if (request != visit) return;
                setExportEnabled(true);
                status.setText(result);
                overview.post(() -> {
                    if (request == visit) overview.fullScroll(View.FOCUS_DOWN);
                });
            });
        }, "308-exportar-raio-x").start();
    }

    static List<Trecho> filtered(TripXrayModel model, Tipo filter) {
        if (model == null) return Collections.emptyList();
        return filter == null ? model.trechos : model.filtrar(filter);
    }

    static Trecho select(List<Trecho> visible, Integer index) {
        if (index != null) {
            for (Trecho t : visible) if (t.segmento.idx == index) return t;
        }
        return visible.isEmpty() ? null : visible.get(0);
    }

    static String exportName(String id, boolean json) {
        if (id == null || !id.matches("[A-Za-z0-9_-]+")) {
            throw new IllegalArgumentException("Identificador de viagem inválido");
        }
        return "xray-" + id + (json ? ".json" : ".csv");
    }

    static String typeLabel(Tipo type) {
        switch (type) {
            case PARTIDA: return "Partida";
            case URBANO: return "Urbano";
            case ESTRADA: return "Estrada";
            case MARCHA_LENTA: return "Marcha lenta";
            default: return "Sem sinal";
        }
    }

    private static String date(long atMs) {
        return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM, PT_BR).format(new Date(atMs));
    }

    private static String number(Double value, int decimals, String unit) {
        return value == null || value.isNaN() || value.isInfinite() ? "—"
                : String.format(PT_BR, "%." + decimals + "f", value) + unit;
    }

    private static String duration(Long durationMs) {
        if (durationMs == null || durationMs < 0) return "—";
        long seconds = durationMs / 1000;
        return String.format(PT_BR, "%d h %02d min %02d s", seconds / 3600, (seconds / 60) % 60, seconds % 60);
    }
}
