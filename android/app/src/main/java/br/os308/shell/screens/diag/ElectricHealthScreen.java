package br.os308.shell.screens.diag;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Ui;
import br.os308.shell.diagnostics.DiagnosticsHub;
import br.os308.shell.vehicle.ElectricHistory;
import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.vehicle.NwdCanProvider;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.SignalBank;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.Icon;

public final class ElectricHealthScreen extends DiagReadScreen {
    private static ElectricHistory history;

    public ElectricHealthScreen(MainActivity h, Ui ui) {
        super(h, ui);
        install(h.getApplicationContext());
    }

    /** Um coletor por processo, ativo também quando outra tela está aberta. */
    private static synchronized void install(Context context) {
        if (history != null) return;
        SharedPreferences prefs = context.getSharedPreferences("electric_history", Context.MODE_PRIVATE);
        history = new ElectricHistory(new ElectricHistory.Persistence() {
            @Override public String load() { return prefs.getString("cycles", null); }
            @Override public void save(String json) { prefs.edit().putString("cycles", json).apply(); }
        }, (source, volts) -> DiagnosticsHub.publish("saude_eletrica",
                volts < ElectricHistory.LOW_V ? "TENSAO_BAIXA" : "TENSAO_ALTA",
                "origem=" + source + " volts=" + String.format(Locale.ROOT, "%.3f", volts)));
        VehicleApi api = VehicleApi.get();
        api.addListener(new VehicleApi.Listener() {
            private long startedAt = Long.MIN_VALUE;
            private long lastReading = Long.MIN_VALUE;

            @Override public void onVehicle(VehicleSnapshot snapshot) {
                VehicleSnapshot can = api.lastCan();
                Boolean acc = !snapshot.simulated && can != null && !can.simulated
                        && NwdCanProvider.ID.equals(can.source) && !can.stale.contains("acc_on")
                        ? can.accOn : null;
                if (Boolean.TRUE.equals(acc) && history.currentCycle() == null) {
                    startedAt = MonoClock.SYSTEM.nowMs();
                    lastReading = Long.MIN_VALUE;
                }
                history.onIgnition(acc, snapshot.timestampMs);

                VehicleSnapshot obd = api.lastObd();
                VehicleSnapshot.Signal voltage = obd == null || obd.simulated || !Obd2VehicleProvider.SOURCE_REAL.equals(obd.source)
                        ? null : obd.signals.get("battery_v");
                if (!Boolean.TRUE.equals(acc) || voltage == null || voltage.state != SignalBank.State.LIVE
                        || voltage.value == null || voltage.readAtElapsed < startedAt) {
                    history.observe(ElectricHistory.Source.SEM_FONTE, null);
                } else if (voltage.readAtElapsed > lastReading) {
                    lastReading = voltage.readAtElapsed;
                    history.observe(ElectricHistory.Source.OBD_PID_0142, (double) voltage.value);
                }
            }
        });
    }

    @Override public String title() { return "Saúde elétrica"; }

    @Override protected String subtitle() { return "Tensão observada por ciclo de ignição."; }

    private TextView state, volts, status;
    private Ui.DataRow min, max, mean;
    private View empty, legend;
    private final View[] cycleBox = new View[ElectricHistory.MAX_CYCLES];
    private final Ui.DataRow[] cycleRow = new Ui.DataRow[ElectricHistory.MAX_CYCLES];

    @Override protected void buildBody(LinearLayout parent) {
        LinearLayout head = ui.row();
        head.addView(ui.section("Ciclo atual"), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        state = ui.pill("", ui.p.textDim);
        head.addView(state, ui.wrap());
        parent.addView(head, ui.matchW());

        LinearLayout now = ui.row();
        now.setGravity(Gravity.NO_GRAVITY);
        LinearLayout left = ui.col();
        volts = ui.big("—", 56);
        left.addView(volts, ui.matchW());
        status = ui.label("");
        ui.scaleText(status, 15);
        left.addView(status, ui.margins(ui.matchW(), 0, 6, 0, 0));
        now.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        LinearLayout stats = ui.col();
        min = ui.dataRow("Mínima");
        max = ui.dataRow("Máxima");
        mean = ui.dataRow("Média");
        stats.addView(min.view, ui.matchW());
        stats.addView(ui.divider());
        stats.addView(max.view, ui.matchW());
        stats.addView(ui.divider());
        stats.addView(mean.view, ui.matchW());
        now.addView(stats, ui.margins(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1), 24, 0, 0, 0));
        parent.addView(now, ui.margins(ui.matchW(), 0, 8, 0, 0));

        parent.addView(ui.section("Ciclos encerrados"), ui.margins(ui.matchW(), 0, 16, 0, 4));
        legend = ui.label("Média em escala de 0 a 16 V");
        parent.addView(legend, ui.matchW());
        empty = ui.empty(Icon.Kind.BATTERY, "Nenhum ciclo registrado.",
                "Precisa da ignição informada pela caixa CAN e da tensão lida pelo OBD. O ciclo é guardado ao desligar.");
        parent.addView(empty, ui.matchW());
        for (int i = 0; i < ElectricHistory.MAX_CYCLES; i++) {
            LinearLayout box = ui.col();
            box.addView(ui.divider());
            cycleRow[i] = ui.dataRow("");
            cycleRow[i].note.setVisibility(View.VISIBLE);
            box.addView(cycleRow[i].view, ui.matchW());
            box.setVisibility(View.GONE);
            cycleBox[i] = box;
            parent.addView(box, ui.matchW());
        }
    }

    @Override protected void bind(VehicleSnapshot snapshot) {
        ElectricHistory.Cycle current = history.currentCycle();
        Double now = history.currentVolts();
        boolean low = now != null && now < ElectricHistory.LOW_V, high = now != null && now > ElectricHistory.HIGH_V;
        Ui.setTextIfChanged(volts, now == null ? "—" : format(now));
        volts.setTextColor(low || high ? ui.p.warn : ui.p.text);
        Ui.setTextIfChanged(state, now == null ? "sem fonte" : low ? "tensão baixa" : high ? "tensão alta" : "lendo");
        ui.setPill(state, low || high ? ui.p.warn : ui.p.textDim);
        String text = now == null ? "Nenhuma leitura válida de tensão" : "Atual · " + sourceName(history.currentSource());
        if (current == null) text += "\nAguardando confirmação da ignição ligada.";
        Ui.setTextIfChanged(status, text);

        boolean sampled = current != null && current.samples > 0;
        Ui.setTextIfChanged(min.value, sampled ? format(current.min) : "—");
        Ui.setTextIfChanged(max.value, sampled ? format(current.max) : "—");
        Ui.setTextIfChanged(mean.value, sampled ? format(current.mean) : "—");
        Ui.setTextIfChanged(mean.note, sampled ? "lido por " + sourceName(current.source) : "");
        mean.note.setVisibility(sampled ? View.VISIBLE : View.GONE);

        List<ElectricHistory.Cycle> completed = history.completedCycles();
        empty.setVisibility(completed.isEmpty() ? View.VISIBLE : View.GONE);
        legend.setVisibility(completed.isEmpty() ? View.GONE : View.VISIBLE);
        for (int i = 0; i < cycleBox.length; i++) {
            int at = completed.size() - 1 - i;
            cycleBox[i].setVisibility(at >= 0 ? View.VISIBLE : View.GONE);
            if (at < 0) continue;
            ElectricHistory.Cycle cycle = completed.get(at);
            Ui.setTextIfChanged(cycleRow[i].name,
                    android.text.format.DateFormat.format("dd/MM HH:mm", cycle.startedAtMs).toString());
            String note = "sem leitura de tensão";
            if (cycle.samples > 0) {
                int blocks = Math.min(16, (int) Math.round(Math.min(16, cycle.mean)));
                StringBuilder bar = new StringBuilder();
                for (int j = 0; j < 16; j++) bar.append(j < blocks ? '█' : '░');
                note = bar.append("  ").append(sourceName(cycle.source)).toString();
            }
            Ui.setTextIfChanged(cycleRow[i].note, note);
            Ui.setTextIfChanged(cycleRow[i].value, cycle.samples > 0 ? format(cycle.mean) : "—");
        }
    }

    private static String sourceName(ElectricHistory.Source source) {
        switch (source) {
            case SEM_FONTE: return "sem fonte";
            case MCU: return "central";
            case BATTERY_SYSFS: return "sistema Android";
            case RAISE: return "caixa CAN";
            default: return "OBD";
        }
    }

    private static String format(double volts) {
        return String.format(new Locale("pt", "BR"), "%.2f V", volts);
    }
}
