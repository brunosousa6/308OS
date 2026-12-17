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
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.ObdLayers;
import br.os308.shell.vehicle.ObdRequestLog;
import br.os308.shell.vehicle.BoardFeed;
import br.os308.shell.vehicle.BoardModel;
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
    private TextView signals, alerts, providers, system, dump, logBtn, defaultsBtn, obdDiag, obdMsg, ownerDiag, raiseDiag;
    private boolean showDefaults;
    private CalibrationPanel calibPanel;   // C07: painel de calibração vivo (refresh a cada 2 s), embutido no topo do card
    private long calibMs = Long.MIN_VALUE / 2;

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
        calibPanel = new CalibrationPanel(host, ui);
        info.addView(calibPanel.build());
        info.addView(ui.title("Sinais (valor · qualidade · origem)"));
        signals = ui.label("");
        info.addView(signals, ui.margins(ui.matchW(), 0, 4, 0, 12));
        info.addView(ui.title("Alertas"));
        alerts = ui.body("—");
        info.addView(alerts, ui.margins(ui.matchW(), 0, 6, 0, 12));
        info.addView(ui.title("Fontes de dados (308 Vehicle API)"));
        providers = ui.label("");
        info.addView(providers, ui.margins(ui.matchW(), 0, 6, 0, 12));
        info.addView(ui.title("OBD-II (camadas · anel de requisições)"));
        obdDiag = ui.label("");
        info.addView(obdDiag, ui.margins(ui.matchW(), 0, 6, 0, 6));
        info.addView(ui.title("Trava OBD (dono único · fail-closed)"));
        ownerDiag = ui.label("");
        info.addView(ownerDiag, ui.margins(ui.matchW(), 0, 6, 0, 12));
        info.addView(ui.title("Raise (observação) · EXPERIMENTAL"));
        raiseDiag = ui.label("");
        raiseDiag.setTextSize(11);
        info.addView(raiseDiag, ui.margins(ui.matchW(), 0, 6, 0, 12));
        LinearLayout oacts = ui.row();
        oacts.addView(ui.button("Exportar OBD (JSON)", false, v -> exportObd()), Ui.weight(1));
        info.addView(oacts, ui.matchW());
        obdMsg = ui.label("");
        info.addView(obdMsg, ui.margins(ui.matchW(), 0, 4, 0, 12));
        LinearLayout acts = ui.row();
        acts.addView(ui.button("Estacionamento", false, v -> host.show("parking")), Ui.weight(1));
        acts.addView(ui.button("ROM e serviços", false, v -> host.show("rom")), ui.margins(Ui.weight(1), 10, 0, 0, 0));
        if (BuildConfig.SIM_PANEL) acts.addView(ui.button("Painel SIMULADO", false, v -> host.show("simpanel")), ui.margins(Ui.weight(1), 10, 0, 0, 0));
        info.addView(acts, ui.matchW());
        LinearLayout acts2 = ui.row();
        acts2.addView(ui.button("Volante", false, v -> host.show("wheelctl")), Ui.weight(1));
        acts2.addView(ui.button("Caixa-preta", false, v -> host.show("blackbox")), ui.margins(Ui.weight(1), 10, 0, 0, 0));
        acts2.addView(ui.button("Raio-X viagem", false, v -> host.show("tripxray")), ui.margins(Ui.weight(1), 10, 0, 0, 0));
        acts2.addView(ui.button("Elétrica", false, v -> host.show("elechealth")), ui.margins(Ui.weight(1), 10, 0, 0, 0));
        info.addView(acts2, ui.margins(ui.matchW(), 0, 8, 0, 0));
        LinearLayout report = ui.row();   // C15: atalho Registrar falha (discreto, 48 dp) ao lado da entrada da caixa-preta
        report.addView(br.os308.shell.screens.diag.BlackBoxScreen.failureChip(host, ui), ui.wrap());
        info.addView(report, ui.margins(ui.matchW(), 0, 8, 0, 0));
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

    private static Obd2VehicleProvider obdProvider() {
        for (VehicleProvider vp : VehicleApi.get().providers()) if (vp instanceof Obd2VehicleProvider) return (Obd2VehicleProvider) vp;
        return null;
    }

    /** Trava de dono do OBD/viagem (estado, causa, tentativas, última falha). Fora do gate do transporte: aparece mesmo sem adaptador. Só leitura. */
    private void refreshOwner() {
        ownerDiag.setText(br.os308.shell.vehicle.ObdOwnership.get().diagnostics().text());
    }

    /** Sinais da ponte em modo observação (EXPERIMENTAL; nada disto alimenta o cockpit). */
    private void refreshRaise() {
        raiseDiag.setText(br.os308.shell.vehicle.RaiseObservation.get().diagText());
    }

    /** Camadas (conectado != ao vivo) e resumo do anel, com as perdas declaradas. Nada de E/S; o JSON só é montado no botão. */
    private void refreshObd() {
        Obd2VehicleProvider o = obdProvider();
        if (o == null || o.transport() == null) {
            obdDiag.setText("OBD-II sem adaptador configurado (nenhuma camada ativa).");
            return;
        }
        ObdLayers l = o.layers();
        ObdRequestLog rl = o.requestLog();
        StringBuilder b = new StringBuilder();
        b.append("Camada: ").append(l.level()).append(" · protocolo ").append(l.protocolId == null ? "não confirmado" : l.protocolId)
                .append(" · PIDs válidos ").append(l.validPids).append(" · último dado há ")
                .append(l.lastValidAgeMs < 0 ? "—" : (l.lastValidAgeMs / 1000) + " s").append('\n');
        b.append("Anel: ").append(rl.size()).append('/').append(ObdRequestLog.CAP).append(" · total ").append(rl.total())
                .append(" · descartados ").append(rl.dropped()).append(rl.cleared() > 0 ? " · apagados " + rl.cleared() : "")
                .append(" (não é histórico completo)\n");
        b.append("Conexão #").append(o.connectionId()).append(" · reinit ").append(o.reinitSeq()).append(" · perfil ")
                .append(o.scheduler().profile().id);
        Boolean cov = o.scheduler().speedCovered();
        if (cov != null) b.append(" · velocidade ").append(cov ? "do CAN (010D reduzido)" : "do OBD (010D ativo)");
        if (o.isSimulated()) b.append(" · SIMULADO");
        obdDiag.setText(b.toString());
    }

    /** Grava o JSON limitado e mascarado em getExternalFilesDir/obd (sem permissão nova). Fora da UI thread. */
    private void exportObd() {
        final Obd2VehicleProvider o = obdProvider();
        if (o == null || o.transport() == null) { obdMsg.setText("Sem provedor OBD para exportar."); return; }
        final java.io.File dir0 = host.getExternalFilesDir(null);
        if (dir0 == null) { obdMsg.setText("Sem armazenamento do app para exportar."); return; }
        final String json = o.exportJson(BuildConfig.VERSION_NAME, BuildConfig.GIT_SHA, System.currentTimeMillis());
        Thread t = new Thread(() -> {
            String msg;
            try {
                java.io.File dir = new java.io.File(dir0, "obd");
                if (!dir.isDirectory() && !dir.mkdirs()) throw new java.io.IOException("não criou a pasta obd");
                java.io.File f = new java.io.File(dir, "obd_export_" + System.currentTimeMillis() + ".json");
                java.io.FileOutputStream out = new java.io.FileOutputStream(f);
                try { out.write(json.getBytes("UTF-8")); } finally { out.close(); }
                msg = "Exportado: obd/" + f.getName() + " (" + json.length() + " B; anel limitado, sem resposta bruta/MAC)";
            } catch (java.io.IOException | RuntimeException e) {
                msg = "Falha ao exportar: " + e.getClass().getSimpleName();
            }
            final String m = msg;
            host.runOnUiThread(() -> obdMsg.setText(m));
        }, "obd-export");
        t.setDaemon(true);
        t.start();
    }

    private static String num(Float f, int d, String unit) { return f == null ? "—" : Ui.fmt(f, d) + (unit.isEmpty() ? "" : " " + unit); }

    private static void line(StringBuilder b, VehicleSnapshot s, String name, String id, String value, boolean has) {
        b.append(name).append(": ").append(value).append(" · ").append(DataHealth.qualityOf(s, id, has)).append('\n');
    }

    /** Grandeza do motor/viagem pelo modelo único: valor (só ao vivo), unidade e origem/idade da MESMA leitura. */
    private static void rline(StringBuilder b, String name, BoardModel.Reading r) {
        boolean live = r.state == BoardModel.State.LIVE && r.value != null;
        b.append(name).append(": ").append(live ? r.display() + " " + r.metric.unit : "—").append(" · ").append(r.label()).append('\n');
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
        if (!api.nwdCanRunning()) b.append("Fonte nwd_can inativa: sem quadros novos (escolha a fonte em Ajustes).\n");
        b.append(p.merger().dump(System.currentTimeMillis(), showDefaults));
        dump.setText(b.toString());
    }

    /** C07: o painel de calibração volta a atualizar no primeiro tick ao (re)abrir a tela. */
    @Override public void onShow() { calibMs = Long.MIN_VALUE / 2; }

    @Override
    public void onVehicle(VehicleSnapshot s) {
        // C07: painel de calibração vivo a cada 2 s (nada abaixo depende deste refresh)
        long agora = SystemClock.elapsedRealtime();
        if (agora - calibMs >= CalibrationPanel.REFRESH_MS) { calibMs = agora; calibPanel.refresh(); }
        refreshDump();
        refreshObd();
        refreshOwner();
        refreshRaise();
        // carroceria (portas/ré/luzes/sensores): snapshot do CAN mesmo com o OBD-II ativo; motor/viagem: modelo único (BoardModel)
        VehicleSnapshot b = VehicleApi.get().bodyOr(s);
        top.setBodyState(VehicleBodyState.fromSnapshot(b));
        BoardModel bm = BoardFeed.get().model();
        StringBuilder g = new StringBuilder();
        g.append("Origem (ativa): ").append(s.source).append(s.simulated ? " (SIMULADO)" : "").append("\n");
        if (b != s) g.append("Origem (carroceria): ").append(b.source).append(b.simulated ? " (SIMULADO)" : "").append("\n");
        rline(g, "Velocidade", bm.reading(BoardModel.Metric.SPEED));
        rline(g, "RPM", bm.reading(BoardModel.Metric.RPM));
        line(g, b, "Ré", "reverse", tri(b.reverse, "engatada", "inativa"), b.reverse != null);
        rline(g, "Motor", bm.reading(BoardModel.Metric.COOLANT));
        line(g, s, "Combustível", "fuel_level_pct", num(s.fuelLevelPct, 0, "%"), s.fuelLevelPct != null);
        line(g, b, "Aviso de porta (NWD)", "doors.nwd_notice", tri(b.doors.nwdNotice, "ATIVO (qual: desconhecida)", "sem aviso (≠ fechadas)"), b.doors.nwdNotice != null);
        line(g, b, "Porta motorista", "doors.front_left", tri(b.doors.frontLeft, "ABERTA", "fechada"), b.doors.frontLeft != null);
        line(g, b, "Porta passageiro", "doors.front_right", tri(b.doors.frontRight, "ABERTA", "fechada"), b.doors.frontRight != null);
        line(g, b, "Porta tras. esq.", "doors.rear_left", tri(b.doors.rearLeft, "ABERTA", "fechada"), b.doors.rearLeft != null);
        line(g, b, "Porta tras. dir.", "doors.rear_right", tri(b.doors.rearRight, "ABERTA", "fechada"), b.doors.rearRight != null);
        line(g, b, "Tampa traseira", "doors.trunk", tri(b.doors.trunk, "ABERTA", "fechada"), b.doors.trunk != null);
        line(g, b, "Capô", "doors.hood", tri(b.doors.hood, "ABERTO", "fechado"), b.doors.hood != null);
        rline(g, "Temp. externa", bm.reading(BoardModel.Metric.OUTSIDE));
        VehicleSnapshot bv = b.batteryV != null ? b : s;   // tensão: CAN se houver, senão a fonte ativa
        line(g, bv, "Tensão", "battery_v", num(bv.batteryV, 1, "V"), bv.batteryV != null);
        line(g, b, "Freio de mão", "parking_brake", tri(b.parkingBrake, "ACIONADO", "livre"), b.parkingBrake != null);
        line(g, b, "ACC", "acc_on", tri(b.accOn, "ligado", "desligado"), b.accOn != null);
        line(g, b, "Faróis", "lights.headlights", tri(b.lights.headlights, "ligados", "apagados"), b.lights.headlights != null);
        line(g, b, "Seta esquerda", "lights.turn_left", tri(b.lights.turnLeft, "ligada", "apagada"), b.lights.turnLeft != null);
        line(g, b, "Seta direita", "lights.turn_right", tri(b.lights.turnRight, "ligada", "apagada"), b.lights.turnRight != null);
        int known = 0;
        for (int i = 0; i < VehicleSnapshot.Parking.SECTORS; i++) {
            if (b.parking.front[i] != null) known++;
            if (b.parking.rear[i] != null) known++;
        }
        g.append("Sensores de estacionamento: ").append(known).append(" de 8 setores com dado (níveis; sem dado ≠ livre)");
        signals.setText(g.toString());

        StringBuilder a = new StringBuilder();
        for (VehicleSnapshot.Alert al : s.alerts) a.append(al.level == VehicleSnapshot.Alert.Level.CRITICAL ? "⛔ " : "⚠ ").append(al.text).append('\n');
        if (b != s) for (VehicleSnapshot.Alert al : b.alerts) a.append(al.level == VehicleSnapshot.Alert.Level.CRITICAL ? "⛔ " : "⚠ ").append(al.text).append('\n');
        String health = DataHealth.describe(s);
        if (b != s) {
            String hb = DataHealth.describe(b);
            if (!hb.isEmpty()) health = health.isEmpty() ? hb : health + "\n" + hb;
        }
        if (!health.isEmpty()) a.append("ℹ ").append(health.replace("\n", "\nℹ ")).append('\n');
        if (a.length() == 0) a.append("Nenhum alerta nos sinais recebidos (não é garantia de ausência de falhas).");
        a.append("\nCódigos de falha (DTC): ").append(s.dtcCount == null ? "— (sem dado)" : s.dtcCount);
        alerts.setText(a.toString().trim());
        StringBuilder p = new StringBuilder();
        for (VehicleProvider vp : VehicleApi.get().providers()) {
            p.append(VehicleApi.get().active() == vp ? "● " : "○ ").append(vp.description()).append("  [").append(vp.status()).append("]\n");
        }
        VehicleProvider act = VehicleApi.get().active();
        if (VehicleApi.get().nwdCanRunning()) p.append('\n').append(VehicleApi.get().nwdCan().detail(System.currentTimeMillis()));   // também em paralelo ao OBD-II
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
