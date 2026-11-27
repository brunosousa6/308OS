package br.os308.shell.screens;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.DataHealth;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleProvider;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.CarView;

/** Diagnóstico do veículo (portas, alertas, DTC, fontes) + desempenho da central. */
public final class DiagScreen extends Screen {
    private CarView top;
    private TextView alerts, providers, system;

    public DiagScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Diagnóstico"; }

    @Override
    protected View build() {
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);
        LinearLayout car = ui.card();
        car.addView(ui.title("Portas"));
        top = new CarView(ui.ctx(), ui.p);
        top.setMode(CarView.Mode.TOP);
        car.addView(top, Ui.vweight(1));
        root.addView(car, ui.margins(Ui.weight(0.7f), 0, 0, 12, 0));

        LinearLayout info = ui.card();
        info.addView(ui.title("Alertas"));
        alerts = ui.body("—");
        info.addView(alerts, ui.margins(ui.matchW(), 0, 6, 0, 14));
        info.addView(ui.title("Fontes de dados (308 Vehicle API)"));
        providers = ui.label("");
        info.addView(providers, ui.margins(ui.matchW(), 0, 6, 0, 14));
        info.addView(ui.title("Central"));
        system = ui.label("");
        info.addView(system, ui.margins(ui.matchW(), 0, 6, 0, 0));
        root.addView(info, Ui.weight(1.3f));
        return root;
    }

    @Override
    public void onVehicle(VehicleSnapshot s) {
        top.setDoors(s.doors);
        StringBuilder a = new StringBuilder();
        for (VehicleSnapshot.Alert al : s.alerts) a.append(al.level == VehicleSnapshot.Alert.Level.CRITICAL ? "⛔ " : "⚠ ").append(al.text).append('\n');
        String health = DataHealth.describe(s);
        if (!health.isEmpty()) a.append("ℹ ").append(health.replace("\n", "\nℹ ")).append('\n');
        if (a.length() == 0) a.append("Nenhum alerta");
        a.append("\nCódigos de falha (DTC): ").append(s.dtcCount == null ? "—" : s.dtcCount);
        alerts.setText(a.toString().trim());
        StringBuilder p = new StringBuilder();
        for (VehicleProvider vp : VehicleApi.get().providers()) {
            p.append(VehicleApi.get().active() == vp ? "● " : "○ ").append(vp.description()).append("  [").append(vp.status()).append("]\n");
        }
        providers.setText(p.toString().trim());
        ActivityManager am = (ActivityManager) host.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        Runtime rt = Runtime.getRuntime();
        system.setText(Build.MODEL + " · " + Build.DEVICE + " · " + Build.HARDWARE + "\nAndroid " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ") · "
                + Build.SUPPORTED_ABIS[0] + "\nRAM livre: " + (mi.availMem >> 20) + " / " + (mi.totalMem >> 20) + " MiB" + (mi.lowMemory ? " (BAIXA)" : "")
                + "\nHeap do 308 OS: " + ((rt.totalMemory() - rt.freeMemory()) >> 20) + " / " + (rt.maxMemory() >> 20) + " MiB · classe de memória " + am.getMemoryClass() + " MiB"
                + "\nLigada há " + (SystemClock.elapsedRealtime() / 60000) + " min");
    }
}
