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
import br.os308.shell.projection.AaMode;
import br.os308.shell.projection.AaModeController;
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
import br.os308.shell.widget.AaModeGate;
import br.os308.shell.widget.AaTripColumn;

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
    private AaSurfaceView aaView;      // motor embutido (ADR-016): só visível com a sessão pedindo Surface e modo dividido/tela cheia
    private TextView aaHome;           // botão flutuante "Minimizar": volta à Home sem derrubar a sessão
    private LinearLayout aaFab;        // Dividir + Minimizar (só em tela cheia)
    private FrameLayout aaStack;
    private LinearLayout aaLayer;      // projeção (+ computador de bordo no dividido); opaca, cobre os cartões
    private FrameLayout aaBox;         // contêiner da SurfaceView: a geometria/recorte (AaViewport) é calculada sobre ele
    private AaTripColumn tripCol;
    private LinearLayout liveRow, modeRow;
    private final List<TextView> modeChips = new ArrayList<>();
    private final List<TextView> nowChips = new ArrayList<>();   // mudar o modo AGORA (sessão viva)
    private TextView modeNow;
    private AaMode aaShown;            // modo hoje desenhado (null = sem projeção visível)
    private boolean aaWaitingLayout;
    private long lastTripMs;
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
        stack.addView(root, Ui.fill());
        aaView = new AaSurfaceView(host);
        aaView.setOnSurface(host::onAaSurface);
        aaView.setVisibility(View.GONE);
        aaBox = new FrameLayout(host);
        aaBox.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (aaShown != null && !aaWaitingLayout && (r - l != or - ol || b - t != ob - ot)) applyAaViewport(); });
        aaBox.addView(aaView, Ui.fill());
        tripCol = new AaTripColumn(ui, new AaTripColumn.Actions() {
            @Override public void swap() {
                AaModeController c = AaModeController.get();
                c.setInverted(!c.inverted());
                host.prefs().setAaSplitInverted(c.inverted());
                onAaModeChanged();
            }
            @Override public void expand() { host.setAaMode(AaMode.FULL); }
            @Override public void minimize() { host.setAaMode(AaMode.MINIMIZED); }
        }, host.prefs());
        aaLayer = new LinearLayout(host);
        aaLayer.setOrientation(LinearLayout.HORIZONTAL);
        aaLayer.setBackgroundColor(ui.p.bg);   // opaco: o excesso (recorte 1:1) da SurfaceView e os cartões de baixo nunca aparecem
        aaLayer.setVisibility(View.GONE);
        stack.addView(aaLayer, Ui.fill());
        aaHome = ui.button("Minimizar", false, v -> host.setAaMode(AaMode.MINIMIZED));   // a sessão segue no :aa (áudio/mídia/navegação)
        aaHome.setTextSize(14);
        TextView aaSplit = ui.button("Dividir", false, v -> host.setAaMode(AaMode.SPLIT));
        aaSplit.setTextSize(14);
        for (TextView b : new TextView[] {aaHome, aaSplit}) { b.setMinHeight(ui.dp(64)); b.setPadding(ui.dp(14), ui.dp(4), ui.dp(14), ui.dp(4)); }
        aaFab = ui.row();
        aaFab.setAlpha(1f);
        aaFab.addView(aaSplit, new LinearLayout.LayoutParams(ui.dp(96), ui.dp(64)));
        aaFab.addView(aaHome, ui.margins(new LinearLayout.LayoutParams(ui.dp(120), ui.dp(64)), 8, 0, 0, 0));
        aaFab.setVisibility(View.GONE);
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(64), Gravity.TOP | Gravity.END);
        cl.setMargins(0, ui.dp(6), ui.dp(6), 0);
        stack.addView(aaFab, cl);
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
            if (hub.active() instanceof EmbeddedAaProjection) host.aaManualStart();   // aplica Ao conectar antes do handshake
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

        // 0.6.0: modo do Android Auto (vale ao iniciar cada sessão; padrão Minimizado) + Dividir/Abrir com a sessão viva e minimizada
        main.addView(ui.label("Ao conectar (vale na próxima sessão)"), ui.margins(ui.matchW(), 0, 10, 0, 4));
        modeRow = ui.row();
        String[][] modes = {{"Minimizado", AaMode.MINIMIZED.id}, {"Dividido", AaMode.SPLIT.id}, {"Tela cheia", AaMode.FULL.id}};
        for (String[] m : modes) {
            TextView t = ui.button(m[0], false, v -> { host.prefs().setAaMode(m[1]); host.prefs().applyAaMode(); refresh(); });
            t.setTag(m[1]);
            t.setTextSize(16);
            t.setMinHeight(ui.dp(48));
            modeChips.add(t);
            modeRow.addView(t, ui.margins(Ui.weight(1), modeChips.size() == 1 ? 0 : 8, 0, 0, 0));
        }
        main.addView(modeRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48)));
        // AA-01: "Agora (sessão atual)" (sessão viva): Minimizar / Dividir / Tela cheia, o modo atual destacado; o motivo de um bloqueio fica visível
        modeNow = ui.label("");
        modeNow.setVisibility(View.GONE);
        main.addView(modeNow, ui.margins(ui.matchW(), 0, 8, 0, 0));
        liveRow = ui.row();
        String[][] nowModes = {{"Minimizar", AaMode.MINIMIZED.id}, {"Dividir", AaMode.SPLIT.id}, {"Tela cheia", AaMode.FULL.id}};
        for (String[] nm : nowModes) {
            TextView b = ui.button(nm[0], false, v -> host.setAaMode(AaMode.fromId(nm[1])));
            b.setTag(nm[1]);
            b.setTextSize(16);
            b.setMinHeight(ui.dp(48));
            nowChips.add(b);
            liveRow.addView(b, ui.margins(Ui.weight(1), nowChips.size() == 1 ? 0 : 8, 0, 0, 0));
        }
        liveRow.setVisibility(View.GONE);
        main.addView(liveRow, ui.margins(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48)), 0, 4, 0, 0));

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
        // projeção embutida: só existe Surface quando o motor a quer, o modo permite (dividido/tela cheia) e não há ré/chamada
        // (a ré esconde sem derrubar a sessão; a câmera tem prioridade sobre qualquer modo)
        AaModeController ctl = AaModeController.get();
        for (TextView t : modeChips) {
            boolean on = ctl.pref().id.equals(t.getTag());
            t.setBackground(ui.round(on ? ui.p.accent : ui.p.surface2, 14));
            t.setTextColor(on ? ui.p.accentText : ui.p.text);
        }
        boolean live = emb != null && emb.sessionLive();
        liveRow.setVisibility(live ? View.VISIBLE : View.GONE);
        String block = host.aaBlockNote();
        modeNow.setVisibility(live || block != null ? View.VISIBLE : View.GONE);
        modeNow.setText(AaModeGate.modeLine(ctl.mode(), ctl.pref()) + (block == null ? "" : "\n" + block));
        modeNow.setTextColor(block == null ? ui.p.textDim : ui.p.warn);
        for (TextView t : nowChips) {
            boolean on = ctl.mode().id.equals(t.getTag());   // modo REAL (um pedido bloqueado não o altera)
            t.setBackground(ui.round(on ? ui.p.accent : ui.p.surface2, 14));
            t.setTextColor(on ? ui.p.accentText : ui.p.text);
        }
        boolean showAa = emb != null && shown && ctl.surfaceAllowed(emb.wantsSurface(), emb.isSuspended());
        AaMode want = showAa ? ctl.mode() : null;
        aaView.bind(emb);
        if (want != aaShown) {
            AaMode prev = aaShown;
            aaShown = want;
            if (prev == AaMode.FULL && want != AaMode.FULL) host.setAaFullscreen(false);
            if (prev == AaMode.SPLIT && want != AaMode.SPLIT) host.setAaSplitTop(false);
            if (want == AaMode.SPLIT) host.setAaSplitTop(true);   // 2026-12-11: no dividido a faixa do topo vai para o AA (pedido do usuário)
            if (want == null) {
                aaWaitingLayout = false;
                aaLayer.setVisibility(View.GONE);
            } else {
                // 1) barras (tela cheia) e disposição, 2) espera o layout, 3) só então mostra a Surface na geometria final
                aaWaitingLayout = true;
                aaView.setVisibility(View.GONE);
                layoutAaLayer(want);
                aaLayer.setVisibility(View.VISIBLE);
                if (want == AaMode.FULL) host.setAaFullscreen(true);
                aaStack.getViewTreeObserver().addOnGlobalLayoutListener(aaLayoutDone);
                aaStack.requestLayout();
            }
        }
        boolean visible = want != null && !aaWaitingLayout;
        aaView.setVisibility(visible ? View.VISIBLE : View.GONE);
        aaFab.setVisibility(visible && want == AaMode.FULL ? View.VISIBLE : View.GONE);
        if (visible && want == AaMode.SPLIT) updateTrip(System.currentTimeMillis(), true);
    }

    /** Disposição da camada: tela cheia = só a projeção; dividido = projeção 75% + coluna Minha viagem/Computador original/Motor (lados invertíveis). */
    private void layoutAaLayer(AaMode m) {
        aaLayer.removeAllViews();
        View tc = tripCol.view();
        if (m == AaMode.FULL) {
            aaLayer.addView(aaBox, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            return;
        }
        boolean inv = AaModeController.get().inverted();
        int[] w = AaModeController.splitWidths(100);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, w[0]);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, w[1]);
        tc.setPadding(inv ? 0 : ui.dp(10), ui.dp(4), inv ? ui.dp(10) : 0, 0);
        if (inv) { aaLayer.addView(tc, tp); aaLayer.addView(aaBox, bp); } else { aaLayer.addView(aaBox, bp); aaLayer.addView(tc, tp); }
    }

    private void updateTrip(long now, boolean force) {
        if (!force && now - lastTripMs < 500) return;
        lastTripMs = now;
        tripCol.update(now);
    }

    /** O modo (ou a ordem dos lados) mudou com a tela Auto à frente: refaz a camada (a Surface é recriada na geometria nova). */
    public void onAaModeChanged() {
        if (aaView == null) return;
        if (aaShown != null) {
            AaMode prev = aaShown;
            aaShown = null;
            aaWaitingLayout = false;
            aaView.setVisibility(View.GONE);
            aaLayer.setVisibility(View.GONE);
            if (prev == AaMode.FULL) host.setAaFullscreen(false);
        }
        refresh();
    }

    /** Contêiner = área da projeção (tela cheia: a tela; dividido: 75%). Recorte 1:1 (padrão) ou letterbox escalado (chave aa_split_fit). */
    private void applyAaViewport() {
        int bw = aaBox.getWidth(), bh = aaBox.getHeight();
        AaViewport vp = aaShown == AaMode.SPLIT && AaModeController.get().scaleFit()
                ? AaViewport.fitScaled(AaViewport.VIDEO_W, AaViewport.VIDEO_H, AaViewport.REF_W, AaViewport.REF_H, bw, bh)
                : AaViewport.fit(AaViewport.VIDEO_W, AaViewport.VIDEO_H, bw, bh);
        aaView.setViewport(vp);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(vp.width, vp.height, Gravity.TOP | Gravity.START);
        lp.setMargins(vp.left, vp.top, 0, 0);
        aaView.setLayoutParams(lp);
    }

    /** Ré: o MainActivity já repassa ao motor (onReverse); aqui só reavalia a visibilidade na hora (não espera o tick de 1 s). */
    @Override
    public void onVehicle(VehicleSnapshot s) {
        if (hub != null && hub.activeEmbedded() != null) refresh();
        if (aaShown == AaMode.SPLIT && !aaWaitingLayout) updateTrip(System.currentTimeMillis(), false);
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
        aaFab.setVisibility(View.GONE);
        aaLayer.setVisibility(View.GONE);
        aaWaitingLayout = false;
        if (aaShown == AaMode.FULL) host.setAaFullscreen(false);
        if (aaShown == AaMode.SPLIT) host.setAaSplitTop(false);
        aaShown = null;
        UsbPresence.get(host).detach(usbListener);
        handler.removeCallbacks(tick);
    }
}
