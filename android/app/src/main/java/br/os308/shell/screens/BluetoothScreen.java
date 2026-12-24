package br.os308.shell.screens;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.EnumMap;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import br.os308.shell.MainActivity;
import br.os308.shell.connections.ConnectionDashboardFeed;
import br.os308.shell.connections.ConnectionDashboardPresenter;
import br.os308.shell.connections.ConnectionRole;
import br.os308.shell.connections.ConnectionsViewModel;
import br.os308.shell.connections.ConnectionsViewModel.Button;
import br.os308.shell.connections.ConnectionsViewModel.Card;
import br.os308.shell.connections.ConnectionsViewModel.Id;
import br.os308.shell.connections.ConnectionsViewModel.Row;
import br.os308.shell.connections.ConnectionsViewModel.Tone;
import br.os308.shell.connections.SafeActionGate.Action;
import br.os308.shell.core.Apps;
import br.os308.shell.core.Profiles;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.core.UiTokens;
import br.os308.shell.media.BtAutoReconnect;
import br.os308.shell.media.BtDevicePrefs;
import br.os308.shell.media.BtPresence;
import br.os308.shell.media.CallStateHub;
import br.os308.shell.media.MediaHub;
import br.os308.shell.media.NwdMediaControl;
import br.os308.shell.media.NwdMediaDecode;
import br.os308.shell.media.NwdMediaOutcome;
import br.os308.shell.projection.AaMode;
import br.os308.shell.projection.AaModeController;
import br.os308.shell.projection.ProjectionBackend;
import br.os308.shell.projection.ProjectionHub;
import br.os308.shell.vehicle.BtBonded;
import br.os308.shell.vehicle.CallState;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleProvider;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.AskPanel;

/**
 * Conexões (R09-06, sucede o Bluetooth próprio do ADR-013): no alto, o telefone conectado (chamada/discador), a música e os
 * pareados; OBD, Android Auto e o diagnóstico técnico ficam recolhidos ({@code Ui.details}, criado no primeiro toque). Telefone (HFP), mídia (A2DP), OBD (SPP) e Android Auto têm estado INDEPENDENTE, derivado do
 * {@link ConnectionDashboardPresenter} via {@link ConnectionDashboardFeed}; textos e botões vêm do {@link ConnectionsViewModel}
 * (botão negado = desabilitado com o motivo legível). O rádio BT continua sendo o da central (pilha GOC); os comandos de
 * conectar/desconectar/discar/atender/desligar passam pelo NwdMediaGuard. Nunca desconecta instância SPP por índice, nunca reinicia
 * o daemon nem executa qualquer ação de recuperação: "Recuperar Bluetooth" fica visível e desabilitado (método não comprovado).
 *
 * <p>Observação: o presenter só vê o que acontece enquanto esta tela amostra (1 Hz via onVehicle + 3 s para a NWD); a heurística
 * SPP_STUCK é PROVÁVEL e não observa a tela fechada. O discador (única UI de telefone do app) cobre a tela sob demanda.
 */
public final class BluetoothScreen extends Screen implements NwdMediaControl.Listener {
    private static final long POLL_MS = 3000;

    private final Handler h = new Handler(Looper.getMainLooper());
    /** Uma só thread daemon para o processo: a tela é recriada a cada troca dia/noite e não pode deixar threads vivas. */
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(new java.util.concurrent.ThreadFactory() {
        @Override public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "conexoes-io");
            t.setDaemon(true);
            return t;
        }
    });
    private final ConnectionDashboardFeed feed = ConnectionDashboardFeed.shared();
    private final EnumMap<Id, TextView> btns = new EnumMap<>(Id.class);
    private final EnumMap<ConnectionRole, CardViews> cards = new EnumMap<>(ConnectionRole.class);
    private ConnectionsViewModel vm;

    private TextView now, nowSub, number, msg, callBtn, hangBtn;
    private Ui.ToggleRow autoRow;
    private TextView btChip, simChip, answerBtn, hangupBtn, recoverReason, alertLine, blackboxBtn;
    private LinearLayout list, diagBox;   // diagBox/recoverReason: nulos até abrir o bloco técnico
    private View connPane, dialPane;
    private final StringBuilder dial = new StringBuilder();
    private boolean shown;
    private boolean inCall;
    /** Aparelho conectado da última montagem da lista (só remonta quando muda: não engolir toques). */
    private String listFor = "?";
    private int bondedCount = -1;
    private Boolean btEnabled;
    private boolean permMissing;
    private boolean callKnown;
    private volatile boolean sampling;
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (!shown) return;
            readStatus();
            h.postDelayed(this, POLL_MS);
        }
    };

    public BluetoothScreen(MainActivity host, Ui ui) { super(host, ui); }

    @Override public String title() { return "Conexões"; }

    private BtDevicePrefs bt() { return new BtDevicePrefs(host.prefs()); }

    private NwdMediaControl ctl() { return MediaHub.get(host).control(); }

    /** Views persistentes de um cartão de conexão (nada é recriado a cada amostra). */
    private static final class CardViews {
        TextView state, detail;
    }

    // ===================== construção =====================

    @Override
    protected View build() {
        btns.clear();
        cards.clear();
        diagViews.clear();
        diagBox = null;
        recoverReason = null;

        LinearLayout root = ui.col();
        FrameLayout frame = new FrameLayout(ui.ctx());
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(buildPage());
        connPane = sv;
        frame.addView(sv, Ui.fill());
        dialPane = buildDial();
        dialPane.setVisibility(View.GONE);
        frame.addView(dialPane, new FrameLayout.LayoutParams(ui.dp(560), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER_HORIZONTAL));
        root.addView(frame, Ui.vweight(1f));
        // fora da rolagem: os resultados ("Digite um número.", respostas da NWD) aparecem também com o discador aberto
        msg = ui.text("", 15, ui.p.accent, true);
        msg.setMaxLines(2);
        msg.setEllipsize(android.text.TextUtils.TruncateAt.END);
        msg.setVisibility(View.GONE);
        root.addView(msg, ui.margins(ui.matchW(), 4, 4, 4, 0));
        return root;
    }

    private void say(CharSequence s) {
        if (msg == null) return;
        msg.setText(s);
        msg.setVisibility(s.length() == 0 ? View.GONE : View.VISIBLE);
    }

    private LinearLayout buildPage() {
        LinearLayout page = ui.col();

        // UX-05: espelho do alerta da Home (modelo compartilhado): motivo atual ou o último, com atalho para a caixa-preta
        LinearLayout alert = ui.row();
        alertLine = ui.label("");
        alertLine.setMaxLines(2);
        alertLine.setEllipsize(android.text.TextUtils.TruncateAt.END);
        alertLine.setVisibility(View.GONE);
        alert.addView(alertLine, ui.margins(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f), 4, 0, 8, 6));
        blackboxBtn = act("Ver na BlackBox", false, v -> host.show("blackbox"));
        blackboxBtn.setVisibility(View.GONE);
        alert.addView(blackboxBtn, ui.margins(new LinearLayout.LayoutParams(ui.dp(180), ui.dp(48)), 0, 0, 0, 6));
        page.addView(alert, ui.matchW());

        LinearLayout cols = ui.row();
        cols.setGravity(Gravity.NO_GRAVITY);
        LinearLayout left = ui.col();
        left.addView(buildPhone(), ui.matchW());
        left.addView(buildCard(ConnectionRole.MEDIA, "Música"), ui.margins(ui.matchW(), 0, 8, 0, 0));
        cols.addView(left, ui.margins(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.15f), 0, 0, 8, 0));
        cols.addView(buildPaired(), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        page.addView(cols, ui.matchW());

        page.addView(ui.details("OBD, Android Auto e diagnóstico técnico", this::buildTechnical), ui.matchW());
        return page;
    }

    private LinearLayout buildPhone() {
        LinearLayout c = ui.card();
        CardViews v = new CardViews();
        LinearLayout hd = ui.row();
        hd.addView(ui.section("Telefone"), Ui.weight(1f));
        simChip = ui.pill(ConnectionsViewModel.SIMULATED_BANNER, ui.p.warn);
        simChip.setVisibility(View.GONE);
        hd.addView(simChip, ui.margins(ui.wrap(), 0, 0, 6, 0));
        v.state = ui.pill("—", ui.p.textDim);
        hd.addView(v.state, ui.wrap());
        c.addView(hd, ui.matchW());
        now = ui.text("—", 22, ui.p.text, true);
        now.setSingleLine(true);
        now.setEllipsize(android.text.TextUtils.TruncateAt.END);
        c.addView(now, ui.margins(ui.matchW(), 0, 8, 0, 0));
        nowSub = ui.label("");
        nowSub.setMaxLines(2);
        c.addView(nowSub, ui.matchW());
        v.detail = detailView();
        c.addView(v.detail, ui.margins(ui.matchW(), 0, 2, 0, 0));
        LinearLayout row = ui.row();
        addBtn(row, Id.PHONE_DIAL, "Discador", true, v1 -> showDial(true), ui.dp(UiTokens.TOUCH_PRIMARY));
        addBtn(row, Id.PHONE_DISCONNECT, "Desconectar", false, v1 -> onDisconnect(), ui.dp(UiTokens.TOUCH_PRIMARY));
        answerBtn = act("Atender", true, v1 -> ctl().btAnswer());
        hangupBtn = act("Desligar", false, v1 -> ctl().btHangup());
        answerBtn.setVisibility(View.GONE);
        hangupBtn.setVisibility(View.GONE);
        row.addView(answerBtn, rowLp(ui.dp(UiTokens.TOUCH_PRIMARY)));
        row.addView(hangupBtn, rowLp(ui.dp(UiTokens.TOUCH_PRIMARY)));
        c.addView(row, ui.margins(ui.matchW(), 0, 8, 0, 0));
        btChip = ui.pill("Bluetooth: sem leitura", ui.p.textDim);
        c.addView(btChip, ui.margins(ui.wrap(), 0, 8, 0, 0));
        cards.put(ConnectionRole.PHONE, v);
        return c;
    }

    private LinearLayout buildPaired() {
        LinearLayout c = ui.card();
        c.addView(ui.section("Aparelhos pareados"), ui.matchW());
        list = ui.col();
        c.addView(list, ui.margins(ui.matchW(), 0, 8, 0, 0));
        c.addView(act("Parear: abrir Bluetooth da central", false, v -> {
            if (!Apps.launch(host, Apps.NWD_PHONE)) say("Não foi possível abrir o Bluetooth da central.");
        }), ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(UiTokens.TOUCH_PRIMARY)), 0, 4, 0, 4));
        autoRow = ui.toggleRow("Reconexão automática", "", bt().autoReconnect(), v -> {
            BtDevicePrefs p = bt();
            p.setAutoReconnect(!p.autoReconnect());
            if (p.autoReconnect()) BtAutoReconnect.get().restart();
            updateAuto();
        });
        c.addView(autoRow.view, ui.matchW());
        TextView hint = ui.label("Parear/despareamento real: Bluetooth da central (NWD). \"Esquecer\" só tira do 308 OS.");
        c.addView(hint, ui.margins(ui.matchW(), 0, 4, 0, 0));
        return c;
    }

    private TextView detailView() {
        TextView t = ui.label("");
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setVisibility(View.GONE);
        return t;
    }

    /** Cartão de uma conexão: nome e selo de estado, texto secundário e as ações. Música e Android Auto têm um botão só. */
    private View buildCard(ConnectionRole role, String title) {
        LinearLayout c = ui.card();
        CardViews v = new CardViews();
        LinearLayout head = ui.row();
        head.addView(ui.section(title), Ui.weight(1f));
        v.state = ui.pill("—", ui.p.textDim);
        v.state.setSingleLine(true);
        head.addView(v.state, ui.margins(ui.wrap(), 6, 0, 0, 0));
        v.detail = detailView();
        LinearLayout row = ui.row();
        int btnH = ui.dp(ConnectionsMetrics.BUTTON_DP);
        switch (role) {
            case MEDIA:
                addBtn(row, Id.MEDIA_OPEN, "Música BT", false, v1 -> {
                    ctl().btMusicPlay();   // fonte 0 + tirar mudo do A2DP + tocar (campo 2026-12-01)
                    host.show("music");
                }, ui.dp(UiTokens.TOUCH_PRIMARY));
                break;
            case OBD:
                addBtn(row, Id.OBD_CONNECT, "Conectar", true, v1 -> onObdConnect(), btnH);
                addBtn(row, Id.OBD_PAUSE, "Pausar", false, v1 -> onObdPause(), btnH);
                addBtn(row, Id.OBD_DIAG, "Diagnóstico", false, v1 -> host.show("obd"), btnH);
                break;
            default:
                addBtn(row, Id.AA_OPEN, "Abrir", false, v1 -> onAaOpen(), btnH);
        }
        if (role == ConnectionRole.OBD) {
            c.addView(head, ui.matchW());
            c.addView(v.detail, ui.margins(ui.matchW(), 0, 4, 0, 0));
            c.addView(row, ui.margins(ui.matchW(), 0, 8, 0, 0));
        } else {
            LinearLayout text = ui.col();
            text.addView(head, ui.matchW());
            text.addView(v.detail, ui.margins(ui.matchW(), 0, 4, 0, 0));
            LinearLayout strip = ui.row();
            strip.addView(text, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            strip.addView(row, ui.margins(new LinearLayout.LayoutParams(ui.dp(150), LinearLayout.LayoutParams.WRAP_CONTENT), 8, 0, 0, 0));
            c.addView(strip, ui.matchW());
        }
        cards.put(role, v);
        return c;
    }

    /** Bloco técnico (criado no primeiro toque): OBD/SPP, Android Auto, estado por camada e recuperação (desabilitada). */
    private View buildTechnical() {
        LinearLayout box = ui.col();
        box.addView(buildCard(ConnectionRole.OBD, "OBD2 (ELM327, SPP)"), ui.matchW());
        box.addView(buildCard(ConnectionRole.AA, "Android Auto (USB)"), ui.margins(ui.matchW(), 0, 8, 0, 0));
        LinearLayout diag = ui.card();
        LinearLayout hd = ui.row();   // C15: atalho Registrar falha no painel de diagnóstico
        hd.addView(ui.section("Diagnóstico"), Ui.weight(1f));
        hd.addView(br.os308.shell.screens.diag.BlackBoxScreen.failureChip(host, ui), ui.wrap());
        diag.addView(hd, ui.matchW());
        diagBox = ui.col();
        diag.addView(diagBox, ui.margins(ui.matchW(), 0, 8, 0, 4));
        TextView rec = act(ConnectionsViewModel.RECOVER_LABEL, false, v -> say("Recuperação indisponível: método não comprovado."));
        btns.put(Id.BT_RECOVER, rec);
        diag.addView(rec, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(48)));
        recoverReason = ui.label("");
        diag.addView(recoverReason, ui.margins(ui.matchW(), 0, 4, 0, 0));
        diag.addView(ui.label("Recuperação depende da condição segura e de método comprovado."), ui.margins(ui.matchW(), 0, 4, 0, 0));
        box.addView(diag, ui.margins(ui.matchW(), 0, 8, 0, 0));
        render();
        return box;
    }

    private View buildDial() {
        LinearLayout pane = ui.card();
        pane.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
        LinearLayout numRow = ui.row();
        numRow.addView(act("‹ Conexões", false, v -> showDial(false)), new LinearLayout.LayoutParams(ui.dp(140), ui.dp(UiTokens.TOUCH_PRIMARY)));
        number = ui.text("", 28, ui.p.text, true);
        number.setGravity(Gravity.CENTER);
        number.setSingleLine(true);
        numRow.addView(number, Ui.weight(1));
        numRow.addView(act("⌫", false, v -> { if (dial.length() > 0) dial.setLength(dial.length() - 1); showNumber(); }),
                new LinearLayout.LayoutParams(ui.dp(72), ui.dp(UiTokens.TOUCH_PRIMARY)));
        pane.addView(numRow, ui.matchW());
        String[][] keys = {{"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}, {"*", "0", "#"}};
        for (String[] row : keys) {
            LinearLayout r = ui.row();
            for (int i = 0; i < row.length; i++) {
                final String k = row[i];
                TextView b = act(k, false, v -> { if (dial.length() < 20) dial.append(k); showNumber(); });
                b.setTextSize(22);
                if ("0".equals(k)) b.setOnLongClickListener(v -> { if (dial.length() < 20) dial.append('+'); showNumber(); return true; });
                r.addView(b, ui.margins(new LinearLayout.LayoutParams(0, ui.dp(48), 1f), i == 0 ? 0 : 4, 0, i == 2 ? 0 : 4, 0));
            }
            pane.addView(r, ui.margins(ui.matchW(), 0, ConnectionsMetrics.CARD_GAP_DP, 0, 0));
        }
        LinearLayout actRow = ui.row();
        callBtn = act("Ligar", true, v -> callOrAnswer());
        actRow.addView(callBtn, ui.margins(new LinearLayout.LayoutParams(0, ui.dp(52), 1f), 0, 0, 4, 0));
        hangBtn = act("Desligar", false, v -> ctl().btHangup());
        actRow.addView(hangBtn, ui.margins(new LinearLayout.LayoutParams(0, ui.dp(52), 1f), 4, 0, 0, 0));
        pane.addView(actRow, ui.margins(ui.matchW(), 0, 8, 0, 0));
        return pane;
    }

    /** Botão compacto (alvo mínimo 48 dp): o {@code ui.button} padrão tem 64 dp. */
    private TextView act(CharSequence label, boolean primary, View.OnClickListener l) {
        TextView b = ui.button(label, primary, l);
        b.setMinHeight(ui.dp(48));
        b.setPadding(ui.dp(6), ui.dp(4), ui.dp(6), ui.dp(4));
        ui.scaleText(b, 15);
        b.setSingleLine(true);
        b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return b;
    }

    private LinearLayout.LayoutParams rowLp(int heightPx) {
        return ui.margins(new LinearLayout.LayoutParams(0, heightPx, 1f), 2, 0, 2, 0);
    }

    private void addBtn(LinearLayout row, Id id, String label, boolean primary, View.OnClickListener l, int heightPx) {
        TextView b = act(label, primary, l);
        btns.put(id, b);
        row.addView(b, rowLp(heightPx));
    }

    // ===================== ações =====================

    private void showNumber() { number.setText(dial.length() == 0 ? "" : dial.toString()); }

    private void showDial(boolean on) {
        dialPane.setVisibility(on ? View.VISIBLE : View.GONE);
        connPane.setVisibility(on ? View.GONE : View.VISIBLE);
    }

    private void callOrAnswer() {
        if (ctl().btInCall()) { ctl().btAnswer(); return; }
        if (dial.length() == 0) { say("Digite um número."); return; }
        ctl().btDial(dial.toString());
    }

    private long mono() { return SystemClock.elapsedRealtime(); }

    private Button buttonVm(Id id) {
        if (vm == null) return null;
        for (Card c : new Card[] {vm.phone, vm.media, vm.obd, vm.aa}) {
            Button b = c.button(id);
            if (b != null) return b;
        }
        return null;
    }

    /** Desconectar: a decisão vem do snapshot; com confirmação, refaz o snapshot com userConfirmed=true antes de executar. */
    private void onDisconnect() {
        final Button b = buttonVm(Id.PHONE_DISCONNECT);
        if (b == null || !b.enabled) return;
        if (b.confirmText == null) { doDisconnect(); return; }
        askPanel().ask("Desconectar o telefone", b.confirmText, "Desconectar", "Cancelar", null, false, () -> {
            boolean ok = feed.presenter().snapshot(mono(), null, null, true).decision(Action.PHONE_DISCONNECT).allowed;
            if (ok) doDisconnect(); else say("Desconexão negada.");
        });
    }

    private void doDisconnect() {
        BtAutoReconnect.get().onUserDisconnect();
        ctl().btDisconnect();
        updateAuto();
    }

    private Obd2VehicleProvider obdProvider() {
        VehicleApi api = VehicleApi.peek();
        if (api == null) return null;
        for (VehicleProvider p : api.providers()) if (p instanceof Obd2VehicleProvider) return (Obd2VehicleProvider) p;
        return null;
    }

    /** null = há adaptador OBD Bluetooth (SPP) real para amostrar; senão o motivo legível. */
    private String obdUnavailable(Obd2VehicleProvider p) {
        if (p == null) return "OBD ainda não iniciado";
        if (p.isReplay()) return "OBD simulado (replay): não é conexão real";
        if (!Obd2VehicleProvider.TRANSPORT_BT.equals(host.prefs().getString(Obd2VehicleProvider.KEY_TRANSPORT, Obd2VehicleProvider.TRANSPORT_TCP)))
            return "OBD por Wi-Fi/TCP: sem enlace SPP";
        if (p.status() != VehicleProvider.Status.AVAILABLE) return "Adaptador OBD Bluetooth não configurado";
        return null;
    }

    /** Conectar/Retomar: respeita o gate (botão desabilitado = nada acontece); retoma o provedor e pede uma leitura já. */
    private void onObdConnect() {
        Button b = buttonVm(Id.OBD_CONNECT);
        if (b == null || !b.enabled) return;
        say("OBD: retomando a conexão…");
        feed.presenter().onObdManualRetry(mono());   // com o latch "preso (provável)" vencido (10 min), renova a janela: uma tentativa por toque
        IO.execute(() -> {
            VehicleApi api = VehicleApi.peek();
            if (api != null) { api.setObdReleased(false); api.refreshNow(); }
            h.post(this::sampleFast);
        });
    }

    /** Pausar: caminho existente de liberação do OBD (fecha o SPP de forma limpa, sem reconectar até Retomar). Bloqueia: fundo. */
    private void onObdPause() {
        Button b = buttonVm(Id.OBD_PAUSE);
        if (b == null || !b.enabled) return;
        say("OBD: liberando o SPP…");
        IO.execute(() -> {
            VehicleApi api = VehicleApi.peek();
            if (api != null) api.setObdReleased(true);
            h.post(this::sampleFast);
        });
    }

    private void onAaOpen() {
        ProjectionBackend a = ProjectionHub.get(host, host.prefs()).active();
        if (a != null && a.state() == ProjectionBackend.State.CONNECTED) host.setAaMode(AaMode.FULL);   // passa pelo AaModeGate (ré/suspensão)
        else host.show("auto");
    }

    // ===================== ciclo de vida =====================

    @Override public void onShow() {
        shown = true;
        ctl().addListener(this);
        showDial(false);
        listFor = "?";
        updateAuto();
        fillPaired(null);
        listFor = "?";                 // a 1ª leitura de estado remonta com o aparelho conectado
        sampleFast();
        h.removeCallbacks(poll);
        h.post(poll);
    }

    @Override public void onHide() {
        shown = false;
        h.removeCallbacks(poll);
        h.removeCallbacks(readStatusRun);
        ctl().removeListener(this);
        if (askPanel != null) askPanel.dismiss();   // C35: o painel nunca sobrevive à tela
    }

    @Override public void onVehicle(VehicleSnapshot s) {
        if (shown) sampleFast();
    }

    @Override public void onOutcome(NwdMediaOutcome o) {
        if (o != null) say(o.label + (o.detail == null || o.detail.isEmpty() ? "" : " — " + o.detail));
        if (shown) h.postDelayed(readStatusRun, 1200);   // conexão/chamada mudam alguns segundos depois; onHide cancela
    }

    private final Runnable readStatusRun = this::readStatus;

    // ===================== amostragem =====================

    /** Amostras baratas e locais (1 Hz): adaptador BT, OBD, AA. Sem E/S. */
    @SuppressLint("MissingPermission")
    private void sampleFast() {
        if (!shown) return;
        long t = mono();
        try {
            BluetoothAdapter ad = BluetoothAdapter.getDefaultAdapter();
            btEnabled = ad == null ? null : ad.isEnabled();
            permMissing = false;
        } catch (SecurityException e) {
            permMissing = true;
        }
        feed.onBluetooth(btEnabled, permMissing, t);
        Obd2VehicleProvider p = obdProvider();
        HomeAlertModel.Signal obdAlert = HomeAlertModel.Signal.UNKNOWN;   // UX-05: sem adaptador SPP real não há alerta de OBD
        String obdAlertWhy = "";
        if (p != null && obdUnavailable(p) == null) {   // só adaptador Bluetooth real: TCP/replay nunca viram "SPP" nem "preso"
            Obd2VehicleProvider.ObdInfo info = p.lastInfo();
            feed.onObd(p.linkState(), info == null ? null : info.cause, info != null && info.ecuResponding, false, t);
            obdAlert = HomeAlertModel.obdSignal(p.linkState(), p.isReleased());
            obdAlertWhy = HomeAlertModel.obdReason(info == null ? null : info.cause);
            String addr = host.prefs().getString(Obd2VehicleProvider.KEY_BT_ADDR, null);
            if (addr != null) feed.onObdAddress(addr);
        }
        // UX-05: mesma instância da Home — o chip daqui e o da Home mostram o mesmo estado e somem juntos ao recuperar
        HomeAlertModel.shared().sample(obdAlert, obdAlertWhy, HomeAlertModel.btSignal(btEnabled),
                HomeAlertModel.BT_OFF_REASON, t);
        ProjectionBackend a = ProjectionHub.get(host, host.prefs()).active();
        if (a != null) feed.onAa(a.state(), AaModeController.get().mode(), t);
        CallStateHub.Snapshot cs = CallStateHub.shared().snapshot();
        if (cs.known && cs.state != CallState.UNKNOWN) {
            // o hub guarda o ÚLTIMO estado para sempre: só repassa se a leitura é recente (TTL), carimbada com o instante em que foi observada
            long age = br.os308.shell.vehicle.MonoClock.SYSTEM.nowMs() - cs.observedAtMs;
            if (age >= 0 && age <= ConnectionDashboardPresenter.CALL_TTL_MS) { callKnown = true; feed.onCall(cs.state, true, t - age); }
        }
        render();
    }

    private void readStatus() {
        ctl().btStatus((mac, name, hfp, call, err) -> {
            if (now == null) return;
            if (err != null) {
                now.setText("Bluetooth da central indisponível");
                nowSub.setText(err);
                render();
                return;
            }
            BtPresence.set(mac, name);
            BtAutoReconnect.get().noteConnected(mac, name);
            updateAuto();
            inCall = ctl().btInCall();
            now.setText(mac == null ? "Nenhum aparelho conectado" : (name == null || name.isEmpty() ? "Aparelho" : name));
            Profiles.Profile owner = mac == null ? null : host.prefs().profiles().findByPhone(mac);
            nowSub.setText(mac == null ? "Toque em um aparelho pareado para conectar."
                    : (hfp ? "Telefone conectado" : "Conectado (sem telefone)") + (owner != null ? " · perfil " + owner.name : "")
                    + (inCall ? " · EM CHAMADA" : ""));
            callBtn.setText(inCall ? "Atender" : "Ligar");
            hangBtn.setText(inCall ? "Desligar / recusar" : "Desligar");
            phoneName = mac == null ? null : name;
            profileName = owner != null ? owner.name : null;
            String key = mac == null ? "" : mac;
            if (!key.equals(listFor)) fillPaired(mac);
            IO.execute(() -> {                       // lista de pareados fora da UI thread
                final int n = countOf(BtBonded.list());
                h.post(() -> {
                    if (!shown) return;
                    bondedCount = n;
                    feed.onBtStatus(mac, hfp, null, n, mono());
                    readSettings(mac);
                });
            });
        });
    }

    private String phoneName, profileName;

    private AskPanel askPanel;

    /** Painel de confirmação próprio (C35): criado na primeira pergunta; recriado junto com a tela (tema). */
    private AskPanel askPanel() {
        if (askPanel == null) askPanel = new AskPanel(host, ui);
        return askPanel;
    }

    /** A2DP e chamada vêm de Settings.System (leitura em fundo): chaves da NWD, só leitura. Falha/ausente = não alimenta. */
    private void readSettings(final String mac) {
        if (sampling) return;
        sampling = true;
        final android.content.ContentResolver cr = host.getContentResolver();
        IO.execute(() -> {
            NwdMediaDecode.A2dp a2dp = NwdMediaDecode.A2dp.UNKNOWN;
            CallState call = CallState.UNKNOWN;
            try {
                a2dp = NwdMediaDecode.a2dp(android.provider.Settings.System.getString(cr, NwdMediaDecode.KEY_BT_A2DP_STATE));
                String raw = android.provider.Settings.System.getString(cr, NwdMediaDecode.KEY_BT_STATE);
                if (raw != null) call = CallState.fromRaw(Integer.valueOf(raw.trim()));
            } catch (RuntimeException e) {
                // leitura falhou: continua UNKNOWN (não alimenta)
            }
            final NwdMediaDecode.A2dp fa = a2dp;
            final CallState fc = call;
            h.post(() -> {
                sampling = false;
                if (!shown) return;
                long t = mono();
                feed.onA2dp(fa, mac, t);
                callKnown = fc != CallState.UNKNOWN;
                if (callKnown) feed.onCall(fc, true, t);
                render();
            });
        });
    }

    // ===================== apresentação =====================

    private void render() {
        if (btChip == null) return;
        long t = mono();
        ConnectionDashboardPresenter.Snapshot s = feed.presenter().snapshot(t, null, null);
        ConnectionsViewModel.Extras x = new ConnectionsViewModel.Extras();
        Obd2VehicleProvider p = obdProvider();
        x.obdUnavailableReason = obdUnavailable(p);
        x.obdAvailable = x.obdUnavailableReason == null;
        x.obdPaused = x.obdAvailable && p.isReleased();
        x.callKnown = callKnown;
        x.phoneName = phoneName;
        x.profileName = profileName;
        ProjectionBackend a = ProjectionHub.get(host, host.prefs()).active();
        x.aaSimulated = a != null && a.simulated();
        vm = ConnectionsViewModel.of(s, x);

        Ui.setTextIfChanged(btChip, vm.bluetoothLine);
        simChip.setVisibility(vm.simulated || x.aaSimulated ? View.VISIBLE : View.GONE);
        for (ConnectionRole r : ConnectionRole.values()) bindCard(vm.card(r), cards.get(r));
        for (java.util.Map.Entry<Id, TextView> e : btns.entrySet()) {
            Button b = buttonVm(e.getKey());
            if (b == null && e.getKey() == Id.BT_RECOVER) b = vm.recover;
            if (b == null) continue;
            Ui.setTextIfChanged(e.getValue(), b.label);
            e.getValue().setEnabled(b.enabled);
            e.getValue().setAlpha(b.enabled ? 1f : 0.45f);
        }
        if (recoverReason != null) Ui.setTextIfChanged(recoverReason, vm.recover.reason == null ? "" : vm.recover.reason);
        answerBtn.setVisibility(inCall ? View.VISIBLE : View.GONE);
        hangupBtn.setVisibility(inCall ? View.VISIBLE : View.GONE);
        if (diagBox != null) bindDiagnostics(vm.diagnostics);
        bindAlert();
    }

    /**
     * UX-05: alerta vigente de OBD/Bluetooth (modelo compartilhado com a Home) com o último motivo; sem alerta atual
     * mostra o do último ciclo com a idade, e o atalho abre a caixa-preta onde os incidentes ficam registrados.
     */
    private void bindAlert() {
        if (alertLine == null) return;
        HomeAlertModel model = HomeAlertModel.shared();
        HomeAlertModel.Alert a = model.alert();
        String text;
        int color;
        if (a.visible()) {
            text = a.reason.isEmpty() ? a.chipText : a.reason;
            color = ui.p.warn;
        } else {
            String last = model.lastReason();
            if (last.isEmpty()) {   // nunca houve alerta nesta sessão: nada a exibir
                alertLine.setVisibility(View.GONE);
                blackboxBtn.setVisibility(View.GONE);
                return;
            }
            text = "Último alerta: " + last + " (" + HomeAlertModel.ageText(mono() - model.recoveredAtMono()) + ")";
            color = ui.p.textDim;
        }
        Ui.setTextIfChanged(alertLine, text);
        alertLine.setTextColor(color);
        alertLine.setVisibility(View.VISIBLE);
        blackboxBtn.setVisibility(View.VISIBLE);
    }

    private int toneColor(Tone t) {
        switch (t) {
            case OK: return ui.p.ok;
            case WARN: return ui.p.warn;
            case BAD: return ui.p.bad;
            default: return ui.p.textDim;
        }
    }

    private void bindCard(Card c, CardViews v) {
        if (c == null || v == null) return;   // OBD e Android Auto só existem depois de abrir o bloco técnico
        Ui.setTextIfChanged(v.state, c.simulated ? c.stateLabel + " · SIMULADO" : c.stateLabel);
        ui.setPill(v.state, toneColor(c.tone));
        Ui.setTextIfChanged(v.detail, c.secondary);
        v.detail.setVisibility(c.secondary.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private final java.util.ArrayList<TextView[]> diagViews = new java.util.ArrayList<>();

    private void bindDiagnostics(List<Row> rows) {
        while (diagViews.size() < rows.size()) {
            LinearLayout r = ui.row();
            TextView l = ui.text("", 15, ui.p.textDim, false);
            TextView val = ui.text("", 15, ui.p.text, true);
            val.setGravity(Gravity.END);
            l.setSingleLine(true);
            l.setEllipsize(android.text.TextUtils.TruncateAt.END);
            val.setSingleLine(true);
            r.addView(l, Ui.weight(1f));
            r.addView(val, ui.wrap());
            diagBox.addView(r, ui.margins(ui.matchW(), 0, 0, 0, 6));
            diagViews.add(new TextView[] {l, val});
        }
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            TextView[] tv = diagViews.get(i);
            Ui.setTextIfChanged(tv[0], row.label);
            Ui.setTextIfChanged(tv[1], row.value);
            tv[1].setTextColor(row.tone == Tone.NEUTRAL ? ui.p.text : toneColor(row.tone));
        }
    }

    /** Pareados: -1 = lista indisponível (BT desligado/sem permissão/sem leitura); 0 só com o adaptador ligado e sem erro de permissão. */
    private int countOf(BtBonded.Result r) {
        if (r.error == null) return r.devices.size();
        return r.devices.isEmpty() && !permMissing && Boolean.TRUE.equals(btEnabled) ? 0 : -1;
    }

    private void updateAuto() {
        if (autoRow == null) return;
        boolean on = bt().autoReconnect();
        autoRow.set(on);
        autoRow.note(on ? BtAutoReconnect.get().status() : "Reconexão automática desligada.");
    }

    private void fillPaired(String connected) {
        listFor = connected == null ? "" : connected;
        list.removeAllViews();
        BtBonded.Result r = BtBonded.list();
        bondedCount = countOf(r);
        if (r.error != null) { list.addView(ui.label(r.error)); return; }
        BtDevicePrefs prefs = bt();
        int hidden = 0;
        for (BtBonded.Entry e : r.devices) {
            if (prefs.isForgotten(e.address) && !br.os308.shell.core.BtAddr.same(connected, e.address)) { hidden++; continue; }
            boolean on = br.os308.shell.core.BtAddr.same(connected, e.address);
            Profiles.Profile owner = host.prefs().profiles().findByPhone(e.address);
            LinearLayout row = ui.row();
            TextView b = act((on ? "● " : "") + e.name + (owner != null ? "  ·  " + owner.name : ""), on, v -> {
                if (on) say("Já conectado.");
                else {
                    BtAutoReconnect.get().onUserConnect();
                    feed.onPhoneConnectRequested(mono());
                    ctl().btConnect(e.address);
                }
            });
            b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            b.setPadding(ui.dp(10), 0, ui.dp(6), 0);
            row.addView(b, Ui.weight(1));
            row.addView(act("Esquecer", false, v -> {
                bt().forget(e.address);
                say("\"" + e.name + "\" esquecido no 308 OS (o pareamento continua na central).");
                fillPaired(connected);
            }), ui.margins(new LinearLayout.LayoutParams(ui.dp(96), LinearLayout.LayoutParams.MATCH_PARENT), 4, 0, 0, 0));
            list.addView(row, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(UiTokens.TOUCH_PRIMARY)), 0, 0, 0, 4));
        }
        if (hidden > 0) {
            final int n = hidden;
            list.addView(act("Mostrar " + n + " esquecido" + (n > 1 ? "s" : ""), false, v -> { bt().restoreAll(); fillPaired(connected); }),
                    ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(48)), 0, 4, 0, 0));
        }
    }
}
