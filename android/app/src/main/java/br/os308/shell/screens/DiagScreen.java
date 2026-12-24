package br.os308.shell.screens;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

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
import br.os308.shell.widget.Icon;
import br.os308.shell.widget.VehicleInteractiveView;

/**
 * Diagnóstico (C34): MENU de cartões — Calibração, Caixa-preta, Caixa CAN, Elétrica, Volante, OBD e Sistema. Cada cartão abre a
 * sua tela; OBD e Sistema são páginas desta própria tela e guardam TUDO o que o antigo Diagnóstico mostrava (veículo 2D, sinais
 * com qualidade e origem, alertas e DTC, fontes, camadas OBD, trava do dono único, Raise em observação, exportar OBD, CarInfo
 * bruto e Central). O cartão Caixa CAN só aparece com a chave {@code Prefs.canBoxEnabled} ligada (desligada de fábrica); os atalhos
 * que não são cartão (Estacionamento, ROM e serviços, Raio-X viagem, Bordo CAN, Registrar falha e o painel SIMULADO das builds eval)
 * ficam logo abaixo. Nunca declara "tudo OK" sem evidência: sem alerta recebido só significa "nenhum alerta nos sinais disponíveis".
 */
public final class DiagScreen extends Screen {
    /** Cartões que abrem páginas desta própria tela (os demais são rotas do MainActivity). */
    public static final String PAGE_OBD = "@obd", PAGE_SYSTEM = "@sistema";

    /**
     * Cartões do menu, na ordem de exibição: {rota, título, subtítulo}. A Caixa CAN só entra com a chave ligada (PURO, JVM).
     * Subtítulos só descrevem a tela; nenhum número ou estado é afirmado aqui.
     */
    public static List<String[]> menu(boolean canBoxEnabled) { return menu(canBoxEnabled, false, false); }

    /** Idem, com Desempenho/Saúde do motor (K03/K05) e Kit do carro (K08), cada um só com a sua chave ligada. */
    public static List<String[]> menu(boolean canBoxEnabled, boolean drivingEnabled, boolean kitEnabled) {
        List<String[]> m = new ArrayList<>();
        m.add(new String[] {"calib", "Calibração", "Consumo do OBD contra o abastecimento"});
        m.add(new String[] {"blackbox", "Caixa-preta", "Incidentes e exportação"});
        if (canBoxEnabled) m.add(new String[] {"canbox", "Caixa CAN", "Um cartão por tipo de quadro, ao vivo"});
        m.add(new String[] {"elechealth", "Elétrica", "Tensão e bateria, só leitura"});
        if (drivingEnabled) {
            m.add(new String[] {"enginehealth", "Saúde do motor", "Cada viagem comparada com as anteriores"});
            m.add(new String[] {"perf", "Desempenho", "Tempos medidos, para ver parado"});
        }
        if (kitEnabled) {
            m.add(new String[] {"kit", "Kit do carro", "Módulos, sinais e comparação"});
            m.add(new String[] {"brakes", "Freios", "O que o kit ouve dos freios"});
            m.add(new String[] {"tyres", "Pneus", "Pressão e temperatura das tampinhas"});
            m.add(new String[] {"climate", "Ar", "Temperatura da cabine e das saídas"});
        }
        m.add(new String[] {"wheelctl", "Volante", "Botões do volante, só leitura"});
        m.add(new String[] {PAGE_OBD, "OBD", "Camadas, trava do dono único e exportação"});
        m.add(new String[] {PAGE_SYSTEM, "Sistema", "Veículo, sinais, alertas, fontes e central"});
        return m;
    }

    private static final int CARDS_PER_ROW = 4;

    private static final int PG_MENU = 0, PG_OBD = 1, PG_SYS = 2;
    private int page = PG_MENU;
    private View menuPage, obdPage, sysPage;
    private LinearLayout menuGrid;
    private boolean menuCanBox, menuDriving, menuKit;   // estado das chaves na última montagem do menu
    private boolean menuBuilt;

    private VehicleInteractiveView top;
    private TextView signals, alerts, providers, system, dump, logBtn, defaultsBtn, obdDiag, obdMsg, ownerDiag, raiseDiag;
    private boolean showDefaults;

    public DiagScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Diagnóstico"; }

    private TextView back() {
        TextView b = ui.button("← Diagnóstico", false, v -> showPage(PG_MENU));
        b.setMinHeight(ui.dp(48));
        return b;
    }

    @Override
    protected View build() {
        FrameLayout root = new FrameLayout(ui.ctx());
        menuPage = buildMenu();
        obdPage = buildObd();
        sysPage = buildSystem();
        root.addView(menuPage, Ui.fill());
        root.addView(obdPage, Ui.fill());
        root.addView(sysPage, Ui.fill());
        applyPage();
        return root;
    }

    private View buildMenu() {
        LinearLayout col = ui.col();
        menuGrid = ui.col();
        col.addView(menuGrid, ui.matchW());
        col.addView(ui.section("Atalhos"), ui.margins(ui.matchW(), 0, 14, 0, 6));
        LinearLayout acts = ui.row();
        acts.addView(ui.button("Estacionamento", false, v -> host.show("parking")), Ui.weight(1));
        acts.addView(ui.button("ROM e serviços", false, v -> host.show("rom")), ui.margins(Ui.weight(1), 10, 0, 0, 0));
        acts.addView(ui.button("Raio-X viagem", false, v -> host.show("tripxray")), ui.margins(Ui.weight(1), 10, 0, 0, 0));
        acts.addView(ui.button("Bordo (CAN)", false, v -> host.show("bordoraw")), ui.margins(Ui.weight(1), 10, 0, 0, 0));
        if (BuildConfig.SIM_PANEL) acts.addView(ui.button("Painel SIMULADO", false, v -> host.show("simpanel")), ui.margins(Ui.weight(1), 10, 0, 0, 0));
        col.addView(acts, ui.matchW());
        LinearLayout report = ui.row();   // C15: atalho Registrar falha (discreto, 48 dp) ao lado da entrada da caixa-preta
        report.addView(br.os308.shell.screens.diag.BlackBoxScreen.failureChip(host, ui), ui.wrap());
        col.addView(report, ui.margins(ui.matchW(), 0, 10, 0, 0));
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(col, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        return sv;
    }

    /** Remonta os cartões conforme a chave da Caixa CAN (lida a cada abertura da tela, não só na construção). */
    private void rebuildMenu() {
        boolean canBox = host.prefs().canBoxEnabled();
        boolean driving = host.prefs().drivingEnabled(), kit = br.os308.shell.kit.KitHub.enabled(host.prefs());
        if (menuBuilt && canBox == menuCanBox && driving == menuDriving && kit == menuKit) return;
        menuDriving = driving;
        menuKit = kit;
        menuBuilt = true;
        menuCanBox = canBox;
        menuGrid.removeAllViews();
        List<String[]> items = menu(canBox, driving, kit);
        for (int from = 0; from < items.size(); from += CARDS_PER_ROW) {
            LinearLayout row = ui.row();
            for (int k = 0; k < CARDS_PER_ROW; k++) {
                int at = from + k;
                View cell = at < items.size() ? menuCard(items.get(at)) : new View(ui.ctx());   // vazio: mantém a largura dos cartões
                row.addView(cell, ui.margins(new LinearLayout.LayoutParams(0, ui.dp(130), 1f), 0, 0, k == CARDS_PER_ROW - 1 ? 0 : 10, 10));
            }
            menuGrid.addView(row, ui.matchW());
        }
    }

    private View menuCard(final String[] item) {
        return ui.tile(iconOf(item[0]), item[1], item[2], v -> open(item[0]));
    }

    private static Icon.Kind iconOf(String route) {
        switch (route) {
            case "enginehealth": return Icon.Kind.ENGINE;
            case "perf": return Icon.Kind.TIMER;
            case "kit": return Icon.Kind.CHIP;
            case "brakes": return Icon.Kind.BRAKE;
            case "tyres": return Icon.Kind.TYRE;
            case "climate": return Icon.Kind.FAN;
            case "wheelctl": return Icon.Kind.WHEEL;
            case "calib": return Icon.Kind.FUEL;
            case "blackbox": return Icon.Kind.BOX;
            case "elechealth": return Icon.Kind.BATTERY;
            case "canbox": return Icon.Kind.CAR;
            case PAGE_OBD: return Icon.Kind.GAUGE;
            default: return Icon.Kind.DIAG;
        }
    }

    private void open(String route) {
        if (PAGE_OBD.equals(route)) showPage(PG_OBD);
        else if (PAGE_SYSTEM.equals(route)) showPage(PG_SYS);
        else host.show(route);
    }

    private void showPage(int p) {
        page = p;
        applyPage();
        if (p != PG_MENU) refreshNow();
    }

    private void applyPage() {
        menuPage.setVisibility(page == PG_MENU ? View.VISIBLE : View.GONE);
        obdPage.setVisibility(page == PG_OBD ? View.VISIBLE : View.GONE);
        sysPage.setVisibility(page == PG_SYS ? View.VISIBLE : View.GONE);
    }

    /** Página OBD: camadas, anel de requisições, trava do dono único, Raise em observação e exportação (ex-card direito do Diagnóstico). */
    private View buildObd() {
        LinearLayout info = ui.card();
        LinearLayout head = ui.row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(back(), new LinearLayout.LayoutParams(ui.dp(190), ui.dp(48)));
        head.addView(ui.button("Motor (OBD-II)", false, v -> host.show("obd")), ui.margins(new LinearLayout.LayoutParams(ui.dp(190), ui.dp(48)), 10, 0, 0, 0));
        info.addView(head, ui.matchW());
        info.addView(ui.title("OBD-II (camadas · anel de requisições)"), ui.margins(ui.matchW(), 0, 12, 0, 0));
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
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(info);
        return sv;
    }

    /** Página Sistema: veículo 2D, sinais, alertas, fontes, CarInfo bruto e Central (o restante do antigo Diagnóstico). */
    private View buildSystem() {
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);
        LinearLayout car = ui.card();
        car.addView(back(), new LinearLayout.LayoutParams(ui.dp(190), ui.dp(48)));
        car.addView(ui.title("Veículo"), ui.margins(ui.matchW(), 0, 8, 0, 0));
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

    /** Ao abrir, volta ao menu e remonta os cartões conforme a chave da Caixa CAN. */
    @Override public void onShow() {
        page = PG_MENU;
        rebuildMenu();
        applyPage();
    }

    /** Atualiza a página aberta já na troca (sem esperar o próximo snapshot do 1 Hz). */
    private void refreshNow() {
        VehicleSnapshot s = VehicleApi.get().last();
        if (s != null) onVehicle(s);
    }

    @Override
    public void onVehicle(VehicleSnapshot s) {
        if (page == PG_MENU) return;   // menu aberto: nada de dump, memória ou camadas a cada snapshot
        if (page == PG_OBD) {
            refreshObd();
            refreshOwner();
            refreshRaise();
            return;
        }
        refreshDump();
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
