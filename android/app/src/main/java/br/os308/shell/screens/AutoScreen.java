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
import android.widget.ScrollView;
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
import br.os308.shell.widget.Icon;
import br.os308.shell.widget.ScrollHint;

/**
 * 308 Connect — estado da projeção por backend (indisponível · Open Headunit · receptor externo HUR · simulado).
 * Open Headunit: comandado pela API de automação pública dele (ADR-015). HUR: o Shell só o abre por intent pública e não lê
 * o estado dele. Em ambos o vídeo fica no app externo (o Shell não o mostra em janela). Motor embutido (EXPERIMENTAL, ADR-016):
 * o vídeo do :aa é decodificado numa SurfaceView desta tela.
 */
public final class AutoScreen extends Screen {
    private static final String CLOSING_NOTE = "Este receptor é outro app e abre em tela cheia.";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<TextView> selectors = new ArrayList<>();
    private String selectorShown;       // backend destacado hoje: só repinta quando muda
    private TextView simChip, stateTxt, detailTxt, connectBtn, disconnectBtn, dropBtn, usbTxt, raiseBtn, ohuNote, closingNote, pickHint;
    private LinearLayout ohuRow;
    private AaSurfaceView aaView;      // motor embutido (ADR-016): só visível com a sessão pedindo Surface e modo dividido/tela cheia
    private TextView aaHome;           // botão flutuante "Minimizar": volta à Home sem derrubar a sessão
    private LinearLayout aaFab;        // Dividir + Minimizar (só em tela cheia)
    private FrameLayout aaStack;
    private LinearLayout aaLayer;      // projeção (+ computador de bordo no dividido); opaca, cobre os cartões
    private FrameLayout aaBox;         // contêiner da SurfaceView: a geometria/recorte (AaViewport) é calculada sobre ele
    private AaTripColumn tripCol;
    private Ui.Choice modeChoice, nowChoice;   // ao conectar · AGORA (sessão viva)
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
        aaHome = ui.videoButton(Icon.Kind.DOWN, "Minimizar", v -> host.setAaMode(AaMode.MINIMIZED));   // a sessão segue no :aa (áudio/mídia/navegação)
        TextView aaSplit = ui.videoButton(Icon.Kind.SPLIT, "Dividir", v -> host.setAaMode(AaMode.SPLIT));
        aaFab = ui.row();
        aaFab.setAlpha(1f);
        aaFab.addView(aaSplit, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(56)));
        aaFab.addView(aaHome, ui.margins(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(56)), 10, 0, 0, 0));
        aaFab.setVisibility(View.GONE);
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(64), Gravity.TOP | Gravity.END);
        cl.setMargins(0, ui.dp(8), ui.dp(12), 0);
        aaFab.setClipChildren(false);
        stack.addView(aaFab, cl);
        LinearLayout main = ui.card();
        LinearLayout head = ui.row();
        head.addView(ui.iconBadge(Icon.Kind.PROJECTION, ui.p.accent, 56));
        head.addView(ui.title("Android Auto"), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        head.getChildAt(1).setPadding(ui.dp(14), 0, 0, 0);
        simChip = ui.chip("SIMULADO", 0xFFFFFFFF, 0xFF8E2DA8);
        simChip.setVisibility(View.GONE);
        head.addView(simChip);
        main.addView(head, ui.matchW());

        stateTxt = ui.text("", 28, ui.p.text, true);
        main.addView(stateTxt, ui.margins(ui.matchW(), 0, 14, 0, 0));
        detailTxt = ui.body("");
        main.addView(detailTxt, ui.margins(ui.matchW(), 0, 6, 0, 0));
        usbTxt = ui.body("");   // leitura passiva da lista USB (sem abrir o aparelho); não diz se o HUR está em execução
        main.addView(usbTxt, ui.margins(ui.matchW(), 0, 6, 0, 0));
        pickHint = ui.label("A escolha do receptor fica em Avançado, no fim deste cartão.");
        pickHint.setVisibility(View.GONE);
        main.addView(pickHint, ui.margins(ui.matchW(), 0, 6, 0, 0));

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
        main.addView(actions, ui.margins(ui.matchW(), 0, 12, 0, 0));

        // AA-01: "Agora (sessão atual)" (sessão viva): Minimizar / Dividir / Tela cheia, o modo atual destacado; o motivo de um bloqueio fica visível
        modeNow = ui.label("");
        modeNow.setVisibility(View.GONE);
        main.addView(modeNow, ui.margins(ui.matchW(), 0, 8, 0, 0));
        AaMode[] ids = {AaMode.MINIMIZED, AaMode.SPLIT, AaMode.FULL};
        // o destaque vem só do refresh(), com o modo REAL: um pedido bloqueado não aparece como aceito
        nowChoice = ui.choice(new String[] {"Minimizar", "Dividir", "Tela cheia"}, -1, i -> host.setAaMode(AaMode.fromId(ids[i].id)));
        nowChoice.view.setVisibility(View.GONE);
        main.addView(nowChoice.view, ui.margins(ui.matchW(), 0, 4, 0, 0));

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
        // 0.6.0: modo do Android Auto (vale ao iniciar cada sessão; padrão Minimizado)
        main.addView(ui.label("Ao conectar, abrir"), ui.margins(ui.matchW(), 0, 12, 0, 4));
        modeChoice = ui.choice(new String[] {"Minimizado", "Dividido", "Tela cheia"}, -1, i -> {
            host.prefs().setAaMode(ids[i].id);
            host.prefs().applyAaMode();
            refresh();
        });
        main.addView(modeChoice.view, ui.matchW());

        // Avançado: criado já (o refresh() de 1 s mexe nele); details() só o anexa no primeiro toque
        final LinearLayout adv = ui.col();
        adv.addView(ui.label("Projeção"), ui.margins(ui.matchW(), 0, 0, 0, 4));
        // 5 seletores não cabem numa linha de ~570 px a 16 px: duas linhas (3 + 2)
        LinearLayout sel = ui.row();
        LinearLayout selWrap = ui.row();
        int n = 0;
        selectors.clear();
        selectorShown = null;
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
        adv.addView(sel, ui.matchW());
        adv.addView(selWrap, ui.margins(ui.matchW(), 0, 8, 0, 0));
        adv.addView(ui.label("Use o cabo USB. Sem fio é limitado e ainda está em teste."),
                ui.margins(ui.matchW(), 0, 12, 0, 0));
        closingNote = ui.label(CLOSING_NOTE);
        adv.addView(closingNote, ui.margins(ui.matchW(), 0, 8, 0, 0));
        ohuNote = ui.label("Open Headunit: imagem e som ficam no app dele. Para voltar ao 308 OS, use o botão Início da central.");
        adv.addView(ohuNote, ui.margins(ui.matchW(), 0, 8, 0, 0));
        main.addView(ui.details("Avançado", () -> adv), ui.margins(ui.matchW(), 0, 6, 0, 0));
        ScrollView mainScroll = new ScrollView(ui.ctx());
        mainScroll.setFillViewport(true);
        mainScroll.addView(main);
        root.addView(ScrollHint.wrap(ui, mainScroll), ui.margins(Ui.weight(1.3f), 0, 0, 12, 0));

        LinearLayout tips = ui.card();
        tips.addView(ui.section("Conexão"));
        tips.addView(linkRow(Icon.Kind.PHONE, "Telefone", v -> Apps.launch(host, Apps.NWD_PHONE)), ui.margins(ui.matchW(), 0, 8, 0, 0));
        tips.addView(linkRow(Icon.Kind.WIFI, "Wi-Fi", v -> Apps.start(host, new android.content.Intent(android.provider.Settings.ACTION_WIFI_SETTINGS))), ui.margins(ui.matchW(), 0, 8, 0, 0));
        tips.addView(linkRow(Icon.Kind.BT, "Bluetooth", v -> Apps.start(host, new android.content.Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS))), ui.margins(ui.matchW(), 0, 8, 0, 0));
        root.addView(tips, Ui.weight(1));
        return stack;
    }

    private TextView linkRow(Icon.Kind kind, String label, View.OnClickListener l) {
        TextView t = ui.menuRow(label, l);
        Icon ic = new Icon(kind, ui.p.accent);
        ic.setBounds(0, 0, ui.dp(28), ui.dp(28));
        t.setCompoundDrawables(ic, null, null, null);
        t.setCompoundDrawablePadding(ui.dp(16));
        t.setMinHeight(ui.dp(64));
        return t;
    }

    static String stateName(ProjectionBackend.State s) {
        switch (s) {
            case UNAVAILABLE: return "Indisponível";
            case IDLE: return "Pronto";
            case CONNECTING: return "Conectando";
            case CONNECTED: return "Conectado";
            case FAILED: return "Falhou";
            default: return "Desconectado";
        }
    }

    private static int modeIndex(AaMode m) { return m == AaMode.MINIMIZED ? 0 : m == AaMode.SPLIT ? 1 : m == AaMode.FULL ? 2 : -1; }

    private void refresh() {
        ProjectionBackend b = hub.active();
        ProjectionBackend.State s = b.state();
        if (!b.id().equals(selectorShown)) {
            selectorShown = b.id();
            for (TextView t : selectors) ui.setPrimary(t, selectorShown.equals(t.getTag()));
        }
        simChip.setVisibility(b.simulated() ? View.VISIBLE : View.GONE);
        stateTxt.setText((b.simulated() ? "SIMULADO · " : "") + stateName(s));
        boolean noPhone = b instanceof EmbeddedAaProjection && s != ProjectionBackend.State.CONNECTED && s != ProjectionBackend.State.FAILED
                && !UsbPhone.connected(UsbPresence.get(host).mode());
        if (noPhone) stateTxt.setText("Conecte o celular");
        stateTxt.setTextColor(s == ProjectionBackend.State.CONNECTED ? ui.p.ok
                : s == ProjectionBackend.State.FAILED ? ui.p.bad
                : ui.p.text);
        pickHint.setVisibility(s == ProjectionBackend.State.UNAVAILABLE ? View.VISIBLE : View.GONE);
        detailTxt.setText(noPhone ? (host.prefs().aaAutoConnect() ? "Use o cabo USB. O Android Auto abre sozinho." : "Use o cabo USB e toque em Conectar.") : b.detail());
        usbTxt.setVisibility(noPhone ? View.GONE : View.VISIBLE);   // a mesma notícia não aparece duas vezes
        boolean external = b.id().equals("external");
        boolean isOhu = b instanceof OpenHeadunitProjection;
        EmbeddedAaProjection emb = b instanceof EmbeddedAaProjection ? (EmbeddedAaProjection) b : null;
        connectBtn.setText(external ? "Abrir receptor" : isOhu || emb != null ? "Conectar"
                : s == ProjectionBackend.State.DISCONNECTED || s == ProjectionBackend.State.FAILED ? "Reconectar" : "Conectar");
        // HUR e OHU podem repetir o pedido em CONNECTING (nenhum dos dois emite evento se não há telefone)
        boolean canConnect = s != ProjectionBackend.State.UNAVAILABLE && s != ProjectionBackend.State.CONNECTED && (external || isOhu || emb != null || s != ProjectionBackend.State.CONNECTING);
        ohuRow.setVisibility(isOhu ? View.VISIBLE : View.GONE);
        ohuNote.setVisibility(isOhu ? View.VISIBLE : View.GONE);
        closingNote.setVisibility(isOhu ? View.GONE : View.VISIBLE);
        boolean canRaise = isOhu && s == ProjectionBackend.State.CONNECTED;
        raiseBtn.setEnabled(canRaise);
        if (connectBtn.isEnabled() != canConnect) {   // apagado e sem o azul: não parece ativo
            connectBtn.setEnabled(canConnect);
            ui.setPrimary(connectBtn, canConnect);
        }
        boolean canDisc = s == ProjectionBackend.State.CONNECTING || s == ProjectionBackend.State.CONNECTED;
        disconnectBtn.setEnabled(canDisc);
        disconnectBtn.setVisibility(canDisc && !noPhone ? View.VISIBLE : View.GONE);
        dropBtn.setVisibility(b.simulated() ? View.VISIBLE : View.GONE);
        closingNote.setText(emb != null
                ? "O Android Auto do 308 OS funciona pelo cabo USB e aparece nesta tela."
                : CLOSING_NOTE);
        // projeção embutida: só existe Surface quando o motor a quer, o modo permite (dividido/tela cheia) e não há ré/chamada
        // (a ré esconde sem derrubar a sessão; a câmera tem prioridade sobre qualquer modo)
        AaModeController ctl = AaModeController.get();
        modeChoice.set(modeIndex(ctl.pref()));
        boolean live = emb != null && emb.sessionLive();
        nowChoice.view.setVisibility(live ? View.VISIBLE : View.GONE);
        String block = host.aaBlockNote();
        modeNow.setVisibility(live || block != null ? View.VISIBLE : View.GONE);
        modeNow.setText(AaModeGate.modeLine(ctl.mode(), ctl.pref()) + (block == null ? "" : "\n" + block));
        modeNow.setTextColor(block == null ? ui.p.textDim : ui.p.warn);
        nowChoice.set(modeIndex(ctl.mode()));   // modo REAL (um pedido bloqueado não o altera)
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
