package br.os308.shell;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import br.os308.shell.core.BgDrawable;
import br.os308.shell.core.BrandPack;
import br.os308.shell.core.DriveMode;
import br.os308.shell.core.OverlayPolicy;
import br.os308.shell.core.Motion;
import br.os308.shell.core.Palette;
import br.os308.shell.core.Prefs;
import br.os308.shell.core.Screen;
import br.os308.shell.core.ThemeSpec;
import br.os308.shell.core.ThemeStore;
import br.os308.shell.core.Ui;
import br.os308.shell.keys.WheelControl;
import br.os308.shell.media.MediaHub;
import br.os308.shell.media.NotificationService;
import br.os308.shell.navigation.BcReturnPolicy;
import br.os308.shell.projection.AaAutoConnect;
import br.os308.shell.projection.UsbPresence;
import br.os308.shell.projection.BodyBridge;
import br.os308.shell.projection.EmbeddedAaProjection;
import br.os308.shell.projection.ProjectionHub;
import br.os308.shell.screens.AlertOverlay;
import br.os308.shell.screens.AppsScreen;
import br.os308.shell.screens.AutoScreen;
import br.os308.shell.screens.BoardScreen;
import br.os308.shell.screens.BordoScreen;
import br.os308.shell.screens.BootOverlay;
import br.os308.shell.screens.DiagScreen;
import br.os308.shell.screens.EqScreen;
import br.os308.shell.screens.HomeScreen;
import br.os308.shell.screens.MapScreen;
import br.os308.shell.screens.MusicScreen;
import br.os308.shell.screens.NavScreen;
import br.os308.shell.screens.NotificationsPanel;
import br.os308.shell.screens.ParkingScreen;
import br.os308.shell.screens.QuickSettingsPanel;
import br.os308.shell.screens.SettingsScreen;
import br.os308.shell.screens.SimPanelScreen;
import br.os308.shell.screens.SplitScreen;
import br.os308.shell.screens.ThemeEditorScreen;
import br.os308.shell.screens.TripScreen;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.Icon;

/**
 * 308 Shell — atividade única. Barra superior (marca · relógio · temperatura) + conteúdo + navegação inferior
 * (abas definidas pelo tema) + painéis. Telas são Views construídas em código (leve para Allwinner T3 / 2 GB).
 */
public final class MainActivity extends Activity implements br.os308.shell.core.NoticeHost, VehicleApi.Listener, NotificationService.Listener, BrandPack.Listener {
    private static boolean bootShown;

    private Prefs prefs;
    private final br.os308.shell.projection.AaImmersive immersive = new br.os308.shell.projection.AaImmersive(this);
    private Ui ui;
    private Palette pal;
    private ThemeSpec theme;
    private final Map<String, Screen> screens = new LinkedHashMap<>();
    private final Map<String, View> tabItems = new LinkedHashMap<>();
    private br.os308.shell.widget.SegmentBar segments;   // abas internas de Carro e Música
    private View pill;   // destaque deslizante da barra inferior
    private FrameLayout content, overlay;
    private AlertOverlay alerts;
    private br.os308.shell.widget.InlineNotice notices;   // C31: aviso curto na própria tela, perto do toque
    private BodyBridge bodyBridge;
    private BodyBridge.BodySink bodySink;
    private Screen current, panel;
    private View leaving;   // C31: tela antiga saindo no cruzamento; retirada e limpa só no fim da animação (retirar antes = layout durante a animação)
    private final Motion.Switcher switcher = new Motion.Switcher();   // C31: PREPARAR -> ANIMAR -> FINALIZAR
    private final Motion.FrameGauge gauge = new Motion.FrameGauge();   // C31: pior quadro recente (Choreographer, só durante a animação)
    private boolean gaugeOn;
    /** F18: quem fica montado no conteúdo (GONE) e quem é retirado. */
    private final br.os308.shell.core.ScreenDeck<View> deck = new br.os308.shell.core.ScreenDeck<>(new br.os308.shell.core.ScreenDeck.Port<View>() {
        @Override public int count() { return content.getChildCount(); }
        @Override public View childAt(int i) { return content.getChildAt(i); }
        @Override public void add(View v) {
            if (v.getParent() != null) ((ViewGroup) v.getParent()).removeView(v);
            content.addView(v, Ui.fill());
        }
        @Override public void remove(View v) { content.removeView(v); }
        @Override public void setVisible(View v, boolean visible) { v.setVisibility(visible ? View.VISIBLE : View.GONE); }
        @Override public void toFront(View v) { content.bringChildToFront(v); }
        @Override public void clean(View v) { Motion.reset(v); }
    });
    private final Choreographer.FrameCallback frameCb = new Choreographer.FrameCallback() {
        @Override public void doFrame(long frameTimeNanos) {
            gauge.onFrame(frameTimeNanos, SystemClock.uptimeMillis());
            if (gaugeOn) Choreographer.getInstance().postFrameCallback(this);
        }
    };
    private final Runnable animEnd = () -> {   // fim normal da animação de troca: estado final limpo e camada NONE
        if (switcher.phase() != Motion.Switcher.Phase.ANIMAR) return;
        stopGauge();
        if (switcher.layoutsInAnimation() > 0) Log.d("308os.motion", "layouts durante a animacao: " + switcher.layoutsInAnimation());
        if (current != null) Motion.reset(current.view());   // opaca, em zero, sem camada (a animação já terminou)
        switcher.animationEnded();
    };
    /** Pedidos do motor embutido (ADR-016), sempre na thread principal. Home só se a tela do Android Auto está à frente. */
    private final EmbeddedAaProjection.Events aaEvents = new EmbeddedAaProjection.Events() {
        @Override public void raiseProjection() {
            // não rouba a tela de quem usa outra: só da Home (ou já na Auto); nas demais a projeção aparece ao abrir Auto.
            // Minimizado (padrão, 0.6.0): nunca traz a tela; o usuário abre pelo cartão da Home (Dividir/Abrir).
            if (br.os308.shell.projection.AaModeController.get().mayRaise(currentKey) && !"auto".equals(currentKey)) show("auto");
        }
        @Override public void goHome() {
            // "Sair" no AA: fecha a projeção e a sessão segue minimizada (áudio/mídia/navegação continuam)
            br.os308.shell.projection.AaModeController.get().setMode(br.os308.shell.projection.AaMode.MINIMIZED);
            applyAaStrategy();
            if ("auto".equals(currentKey)) show("home");
        }
    };
    /** O estado do motor saiu de CONNECTING/CONNECTED: a próxima sessão volta ao modo escolhido (replug, queda, desconectar). */
    private final br.os308.shell.projection.ProjectionBackend.Listener aaSessionWatch = (st, d) -> {
        if (st == br.os308.shell.projection.ProjectionBackend.State.CONNECTED || st == br.os308.shell.projection.ProjectionBackend.State.CONNECTING) return;
        // o reset do modo é feito UMA vez, no EmbeddedAaProjection (sessão que chegou a CONNECTED e terminou); aqui só repinta a tela Auto
        runOnUiThread(() -> { if (current instanceof br.os308.shell.screens.AutoScreen) ((br.os308.shell.screens.AutoScreen) current).onAaModeChanged(); });
    };
    private EmbeddedAaProjection aaWatched;
    private View topBarView, bottomBarView;   // escondidas na tela cheia do mapa
    private String currentKey = "home";
    private TextView clock, outside, simBadge, notifCount, brand;
    private br.os308.shell.widget.PhoneStatusBar phoneBar;
    private ImageView logo;
    private boolean nightApplied;
    private final DriveMode drive = new DriveMode();   // modo condução (onda 4b); só UI, nunca toca a ré/câmera
    private TextView driveChip;
    private boolean reverseConfirmed;                  // ré confirmada ativa (carroceria): painéis do usuário recuam
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat clockFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
    private final Date now = new Date();
    private final Runnable clockTick = new Runnable() {
        @Override public void run() {
            now.setTime(System.currentTimeMillis());
            clock.setText(clockFmt.format(now));
            if (prefs.isNight() != nightApplied) recreate();   // modo automático dia/noite
            if (phoneBar != null) phoneBar.refresh();   // C17: a idade do dado do celular avança
            handler.postDelayed(this, 15_000);
        }
    };

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = new Prefs(this);
        // C15: coleta persistente. O hub cria o BlackBoxStorage em filesDir/blackbox, o IncidentManager (5 min antes / 60 s depois)
        // e roda o recoverOnBoot() no worker de fundo. Contado por dono; sobrevive a recreate()/relançamento.
        br.os308.shell.diagnostics.DiagnosticsHub.acquire(this,
                new java.io.File(getFilesDir(), "blackbox"), BuildConfig.VERSION_NAME);
        hubAcquired = true;
        WheelControl.initialize(this, prefs);
        installSmartVolume();
        br.os308.shell.vehicle.VehicleProfile.load(this);                // perfil do carro (assets); falha => fallback embutido
        br.os308.shell.vehicle.BoardFeed.migrateEngineCc(prefs);         // 1600 (botão "1.6" antigo) -> 1587, uma única vez
        br.os308.shell.kit.KitHub.restoreObd(prefs);   // K10: antes de o OBD ser montado, rota do leitor de outro processo não fica
        VehicleApi.get().attach(this);
        br.os308.shell.vehicle.BoardFeed.get().applyEngine(prefs);
        br.os308.shell.vehicle.BoardFeed.get().persistTo(prefs);
        br.os308.shell.vehicle.BoardFeed.get().attachMyTrips(getApplicationContext());   // Minha viagem grava desde o boot, sem abrir a tela
        if (prefs.drivingEnabled()) br.os308.shell.vehicle.DrivingFeed.get().attach(getApplicationContext());   // K03–K05: só leitura do OBD já existente
        if (br.os308.shell.kit.KitHub.enabled(prefs)) br.os308.shell.kit.KitHub.get(getApplicationContext()).refresh();   // K07: desligado = nenhum soquete
        br.os308.shell.vehicle.ObdOwnership.get().attachContext(getApplicationContext());   // O-08: detecção best-effort de processo legado
        br.os308.shell.media.NativeAudioBootCoordinator.get(getApplicationContext()).onLauncherReady();   // som ao ligar (opt-in; desligado não faz nada)
        br.os308.shell.core.RomFeatures romFeatures = br.os308.shell.core.RomInfo.get(this).features;   // flags da imagem (/system/etc); ausentes => padrões internos
        br.os308.shell.vehicle.SystemObserver.get().install(romFeatures);
        if (romFeatures.enabled(br.os308.shell.core.RomFeatures.Feature.RAISE_MODE)) br.os308.shell.vehicle.RaiseObservation.install();   // ponte em MODO OBSERVAÇÃO: só diagnóstico (nada de cockpit/Trip), antes da leitura NWD
        br.os308.shell.vehicle.NwdTripLog.apply(getApplicationContext(), br.os308.shell.vehicle.NwdTripLog.wanted(this, prefs));
        // C12: ponte com o celular só sobe com a chave "Celular (ponte)" ligada (desligada de fábrica: nada inicia, nenhum socket)
        if (prefs.phoneLinkEnabled()) br.os308.shell.link.PhoneLinkService.apply(this, true);
        // NWD CAN (somente leitura) só liga se o usuário já o escolheu em Ajustes; nenhuma outra fonte é restaurada aqui
        if (br.os308.shell.vehicle.NwdCanProvider.ID.equals(prefs.vehicleSource())) VehicleApi.get().select(br.os308.shell.vehicle.NwdCanProvider.ID);
        else if ("obd2".equals(prefs.vehicleSource())) VehicleApi.get().select("obd2");   // escolha real restaurada: OBD-II + CAN juntos (fusão)
        theme = ThemeStore.load(prefs);
        nightApplied = prefs.isNight();
        pal = Palette.of(theme, nightApplied);
        ui = new Ui(this, pal, theme);
        Motion.setLight(prefs.lightEffects());
        BrandPack.get().refresh(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(pal.bgTop);
        getWindow().setNavigationBarColor(pal.bgBottom);
        if (saved != null) currentKey = saved.getString("screen", "home");

        FrameLayout root = new FrameLayout(this);
        root.setBackground(new BgDrawable(pal));
        LinearLayout main = ui.col();
        topBarView = buildTopBar();
        main.addView(topBarView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(theme.isCockpitV2() ? 60 : 64)));   // V2: cabeçalho 56-62 dp
        segments = new br.os308.shell.widget.SegmentBar(this, ui);
        main.addView(segments, ui.margins(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(64)), 14, 0, 14, 4));
        content = new FrameLayout(this);
        content.setPadding(ui.dp(14), ui.dp(2), ui.dp(14), ui.dp(6));
        content.getViewTreeObserver().addOnGlobalLayoutListener(switcher::noteLayout);   // C31: conta layout durante a animação (meta 0)
        main.addView(content, Ui.vweight(1));
        bottomBarView = buildBottomBar();
        main.addView(bottomBarView, ui.margins(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(theme.isCockpitV2() ? 68 : 64)), 10, 0, 10, 6));   // V2: dock 66-72 dp
        root.addView(main, Ui.fill());
        overlay = new FrameLayout(this);
        overlay.setBackgroundColor(0x99000000);
        overlay.setVisibility(View.GONE);
        overlay.setOnClickListener(v -> closePanel());
        root.addView(overlay, Ui.fill());
        alerts = new AlertOverlay(this, ui, root);   // popup global entre telas (acima dos painéis)
        notices = new br.os308.shell.widget.InlineNotice(this, ui, root);   // C31: aviso na própria tela, não Toast do Android
        ProjectionHub.get(this, prefs);              // criado aqui (como antes) para a ponte de ré só consultar
        bodyBridge = BodyBridge.install(this);       // ré do AA + alertas: vivos com a Activity pausada (Android Auto)
        bodySink = new BodyBridge.BodySink() {
            @Override public void onBody(VehicleSnapshot b) {
                AlertOverlay a = alerts;
                if (a != null) a.onVehicle(b);
                final boolean rev = br.os308.shell.projection.AaSignals.reverseActive(b);
                br.os308.shell.diagnostics.DiagnosticsHub.setReversing(rev);   // blackbox: em ré só grava no ring (no-op sem hub)
                handler.post(() -> onReverseState(rev));   // painéis fecham com a ré (prioridade da câmera)
            }
        };
        bodyBridge.setBodySink(bodySink);
        setContentView(root);
        immersive.install();

        registerScreens();
        show(currentKey);
        if (!bootShown && saved == null) {
            bootShown = true;
            BootOverlay.show(this, root, ui);
        }
    }

    private void registerScreens() {
        screens.put("home", new HomeScreen(this, ui));
        screens.put("trip", new TripScreen(this, ui));
        screens.put("nav", new MapScreen(this, ui));            // Navegar: mapa offline (Mapsforge) + coluna Carro
        screens.put("splitmedia", new SplitScreen(this, ui));   // tela dividida anterior (mapa ilustrativo + mídia + carro)
        screens.put("navapps", new NavScreen(this, ui));
        screens.put("music", new MusicScreen(this, ui));
        screens.put("apps", new AppsScreen(this, ui));
        screens.put("auto", new AutoScreen(this, ui));
        screens.put("settings", new SettingsScreen(this, ui));
        screens.put("eq", new EqScreen(this, ui));
        screens.put("diag", new DiagScreen(this, ui));
        screens.put("theme", new ThemeEditorScreen(this, ui));
        screens.put("parking", new ParkingScreen(this, ui));
        screens.put("obd", new br.os308.shell.screens.ObdScreen(this, ui));              // Motor (OBD-II) completo
        screens.put("calib", new br.os308.shell.screens.CalibrationScreen(this, ui));    // C06: calibração do consumo (Carro > Mais)
        screens.put("bluetooth", new br.os308.shell.screens.BluetoothScreen(this, ui));  // Bluetooth/telefone próprio (ADR-013)
        screens.put("player", new br.os308.shell.screens.PlayerScreen(this, ui));       // player local/USB (onda 4a)
        screens.put("radio", new br.os308.shell.screens.RadioScreen(this, ui));         // rádio próprio (ADR-013)
        screens.put("profiles", new br.os308.shell.screens.ProfilesScreen(this, ui));   // perfis de usuário (ADR-013)
        screens.put("bordo", new BordoScreen(this, ui));   // computador de bordo: cartões 2x4, origem por leitura (BoardModel)
        screens.put("history", new br.os308.shell.screens.HistoryScreen(this, ui));      // C34: Viagens (Viagem atual | Lista | Resumo | Gráficos); atende também a rota antiga "tripcost"
        screens.put("tripab", new br.os308.shell.screens.TripAbScreen(this, ui));        // Trip A/B original, somente leitura
        screens.put("charts", new br.os308.shell.screens.ChartsScreen(this, ui));        // gráficos de sensores (últimos 15 min)
        screens.put("cmdstatus", new br.os308.shell.screens.CommandStatusScreen(this, ui));    // CMD02: catálogo de comandos e fatos do carro, SOMENTE simulado
        screens.put("maint", new br.os308.shell.screens.MaintenanceScreen(this, ui));
        screens.put("wheelctl", new br.os308.shell.screens.diag.WheelControlScreen(this, ui));    // T09: volante, só leitura
        screens.put("blackbox", new br.os308.shell.screens.diag.BlackBoxScreen(this, ui));        // T09: incidentes + exportar
        screens.put("tripxray", new br.os308.shell.screens.diag.TripXrayScreen(this, ui));        // T09: trechos/calibração, só leitura
        screens.put("elechealth", new br.os308.shell.screens.diag.ElectricHealthScreen(this, ui)); // T09: tensão, só leitura    // indicadores de manutenção
        screens.put("enginehealth", new br.os308.shell.screens.diag.EngineHealthScreen(this, ui));   // K05
        screens.put("perf", new br.os308.shell.screens.PerformanceScreen(this, ui));                 // K03/K04
        screens.put("brakes", new br.os308.shell.screens.diag.BrakesScreen(this, ui));               // K12
        screens.put("climate", new br.os308.shell.screens.diag.ClimateScreen(this, ui));             // K17
        screens.put("tyres", new br.os308.shell.screens.TyresScreen(this, ui));                      // K13
        screens.put("kit", new br.os308.shell.screens.KitScreen(this, ui));                          // K08
        screens.put("bordoraw", new BoardScreen(this, ui));   // dados brutos da caixa CAN (NWD), somente leitura
        screens.put("canbox", new br.os308.shell.screens.CanBoxScreen(this, ui));   // C39: um cartão por tipo de quadro da caixa CAN, ao vivo
        screens.put("phone", new br.os308.shell.screens.PhoneScreen(this, ui));     // C13: ponte com o celular (KDE Connect); acesso por Ajustes
        screens.put("rom", new br.os308.shell.screens.RomScreen(this, ui));              // ROM e serviços: imagem, flags, camadas do OBD, estado NWD (só leitura)
        if (BuildConfig.SIM_PANEL) screens.put("simpanel", new SimPanelScreen(this, ui));   // só flavor eval
    }

    private View buildTopBar() {
        FrameLayout bar = new FrameLayout(this);
        bar.setPadding(ui.dp(22), 0, ui.dp(10), 0);
        LinearLayout left = ui.row();
        logo = new ImageView(this);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        left.addView(logo, new LinearLayout.LayoutParams(ui.dp(30), ui.dp(30)));
        brand = ui.text(theme.text("brand"), 20, pal.text, true);
        left.addView(brand);
        simBadge = ui.chip(theme.text("sim_label").toUpperCase(Locale.getDefault()), 0xFFFFFFFF, 0xFF8E2DA8);
        simBadge.setVisibility(View.GONE);
        LinearLayout.LayoutParams lp = ui.wrap();
        lp.leftMargin = ui.dp(14);
        left.addView(simBadge, lp);
        bar.addView(left, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START));
        applyLogo();

        clock = ui.text("--:--", 28, pal.text, true);
        clock.setGravity(Gravity.CENTER);
        bar.addView(clock, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));

        LinearLayout right = ui.row();
        phoneBar = new br.os308.shell.widget.PhoneStatusBar(ui, prefs);   // C17: bateria do celular e "celular esquecido" (ponte desligada = invisível)
        right.addView(phoneBar.view());
        outside = ui.text("— °C", 20, pal.text, false);
        outside.setPadding(0, 0, ui.dp(10), 0);
        right.addView(outside);
        driveChip = ui.chip("CONDUÇÃO", pal.accentText, pal.accent);
        driveChip.setVisibility(View.GONE);
        right.addView(driveChip, ui.margins(ui.wrap(), 0, 0, 10, 0));
        final int ib = ui.dp(theme.isCockpitV2() ? 60 : 64);   // sonda vc42: ícone = altura da barra (V2 60 dp), nunca vaza 2 dp acima da tela
        right.addView(iconButton(Icon.Kind.BELL, v -> openPanel(new NotificationsPanel(this, ui))), new LinearLayout.LayoutParams(ib, ib));
        notifCount = ui.chip("0", 0xFFFFFFFF, pal.accent);
        notifCount.setVisibility(View.GONE);
        right.addView(notifCount);
        right.addView(iconButton(Icon.Kind.QUICK, v -> openPanel(new QuickSettingsPanel(this, ui))), new LinearLayout.LayoutParams(ib, ib));
        right.addView(iconButton(Icon.Kind.SETTINGS, v -> show("settings")), new LinearLayout.LayoutParams(ib, ib));   // fixa: o tema não a remove
        bar.addView(right, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END));
        return bar;
    }

    private void applyLogo() {
        android.graphics.Bitmap b = BrandPack.get().lion();   // topo: só o leão pequeno, opcional (padrão desligado)
        boolean on = theme.logoTopbar && b != null;
        logo.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) logo.setImageBitmap(b);
    }

    @Override public void onBrandLoaded() {
        if (logo != null) applyLogo();
        if (current != null) current.onBrandChanged();
    }

    private static String tabLabel(String id, boolean v2) {
        if (v2 && "nav".equals(id)) return "Android Auto";   // Cockpit V2: Início | Carro | Android Auto | Mídia | Apps (o mapa segue por atalhos)
        switch (id) {
            case "home": return "Início";
            case "trip": return "Carro";
            case "history": return "Viagens";
            case "nav": return "Mapa";
            case "music": return "Mídia";
            case "apps": return "Apps";
            case "auto": return "Android Auto";
            case "eq": return "Som";
            case "diag": return "Diagnóstico";
            default: return "Ajustes";
        }
    }

    private static Icon.Kind tabIcon(String id, boolean v2) {
        if (v2 && "nav".equals(id)) return Icon.Kind.PROJECTION;   // dock V2/V3: o destino "nav" é o Android Auto
        switch (id) {
            case "home": return Icon.Kind.HOME;
            case "trip": return Icon.Kind.CAR;
            case "history": return Icon.Kind.GAUGE;
            case "nav": return Icon.Kind.NAV;
            case "music": return Icon.Kind.MUSIC;
            case "apps": return Icon.Kind.APPS;
            case "auto": return Icon.Kind.AUTO;
            case "eq": return Icon.Kind.EQ;
            case "diag": return Icon.Kind.DIAG;
            default: return Icon.Kind.SETTINGS;
        }
    }

    private View buildBottomBar() {
        FrameLayout dock = new FrameLayout(this);
        LinearLayout bar = ui.row();
        GradientDrawable bg = ui.cardBg(pal.rail);
        bg.setCornerRadius(ui.dp(31));
        dock.setBackground(bg);
        dock.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        pill = new View(this);
        pill.setBackground(activePill());
        pill.setVisibility(View.INVISIBLE);
        dock.addView(pill, new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));
        dock.addView(bar, Ui.fill());
        bar.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (r - l != or - ol) v.post(this::placePill); });
        boolean v2 = theme.isCockpitV2();
        float textPx = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 18 * pal.fontScale, getResources().getDisplayMetrics());
        for (String key : theme.dockTabs()) {   // Clássico: abas do tema; Cockpit V2: cinco destinos fixos
            // uma View por aba (ícone + rótulo desenhados juntos); V2 atenua as inativas, o Clássico mantém tudo em p.text
            br.os308.shell.widget.DockTab b = new br.os308.shell.widget.DockTab(this, tabIcon(key, v2), tabLabel(key, v2), pal.text, v2 ? pal.textDim : pal.text,
                    textPx, ui.dp(28), ui.dp(10));
            b.setOnClickListener(v -> onDockTab(key, v));
            bar.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
            tabItems.put(key, b);
        }
        return dock;
    }

    private void placePill() {
        String cur = tabFor(currentKey);
        View b = tabItems.get(cur == null ? "" : cur);
        for (Map.Entry<String, View> e : tabItems.entrySet()) ((br.os308.shell.widget.DockTab) e.getValue()).setActive(e.getValue() == b);
        boolean on = b != null && b.getWidth() > 0;
        boolean was = pill.getVisibility() == View.VISIBLE;
        pill.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
        if (!on) return;
        if (pill.getLayoutParams().width != b.getWidth()) {
            pill.getLayoutParams().width = b.getWidth();
            pill.requestLayout();
        }
        if (was) Motion.slideTo(pill, b.getLeft());
        else { pill.animate().cancel(); pill.setTranslationX(b.getLeft()); }
    }

    private int tabIndex(String key) {
        String t = key == null ? null : tabFor(key);
        return t == null ? -1 : theme.dockTabs().indexOf(t);
    }

    /**
     * Pílula ativa com brilho. Clássico: degradê + borda no destaque. Cockpit V2: sem contorno; halo translúcido (anel externo) + núcleo em
     * degradê azul, um só drawable em duas camadas (intensidade = theme.glow, sem sombra/blur).
     */
    private android.graphics.drawable.Drawable activePill() {
        if (theme.isCockpitV2()) {
            GradientDrawable halo = new GradientDrawable();
            halo.setColor(Palette.withAlpha(pal.glow, (int) (0x14 + 0x40 * pal.glowK)));
            halo.setCornerRadius(ui.dp(30));
            GradientDrawable core = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[] {Palette.withAlpha(pal.glow, (int) (0x70 + 0x60 * pal.glowK)), Palette.withAlpha(pal.glow, (int) (0x40 + 0x50 * pal.glowK))});
            core.setCornerRadius(ui.dp(27));
            android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {halo, core});
            ld.setLayerInset(1, ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(3));
            return ld;
        }
        int a = Palette.withAlpha(pal.glow, (int) (0x2A + 0x50 * pal.glowK));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {Palette.withAlpha(pal.glow, (int) (0x40 + 0x60 * pal.glowK)), a});
        g.setCornerRadius(ui.dp(27));
        g.setStroke(Math.max(1, ui.dp(1.5f)), Palette.withAlpha(pal.glow, (int) (0x60 + 0x90 * pal.glowK)));
        return g;
    }

    private View iconButton(Icon.Kind k, View.OnClickListener l) {
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(new Icon(k, pal.text));
        iv.setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10));
        iv.setClickable(true);
        iv.setOnClickListener(l);
        iv.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Palette.withAlpha(pal.accent, 0x66)), null, ui.round(0xFFFFFFFF, 30)));
        Ui.press(iv);
        iv.setContentDescription(k == Icon.Kind.BELL ? "Notificações" : k == Icon.Kind.QUICK ? "Controles rápidos" : k == Icon.Kind.SETTINGS ? "Ajustes" : null);
        return iv;
    }

    /** Aba que representa a tela `key` (telas fora da barra herdam a aba "pai"; null = nenhuma). */
    private String tabFor(String key) {
        if (theme.isCockpitV2() && "nav".equals(key)) return null;   // V2/V3: a aba "nav" é o Android Auto; o mapa não acende nenhuma aba
        if (tabItems.containsKey(key)) return key;
        if ("history".equals(key)) return tabItems.containsKey("trip") ? "trip" : null;
        if ("auto".equals(key)) {
            if (tabItems.containsKey("nav")) return "nav";
            return tabItems.containsKey("home") ? "home" : null;
        }
        String parent = "eq".equals(key) || "radio".equals(key) || "bluetooth".equals(key) || "player".equals(key) ? "music" : "diag".equals(key) || "rom".equals(key) || "cmdstatus".equals(key) || "wheelctl".equals(key) || "blackbox".equals(key) || "tripxray".equals(key) || "elechealth".equals(key) || "enginehealth".equals(key) || "perf".equals(key) || "kit".equals(key) || "brakes".equals(key) || "climate".equals(key) || "tyres".equals(key) ? "trip" : "profiles".equals(key) ? "home" : "navapps".equals(key) || "splitmedia".equals(key) ? "nav" : "parking".equals(key) ? "trip"
                : "bordo".equals(key) || "bordoraw".equals(key) || "obd".equals(key) || "charts".equals(key) || "maint".equals(key) || "tripab".equals(key)
                        || "calib".equals(key) || "canbox".equals(key) ? "trip" : null;   // C06: calib herda a aba Carro; C39: caixa CAN idem
        return parent != null && tabItems.containsKey(parent) ? parent : null;
    }

    /**
     * Dock: Carro abre no Painel. No Cockpit V2/V3 o destino "nav" é o Android Auto e SEMPRE abre o AA (pedido do usuário): sessão viva
     * = projeção em tela cheia (guarda de ré no setAaMode); sem sessão = tela Auto aguardando o celular, nunca o mapa. No Clássico, "nav" segue sendo o mapa (com sessão viva, AA dividido).
     */
    private void onDockTab(String key, View anchor) {
        if ("nav".equals(key) && theme.isCockpitV2()) {
            EmbeddedAaProjection emb = ProjectionHub.get(this, prefs).embedded();
            if (br.os308.shell.projection.AaDockClick.decide(emb != null && emb.sessionLive())
                    == br.os308.shell.projection.AaDockClick.Action.OPEN_PROJECTION_FULL) setAaMode(br.os308.shell.projection.AaMode.FULL);
            else show("auto", anchor);
            return;
        }
        if ("nav".equals(key)) {   // Clássico: Mapa; com sessão viva abre o AA dividido (pedido de 2026-12-11)
            EmbeddedAaProjection emb = ProjectionHub.get(this, prefs).embedded();
            if (emb != null && emb.sessionLive()) { setAaMode(br.os308.shell.projection.AaMode.SPLIT); return; }
        }
        show("trip".equals(key) ? "bordo" : key, anchor);
    }

    public void show(String key) { show(key, null); }

    /**
     * Troca de tela (C31): cruzamento em vez de pisca — a antiga sai por baixo enquanto a nova entra por
     * cima com deslize; dirigindo, só transparência (tempos em Motion.Time); leve, troca seca. Troca rápida
     * cancela o cruzamento anterior: a última tela termina opaca e na posição zero. Bloqueio (dirigindo) avisa na
     * própria tela, perto do toque (InlineNotice), não num Toast flutuante do Android.
     */
    public void show(String key, View anchor) {
        if ("split".equals(key)) key = "nav";   // alias antigo
        final String route = key;   // rota pedida (a antiga "tripcost" abre a tela Viagens na página dela)
        key = br.os308.shell.screens.HistoryScreen.routeScreen(key);   // C34: "Viagens e Custos" virou página da tela Viagens; a rota antiga segue valendo
        Screen next = screens.get(key);
        if (next == null) return;
        if (panel != null) closePanel();   // painel aberto ficaria por cima da tela nova
        br.os308.shell.widget.ImmersiveMenu.dismissOpen();   // trocar de tela fecha o menu suspenso aberto
        if (DriveMode.screenBlocked(drive.active(), prefs.driveBlockConfig(), key)) {   // dirigindo: sem edição; Rápidas segue acessível
            notices.show("Disponível com o veículo parado", anchor);
            return;
        }
        if (br.os308.shell.screens.HistoryScreen.isOldRoute(route)) br.os308.shell.screens.HistoryScreen.openFromRoute(route);   // só depois do bloqueio: nada fica pendente
        boolean changed = next != current;
        int dir = current == null ? 0 : Motion.direction(tabIndex(currentKey), tabIndex(key));
        View old = changed && current != null ? current.view() : null;
        if (current != null) current.onHide();
        EmbeddedAaProjection aa = ProjectionHub.get(this, prefs).embedded();
        boolean aaOnScreen = aa != null && aa.sessionLive() && ("auto".equals(currentKey) || "auto".equals(key));   // minimizado não tem vídeo: anima normal
        boolean direct = Motion.directSwitch(Motion.light(), aaOnScreen, gauge.recentMs(SystemClock.uptimeMillis()));
        Motion.setCalm(direct || drive.active());   // a pílula do dock acompanha a decisão da tela
        boolean animate = old != null && !direct;   // primeira tela e mesma tela: sempre troca direta
        handler.removeCallbacks(animEnd);
        boolean animated = switcher.switchTo(new SwitchHost(next, key, old, dir, drive.active(), animate), animate);
        if (animated) {
            startGauge();
            handler.postDelayed(animEnd, Math.max(Motion.Time.EXIT, Motion.Plan.enter(drive.active(), false).duration));
        } else {
            stopGauge();
        }
    }

    /**
     * Uma troca de tela (C31). prepare() faz TUDO o que mede, infla ou dá layout (view, bind, onShow, onVehicle,
     * measure/layout da nova); animate() só liga animadores de alpha/translação. A antiga só é retirada em finish().
     */
    private final class SwitchHost implements Motion.Switcher.Host {
        private final Screen next;
        private final String key;
        private final View old;
        private final int dir;
        private final boolean driving, animated;
        private View v;
        private int pinnedFrom;   // altura de layout original da tela antiga, quando fixada
        private boolean pinned;

        SwitchHost(Screen next, String key, View old, int dir, boolean driving, boolean animated) {
            this.next = next; this.key = key; this.old = old; this.dir = dir; this.driving = driving; this.animated = animated;
        }

        @Override public void prepare() {
            v = next.view();   // build() lazy: inflação aqui, nunca dentro da animação
            deck.bring(v, key);   // F18: aba já visitada só volta a ficar visível (e por cima)
            if (animated) {
                leaving = old;   // cruzamento: a antiga segue visível por baixo até o fim
            } else {
                // primeira tela, mesma tela, modo leve, Android Auto ativo ou quadro lento: troca seca
                leaving = null;
                deck.retireOthers(v);
            }
            current = next;
            currentKey = key;
            br.os308.shell.diagnostics.CrashLog.screen(key);
            placePill();
            boolean barBefore = segments.getVisibility() == View.VISIBLE;
            segments.bind(key, MainActivity.this::show);
            boolean barAfter = segments.getVisibility() == View.VISIBLE;
            // F18: a barra de abas muda a altura do conteúdo. A antiga (só sumindo) mantém a dela, para não ser remedida.
            if (animated && barBefore != barAfter && old.getHeight() > 0) {
                pinnedFrom = old.getLayoutParams().height;
                old.getLayoutParams().height = old.getHeight();   // sem requestLayout: o da barra já está pendente
                pinned = true;
            }
            next.onShow();
            VehicleSnapshot s = VehicleApi.get().last();
            if (s != null) next.onVehicle(s);
            if (animated) {   // measure/layout da nova ANTES do primeiro quadro animado, já na altura final
                ViewGroup.MarginLayoutParams bar = (ViewGroup.MarginLayoutParams) segments.getLayoutParams();
                layoutNow(v, Motion.heightAfterBar(content.getHeight(), barBefore, barAfter, bar.height + bar.topMargin + bar.bottomMargin));
            }
        }

        @Override public void layerOn() {
            Motion.layer(v, true);
            if (old != null) Motion.layer(old, true);
        }

        @Override public void animate() {
            Motion.exit(old);
            Motion.enter(v, dir, ui.dp(Motion.Time.SLIDE_DP), driving);
        }

        @Override public void layerOff() {
            Motion.layer(v, false);
            if (old != null) Motion.layer(old, false);
        }

        @Override public void finish() {
            if (pinned) { old.getLayoutParams().height = pinnedFrom; pinned = false; }
            if (animated) endCrossfade(old);   // retira a antiga e a deixa limpa; a nova segue (cancelamento) ou termina em animEnd
        }
    }

    /** Mede e posiciona a tela nova dentro do conteúdo (respeitando o padding), para o primeiro quadro animado não pagar o layout. */
    private void layoutNow(View v, int contentHeight) {
        int w = content.getWidth() - content.getPaddingLeft() - content.getPaddingRight();
        int h = contentHeight - content.getPaddingTop() - content.getPaddingBottom();
        if (w <= 0 || h <= 0) return;
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(content.getPaddingLeft(), content.getPaddingTop(), content.getPaddingLeft() + w, content.getPaddingTop() + h);
    }

    private void startGauge() {
        if (gaugeOn) return;   // troca rápida: a série de quadros segue, sem novo callback
        gaugeOn = true;
        gauge.begin();
        Choreographer.getInstance().postFrameCallback(frameCb);
    }

    private void stopGauge() {
        gaugeOn = false;
        Choreographer.getInstance().removeFrameCallback(frameCb);
    }

    /** Encerra o cruzamento de `expected`: tira de cena a tela antiga e a deixa limpa (opaca, em zero) para a próxima entrada. */
    private void endCrossfade(View expected) {
        if (expected == null || leaving != expected) return;   // já saiu ou outro cruzamento já a substituiu
        leaving = null;
        deck.retire(expected);   // F18: aba fica montada (GONE); as demais saem do conteúdo
    }

    /** Modo condução ativo agora (consultado por painéis e telas). */
    public boolean driveActive() { return drive.active(); }

    /** Atualiza o modo condução (chip do topo) com a velocidade do modelo único; chamado a cada snapshot e ao trocar o modo. */
    public void refreshDriveMode() {
        br.os308.shell.vehicle.BoardModel.Reading sp = br.os308.shell.vehicle.BoardFeed.get().model().reading(br.os308.shell.vehicle.BoardModel.Metric.SPEED);
        boolean live = sp.state == br.os308.shell.vehicle.BoardModel.State.LIVE && sp.value != null;
        drive.update(prefs.driveMode(), live ? Float.valueOf(sp.value.floatValue()) : null, live, System.currentTimeMillis());
        if (driveChip != null) driveChip.setVisibility(drive.active() ? View.VISIBLE : View.GONE);
    }

    private br.os308.shell.vehicle.VehicleAlertController.Reverse reverseState() {
        return reverseConfirmed ? br.os308.shell.vehicle.VehicleAlertController.Reverse.ACTIVE
                : br.os308.shell.vehicle.VehicleAlertController.Reverse.INACTIVE;   // só ré CONFIRMADA recua os painéis
    }

    /** Ré confirmada: fecha qualquer painel do usuário. Não traz nada para a frente; a câmera é do sistema da central. */
    void onReverseState(boolean confirmed) {
        reverseConfirmed = confirmed;
        if (confirmed) br.os308.shell.widget.ImmersiveMenu.dismissOpen();   // ré: nenhum menu suspenso sobre a câmera
        if (OverlayPolicy.mustClosePanels(reverseState(), false) && panel != null) closePanel();
    }

    public void openPanel(Screen p) {
        if (!OverlayPolicy.panelAllowed(reverseState(), false)) return;   // ré tem prioridade
        closePanel();
        overlay.removeAllViews();   // a saída animada do anterior pode estar em curso
        panel = p;
        View v = p.view();
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ui.dp(456), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END | Gravity.TOP);
        lp.setMargins(0, ui.dp(66), ui.dp(12), ui.dp(12));   // cartão flutuante sob os ícones do topo
        v.setClickable(true);
        v.setBackground(ui.sheetBg());
        v.setClipToOutline(true);
        v.setElevation(ui.dp(16));
        overlay.animate().cancel();
        overlay.setAlpha(1f);
        overlay.addView(v, lp);
        overlay.setVisibility(View.VISIBLE);
        p.onShow();
        Motion.pop(v, ui.dp(380), 0, drive.active());
    }

    public void closePanel() {
        boolean fade = panel != null && !reverseConfirmed && !Motion.light();   // ré: some na hora, a câmera tem prioridade
        if (panel != null) panel.onHide();
        panel = null;
        overlay.animate().cancel();
        if (fade) overlay.animate().alpha(0f).setDuration(Motion.Time.EXIT).withEndAction(this::clearOverlay);
        else clearOverlay();
    }

    private void clearOverlay() {
        if (panel != null) return;   // outro painel abriu durante a saída
        overlay.removeAllViews();
        overlay.setVisibility(View.GONE);
        overlay.setAlpha(1f);
    }

    /** Aviso curto no visual do 308 OS, no lugar do Toast do Android. Aceita qualquer thread. */
    @Override public void notice(CharSequence text) {
        runOnUiThread(() -> { if (notices != null && !isDestroyed()) notices.show(text, null); });
    }

    /** Tela cheia do mapa: esconde a barra superior e a inferior do Shell (e a margem do conteúdo). */
    /** AA dividido: esconde só a barra superior (e os segmentos) para a projeção ganhar a altura; o dock fica. */
    public void setAaSplitTop(boolean hide) {
        if (topBarView != null) topBarView.setVisibility(hide ? View.GONE : View.VISIBLE);
        if (hide) segments.setVisibility(View.GONE);
        else segments.bind(currentKey, this::show);
    }

    public void setChromeVisible(boolean visible) {
        if (topBarView != null) topBarView.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (!visible) segments.setVisibility(View.GONE);
        else segments.bind(currentKey, this::show);
        if (bottomBarView != null) bottomBarView.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (content != null) content.setPadding(ui.dp(visible ? 14 : 0), ui.dp(visible ? 2 : 0), ui.dp(visible ? 14 : 0), ui.dp(visible ? 6 : 0));
    }

    /**
     * Esconde só a navegação (segmentos + dock) e mantém a barra superior (pílula SIMULADO, relógio): usado enquanto o teclado
     * está aberto em telas de formulário, para sobrar altura sem esconder o rótulo de dado simulado.
     */
    public void setNavChromeVisible(boolean visible) {
        if (segments != null) {
            if (visible) segments.bind(currentKey, this::show);
            else segments.setVisibility(View.GONE);
        }
        if (bottomBarView != null) bottomBarView.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    /** Envia ao :aa a estratégia sem Surface do modo atual (minimizado = sem Surface; os demais = handshake legado). */
    public void applyAaStrategy() {
        EmbeddedAaProjection e = ProjectionHub.get(this, prefs).embedded();
        if (e != null) e.setSurfaceless(br.os308.shell.projection.AaModeController.get().engineStrategy());
    }

    /** Conectar manual na tela Auto: respeita o modo Ao conectar; chamado ANTES do connect. */
    public void aaManualStart() {
        prefs.applyAaMode();
        br.os308.shell.projection.AaModeController.get().onManualSessionStart();
        applyAaStrategy();
    }

    /**
     * Botões Dividir / Abrir / Minimizar (cartão da Home, tela Auto). Dividido e tela cheia vivem na tela Auto; minimizar volta à
     * Home. A SESSÃO nunca é encerrada por aqui: só a interface (Surface) vai e vem.
     */
    public void setAaMode(br.os308.shell.projection.AaMode m) {
        // ré: a câmera tem prioridade absoluta; nenhum pedido de projeção traz a tela Auto enquanto a ré (ou a suspensão do motor) vale
        EmbeddedAaProjection emb = ProjectionHub.get(this, prefs).embedded();
        br.os308.shell.widget.AaModeGate.Decision d = br.os308.shell.widget.AaModeGate.check(m, reverseConfirmed, emb != null && emb.isSuspended());
        if (!d.allowed) {   // AA-01: nunca silencioso; o modo atual não muda (os controles seguem mostrando o modo real)
            aaBlockReason = d.reason;
            notice(d.reason);
            if (current instanceof br.os308.shell.screens.AutoScreen) ((br.os308.shell.screens.AutoScreen) current).onAaModeChanged();
            return;
        }
        aaBlockReason = null;
        br.os308.shell.projection.AaModeController.get().setMode(m);
        applyAaStrategy();
        if (m == br.os308.shell.projection.AaMode.MINIMIZED) { if ("auto".equals(currentKey)) show("home"); }
        else if (!"auto".equals(currentKey)) show("auto");
        else if (current instanceof br.os308.shell.screens.AutoScreen) ((br.os308.shell.screens.AutoScreen) current).onAaModeChanged();   // já na Auto: novo layout
    }

    private String aaBlockReason;

    /** Motivo visível do último pedido de modo bloqueado (ré/suspensão); null quando não há bloqueio vigente. Some sozinho ao acabar. */
    public String aaBlockNote() {
        if (aaBlockReason == null) return null;
        EmbeddedAaProjection emb = ProjectionHub.get(this, prefs).embedded();
        if (!br.os308.shell.widget.AaModeGate.stillBlocked(reverseConfirmed, emb != null && emb.isSuspended())) aaBlockReason = null;
        return aaBlockReason;
    }

    /** Projeção do AA em tela cheia: sem barras do Shell (as do sistema já ficam sempre escondidas). */
    public void setAaFullscreen(boolean on) {
        setChromeVisible(!on);
        applyImmersive();
        immersive.setProjecting(on);
    }

    /**
     * Campo 2026-12-04 (pedido do usuário): o Shell ocupa a tela inteira, sem a barra do Android (status + voltar/home/recentes
     * da NWD, que ficam no topo). Imersivo "sticky": um deslize na borda mostra a barra por instantes e ela some sozinha.
     */
    public void applyImmersive() { immersive.apply(); }

    /** A Surface do AA foi criada/alterada (AaSurfaceView): reaplica o imersivo e registra o estado (tag 308os.aa). */
    public void onAaSurface() { immersive.onSurface(); }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        immersive.onFocus(hasFocus);   // com foco reaplica (inclui a volta de diálogos/permissões); na projeção registra o foco
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        applyImmersive();   // o diálogo de permissão devolve a janela com a barra possivelmente visível
        if (requestCode == MapScreen.REQ_PERMS) {
            Screen s = screens.get("nav");
            if (s instanceof MapScreen) ((MapScreen) s).onPermissionsResult();
        } else if (requestCode == br.os308.shell.screens.PlayerScreen.REQ_STORAGE) {
            Screen s = screens.get("player");
            if (s instanceof br.os308.shell.screens.PlayerScreen) ((br.os308.shell.screens.PlayerScreen) s).onPermissionsResult();
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        WheelControl wheel = WheelControl.get();
        if (wheel != null && wheel.onAndroidKey(event)) return true;
        return super.dispatchKeyEvent(event);
    }

    public Prefs prefs() { return prefs; }

    public ThemeSpec theme() { return theme; }

    /** Reaplica tema (dia/noite ou edição) reconstruindo as telas. */
    public void applyTheme() { recreate(); }

    /**
     * ADR-013: quando o celular vinculado a um perfil está conectado no Bluetooth da central, esse perfil vira o ativo
     * (tema/configurações dele). Lê o aparelho conectado em fundo; troca só se for outro perfil (sem laço no recreate).
     */
    private void checkPhoneProfile() {
        br.os308.shell.screens.ProfilesScreen.setPhoneSource(br.os308.shell.media.BtPresence::phone);
        br.os308.shell.media.MediaHub.get(this).control().btStatus((mac, name, hfp, call, err) -> {
            if (err != null || isFinishing()) return;
            br.os308.shell.media.BtPresence.set(mac, name);
            br.os308.shell.core.Profiles ps = prefs.profiles();
            br.os308.shell.core.Profiles.Profile p = ps.findByPhone(mac);
            if (p != null && !p.id.equals(ps.active().id)) {
                ps.setActive(p.id);
                applyTheme();
            }
        });
    }

    /** "24,5 °C" / "25 °C"; "— °C" quando a temperatura não está disponível. */
    static String tempText(Float t) {
        if (t == null) return "— °C";
        return (Math.abs(t - Math.round(t)) < 0.05f ? String.valueOf(Math.round(t)) : String.format(Locale.US, "%.1f", t).replace('.', ',')) + " °C";
    }

    @Override
    public void onVehicle(VehicleSnapshot s) {
        br.os308.shell.screens.TyresScreen.noteSpeed(s);   // K13: sem kit criado, não faz nada
        // BoardFeed (modelo, viagem, gráficos) é alimentado pela própria VehicleApi, independente desta Activity (pausa/Android Auto)
        // temp. externa: só o CAN a traz; vem do modelo único (fusão por sinal), nunca do snapshot cru da fonte ativa (OBD-II)
        br.os308.shell.vehicle.BoardModel.Reading ot = br.os308.shell.vehicle.BoardFeed.get().model().reading(br.os308.shell.vehicle.BoardModel.Metric.OUTSIDE);
        boolean outsideLive = ot.state == br.os308.shell.vehicle.BoardModel.State.LIVE && ot.value != null;
        if (phoneBar != null) phoneBar.onVehicle(br.os308.shell.vehicle.VehicleApi.get().bodyOr(s));   // C17
        Ui.setTextIfChanged(outside, tempText(outsideLive ? Float.valueOf(ot.value.floatValue()) : null));
        if (theme.isCockpitV2()) outside.setVisibility(outsideLive ? View.VISIBLE : View.GONE);   // V2: temperatura só com dado válido (nada de "— °C" fixo)
        simBadge.setVisibility(s.simulated ? View.VISIBLE : View.GONE);
        refreshDriveMode();
        // Ré (esconde a projeção do AA) e alertas de portas NÃO passam mais por aqui: dependiam desta Activity resumida e do
        // snapshot da fonte ativa (o do OBD-II não traz ré nem portas). Vêm de BodyBridge (processo, snapshot de carroceria).
        if (current != null) current.onVehicle(s);
        if (panel != null) panel.onVehicle(s);
    }

    @Override
    public void onNotificationsChanged() {
        runOnUiThread(() -> {
            int n = NotificationService.items().size();
            notifCount.setText(String.valueOf(n));
            notifCount.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
        });
    }

    @Override
    protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        labIntent(intent);
    }

    /**
     * Automação de laboratório (SOMENTE flavor eval): `--es screen <chave>` abre uma tela e `--es sim "<comandos>"` aciona a
     * fonte manual SIMULADA (ver SimCommands). Não existe no launcher (BuildConfig.SIM_PANEL = false).
     */
    private void labIntent(android.content.Intent in) {
        if (!BuildConfig.SIM_PANEL || in == null) return;
        String sim = in.getStringExtra("sim");
        if (sim != null && VehicleApi.get().manual() != null) {
            br.os308.shell.vehicle.ManualSimSource m = VehicleApi.get().manual();
            VehicleApi.get().select(br.os308.shell.vehicle.ManualSimSource.ID);
            br.os308.shell.vehicle.SimCommands.apply(m, sim);
            VehicleApi.get().refreshNow();
        }
        String scr = in.getStringExtra("screen");
        if (scr != null && screens.containsKey(scr)) show(scr);
    }

    private final UsbPresence.Listener aaUsb = m -> {
        if (br.os308.shell.projection.AaAutoConnect.get().onUsb(m)) autoConnectEmbedded(true);
    };

    /** Autoconexão do motor embutido (regra pura em AaAutoConnect). Chamado ao abrir/retomar o Shell e no plug USB. */
    private void autoConnectEmbedded(boolean usbEvent) {
        ProjectionHub hub = ProjectionHub.get(this, prefs);
        EmbeddedAaProjection e = hub.activeEmbedded();
        if (e == null) return;
        AaAutoConnect ac = AaAutoConnect.get();
        if (AaAutoConnect.shouldConnect(true, prefs.aaAutoConnect(), ac.manualOff(), e.state(), usbEvent)) {
            ensureAaMic();
            // só uma sessão NOVA nasce no modo escolhido; em CONNECTING (ex.: o USB reenumera em AOA) o modo/estratégia em curso,
            // inclusive o de uma conexão manual em tela cheia, não mudam no meio do handshake
            if (AaAutoConnect.startsNewSession(e.state())) {
                br.os308.shell.projection.AaModeController.get().onAutoSessionStart();
                applyAaStrategy();
            }
            e.connect();
        }
    }

    /**
     * Microfone do AA (voz do Assistente) na autoconexão: pede RECORD_AUDIO pela Activity em primeiro plano, uma vez por
     * sessão do Shell (AaMicPermission). Negado: não insiste; o motor segue sem microfone.
     */
    private void ensureAaMic() {
        if (isFinishing() || isDestroyed()) return;
        int sdk = android.os.Build.VERSION.SDK_INT;
        boolean granted = sdk < 23 || checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED;
        if (br.os308.shell.projection.AaMicPermission.get().shouldRequestAuto(sdk, granted)) {
            requestPermissions(new String[] {android.Manifest.permission.RECORD_AUDIO}, br.os308.shell.projection.AaMicPermission.REQ_CODE);
        }
    }

    /** Pref (padrão true, UD-08s): teclas do volante ao AA vão pelo evento tipado do motor (substitui o sendKey antigo). */
    static final String PREF_WHEEL_TYPED_BRIDGE = "wheel_typed_bridge";
    private br.os308.shell.audio.SmartVolumeController smartVolume;
    private boolean hubAcquired;

    // C12 — botão do computador de bordo: a NWD sobe com.nwd.can.setting (tecla 56) e só DEPOIS avisa; o Shell decide voltar.
    /** Aviso da NWD (ACTION_START_NWD_ACTIVITY): registrado em onResume, segue vivo com a Activity pausada (o aviso chega após o lançamento). */
    private final android.content.BroadcastReceiver bcSwitchReceiver = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context context, android.content.Intent intent) { onNwdSwitch(intent); }
    };
    private boolean bcSwitchRegistered;
    private boolean bcResumed;          // true entre onResume/onPause (receptor e ciclo na mesma thread principal)
    private long bcLeftForegroundAtMs;  // elapsedRealtime do último onPause; base da janela de 1500 ms do BcReturnPolicy

    private void installSmartVolume() {
        final android.content.ContentResolver resolver = getContentResolver();
        final br.os308.shell.audio.SmartVolumeController.Clock clock = android.os.SystemClock::elapsedRealtime;
        final String modeKey = br.os308.shell.audio.SmartVolumeController.PREF_MODE;
        final br.os308.shell.audio.NwdMasterVolumeSink sink = new br.os308.shell.audio.NwdMasterVolumeSink(
                () -> android.provider.Settings.System.getInt(resolver, br.os308.shell.audio.NwdMasterVolumeSink.LEVEL_SETTING, -1),
                level -> sendBroadcast(new android.content.Intent(br.os308.shell.audio.NwdMasterVolumeSink.ACTION)
                        .setPackage("com.nwd.setting.service")
                        .putExtra(br.os308.shell.audio.NwdMasterVolumeSink.EXTRA, level)));
        final br.os308.shell.audio.SmartAudioCoordinator audio = new br.os308.shell.audio.SmartAudioCoordinator(sink);
        class AudioInputs implements br.os308.shell.audio.SmartVolumeController.Inputs {
            private long lastKey;
            private double speed = Double.NaN;
            private boolean reverse;
            private boolean call;

            @Override public br.os308.shell.audio.SmartVolumeCoordinator.Source source() {
                return audio.sourceForPolicy();
            }

            @Override public double speedKmh() { return speed; }
            @Override public boolean speedFresh() { return !Double.isNaN(speed) && !Double.isInfinite(speed) && speed >= 0; }
            @Override public boolean reversing() { return reverse; }
            @Override public boolean inCall() { return call; }

            private int setting(String key) { return android.provider.Settings.System.getInt(resolver, key, -1); }

            private double readSpeed() {
                VehicleApi vehicle = VehicleApi.get();
                VehicleSnapshot selected = vehicle.last();
                if (selected == null || selected.simulated) return Double.NaN;
                br.os308.shell.vehicle.SpeedSample can = vehicle.speedSample();
                if (can != null && can.valid()) return can.value;
                VehicleSnapshot obd = vehicle.lastObd();
                VehicleSnapshot.Signal speedSignal = obd == null || obd.simulated ? null : obd.signals.get("speed_kmh");
                long now = br.os308.shell.vehicle.MonoClock.SYSTEM.nowMs();
                if (speedSignal == null || speedSignal.state != br.os308.shell.vehicle.SignalBank.State.LIVE
                        || speedSignal.value == null || speedSignal.lastValidAtElapsed < 0
                        || now < speedSignal.lastValidAtElapsed || now - speedSignal.lastValidAtElapsed > speedSignal.limitMs) {
                    return Double.NaN;
                }
                return speedSignal.value;
            }

            private boolean manualVolumeKey() {
                br.os308.shell.keys.KeyEventLog log = br.os308.shell.keys.KeyEventReceiver.log();
                if (log == null) return false;
                boolean manual = false;
                for (br.os308.shell.keys.KeyEventLog.Record key : log.snapshot()) {
                    if (key.seq <= lastKey) continue;
                    lastKey = key.seq;
                    manual |= ("Byte:0".equals(key.typeText) || "Byte:2".equals(key.typeText))
                            && ("Byte:14".equals(key.codeText) || "Byte:15".equals(key.codeText) || "Byte:2".equals(key.codeText));
                }
                return manual;
            }

            void sample(long now) {
                EmbeddedAaProjection aa = ProjectionHub.get(MainActivity.this, prefs).embedded();
                boolean live = aa != null && aa.sessionLive() && !aa.isSuspended();
                int nwdSource = setting(br.os308.shell.media.NwdMediaDecode.KEY_CURRENT_SOURCE);
                boolean androidSource = nwdSource == 0;
                boolean nativeBt = nwdSource == -125 || (androidSource
                        && setting(br.os308.shell.media.NwdMediaDecode.KEY_BT_A2DP_STATE) == 3);
                boolean aaPlaying = br.os308.shell.media.MediaCommandRouter.shared().isAaPlaying();
                boolean local = androidSource && br.os308.shell.player.LocalPlayer.get(MainActivity.this).isPlaying();
                br.os308.shell.audio.SmartAudioCoordinator.Source source = br.os308.shell.audio.SmartAudioCoordinator.selectSource(
                        nwdSource == br.os308.shell.media.NwdMediaDecode.SOURCE_RADIO, androidSource, nativeBt, aaPlaying, live, local);
                br.os308.shell.media.CallStateHub.Snapshot c = br.os308.shell.media.CallStateHub.shared().snapshot();
                int arm = setting("arm_volume");
                int bt = setting(br.os308.shell.media.NwdMediaDecode.KEY_BT_STATE);
                call = arm < 0 || (arm & ((1 << 1) | (1 << 9))) != 0 || (bt >= 3 && bt <= 5)
                        || (c != null && c.known && c.state.isCall());
                reverse = reverseConfirmed || setting("mcu_backcar_state") != 0;
                boolean manual = manualVolumeKey() && !call && !reverse;
                speed = readSpeed();
                boolean safe = !call && !reverse && setting("mcu_state") == 1 && setting("mcu_mute_state") == 0;
                if (audio.sample(now, source, manual, safe, speedFresh())) {
                    smartVolume.coordinator().onManualAdjust(now);
                }
            }
        }
        final AudioInputs inputs = new AudioInputs();
        smartVolume = new br.os308.shell.audio.SmartVolumeController(prefs, inputs, new br.os308.shell.audio.SmartVolumeController.Scheduler() {
            private Runnable task;
            private final Runnable run = () -> {
                if (smartVolume == null) return;
                Runnable tick = task;
                long now = clock.now();
                boolean owns = smartVolume.coordinator().mode() != br.os308.shell.audio.SmartVolumeCoordinator.Mode.OFF
                        && com.andrerinas.openheadunit.location.SpeedVolumeOwnerProvider.requestShellOwner(MainActivity.this, true);
                try {
                    if (owns) inputs.sample(now);
                } catch (RuntimeException e) {
                    owns = false;
                }
                tick.run();
                if (owns) {
                    sink.applyOffset(smartVolume.coordinator().offset());
                    try { audio.advance(now, true); }
                    catch (RuntimeException e) { android.util.Log.w("308os.audio", "Falha no envio de volume mestre", e); }
                }
            };
            @Override public void postDelayed(Runnable r, long ms) { task = r; handler.postDelayed(run, ms); }
            @Override public void cancel(Runnable r) { handler.removeCallbacks(run); }
        }, clock, sink);
        br.os308.shell.audio.SmartVolumeController.install(smartVolume);
        final android.content.SharedPreferences volumePrefs = getSharedPreferences("os308", MODE_PRIVATE);
        final android.content.SharedPreferences.OnSharedPreferenceChangeListener listener = (store, key) -> {
            if (!modeKey.equals(key) || smartVolume == null) return;
            smartVolume.refresh();
            boolean owns = smartVolume.coordinator().mode() != br.os308.shell.audio.SmartVolumeCoordinator.Mode.OFF;
            com.andrerinas.openheadunit.location.SpeedVolumeOwnerProvider.requestShellOwner(this, owns);
        };
        volumePrefs.registerOnSharedPreferenceChangeListener(listener);
        // SharedPreferences guarda listeners fracamente. A janela mantém este até a Activity terminar.
        getWindow().getDecorView().addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { }
            @Override public void onViewDetachedFromWindow(View v) {
                volumePrefs.unregisterOnSharedPreferenceChangeListener(listener);
                v.removeOnAttachStateChangeListener(this);
            }
        });
        listener.onSharedPreferenceChanged(volumePrefs, modeKey);
    }

    /**
     * C12: a NWD subiu com.nwd.can.setting por cima do Shell (tecla 56 do computador de bordo). Devolve a própria tarefa à
     * frente SEM recriar (singleTask + REORDER_TO_FRONT reutilizam esta instância: currentKey/tela atual intactos) e SEM
     * extras — onNewIntent/labIntent não troca de tela e nada reinicia o AA. Implementado, aguardando homologação física;
     * o computador de bordo do painel (visor) não é afetado: a tecla segue para a NWD normalmente.
     */
    private void onNwdSwitch(android.content.Intent intent) {
        try {
            if (intent == null || !BcReturnPolicy.NWD_SWITCH_ACTION.equals(intent.getAction())) return;
            String risen = intent.getStringExtra(BcReturnPolicy.NWD_SWITCH_EXTRA);   // null/extras ilegíveis: falha fechada
            long now = android.os.SystemClock.elapsedRealtime();
            long sinceForeground = bcResumed ? 0 : now - bcLeftForegroundAtMs;
            if (!BcReturnPolicy.get().shouldReturn(risen, sinceForeground,
                    prefs.getBool(BcReturnPolicy.PREF_KEEP_SHELL, true), now)) return;
            if (isFinishing() || isDestroyed()) return;
            android.content.Intent back = new android.content.Intent(this, MainActivity.class);
            back.addFlags(android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            boolean started = false;
            try { startActivity(back); started = true; }
            catch (RuntimeException e) { android.util.Log.w("308os.bc", "retorno BC falhou: " + e.getClass().getSimpleName()); }
            br.os308.shell.diagnostics.DiagnosticsHub.publish("bc", "BC_RETURN",
                    "pkg=" + risen + " sinceFgMs=" + sinceForeground + " started=" + started);
        } catch (RuntimeException e) {
            android.util.Log.w("308os.bc", "aviso de troca da NWD ignorado: " + e.getClass().getSimpleName());
        }
    }

    /** Receptor dinâmico do aviso da NWD (nenhuma permissão nova, manifesto intocado); mesmo padrão do KeyEventReceiver. */
    @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag")
    private void installBcSwitchReceiver() {
        if (bcSwitchRegistered) return;
        try {
            android.content.IntentFilter filter = new android.content.IntentFilter(BcReturnPolicy.NWD_SWITCH_ACTION);
            // broadcast de outro app (NWD): exportado; API 25 usa a assinatura antiga (igual KeyEventReceiver)
            if (android.os.Build.VERSION.SDK_INT >= 33)
                registerReceiver(bcSwitchReceiver, filter, null, handler, android.content.Context.RECEIVER_EXPORTED);
            else registerReceiver(bcSwitchReceiver, filter, null, handler);
            bcSwitchRegistered = true;
        } catch (RuntimeException e) {
            android.util.Log.w("308os.bc", "receptor BC não registrado: " + e.getClass().getSimpleName());
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyImmersive();
        alerts.onResume();
        VehicleApi.get().addListener(this);
        VehicleApi.get().start();
        checkPhoneProfile();
        VehicleApi.get().refreshNow();   // snapshot atual já (retomada reavalia o estado, não só bordas)
        MediaHub.get(this).start();
        br.os308.shell.media.BtAutoReconnect.get().start(MediaHub.get(this).control(), new br.os308.shell.media.BtDevicePrefs(prefs));   // idempotente
        EmbeddedAaProjection aa = ProjectionHub.get(this, prefs).embedded();
        if (aa != null) { aa.setEvents(aaEvents); aaWatched = aa; aa.addListener(aaSessionWatch); aa.setWheelTypedBridge(prefs.getBool(PREF_WHEEL_TYPED_BRIDGE, true)); }
        if (smartVolume != null) smartVolume.refresh();   // lê smart_volume_mode (padrão OFF => sem tick)
        prefs.applyAaMode();
        UsbPresence.get(this).attach(aaUsb);   // entrega já o modo atual; só reage a plug novo
        autoConnectEmbedded(false);
        ProjectionHub.get(this, prefs).active().onReturnedToShell();   // voltou de um receptor externo: estado dele é desconhecido
        NotificationService.addListener(this);
        BrandPack.get().addListener(this);
        onNotificationsChanged();
        handler.post(clockTick);
        if (current != null) {
            current.onShow();
            VehicleSnapshot last = VehicleApi.get().last();   // Início e Carro não se ligam sozinhos no onShow (F18)
            if (last != null) current.onVehicle(last);
        }
        labIntent(getIntent());
        getIntent().removeExtra("sim");
        getIntent().removeExtra("screen");
        // C12: Shell no topo de novo e receptor do aviso da NWD no ar (idempotente; recreate registra a instância nova)
        bcResumed = true;
        br.os308.shell.diagnostics.CrashLog.foreground(true);
        installBcSwitchReceiver();
    }

    @Override
    protected void onPause() {
        super.onPause();
        br.os308.shell.widget.ImmersiveMenu.dismissOpen();   // PopupWindow não sobrevive à Activity parada
        alerts.onPause();
        EmbeddedAaProjection aa = ProjectionHub.get(this, prefs).embedded();
        if (aa != null) aa.setEvents(null);
        if (aaWatched != null) { aaWatched.removeListener(aaSessionWatch); aaWatched = null; }
        UsbPresence.get(this).detach(aaUsb);
        // MediaHub NÃO é parado aqui: como HOME, o 308 OS pausa sempre que um app NWD abre; o título BT (ID3) não é
        // sticky e pedir reenvio é proibido (ADR-007), então o receiver fica vivo enquanto o processo existir.
        VehicleApi.get().removeListener(this);
        NotificationService.removeListener(this);
        BrandPack.get().removeListener(this);
        handler.removeCallbacks(clockTick);
        br.os308.shell.vehicle.BoardFeed.get().saveTrip();
        if (current != null) current.onHide();
        // C12: guarda quando o Shell deixou o primeiro plano (janela de 1500 ms do BcReturnPolicy)
        bcResumed = false;
        br.os308.shell.diagnostics.CrashLog.foreground(false);
        bcLeftForegroundAtMs = android.os.SystemClock.elapsedRealtime();
    }

    @Override
    protected void onStop() {
        immersive.cancelPending();   // o Handler não segura a Activity parada (a reaplicação volta pelo listener/foco)
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        br.os308.shell.widget.ImmersiveMenu.dismissOpen();
        immersive.release();
        if (bodyBridge != null) bodyBridge.clearBodySink(bodySink);   // não vaza a Activity na ponte de processo
        bodySink = null;
        if (smartVolume != null) { smartVolume.stop(); br.os308.shell.audio.SmartVolumeController.uninstall(smartVolume); smartVolume = null; }
        if (hubAcquired) { hubAcquired = false; br.os308.shell.diagnostics.DiagnosticsHub.release(isFinishing()); }   // último dono + finishing encerra
        if (bcSwitchRegistered) {
            bcSwitchRegistered = false;
            try { unregisterReceiver(bcSwitchReceiver); } catch (RuntimeException ignored) { }   // recreate: a nova instância registra a dela
        }
        super.onDestroy();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("screen", currentKey);
    }

    @Override
    public void onBackPressed() {
        // HOME: "voltar" fecha painéis e retorna ao início, nunca sai do launcher
        if (br.os308.shell.widget.ImmersiveMenu.dismissOpen()) return;   // menu suspenso aberto: Voltar só o fecha
        if (alerts.handleBack()) return;            // popup modal: voltar recolhe para o banner
        if (panel != null) closePanel();
        else if (!"home".equals(currentKey)) show("home");
        else if (!BuildConfig.IS_LAUNCHER) finish();   // flavor eval: app comum, "voltar" sai
    }
}
