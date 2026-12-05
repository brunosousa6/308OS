package br.os308.shell.screens;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Apps;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.projection.AaMicPermission;
import br.os308.shell.projection.AaViewport;
import br.os308.shell.projection.EmbeddedAaProjection;
import br.os308.shell.projection.OpenHeadunitProjection;
import br.os308.shell.projection.ProjectionBackend;
import br.os308.shell.projection.ProjectionHub;
import br.os308.shell.projection.SimulatedProjection;
import br.os308.shell.projection.UsbPhone;
import br.os308.shell.projection.UsbPresence;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.AaSurfaceView;

/**
 * 308 Connect — estado da projeção por backend (indisponível · Open Headunit · receptor externo HUR · simulado).
 * Open Headunit: comandado pela API de automação pública dele (ADR-015). HUR: o Shell só o abre por intent pública e não lê
 * o estado dele. Em ambos o vídeo fica no app externo (o Shell não o mostra em janela). Motor embutido (EXPERIMENTAL, ADR-016):
 * o vídeo do :aa é decodificado numa SurfaceView desta tela.
 */
public final class AutoScreen extends Screen {
    private static final String CLOSING_NOTE = "O 308 Shell não implementa o protocolo Android Auto nem mostra o vídeo do receptor em janela; o receptor externo abre em tela cheia.";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<TextView> selectors = new ArrayList<>();
    private TextView simChip, stateTxt, detailTxt, connectBtn, disconnectBtn, dropBtn, usbTxt, raiseBtn, ohuNote, closingNote;
    private LinearLayout ohuRow;
    private AaSurfaceView aaView;      // motor embutido (ADR-016): só visível com sessão rodando ou handshake aguardando a Surface
    private TextView aaHome;           // botão flutuante "308 OS": sai da projeção sem derrubar a sessão
    private FrameLayout aaStack;
    private boolean aaFullscreen, aaWaitingLayout;
    private final android.view.ViewTreeObserver.OnGlobalLayoutListener aaLayoutDone = new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
        @Override public void onGlobalLayout() {
            aaStack.getViewTreeObserver().removeOnGlobalLayoutListener(this);
            if (!aaWaitingLayout) return;
            aaWaitingLayout = false;
            applyAaViewport();   // só agora a view fica visível: a Surface nasce já com a geometria final (margens corretas no discovery)
            refresh();
        }
    };
    private final UsbPresence.Listener usbListener = m -> { if (usbTxt != null) usbTxt.setText(UsbPhone.status(m)); };
    private ProjectionHub hub;
    private boolean shown;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!shown) return;
            hub.active().tick(System.currentTimeMillis());
            refresh();
            handler.postDelayed(this, 1000);
        }
    };

    public AutoScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Android Auto"; }

    @Override
    protected View build() {
        hub = ProjectionHub.get(host, host.prefs());
        LinearLayout root = ui.row();
        FrameLayout stack = new FrameLayout(host);
        aaStack = stack;
        stack.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (aaFullscreen && !aaWaitingLayout && (r - l != or - ol || b - t != ob - ot)) applyAaViewport(); });
        stack.addView(root, Ui.fill());
        aaView = new AaSurfaceView(host);
        aaView.setOnSurface(host::onAaSurface);
        aaView.setVisibility(View.GONE);
        stack.addView(aaView, Ui.fill());
        aaHome = ui.button("308 OS", false, v -> host.show("home"));   // onHide da tela devolve as barras; a sessão segue no :aa
        aaHome.setTextSize(14);
        aaHome.setAlpha(0.55f);
        aaHome.setVisibility(View.GONE);
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(36), Gravity.TOP | Gravity.END);
        cl.setMargins(0, ui.dp(6), ui.dp(6), 0);
        stack.addView(aaHome, cl);
        LinearLayout main = ui.card();
        LinearLayout head = ui.row();
        head.addView(ui.title("Android Auto"), Ui.weight(1));
        simChip = ui.chip("SIMULADO", 0xFFFFFFFF, 0xFF8E2DA8);
        simChip.setVisibility(View.GONE);
        head.addView(simChip);
        main.addView(head, ui.matchW());

        main.addView(ui.label("Projeção"), ui.margins(ui.matchW(), 0, 12, 0, 4));
        // 5 seletores não cabem numa linha de ~570 px a 16 px: duas linhas (3 + 2)
        LinearLayout sel = ui.row();
        LinearLayout selWrap = ui.row();
        int n = 0;
        for (ProjectionBackend b : hub.backends()) {
            TextView t = ui.button(b.label(), false, v -> {
                hub.select(b.id());
                ProjectionHub.remember(host.prefs(), b.id());
                refresh();
            });
            t.setTag(b.id());
            t.setTextSize(16);
            selectors.add(t);
            (n++ < 3 ? sel : selWrap).addView(t, ui.margins(Ui.weight(1), 0, 0, 8, 0));
        }
        main.addView(sel, ui.matchW());
        main.addView(selWrap, ui.margins(ui.matchW(), 0, 8, 0, 0));

        stateTxt = ui.text("", 24, ui.p.text, true);
        main.addView(stateTxt, ui.margins(ui.matchW(), 0, 16, 0, 0));
        detailTxt = ui.body("");
        main.addView(detailTxt, ui.margins(ui.matchW(), 0, 6, 0, 12));

        LinearLayout actions = ui.row();
        connectBtn = ui.button("Conectar", true, v -> {
            // motor embutido: microfone do AA precisa de RECORD_AUDIO em runtime (API 23+); negado => sessão segue sem mic
            if (hub.active() instanceof EmbeddedAaProjection) {
                int sdk = Build.VERSION.SDK_INT;
                boolean granted = sdk < 23 || host.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
                if (AaMicPermission.get().shouldRequestManual(sdk, granted)) {
                    host.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, AaMicPermission.REQ_CODE);
                }
            }
            if (hub.active() instanceof EmbeddedAaProjection) br.os308.shell.projection.AaAutoConnect.get().onManualConnect();
            // clique explícito libera a retenção de atualização (a autoconexão, não)
            if (hub.active() instanceof EmbeddedAaProjection) ((EmbeddedAaProjection) hub.active()).connectByUser();
            else hub.active().connect();
            refresh();
        });
        disconnectBtn = ui.button("Desconectar", false, v -> {
            if (hub.active() instanceof EmbeddedAaProjection) br.os308.shell.projection.AaAutoConnect.get().onManualDisconnect();
            hub.active().disconnect();
            refresh();
        });
        dropBtn = ui.button("Simular queda", false, v -> {
            if (hub.active() instanceof SimulatedProjection) ((SimulatedProjection) hub.active()).simulateDrop();
            refresh();
        });
        actions.addView(connectBtn, Ui.weight(1));
        actions.addView(disconnectBtn, ui.margins(Ui.weight(1), 10, 0, 0, 0));
        actions.addView(dropBtn, ui.margins(Ui.weight(1), 10, 0, 0, 0));
        main.addView(actions, ui.matchW());

        // Só com o Open Headunit ativo: comandos da API de automação dele (ADR-015, Etapa A)
        ohuRow = ui.row();
        raiseBtn = ui.button("Ir à projeção", false, v -> {
            OpenHeadunitProjection o = ohu();
            if (o != null) o.raiseProjection();
            refresh();
        });
        ohuRow.addView(raiseBtn, Ui.weight(1.4f));
        String[][] night = {{"Dia", OpenHeadunitProjection.NIGHT_DAY}, {"Noite", OpenHeadunitProjection.NIGHT_NIGHT}, {"Auto", OpenHeadunitProjection.NIGHT_AUTO}};
        for (String[] nm : night) {
            ohuRow.addView(ui.button(nm[0], false, v -> {
                OpenHeadunitProjection o = ohu();
                if (o != null) o.setNightMode(nm[1]);
            }), ui.margins(Ui.weight(1), 10, 0, 0, 0));
        }
        main.addView(ohuRow, ui.margins(ui.matchW(), 0, 10, 0, 0));
        closingNote = ui.label(CLOSING_NOTE);
        main.addView(closingNote, ui.margins(ui.matchW(), 0, 14, 0, 0));
        root.addView(main, ui.margins(Ui.weight(1.3f), 0, 0, 12, 0));

        LinearLayout tips = ui.card();
        tips.addView(ui.title("Conexão"));
        tips.addView(ui.label("USB com fio: validado no carro em 2026-12-04 (motor embutido: vídeo, áudio, toque); sem fio é limitado e não verificado."),
                ui.margins(ui.matchW(), 0, 6, 0, 0));
        // Só com o Open Headunit ativo; fica na coluna da direita para o cartão principal caber em 1024x600 sem rolagem
        ohuNote = ui.label("Open Headunit: o Shell o comanda pela API de automação pública; vídeo e áudio ficam no app dele. "
                + "Dia/Noite/Auto gravam o modo na configuração do OHU. Sem comando na API dele: início automático "
                + "(só por configuração externa, desligada por padrão) e retorno ao 308 OS (use a Home; a sessão fica no serviço dele).");
        tips.addView(ohuNote, ui.margins(ui.matchW(), 0, 8, 0, 0));
        usbTxt = ui.body("");   // leitura passiva da lista USB (sem abrir o aparelho); não diz se o HUR está em execução
        tips.addView(usbTxt, ui.margins(ui.matchW(), 0, 8, 0, 0));
        tips.addView(ui.button("Bluetooth (telefone NWD)", false, v -> Apps.launch(host, Apps.NWD_PHONE)), ui.margins(ui.matchW(), 0, 10, 0, 0));
        tips.addView(ui.button("Ajustes de Wi-Fi", false, v -> Apps.start(host, new android.content.Intent(android.provider.Settings.ACTION_WIFI_SETTINGS))), ui.margins(ui.matchW(), 0, 10, 0, 0));
        tips.addView(ui.button("Ajustes de Bluetooth", false, v -> Apps.start(host, new android.content.Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS))), ui.margins(ui.matchW(), 0, 10, 0, 0));
        root.addView(tips, Ui.weight(1));
        return stack;
    }

    static String stateName(ProjectionBackend.State s) {
        switch (s) {
            case UNAVAILABLE: return "Indisponível";
            case IDLE: return "Pronto";
            case CONNECTING: return "Conectando / aberto";
            case CONNECTED: return "Conectado";
            case FAILED: return "Falhou";
            default: return "Desconectado";
        }
    }

    private void refresh() {
        ProjectionBackend b = hub.active();
        ProjectionBackend.State s = b.state();
        for (TextView t : selectors) {
            boolean on = b.id().equals(t.getTag());
            t.setBackground(ui.round(on ? ui.p.accent : ui.p.surface2, 14));
            t.setTextColor(on ? ui.p.accentText : ui.p.text);
        }
        simChip.setVisibility(b.simulated() ? View.VISIBLE : View.GONE);
        stateTxt.setText((b.simulated() ? "SIMULADO · " : "") + stateName(s));
        stateTxt.setTextColor(s == ProjectionBackend.State.CONNECTED ? ui.p.ok
                : s == ProjectionBackend.State.FAILED ? ui.p.bad
                : s == ProjectionBackend.State.UNAVAILABLE || s == ProjectionBackend.State.DISCONNECTED ? ui.p.warn : ui.p.text);
        detailTxt.setText(b.detail());
        boolean external = b.id().equals("external");
        boolean isOhu = b instanceof OpenHeadunitProjection;
        EmbeddedAaProjection emb = b instanceof EmbeddedAaProjection ? (EmbeddedAaProjection) b : null;
        connectBtn.setText(external ? "Abrir receptor (HUR)" : isOhu || emb != null ? "Conectar (USB)"
                : s == ProjectionBackend.State.DISCONNECTED || s == ProjectionBackend.State.FAILED ? "Reconectar" : "Conectar");
        // HUR e OHU podem repetir o pedido em CONNECTING (nenhum dos dois emite evento se não há telefone)
        boolean canConnect = s != ProjectionBackend.State.UNAVAILABLE && s != ProjectionBackend.State.CONNECTED && (external || isOhu || emb != null || s != ProjectionBackend.State.CONNECTING);
        ohuRow.setVisibility(isOhu ? View.VISIBLE : View.GONE);
        ohuNote.setVisibility(isOhu ? View.VISIBLE : View.GONE);
        closingNote.setVisibility(isOhu ? View.GONE : View.VISIBLE);
        boolean canRaise = isOhu && s == ProjectionBackend.State.CONNECTED;
        raiseBtn.setEnabled(canRaise);
        raiseBtn.setAlpha(canRaise ? 1 : 0.5f);
        connectBtn.setEnabled(canConnect);
        connectBtn.setAlpha(canConnect ? 1 : 0.5f);
        boolean canDisc = s == ProjectionBackend.State.CONNECTING || s == ProjectionBackend.State.CONNECTED;
        disconnectBtn.setEnabled(canDisc);
        disconnectBtn.setAlpha(canDisc ? 1 : 0.5f);
        dropBtn.setVisibility(b.simulated() ? View.VISIBLE : View.GONE);
        closingNote.setText(emb != null
                ? "Motor Android Auto embutido, só USB. Validado no carro em 2026-12-04 (vídeo, áudio, toque). Roda no processo :aa e o vídeo aparece nesta tela."
                : CLOSING_NOTE);
        // projeção embutida: só existe Surface quando o motor a quer; ré ativa (ou suspensão do motor) esconde sem derrubar a sessão
        boolean showAa = emb != null && shown && emb.wantsSurface() && !emb.isSuspended();
        aaView.bind(emb);
        if (showAa && !aaFullscreen) {
            // 1) barras fora, 2) espera o layout com a janela inteira, 3) só então mostra a Surface
            aaFullscreen = true;
            aaWaitingLayout = true;
            host.setAaFullscreen(true);
            aaStack.getViewTreeObserver().addOnGlobalLayoutListener(aaLayoutDone);
            aaStack.requestLayout();
        } else if (!showAa && aaFullscreen) {
            aaFullscreen = false;
            aaWaitingLayout = false;
            host.setAaFullscreen(false);
        }
        boolean visible = showAa && !aaWaitingLayout;
        aaView.setVisibility(visible ? View.VISIBLE : View.GONE);
        aaHome.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    /** Contêiner = a tela (1024x600 em tela cheia); a view tem o tamanho do vídeo e é deslocada por margens negativas (recorte 1:1). */
    private void applyAaViewport() {
        AaViewport vp = AaViewport.fit(AaViewport.VIDEO_W, AaViewport.VIDEO_H, aaStack.getWidth(), aaStack.getHeight());
        aaView.setViewport(vp);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(vp.width, vp.height, Gravity.TOP | Gravity.START);
        lp.setMargins(vp.left, vp.top, 0, 0);
        aaView.setLayoutParams(lp);
    }

    /** Ré: o MainActivity já repassa ao motor (onReverse); aqui só reavalia a visibilidade na hora (não espera o tick de 1 s). */
    @Override
    public void onVehicle(VehicleSnapshot s) {
        if (hub != null && hub.activeEmbedded() != null) refresh();
    }

    private OpenHeadunitProjection ohu() {
        return hub.active() instanceof OpenHeadunitProjection ? (OpenHeadunitProjection) hub.active() : null;
    }

    @Override
    public void onShow() {
        shown = true;
        UsbPresence.get(host).attach(usbListener);
        OpenHeadunitProjection o = ohu();
        if (o != null) o.probe();   // QUERY_STATE: confere se já há sessão (o SESSION_STATE só notifica mudanças)
        refresh();
        handler.postDelayed(tick, 1000);
    }

    @Override
    public void onHide() {
        shown = false;
        aaView.setVisibility(View.GONE);
        aaHome.setVisibility(View.GONE);
        if (aaFullscreen) { aaFullscreen = false; aaWaitingLayout = false; host.setAaFullscreen(false); }
        UsbPresence.get(host).detach(usbListener);
        handler.removeCallbacks(tick);
    }
}
