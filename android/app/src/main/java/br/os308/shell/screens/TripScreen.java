package br.os308.shell.screens;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Palette;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.core.UiTokens;
import br.os308.shell.screens.diag.TripXrayScreen;
import br.os308.shell.vehicle.AlertHistory;
import br.os308.shell.vehicle.BoardFeed;
import br.os308.shell.vehicle.BodyInfo;
import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.Consumption;
import br.os308.shell.vehicle.DataHealth;
import br.os308.shell.vehicle.MyTrip;
import br.os308.shell.vehicle.MyTripRecorder;
import br.os308.shell.vehicle.MyTripService;
import br.os308.shell.vehicle.TripRepository;
import br.os308.shell.vehicle.TwinReplayProvider;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleBodyState;
import br.os308.shell.vehicle.VehicleBodyState.Opening;
import br.os308.shell.vehicle.VehicleBodyState.Status;
import br.os308.shell.vehicle.RaiseTrip;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.AskPanel;
import br.os308.shell.widget.RaiseNote;
import br.os308.shell.widget.Icon;
import br.os308.shell.widget.VehicleInteractiveView;

/**
 * Carro / computador de bordo (somente leitura): veículo 2D (camadas completas) + velocidade/RPM | abas Veículo,
 * Viagem e Alertas. Consumo SEMPRE em km/L ("—" sem dado válido). Qualidade e origem dos dados sempre visíveis;
 * estado desconhecido nunca vira "fechado". Estacionamento é subfluxo aberto daqui.
 */
public final class TripScreen extends Screen {
    private TextView speed, rpm, subtitle, inst, avg, range, trip, coolant, battery, avgSpeed, odo, source, health, events;
    private TextView simChip, alertsNow, alertsHist;
    private Ui.DataRow rpmRow, coolantRow;
    private LinearLayout lightsBox;
    private final List<Ui.DataRow> lightViews = new ArrayList<>();
    private TextView noData, notPublished, detailText;
    private VehicleInteractiveView car;
    private ProgressBar fuelBar;
    private TextView fuelTxt, fuelLbl;
    private final View[] panels = new View[3];
    private final TextView[] tabs = new TextView[3];
    private int tab;
    private VehicleSnapshot lastShown;
    private AskPanel xrayAsk;

    public TripScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Computador de bordo"; }

    private TextView cell(LinearLayout row, String label, String unit, float weight, boolean divider) {
        return cell(row, label, unit, weight, divider, false);
    }

    /** {@code caption}: linha pequena sob o valor com origem, estado (ao vivo/restaurado/vencido) e grau, ligada ao valor por tag. */
    private TextView cell(LinearLayout row, String label, String unit, float weight, boolean divider, boolean caption) {
        if (divider) {
            View d = new View(ui.ctx());
            d.setBackgroundColor(ui.p.line);
            row.addView(d, new LinearLayout.LayoutParams(Math.max(1, ui.dp(1)), ViewGroupLP.MATCH));
        }
        LinearLayout box = ui.col();
        box.setPadding(divider ? ui.dp(14) : 0, 0, 0, 0);
        box.addView(ui.label(label));
        LinearLayout r = ui.row();
        r.setGravity(Gravity.BOTTOM);
        TextView v = ui.text("—", 30, ui.p.text, true);
        r.addView(v);
        if (!unit.isEmpty()) {
            TextView u = ui.label(" " + unit);
            u.setPadding(0, 0, 0, ui.dp(4));
            r.addView(u);
        }
        box.addView(r);
        if (caption) {
            TextView cap = ui.label("");
            cap.setTextSize(UiTokens.DRIVE_FONT_NOTE);
            cap.setMaxLines(3);   // origem + estado vêm primeiro; o grau (provável/não verificado) cabe sem cortar
            cap.setEllipsize(android.text.TextUtils.TruncateAt.END);
            box.addView(cap);
            v.setTag(cap);
        }
        row.addView(box, new LinearLayout.LayoutParams(0, ViewGroupLP.WRAP, weight));
        return v;
    }

    private View hline(LinearLayout parent) {
        View d = new View(ui.ctx());
        d.setBackgroundColor(ui.p.line);
        parent.addView(d, ui.margins(new LinearLayout.LayoutParams(ViewGroupLP.MATCH, Math.max(1, ui.dp(1))), 0, 6, 0, 6));
        return d;
    }

    @Override
    protected View build() {
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);

        LinearLayout left = ui.col();
        FrameLayout stage = new FrameLayout(ui.ctx());
        car = new VehicleInteractiveView(ui.ctx(), ui.p);   // mesmo renderer do popup, camadas completas
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(ViewGroupLP.MATCH, ViewGroupLP.MATCH);
        cl.topMargin = ui.dp(34);   // abaixo do título
        stage.addView(car, cl);
        LinearLayout head = ui.col();
        head.addView(ui.text(ui.theme.text("car_title"), 22, ui.p.text, true), ui.wrap());
        LinearLayout sub = ui.row();
        subtitle = ui.text("", 15, ui.p.textDim, false);
        simChip = ui.chip(ui.theme.text("sim_label").toUpperCase(Locale.getDefault()), 0xFFFFFFFF, 0xFF8E2DA8);
        simChip.setVisibility(View.GONE);
        sub.addView(simChip, ui.margins(ui.wrap(), 0, 0, 8, 0));   // antes do texto: alinhado ao título mesmo sem subtítulo
        sub.addView(subtitle);
        head.addView(sub, ui.margins(ui.wrap(), 0, 2, 0, 0));
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(ViewGroupLP.WRAP, ViewGroupLP.WRAP);
        hp.leftMargin = ui.dp(10);
        stage.addView(head, hp);
        left.addView(stage, Ui.vweight(1));
        LinearLayout gauges = ui.row();
        gauges.setGravity(Gravity.CENTER);
        speed = gaugeCell(gauges, "km/h");
        View d = new View(ui.ctx());
        d.setBackgroundColor(ui.p.line);
        gauges.addView(d, ui.margins(new LinearLayout.LayoutParams(Math.max(1, ui.dp(1)), ui.dp(44)), 8, 0, 8, 0));
        rpm = gaugeCell(gauges, "rpm");
        left.addView(gauges, new LinearLayout.LayoutParams(ViewGroupLP.MATCH, ui.dp(64)));
        root.addView(left, ui.margins(Ui.weight(1f), 8, 0, 14, 0));

        // ---- direita: abas
        LinearLayout data = ui.card();
        LinearLayout tabRow = ui.row();
        String[] names = {"Aberturas", "Detalhes", "Alertas"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            tabs[i] = ui.button(names[i], false, v -> selectTab(idx));
            tabs[i].setMinHeight(ui.dp(UiTokens.DRIVE_TOUCH));
            tabRow.addView(tabs[i], ui.margins(Ui.weight(1), 0, 0, i < 2 ? 8 : 0, 0));
        }
        data.addView(tabRow, new LinearLayout.LayoutParams(ViewGroupLP.MATCH, ui.dp(UiTokens.DRIVE_TOUCH)));
        FrameLayout body = new FrameLayout(ui.ctx());
        panels[0] = vehiclePanel();
        panels[1] = tripPanel();
        panels[2] = alertsPanel();
        for (View p : panels) body.addView(p, Ui.fill());
        data.addView(body, ui.margins(Ui.vweight(1), 0, 10, 0, 0));
        source = ui.label("");
        source.setTextSize(UiTokens.DRIVE_FONT_NOTE);
        data.addView(source, ui.margins(ui.matchW(), 0, 6, 0, 0));
        root.addView(data, Ui.weight(1.18f));
        selectTab(0);
        return root;
    }

    private View vehiclePanel() {
        LinearLayout p = ui.col();
        // texto rolável acima; os atalhos (Estacionamento/Diagnóstico/Bordo) ficam sempre visíveis embaixo
        LinearLayout body = ui.col();
        LinearLayout line = null;
        openNone = ui.text("Aberturas indisponíveis — o CAN não enviou dados", 17, ui.p.textDim, true);
        openNone.setGravity(Gravity.CENTER_VERTICAL);
        openNone.setPadding(ui.dp(12), 0, ui.dp(8), 0);
        openNone.setBackground(ui.round(Palette.withAlpha(ui.p.text, 18), 14));
        openNone.setVisibility(View.GONE);
        body.addView(openNone, ui.margins(new LinearLayout.LayoutParams(ViewGroupLP.MATCH, ui.dp(58)), 0, 0, 0, 6));
        openGrid = ui.col();
        body.addView(openGrid, ui.matchW());
        for (Opening o : Opening.values()) {
            int i = o.ordinal();
            if (i % 2 == 0) {
                line = ui.row();
                line.setGravity(Gravity.NO_GRAVITY);
                openGrid.addView(line, ui.margins(ui.matchW(), 0, 0, 0, 6));
            }
            Ui.DataRow row = ui.dataRow(o.label);
            row.view.setPadding(ui.dp(10), ui.dp(4), ui.dp(10), ui.dp(4));
            row.view.setBackground(ui.round(Palette.withAlpha(ui.p.text, 18), 14));
            row.value.setTextSize(UiTokens.DRIVE_FONT_TEXT);
            row.note.setTextSize(UiTokens.DRIVE_FONT_NOTE);
            openTxt[i] = row.value;
            openNote[i] = row.note;
            openBox[i] = row.view;
            line.addView(row.view, ui.margins(new LinearLayout.LayoutParams(0, ViewGroupLP.MATCH, 1), i % 2 == 0 ? 0 : 6, 0, 0, 0));
        }
        body.addView(ui.section("Luzes e ré"), ui.margins(ui.matchW(), 0, 4, 0, 4));
        lightsBox = ui.col();
        lightViews.clear();
        body.addView(lightsBox, ui.matchW());
        noData = ui.text("", UiTokens.DRIVE_FONT_TEXT, ui.p.textDim, false);
        body.addView(noData, ui.margins(ui.matchW(), 0, 4, 0, 0));
        notPublished = ui.text("", UiTokens.DRIVE_FONT_NOTE, ui.p.textDim, false);
        body.addView(notPublished, ui.margins(ui.matchW(), 0, 4, 0, 8));
        body.addView(ui.section("Motor"), ui.margins(ui.matchW(), 0, 4, 0, 4));
        rpmRow = engineRow(body, "Rotação");
        coolantRow = engineRow(body, "Líquido");
        health = ui.text("", 14, ui.p.warn, true);
        health.setVisibility(View.GONE);
        body.addView(health, ui.margins(ui.matchW(), 0, 2, 0, 0));
        events = ui.label("");
        events.setTextSize(UiTokens.DRIVE_FONT_NOTE);
        events.setVisibility(View.GONE);
        body.addView(events, ui.margins(ui.matchW(), 0, 2, 0, 0));
        detailText = null;
        body.addView(ui.details("Origem e confiança", () -> {
            detailText = ui.label("");
            detailText.setTextSize(UiTokens.DRIVE_FONT_NOTE);
            if (lastShown != null) detailText.setText(originDetails(lastShown));
            return detailText;
        }), ui.matchW());
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(body);
        p.addView(sv, ui.margins(Ui.vweight(1), 0, 0, 0, 6));
        LinearLayout actions = ui.row();
        TextView b1 = ui.button("Estacionamento", false, v -> host.show("parking"));
        TextView b2 = ui.button("Diagnóstico", false, v -> host.show("diag"));
        b1.setMinHeight(ui.dp(UiTokens.DRIVE_TOUCH));
        b2.setMinHeight(ui.dp(UiTokens.DRIVE_TOUCH));
        for (TextView b : new TextView[] {b1, b2}) {
            b.setTextSize(UiTokens.DRIVE_FONT_TEXT);
            b.setPadding(ui.dp(6), ui.dp(10), ui.dp(6), ui.dp(10));
        }
        actions.addView(b1, Ui.weight(1));
        actions.addView(b2, ui.margins(Ui.weight(1), 10, 0, 0, 0));
        p.addView(actions, new LinearLayout.LayoutParams(ViewGroupLP.MATCH, ui.dp(UiTokens.DRIVE_TOUCH)));
        return p;
    }

    private View tripPanel() {
        LinearLayout data = ui.col();
        LinearLayout r1 = ui.row();
        inst = cell(r1, "Consumo instantâneo", "km/L", 1, false, true);
        avg = cell(r1, "Consumo médio", "km/L", 1, true, true);
        data.addView(r1, ui.matchW());
        hline(data);
        LinearLayout r2 = ui.row();
        trip = cell(r2, "Viagem", "km", 1, false, true);
        range = cell(r2, "Autonomia", "km", 1, true, true);
        battery = cell(r2, "Bateria", "V", 1, true);
        data.addView(r2, ui.matchW());
        hline(data);
        LinearLayout r3 = ui.row();
        coolant = cell(r3, "Motor", "°C", 1, false);
        avgSpeed = cell(r3, "Vel. média (estimada)", "km/h", 1, true);   // viagem local; "Marcha" não tinha fonte
        odo = cell(r3, "Hodômetro", "km", 1, true);
        data.addView(r3, ui.matchW());
        hline(data);
        fuelLbl = ui.label("Combustível");
        fuelLbl.setSingleLine(true);
        fuelLbl.setEllipsize(android.text.TextUtils.TruncateAt.END);
        data.addView(fuelLbl);
        LinearLayout fuelRow = ui.row();
        fuelBar = new ProgressBar(ui.ctx(), null, android.R.attr.progressBarStyleHorizontal);
        fuelBar.setMax(100);
        fuelBar.setProgressTintList(android.content.res.ColorStateList.valueOf(ui.p.accent));
        fuelRow.addView(fuelBar, new LinearLayout.LayoutParams(0, ui.dp(14), 1));
        fuelTxt = ui.text("  " + br.os308.shell.vehicle.SignalPresentation.TANK_NONE, 20, ui.p.text, true);
        fuelRow.addView(fuelTxt);
        data.addView(fuelRow, ui.margins(ui.matchW(), 0, 4, 0, 8));
        TextView b1 = ui.button("Zerar viagem", false, v -> {
            VehicleApi.get().resetTrip();                          // provider simulado
            BoardFeed.get().resetTrip();              // viagem local (estimada), exibida nesta aba
        });
        b1.setMinHeight(ui.dp(UiTokens.DRIVE_TOUCH));
        LinearLayout actions = ui.row();
        actions.addView(b1, Ui.weight(1));
        TextView xray = ui.button("Raio-X", true, v -> chooseXrayTrip());
        xray.setMinHeight(ui.dp(UiTokens.DRIVE_TOUCH));
        actions.addView(xray, ui.margins(Ui.weight(1), 8, 0, 0, 0));
        LinearLayout panel = ui.col();
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(data);
        panel.addView(sv, ui.margins(Ui.vweight(1), 0, 0, 0, 6));
        panel.addView(actions, ui.matchW());
        return panel;
    }

    /** Raio-X: escolhe a viagem no painel próprio (C35); a lista carrega em fundo e só entra se ele seguir aberto. */
    private void chooseXrayTrip() {
        if (xrayAsk == null) xrayAsk = new AskPanel(host, ui);
        final AskPanel panel = xrayAsk;
        LinearLayout body = ui.col();
        TextView message = ui.body("Carregando viagens…");
        body.addView(message, ui.matchW());
        ListView list = new ListView(ui.ctx());
        list.setDividerHeight(ui.dp(1));
        list.setVisibility(View.GONE);
        body.addView(list, new LinearLayout.LayoutParams(ViewGroupLP.MATCH, ui.dp(240)));
        panel.ask("Raio-X · Selecione a viagem", "Toque em uma viagem para abrir o detalhe.", null, "Cancelar", body, false, null);

        new Thread(() -> {
            MyTripService service = MyTripService.get();
            MyTripRecorder recorder = service.recorder();
            MyTrip current = recorder == null ? null : recorder.current();
            TripRepository repo = service.repo();
            List<MyTrip> trips = new ArrayList<>();
            if (current != null) trips.add(current);
            if (repo != null) {
                for (MyTrip saved : repo.listClosed()) {
                    if (current == null || !saved.id.equals(current.id)) trips.add(saved);
                }
            }
            boolean readFailed = repo != null && repo.readError() != null;
            host.runOnUiThread(() -> {
                if (!panel.isOpen() || host.isFinishing() || host.isDestroyed()) return;   // painel cancelado: nada a preencher
                message.setText(readFailed ? "Falha ao ler o histórico." : "Nenhuma viagem disponível.");
                if (trips.isEmpty()) return;
                if (!readFailed) message.setVisibility(View.GONE);
                list.setVisibility(View.VISIBLE);
                SimpleDateFormat date = new SimpleDateFormat("dd/MM/yyyy HH:mm", new Locale("pt", "BR"));
                list.setAdapter(new BaseAdapter() {
                    @Override public int getCount() { return trips.size(); }
                    @Override public MyTrip getItem(int position) { return trips.get(position); }
                    @Override public long getItemId(int position) { return position; }

                    @Override public View getView(int position, View recycled, ViewGroup parent) {
                        TextView row = recycled == null ? ui.body("") : (TextView) recycled;
                        row.setMinHeight(ui.dp(UiTokens.TOUCH_PRIMARY));   // C35: linha de ação tem 56 dp ou mais
                        row.setGravity(Gravity.CENTER_VERTICAL);
                        row.setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(6));
                        MyTrip t = getItem(position);
                        row.setText((t == current ? "Atual · " : "")
                                + (t.simulated ? "SIMULADO · " : "")
                                + date.format(new Date(t.startMs)) + " · "
                                + String.format(new Locale("pt", "BR"), "%.2f km", t.totalKm()));
                        return row;
                    }
                });
                list.setOnItemClickListener((parent, row, position, itemId) -> {
                    panel.close();   // confirma a escolha e deixa a troca de tela terminar a saída
                    TripXrayScreen.open(host, trips.get(position).id);
                });
            });
        }, "308-selecionar-viagem").start();
    }

    private View alertsPanel() {
        LinearLayout p = ui.col();
        p.addView(ui.title("Agora"));
        alertsNow = ui.text("—", 17, ui.p.text, false);
        p.addView(alertsNow, ui.margins(ui.matchW(), 0, 4, 0, 10));
        p.addView(ui.title("Histórico (esta sessão)"));
        alertsHist = ui.label("");
        alertsHist.setTextSize(15);
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(alertsHist);
        p.addView(sv, ui.margins(Ui.vweight(1), 0, 4, 0, 0));
        return p;
    }

    private void selectTab(int i) {
        tab = i;
        for (int k = 0; k < 3; k++) {
            panels[k].setVisibility(k == i ? View.VISIBLE : View.GONE);
            ui.setPrimary(tabs[k], k == i);
        }
        if (lastShown != null) onVehicle(lastShown);
    }

    private final TextView[] openTxt = new TextView[Opening.values().length];
    private final TextView[] openNote = new TextView[Opening.values().length];
    private TextView openNone;
    private LinearLayout openGrid;
    private final View[] openBox = new View[Opening.values().length];

    private TextView gaugeCell(LinearLayout row, String unit) {
        LinearLayout c = ui.row();
        c.setGravity(Gravity.CENTER);
        ImageView ic = new ImageView(ui.ctx());
        ic.setImageDrawable(new Icon(Icon.Kind.GAUGE, ui.p.accent));
        c.addView(ic, new LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)));
        TextView v = ui.text("—", 32, ui.p.text, true);
        v.setPadding(ui.dp(12), 0, 0, 0);
        c.addView(v);
        TextView u = ui.label(" " + unit);
        u.setTextSize(18);
        u.setPadding(0, ui.dp(8), 0, 0);
        c.addView(u);
        row.addView(c, new LinearLayout.LayoutParams(0, ViewGroupLP.WRAP, 1));
        return v;
    }

    @Override
    public void onShow() {
        VehicleSnapshot s = VehicleApi.get().last();
        if (s != null) onVehicle(s);
    }

    @Override
    public void onHide() { if (xrayAsk != null) xrayAsk.dismiss(); }   // C35: o painel nunca sobrevive à tela

    private Ui.DataRow engineRow(LinearLayout parent, String name) {
        Ui.DataRow r = ui.dataRow(name);
        r.note.setTextSize(UiTokens.DRIVE_FONT_NOTE);
        r.note.setVisibility(View.VISIBLE);
        parent.addView(r.view, ui.matchW());
        return r;
    }

    /** Valor só de leitura AO VIVO (vencida/sem fonte = null, que a tela mostra como "—"). */
    private static Float liveF(BoardModel.Reading r) {
        return r.state == BoardModel.State.LIVE && r.value != null ? Float.valueOf(r.value.floatValue()) : null;
    }

    private void bindEngine(Ui.DataRow row, BoardModel.Reading r) {
        Float v = liveF(r);
        Ui.setTextIfChanged(row.value, v == null ? "—" : Ui.fmt(v, 0) + " " + r.metric.unit);
        row.value.setTextColor(v == null ? ui.p.textDim : ui.p.text);
        Ui.setTextIfChanged(row.note, r.label());   // origem e idade da MESMA leitura
    }

    /**
     * Só o que tem valor vira linha; o resto é dito uma vez. A ressalva de confiança fica na linha (a origem técnica, em
     * "Origem e confiança"). Desconhecido nunca vira "apagada"/"inativa".
     */
    private void bindLights(List<BodyInfo.Row> rows) {
        StringBuilder none = new StringBuilder(), never = new StringBuilder();
        int used = 0;
        for (BodyInfo.Row r : rows) {
            if (r.value.startsWith("indispon")) { join(never, r.label); continue; }
            if (r.value.startsWith("desconhecid")) { join(none, r.label); continue; }
            if (used == lightViews.size()) {
                Ui.DataRow d = ui.dataRow("");
                d.note.setTextSize(UiTokens.DRIVE_FONT_NOTE);
                d.value.setMaxWidth(ui.dp(220));
                lightViews.add(d);
                lightsBox.addView(d.view, ui.matchW());
            }
            Ui.DataRow d = lightViews.get(used++);
            d.view.setVisibility(View.VISIBLE);
            Ui.setTextIfChanged(d.name, r.label);
            Ui.setTextIfChanged(d.value, r.value);
            boolean technical = r.note.isEmpty() || r.note.startsWith("origem ");
            Ui.setTextIfChanged(d.note, technical ? "" : r.note);
            d.note.setVisibility(technical ? View.GONE : View.VISIBLE);
        }
        for (int i = used; i < lightViews.size(); i++) lightViews.get(i).view.setVisibility(View.GONE);
        Ui.setTextIfChanged(noData, none.length() == 0 ? "" : "Sem dado: " + none);
        noData.setVisibility(none.length() == 0 ? View.GONE : View.VISIBLE);
        Ui.setTextIfChanged(notPublished, never.length() == 0 ? "" : "Indisponível na central: " + never);
        notPublished.setVisibility(never.length() == 0 ? View.GONE : View.VISIBLE);
    }

    private static void join(StringBuilder sb, String label) {
        if (sb.length() > 0) sb.append(", ");
        sb.append(label);
    }

    /** Lista técnica completa (só quando aberta): valor, confiança e origem de cada item. */
    private static String originDetails(VehicleSnapshot s) {
        VehicleSnapshot bs = VehicleApi.get().bodyOr(s);
        VehicleBodyState b = VehicleBodyState.fromSnapshot(bs);
        StringBuilder sb = new StringBuilder("Fonte ativa: ").append(s.source).append(s.simulated ? " (SIMULADO)" : "");
        for (Opening o : Opening.values()) detail(sb, BodyInfo.openingRow(bs, b, o));
        for (BodyInfo.Row r : BodyInfo.lightRows(bs, b)) detail(sb, r);
        String h = DataHealth.describe(bs);
        if (!h.isEmpty()) sb.append('\n').append(h);
        return sb.toString();
    }

    private static void detail(StringBuilder sb, BodyInfo.Row r) {
        sb.append('\n').append(r.label).append(": ").append(r.value);
        if (!r.note.isEmpty()) sb.append("  (").append(r.note).append(')');
    }

    @Override
    public void onVehicle(VehicleSnapshot s) {
        lastShown = s;
        VehicleSnapshot bs = VehicleApi.get().bodyOr(s);   // portas/ré/luzes: CAN mesmo com o OBD-II ativo
        VehicleBodyState b = VehicleBodyState.fromSnapshot(bs);
        car.setBodyState(b);
        Ui.setTextIfChanged(subtitle, "");
        simChip.setVisibility(s.simulated ? View.VISIBLE : View.GONE);
        BoardModel fused = BoardFeed.get().model();   // mesma base de Início/Bordo/Gráficos: fusão CAN+OBD por sinal, só leitura ao vivo
        Ui.setTextIfChanged(speed, Ui.fmt(liveF(fused.reading(BoardModel.Metric.SPEED)), 0));
        Ui.setTextIfChanged(rpm, Ui.fmt(liveF(fused.reading(BoardModel.Metric.RPM)), 0));
        String fonte = VehicleApi.get().active().description();
        int cut = fonte.indexOf(" — ");   // "NWD CAN (somente leitura) — ligado, aguardando dados" -> só a origem
        if (cut > 0) fonte = fonte.substring(0, cut);
        Ui.setTextIfChanged(source, "Fonte: " + fonte + (s.simulated ? "  ·  DADOS SIMULADOS" : ""));
        if (tab == 0) {
            boolean anyKnown = false;
            for (Opening o : Opening.values()) {
                Status st0 = b.effective(o);
                anyKnown |= st0 == Status.OPEN || st0 == Status.CLOSED;
            }
            openNone.setVisibility(anyKnown ? View.GONE : View.VISIBLE);   // tudo desconhecido: 1 aviso no lugar de 6 repetições
            openGrid.setVisibility(anyKnown ? View.VISIBLE : View.GONE);
            for (Opening o : Opening.values()) {
                Status st = b.effective(o);
                int k = o.ordinal();
                int col = st == Status.OPEN ? ui.p.warn : st == Status.CLOSED ? ui.p.ok : ui.p.textDim;
                String text = BodyInfo.openingText(b, o), why = "";   // capô: "não monitorado" (a central não o fornece)
                if (text.startsWith("desconhecid")) {
                    why = text.contains("desatualizado") ? "desatualizado" : text.contains("indisponível") ? "indisponível" : "";
                    text = why.isEmpty() ? "sem dado" : "—";
                }
                Ui.setTextIfChanged(openTxt[k], text);
                openTxt[k].setTextColor(col);
                Ui.setTextIfChanged(openNote[k], why);
                openNote[k].setVisibility(why.isEmpty() ? View.GONE : View.VISIBLE);
                ((android.graphics.drawable.GradientDrawable) openBox[k].getBackground()).setColor(Palette.withAlpha(st == Status.OPEN ? ui.p.warn : ui.p.text, st == Status.OPEN ? 60 : 18));
            }
            bindLights(BodyInfo.lightRows(bs, b));
            bindEngine(rpmRow, fused.reading(BoardModel.Metric.RPM));
            bindEngine(coolantRow, fused.reading(BoardModel.Metric.COOLANT));
            if (detailText != null) Ui.setTextIfChanged(detailText, originDetails(s));
            // "sem dado"/"indisponível" já foram ditos acima (a lista por sinal fica em "Origem e confiança"); aqui só o que é novo
            StringBuilder news = new StringBuilder();
            for (String l : ObdPause.apply(DataHealth.describe(bs), s).split("\n")) {
                if (l.startsWith("SEM DAD") || l.startsWith("INDISPON") || l.isEmpty()) continue;
                if (news.length() > 0) news.append('\n');
                news.append(l);
            }
            String h = news.toString();
            Ui.setTextIfChanged(health, h);
            health.setTextColor(h.startsWith("DESATUALIZADO") ? ui.p.warn : ui.p.textDim);
            health.setVisibility(h.isEmpty() ? View.GONE : View.VISIBLE);
            boolean twin = VehicleApi.get().active() instanceof TwinReplayProvider;
            Ui.setTextIfChanged(events, twin ? ((TwinReplayProvider) VehicleApi.get().active()).eventsLine() : "");
            events.setVisibility(twin ? View.VISIBLE : View.GONE);
        } else if (tab == 1) {
            // seleção de fonte por métrica (CAN > OBD-II > Estimado > "—"); a origem de cada leitura está em "Bordo"
            BoardModel bm = BoardFeed.get().model();
            RaiseTrip rt = bm.raise();
            BoardModel.Reading rg = bm.rangeBest();   // original (painel) ou, na falta, a estimada (indicada como "est.")
            bindCell(inst, bm.reading(BoardModel.Metric.INST), null, rt);
            bindCell(avg, bm.reading(BoardModel.Metric.AVG), null, rt);
            bindCell(range, rg, rg.value != null && rg.estimated ? rg.display() + " (est.)" : null, rt);
            bindCell(trip, bm.reading(BoardModel.Metric.TRIP), null, rt);
            Ui.setTextIfChanged(coolant, Ui.fmt(liveF(bm.reading(BoardModel.Metric.COOLANT)), 0));
            Ui.setTextIfChanged(battery, Ui.fmt(bs.batteryV != null ? bs.batteryV : s.batteryV, 1));
            Double vm = bm.localTrip().avgSpeedKmh();                  // ESTIMADO: viagem local, paradas contam (como o painel)
            Ui.setTextIfChanged(avgSpeed, Ui.fmt(vm == null ? null : vm.floatValue(), 0));
            Double odoNow = bm.odometerKm(System.currentTimeMillis());   // hodômetro real e atual (CAN); senão "—"
            Ui.setTextIfChanged(odo, Ui.fmt(odoNow == null ? null : odoNow.floatValue(), 0));
            Float fuelPct = s.fuelLevelPct != null ? s.fuelLevelPct : bs.fuelLevelPct;
            // R8: sem leitura válida não há barra (uma barra em 0 pareceria "tanque vazio") nem 0 inventado
            Float tank = br.os308.shell.vehicle.SignalPresentation.validTankPct(fuelPct);
            fuelBar.setVisibility(tank == null ? View.INVISIBLE : View.VISIBLE);
            fuelBar.setProgress(tank == null ? 0 : Math.round(tank));
            Ui.setTextIfChanged(fuelTxt, "  " + br.os308.shell.vehicle.SignalPresentation.tankText(fuelPct));
            String mix = bm.mixtureText();   // lida x premissa (E30); null sem estimativa de consumo em curso
            Ui.setTextIfChanged(fuelLbl, mix == null ? "Combustível" : "Combustível · " + mix);
        } else {
            StringBuilder a = new StringBuilder();
            for (VehicleSnapshot.Alert al : s.alerts) a.append(al.level == VehicleSnapshot.Alert.Level.CRITICAL ? "⛔ " : "⚠ ").append(al.text).append('\n');
            if (bs != s) for (VehicleSnapshot.Alert al : bs.alerts) a.append(al.level == VehicleSnapshot.Alert.Level.CRITICAL ? "⛔ " : "⚠ ").append(al.text).append('\n');
            String h = ObdPause.apply(DataHealth.describe(s), s);   // OBD pausado por chamada não é erro
            if (bs != s) {
                String hb = DataHealth.describe(bs);
                if (!hb.isEmpty()) h = h.isEmpty() ? hb : h + "\n" + hb;
            }
            if (!h.isEmpty()) a.append("ℹ ").append(h.replace("\n", "\nℹ ")).append('\n');
            if (a.length() == 0) a.append("Nenhum alerta nos sinais recebidos (não garante ausência de falhas).");
            Ui.setTextIfChanged(alertsNow, a.toString().trim());
            Ui.setTextIfChanged(alertsHist, historyText());
        }
    }

    /** Valor + legenda de uma leitura: fora de "ao vivo" o valor fica apagado e a legenda diz o estado e a idade (nunca parece atual). */
    private void bindCell(TextView v, BoardModel.Reading r, String text, RaiseTrip raise) {
        boolean live = r.state == BoardModel.State.LIVE;
        Ui.setTextIfChanged(v, text != null ? text : r.display());
        v.setTextColor(live ? ui.p.text : ui.p.textDim);
        Object cap = v.getTag();
        if (cap instanceof TextView) {
            TextView c = (TextView) cap;
            Ui.setTextIfChanged(c, RaiseNote.label(r, raise));
            c.setTextColor(r.isSimulated() ? ui.p.warn : r.state == BoardModel.State.STALE ? ui.p.warn : ui.p.textDim);
        }
    }

    static String historyText() {
        List<AlertHistory.Entry> es = AlertHistory.get().entries();
        if (es.isEmpty()) return "Nenhum alerta de abertura registrado nesta sessão.";
        SimpleDateFormat f = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());
        StringBuilder sb = new StringBuilder();
        for (AlertHistory.Entry e : es) {
            sb.append(f.format(new Date(e.whenMs))).append("  ").append(e.text).append("  [").append(e.source).append(e.simulated ? ", SIMULADO" : "").append("]\n");
        }
        return sb.toString().trim();
    }

    /** Constantes de LayoutParams (evita importar ViewGroup em todo lugar). */
    private static final class ViewGroupLP {
        static final int MATCH = android.view.ViewGroup.LayoutParams.MATCH_PARENT;
        static final int WRAP = android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
    }
}
