package br.os308.shell.screens;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import br.os308.shell.BuildConfig;
import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.DataHealth;
import br.os308.shell.vehicle.NwdCanProvider;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleBodyState;
import br.os308.shell.vehicle.VehicleProvider;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.VehicleInteractiveView;

/**
 * Diagnóstico: veículo 2D (camadas completas), sinais com valor, qualidade e origem, alertas, fontes e central.
 * Nunca declara "tudo OK" sem evidência: sem alerta recebido só significa "nenhum alerta nos sinais disponíveis".
 */
public final class DiagScreen extends Screen {
    private VehicleInteractiveView top;
    private TextView signals, alerts, providers, system, dump, logBtn, defaultsBtn;
    private boolean showDefaults;

    public DiagScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Diagnóstico"; }

    @Override
    protected View build() {
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);
        LinearLayout car = ui.card();
        car.addView(ui.title("Veículo"));
        top = new VehicleInteractiveView(ui.ctx(), ui.p);
        car.addView(top, Ui.vweight(1));
        root.addView(car, ui.margins(Ui.weight(0.7f), 0, 0, 12, 0));

        LinearLayout info = ui.card();
        info.addView(ui.title("Sinais (valor · qualidade · origem)"));
        signals = ui.label("");
        info.addView(signals, ui.margins(ui.matchW(), 0, 4, 0, 12));
        info.addView(ui.title("Alertas"));
        alerts = ui.body("—");
        info.addView(alerts, ui.margins(ui.matchW(), 0, 6, 0, 12));
        info.addView(ui.title("Fontes de dados (308 Vehicle API)"));
        providers = ui.label("");
        info.addView(providers, ui.margins(ui.matchW(), 0, 6, 0, 12));
        LinearLayout acts = ui.row();
        acts.addView(ui.button("Estacionamento", false, v -> host.show("parking")), Ui.weight(1));
        if (BuildConfig.SIM_PANEL) acts.addView(ui.button("Painel SIMULADO", false, v -> host.show("simpanel")), ui.margins(Ui.weight(1), 10, 0, 0, 0));
        info.addView(acts, ui.matchW());
        info.addView(ui.title("CarInfo bruto (dado REAL da caixa CAN)"), ui.margins(ui.matchW(), 0, 14, 0, 0));
        LinearLayout dacts = ui.row();
        defaultsBtn = ui.button("Mostrar campos padrão", false, v -> { showDefaults = !showDefaults; refreshDump(); });
        logBtn = ui.button("", false, v -> {
            VehicleApi api = VehicleApi.get();
            if (!BuildConfig.SIM_PANEL) api.setCarInfoLogPref(!api.carInfoLogEnabled());
            refreshDump();
        });
        dacts.addView(defaultsBtn, Ui.weight(1));
        dacts.addView(logBtn, ui.margins(Ui.weight(1), 10, 0, 0, 0));
        dacts.addView(ui.button("Bordo (CAN)", false, v -> host.show("bordoraw")), ui.margins(Ui.weight(1), 10, 0, 0, 0));
        info.addView(dacts, ui.margins(ui.matchW(), 0, 6, 0, 0));
        dump = ui.label("");
        dump.setTextSize(11);
        info.addView(dump, ui.margins(ui.matchW(), 0, 6, 0, 0));
        info.addView(ui.title("Central"), ui.margins(ui.matchW(), 0, 14, 0, 0));
        system = ui.label("");
        info.addView(system, ui.margins(ui.matchW(), 0, 6, 0, 0));
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(info);
        root.addView(sv, Ui.weight(1.3f));
        return root;
    }

    private static String num(Float f, int d, String unit) { return f == null ? "—" : Ui.fmt(f, d) + (unit.isEmpty() ? "" : " " + unit); }

    private static void line(StringBuilder b, VehicleSnapshot s, String name, String id, String value, boolean has) {
        b.append(name).append(": ").append(value).append(" · ").append(DataHealth.qualityOf(s, id, has)).append('\n');
    }

    private static String tri(Boolean v, String t, String f) { return v == null ? "—" : v ? t : f; }

    /**
     * Dump do CarInfo: TODOS os campos crus (142) dos dois objetos alternados, com origem e idade; sem decodificar nem
     * filtrar sentinelas. Só vem da fonte nwd_can (dado real); com outra fonte o dump fica vazio.
     */
    private void refreshDump() {
        VehicleApi api = VehicleApi.get();
        NwdCanProvider p = api.nwdCan();
        defaultsBtn.setText(showDefaults ? "Ocultar campos padrão" : "Mostrar campos padrão");
        boolean log = api.carInfoLogEnabled();
        logBtn.setText(BuildConfig.SIM_PANEL ? "Log 308os.carinfo: ligado (eval)" : log ? "Log 308os.carinfo: LIGADO" : "Log 308os.carinfo: desligado");
        StringBuilder b = new StringBuilder();
        if (api.active() != p) b.append("Fonte nwd_can inativa: sem quadros novos (escolha a fonte em Ajustes).\n");
        b.append(p.merger().dump(System.currentTimeMillis(), showDefaults));
        dump.setText(b.toString());
    }

    @Override
    public void onVehicle(VehicleSnapshot s) {
        refreshDump();
        top.setBodyState(VehicleBodyState.fromSnapshot(s));
        StringBuilder g = new StringBuilder();
        g.append("Origem: ").append(s.source).append(s.simulated ? " (SIMULADO)" : "").append("\n");
        line(g, s, "Velocidade", "speed_kmh", num(s.speedKmh, 0, "km/h"), s.speedKmh != null);
        line(g, s, "RPM", "rpm", num(s.rpm, 0, "rpm"), s.rpm != null);
        line(g, s, "Ré", "reverse", tri(s.reverse, "engatada", "inativa"), s.reverse != null);
        line(g, s, "Motor", "coolant_temp_c", num(s.coolantTempC, 0, "°C"), s.coolantTempC != null);
        line(g, s, "Combustível", "fuel_level_pct", num(s.fuelLevelPct, 0, "%"), s.fuelLevelPct != null);
        line(g, s, "Aviso de porta (NWD)", "doors.nwd_notice", tri(s.doors.nwdNotice, "ATIVO (qual: desconhecida)", "sem aviso (≠ fechadas)"), s.doors.nwdNotice != null);
        line(g, s, "Porta motorista", "doors.front_left", tri(s.doors.frontLeft, "ABERTA", "fechada"), s.doors.frontLeft != null);
        line(g, s, "Porta passageiro", "doors.front_right", tri(s.doors.frontRight, "ABERTA", "fechada"), s.doors.frontRight != null);
        line(g, s, "Porta tras. esq.", "doors.rear_left", tri(s.doors.rearLeft, "ABERTA", "fechada"), s.doors.rearLeft != null);
        line(g, s, "Porta tras. dir.", "doors.rear_right", tri(s.doors.rearRight, "ABERTA", "fechada"), s.doors.rearRight != null);
        line(g, s, "Tampa traseira", "doors.trunk", tri(s.doors.trunk, "ABERTA", "fechada"), s.doors.trunk != null);
        line(g, s, "Capô", "doors.hood", tri(s.doors.hood, "ABERTO", "fechado"), s.doors.hood != null);
        line(g, s, "Temp. externa", "outside_temp_c", num(s.outsideTempC, 1, "°C"), s.outsideTempC != null);
        line(g, s, "Tensão", "battery_v", num(s.batteryV, 1, "V"), s.batteryV != null);
        line(g, s, "Freio de mão", "parking_brake", tri(s.parkingBrake, "ACIONADO", "livre"), s.parkingBrake != null);
        line(g, s, "ACC", "acc_on", tri(s.accOn, "ligado", "desligado"), s.accOn != null);
        line(g, s, "Faróis", "lights.headlights", tri(s.lights.headlights, "ligados", "apagados"), s.lights.headlights != null);
        line(g, s, "Seta esquerda", "lights.turn_left", tri(s.lights.turnLeft, "ligada", "apagada"), s.lights.turnLeft != null);
        line(g, s, "Seta direita", "lights.turn_right", tri(s.lights.turnRight, "ligada", "apagada"), s.lights.turnRight != null);
        int known = 0;
        for (int i = 0; i < VehicleSnapshot.Parking.SECTORS; i++) {
            if (s.parking.front[i] != null) known++;
            if (s.parking.rear[i] != null) known++;
        }
        g.append("Sensores de estacionamento: ").append(known).append(" de 8 setores com dado (níveis; sem dado ≠ livre)");
        signals.setText(g.toString());

        StringBuilder a = new StringBuilder();
        for (VehicleSnapshot.Alert al : s.alerts) a.append(al.level == VehicleSnapshot.Alert.Level.CRITICAL ? "⛔ " : "⚠ ").append(al.text).append('\n');
        String health = DataHealth.describe(s);
        if (!health.isEmpty()) a.append("ℹ ").append(health.replace("\n", "\nℹ ")).append('\n');
        if (a.length() == 0) a.append("Nenhum alerta nos sinais recebidos (não é garantia de ausência de falhas).");
        a.append("\nCódigos de falha (DTC): ").append(s.dtcCount == null ? "— (sem dado)" : s.dtcCount);
        alerts.setText(a.toString().trim());
        StringBuilder p = new StringBuilder();
        for (VehicleProvider vp : VehicleApi.get().providers()) {
            p.append(VehicleApi.get().active() == vp ? "● " : "○ ").append(vp.description()).append("  [").append(vp.status()).append("]\n");
        }
        VehicleProvider act = VehicleApi.get().active();
        if (act instanceof NwdCanProvider) p.append('\n').append(((NwdCanProvider) act).detail(System.currentTimeMillis()));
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
