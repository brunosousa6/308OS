package br.os308.shell.screens;

import android.view.Gravity;
import android.view.View;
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
import br.os308.shell.widget.GaugeView;

/** Computador de bordo (somente leitura). */
public final class TripScreen extends Screen {
    private GaugeView speed, rpm;
    private TextView inst, avg, range, trip, coolant, outside, battery, gear, odo, source, health, events;
    private ProgressBar fuelBar;
    private TextView fuelTxt;

    public TripScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Computador de bordo"; }

    @Override
    protected View build() {
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);
        LinearLayout gauges = ui.card();
        gauges.setGravity(Gravity.CENTER_HORIZONTAL);
        speed = new GaugeView(ui.ctx(), ui.p, 200, "km/h", 121);
        rpm = new GaugeView(ui.ctx(), ui.p, 7000, "rpm", 5500);
        gauges.addView(speed, Ui.vweight(1.2f));
        gauges.addView(rpm, Ui.vweight(0.9f));
        root.addView(gauges, ui.margins(Ui.weight(0.95f), 0, 0, 12, 0));

        LinearLayout data = ui.card();
        LinearLayout cols = ui.row();
        cols.setGravity(Gravity.TOP);
        LinearLayout c1 = ui.col(), c2 = ui.col(), c3 = ui.col();
        inst = ui.metric(c1, "Consumo instantâneo", "L/100km");
        avg = ui.metric(c1, "Consumo médio", "L/100km");
        range = ui.metric(c1, "Autonomia", "km");
        trip = ui.metric(c2, "Viagem", "km");
        coolant = ui.metric(c2, "Temp. motor", "°C");
        outside = ui.metric(c2, "Temp. externa", "°C");
        battery = ui.metric(c3, "Bateria", "V");
        gear = ui.metric(c3, "Marcha", "");
        odo = ui.metric(c3, "Hodômetro", "km");
        cols.addView(c1, Ui.weight(1));
        cols.addView(c2, Ui.weight(1));
        cols.addView(c3, Ui.weight(1));
        data.addView(cols, ui.matchW());
        LinearLayout fuelRow = ui.row();
        fuelRow.addView(ui.label("Combustível  "));
        fuelBar = new ProgressBar(ui.ctx(), null, android.R.attr.progressBarStyleHorizontal);
        fuelBar.setMax(100);
        fuelBar.setProgressTintList(android.content.res.ColorStateList.valueOf(ui.p.accent));
        fuelRow.addView(fuelBar, new LinearLayout.LayoutParams(0, ui.dp(16), 1));
        fuelTxt = ui.body("  —%");
        fuelRow.addView(fuelTxt);
        data.addView(fuelRow, ui.margins(ui.matchW(), 0, 12, 0, 12));
        LinearLayout actions = ui.row();
        actions.addView(ui.button("Zerar viagem", false, v -> VehicleApi.get().resetTrip()), Ui.weight(1));
        actions.addView(ui.button("Diagnóstico", false, v -> host.show("diag")), ui.margins(Ui.weight(1), 10, 0, 0, 0));
        data.addView(actions, ui.matchW());
        source = ui.label("");
        data.addView(source, ui.margins(ui.matchW(), 0, 10, 0, 0));
        // honestidade de dados: só aparecem quando o provedor informa stale/indisponível/sem dados (replay do Digital Twin)
        health = ui.text("", 14, ui.p.warn, true);
        health.setVisibility(View.GONE);
        data.addView(health, ui.margins(ui.matchW(), 0, 4, 0, 0));
        events = ui.label("");
        events.setVisibility(View.GONE);
        data.addView(events, ui.margins(ui.matchW(), 0, 4, 0, 0));
        root.addView(data, Ui.weight(2f));
        return root;
    }

    @Override
    public void onVehicle(VehicleSnapshot s) {
        speed.setValue(s.speedKmh);
        rpm.setValue(s.rpm);
        inst.setText(s.instantConsumptionL100 == null ? "—" : Ui.fmt(s.instantConsumptionL100, 1));
        avg.setText(Ui.fmt(s.avgConsumptionL100, 1));
        range.setText(Ui.fmt(s.rangeKm, 0));
        trip.setText(Ui.fmt(s.tripKm, 1));
        coolant.setText(Ui.fmt(s.coolantTempC, 0));
        outside.setText(Ui.fmt(s.outsideTempC, 1));
        battery.setText(Ui.fmt(s.batteryV, 1));
        gear.setText(s.gear);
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
}
