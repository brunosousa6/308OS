package br.os308.shell.screens;

import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.DataHealth;
import br.os308.shell.vehicle.TwinReplayProvider;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.CarHero;
import br.os308.shell.widget.Icon;

/** Computador de bordo (somente leitura): carro + velocidade/rpm | grade de consumo, viagem e estado. */
public final class TripScreen extends Screen {
    private TextView speed, rpm, subtitle, inst, avg, range, trip, coolant, battery, gear, odo, source, health, events;
    private CarHero hero;
    private ProgressBar fuelBar;
    private TextView fuelTxt;

    public TripScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Computador de bordo"; }

    /** Célula "rótulo / valor unidade"; devolve o TextView do valor. */
    private TextView cell(LinearLayout row, String label, String unit, float weight, boolean divider) {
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
        android.widget.FrameLayout stage = new android.widget.FrameLayout(ui.ctx());
        hero = new CarHero(ui.ctx(), ui.p, ui.theme);
        hero.setInsets(ui.dp(56), ui.dp(108));
        stage.addView(hero, Ui.fill());
        LinearLayout head = ui.col();
        head.addView(ui.text(ui.theme.text("car_title"), 34, ui.p.text, true), ui.wrap());
        subtitle = ui.text("", 17, ui.p.textDim, false);
        head.addView(subtitle, ui.margins(ui.wrap(), 2, 2, 0, 0));
        android.widget.FrameLayout.LayoutParams hp = new android.widget.FrameLayout.LayoutParams(ViewGroupLP.WRAP, ViewGroupLP.WRAP);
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
        left.addView(gauges, new LinearLayout.LayoutParams(ViewGroupLP.MATCH, ui.dp(70)));
        root.addView(left, ui.margins(Ui.weight(1f), 8, 0, 14, 0));

        LinearLayout data = ui.card();
        LinearLayout r1 = ui.row();
        inst = cell(r1, "Consumo instantâneo", "L/100km", 1, false);
        avg = cell(r1, "Consumo médio", "L/100km", 1, true);
        data.addView(r1, ui.matchW());
        hline(data);
        LinearLayout r2 = ui.row();
        trip = cell(r2, "Viagem", "km", 1, false);
        range = cell(r2, "Autonomia", "km", 1, true);
        battery = cell(r2, "Bateria", "V", 1, true);
        data.addView(r2, ui.matchW());
        hline(data);
        LinearLayout r3 = ui.row();
        coolant = cell(r3, "Motor", "°C", 1, false);
        gear = cell(r3, "Marcha", "", 1, true);
        odo = cell(r3, "Hodômetro", "km", 1, true);
        data.addView(r3, ui.matchW());
        hline(data);
        data.addView(ui.label("Combustível"));
        LinearLayout fuelRow = ui.row();
        fuelBar = new ProgressBar(ui.ctx(), null, android.R.attr.progressBarStyleHorizontal);
        fuelBar.setMax(100);
        fuelBar.setProgressTintList(android.content.res.ColorStateList.valueOf(ui.p.accent));
        fuelRow.addView(fuelBar, new LinearLayout.LayoutParams(0, ui.dp(14), 1));
        fuelTxt = ui.text("  —%", 20, ui.p.text, true);
        fuelRow.addView(fuelTxt);
        data.addView(fuelRow, ui.margins(ui.matchW(), 0, 4, 0, 8));
        LinearLayout actions = ui.row();
        TextView b1 = ui.button("Zerar viagem", false, v -> VehicleApi.get().resetTrip());
        TextView b2 = ui.button("Diagnóstico", false, v -> host.show("diag"));
        b1.setMinHeight(ui.dp(52));
        b2.setMinHeight(ui.dp(52));
        actions.addView(b1, Ui.weight(1));
        actions.addView(b2, ui.margins(Ui.weight(1), 10, 0, 0, 0));
        data.addView(actions, new LinearLayout.LayoutParams(ViewGroupLP.MATCH, ui.dp(52)));
        source = ui.label("");
        source.setTextSize(12);
        data.addView(source, ui.margins(ui.matchW(), 0, 8, 0, 0));
        // honestidade de dados: só aparecem quando o provedor informa stale/indisponível/sem dados (replay do Digital Twin)
        health = ui.text("", 13, ui.p.warn, true);
        health.setVisibility(View.GONE);
        data.addView(health, ui.margins(ui.matchW(), 0, 2, 0, 0));
        events = ui.label("");
        events.setTextSize(12);
        events.setVisibility(View.GONE);
        data.addView(events, ui.margins(ui.matchW(), 0, 2, 0, 0));
        root.addView(data, Ui.weight(1.18f));
        return root;
    }

    private TextView gaugeCell(LinearLayout row, String unit) {
        LinearLayout c = ui.row();
        c.setGravity(Gravity.CENTER);
        ImageView ic = new ImageView(ui.ctx());
        ic.setImageDrawable(new Icon(Icon.Kind.GAUGE, ui.p.accent));
        c.addView(ic, new LinearLayout.LayoutParams(ui.dp(34), ui.dp(34)));
        TextView v = ui.text("—", 34, ui.p.text, true);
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
        hero.onShow();
        VehicleSnapshot s = VehicleApi.get().last();
        if (s != null) onVehicle(s);
    }

    @Override public void onHide() { hero.onHide(); }

    @Override public void onBrandChanged() { hero.refreshBrand(); }

    @Override
    public void onVehicle(VehicleSnapshot s) {
        subtitle.setText(s.simulated ? ui.theme.text("sim_label") : "");
        speed.setText(Ui.fmt(s.speedKmh, 0));
        rpm.setText(Ui.fmt(s.rpm, 0));
        hero.setDoors(s.doors);
        inst.setText(s.instantConsumptionL100 == null ? "—" : Ui.fmt(s.instantConsumptionL100, 1));
        avg.setText(Ui.fmt(s.avgConsumptionL100, 1));
        range.setText(Ui.fmt(s.rangeKm, 0));
        trip.setText(Ui.fmt(s.tripKm, 1));
        coolant.setText(Ui.fmt(s.coolantTempC, 0));
        battery.setText(Ui.fmt(s.batteryV, 1));
        gear.setText("?".equals(s.gear) ? "—" : s.gear);
        odo.setText(Ui.fmt(s.odometerKm, 0));
        fuelBar.setProgress(s.fuelLevelPct == null ? 0 : Math.round(s.fuelLevelPct));
        fuelTxt.setText("  " + Ui.fmt(s.fuelLevelPct, 0) + "%");
        source.setText("Fonte: " + VehicleApi.get().active().description() + (s.simulated ? "  ·  DADOS SIMULADOS" : ""));
        String h = DataHealth.describe(s);
        health.setText(h);
        health.setVisibility(h.isEmpty() ? View.GONE : View.VISIBLE);
        boolean twin = VehicleApi.get().active() instanceof TwinReplayProvider;
        events.setText(twin ? ((TwinReplayProvider) VehicleApi.get().active()).eventsLine() : "");
        events.setVisibility(twin ? View.VISIBLE : View.GONE);
    }

    /** Constantes de LayoutParams (evita importar ViewGroup em todo lugar). */
    private static final class ViewGroupLP {
        static final int MATCH = android.view.ViewGroup.LayoutParams.MATCH_PARENT;
        static final int WRAP = android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
    }
}
