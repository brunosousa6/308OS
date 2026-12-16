package br.os308.shell.screens.diag;

import android.content.Context;
import android.content.SharedPreferences;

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

    @Override protected String render(VehicleSnapshot snapshot) {
        ElectricHistory.Cycle current = history.currentCycle();
        Double volts = history.currentVolts();
        StringBuilder body = new StringBuilder("Ciclo atual\n");
        body.append(volts == null ? "SEM_FONTE · nenhuma leitura válida de tensão" : "Atual " + format(volts)
                + " · " + history.currentSource());
        if (current == null) {
            body.append("\nAguardando confirmação da ignição ligada.");
        } else if (current.samples > 0) {
            body.append("\nMín. ").append(format(current.min)).append(" · Máx. ").append(format(current.max))
                    .append(" · Média ").append(format(current.mean)).append(" · ").append(current.source);
        }
        List<ElectricHistory.Cycle> completed = history.completedCycles();
        body.append("\n\nCiclos encerrados");
        if (completed.isEmpty()) return body.append("\nNenhum ciclo registrado.").toString();
        body.append(" · média em escala de 0 a 16 V");
        for (int i = completed.size() - 1; i >= 0; i--) {
            ElectricHistory.Cycle cycle = completed.get(i);
            body.append("\n").append(android.text.format.DateFormat.format("dd/MM HH:mm", cycle.startedAtMs)).append("  ");
            if (cycle.samples == 0) {
                body.append("SEM_FONTE");
            } else {
                int blocks = Math.min(16, (int) Math.round(Math.min(16, cycle.mean)));
                for (int j = 0; j < 16; j++) body.append(j < blocks ? '█' : '░');
                body.append("  ").append(format(cycle.mean)).append(" · ").append(cycle.source);
            }
        }
        return body.toString();
    }

    private static String format(double volts) {
        return String.format(new Locale("pt", "BR"), "%.2f V", volts);
    }
}
