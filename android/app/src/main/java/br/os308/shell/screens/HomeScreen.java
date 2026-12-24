package br.os308.shell.screens;

import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.BuildConfig;
import br.os308.shell.MainActivity;
import br.os308.shell.core.Apps;
import br.os308.shell.core.BrandPack;
import br.os308.shell.core.Motion;
import br.os308.shell.core.Screen;
import br.os308.shell.core.ThemeSpec;
import br.os308.shell.core.Ui;
import br.os308.shell.core.UiTokens;
import br.os308.shell.link.PhoneLinkService;
import br.os308.shell.projection.AndroidAaEngine;
import br.os308.shell.projection.UsbPhone;
import br.os308.shell.projection.UsbPresence;
import br.os308.shell.vehicle.CarDiary;
import br.os308.shell.vehicle.Consumption;
import br.os308.shell.vehicle.DataHealth;
import br.os308.shell.vehicle.HeroMetrics;
import br.os308.shell.vehicle.LightsChip;
import br.os308.shell.vehicle.MaintenancePlan;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleProvider;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.vehicle.VehicleBodyState;
import br.os308.shell.widget.CarHero;
import br.os308.shell.widget.VehicleInteractiveView;
import br.os308.shell.widget.Icon;
import br.os308.shell.widget.MapDecorView;
import br.os308.shell.widget.MusicCard;
import br.os308.shell.widget.StageView;
import br.os308.shell.widget.EcoLeafView;
import br.os308.shell.widget.SpeedArcView;

/**
 * Início. Clássico: hero (título do tema, subtítulo "Simulação", foto decorativa, widget de aberturas, 4 métricas) | cartões configuráveis
 * (Navegar, mídia, Android Auto) na ordem do tema. Valores ausentes aparecem como "—"; DESATUALIZADO/SEM DADOS
 * continuam visíveis na linha de aviso. Cockpit V2 salvo (ThemeSpec.layout): Home V3 de 3 colunas ({@link CockpitV3Layout}): velocímetro e
 * ECO | carro | mini-player Android Auto e Minha viagem.
 */
public final class HomeScreen extends Screen {
    private TextView greet, subtitle, alert, alertSub, autoState;
    private VehicleInteractiveView miniCar;
    private ImageView logo;
    private CarHero hero;
    private StageView floor;
    private LinearLayout cards, strip;
    private TextView lightsChip;
    private TextView alertChip;   // UX-05: chip discreto de falha OBD/Bluetooth (canto de avisos; toque abre Conexões)
    private TextView diaryChip;   // C24 item 2: chip do diário (manutenção) no canto de avisos; toque abre Manutenção
    private float alertSubBasePx;   // UX-09: corpo base do resumo de aberturas (o reajuste manual parte sempre daqui)
    private boolean alertSubDirty;   // texto/largura mudaram: reajustar o corpo na próxima passada
    private long alertSampleAtMono;   // throttle de 1 s da amostra de alerta (o onVehicle chega a 4 Hz)
    private MusicCard music;
    private static final int MAXM = 5;   // Clássico: 4 métricas do tema; V3: velocidade e autonomia
    private final TextView[] mv = new TextView[MAXM];
    private final TextView[] mt = new TextView[MAXM];   // proveniência por métrica (fonte + estado)
    private String[] metricIds;
    private boolean v2;   // layout Cockpit V2 salvo na central = Home V3 (ThemeSpec.layout); Clássico segue idêntico
    private java.util.List<br.os308.shell.vehicle.CalibrationLedger.Entry> ledger = new java.util.ArrayList<>();
    private int ledgerVer = -1;
    public static final String KEY_SINCE_L100 = "since_start_l100";   // preferência do bloco DESDE A PARTIDA (false = km/L)
    private float wNav = 0.55f, wMedia = 1.46f, wAa = 0.92f;
    private final UsbPresence.Listener usbListener = m -> updateAutoState();
    private final android.os.Handler uiHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable usbAttach = () -> {
        hurInstalled = null;   // consulta de novo, já fora do quadro da troca
        UsbPresence.get(host).attach(usbListener);   // leitura passiva da lista USB; sem openDevice/permissão
        updateAutoState();
    };
    private Boolean hurInstalled;   // cache da consulta ao PackageManager (F18)
    private final Runnable autoStateTick = this::updateAutoState;
    private boolean shown;
    private br.os308.shell.projection.EmbeddedAaProjection watched;   // backend em que o ouvinte abaixo está registrado
    private br.os308.shell.widget.AaHomeCard aaCard;   // 0.6.0: cartão do AA (estado, navegação, mídia, Dividir/Abrir)
    private br.os308.shell.widget.CallCard callCard;   // C19: cartão de chamada (fusão AA × Bluetooth; espaço do mini-player)
    private View navCardView;
    /** Reavalia a orientação enquanto ela está visível: o Model vence por tempo (60 s) mesmo sem evento novo. Removido em onHide. */
    private final Runnable navRecheck = this::updateAutoState;
    private static final long NAV_RECHECK_MS = 5_000L;
    private final Runnable infoTick = () -> { uiHandler.removeCallbacks(autoStateTick); uiHandler.post(autoStateTick); };
    // O estado do motor pode mudar fora da thread principal: sempre reposta no Handler principal (coalescendo)
    private final br.os308.shell.projection.ProjectionBackend.Listener aaListener = (st, d) -> {
        uiHandler.removeCallbacks(autoStateTick);
        uiHandler.post(autoStateTick);
    };

    public HomeScreen(MainActivity h, Ui ui) { super(h, ui); }

    private final Motion.FirstShow entrance = new Motion.FirstShow();
    private final Motion.Unchanged shortcutsDrawn = new Motion.Unchanged();

    @Override public String title() { return "Início"; }

    @Override
    protected View build() {
        v2 = ui.theme.isCockpitV2();
        entrance.reset();
        shortcutsDrawn.reset();
        return v2 ? buildV3() : buildClassic();
    }

    private View buildClassic() {
        ThemeSpec th = ui.theme;
        metricIds = th.heroMetrics.toArray(new String[0]);
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);

        // ---- hero (sem cartão: direto sobre o fundo, como na referência)
        LinearLayout leftCol = ui.col();
        FrameLayout stage = new FrameLayout(ui.ctx());     // carro ocupa o palco; título e callout ficam por cima
        LinearLayout head = ui.row();
        LinearLayout titles = ui.col();
        // saudação do perfil ativo (ADR-013); tocar abre Perfis. O título do tema ("Meu 308") vira a linha de baixo.
        greet = ui.text(th.text("home_title"), 34, ui.p.text, true);
        greet.setSingleLine(true);
        greet.setMinHeight(ui.dp(48));   // alvo de toque >= 48 dp
        greet.setGravity(Gravity.CENTER_VERTICAL);
        greet.setOnClickListener(v -> host.show("profiles"));
        titles.addView(greet, ui.wrap());
        subtitle = ui.text("", 17, ui.p.textDim, false);
        titles.addView(subtitle, ui.margins(ui.wrap(), 2, 2, 0, 0));
        head.addView(titles);
        logo = new ImageView(ui.ctx());
        logo.setScaleType(ImageView.ScaleType.FIT_START);
        head.addView(logo, ui.margins(new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)), 16, 0, 0, 0));
        hero = new CarHero(ui.ctx(), ui.p, th);
        hero.setInsets(ui.dp(46), ui.dp(100));
        floor = new StageView(ui.ctx(), ui.p);
        stage.addView(floor, Ui.fill());
        stage.addView(hero, Ui.fill());
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(ViewWrap.WRAP, ViewWrap.WRAP);
        hp.leftMargin = ui.dp(10);
        stage.addView(head, hp);
        leftCol.addView(stage, Ui.vweight(1));
        LinearLayout left = leftCol;
        // widget de aberturas (separado da foto decorativa): estado real das portas, qualidade e atalho para o Carro
        LinearLayout aw = ui.row();
        aw.setBackground(ui.cardBg(ui.p.surface));
        aw.setPadding(ui.dp(12), ui.dp(4), ui.dp(14), ui.dp(4));
        aw.setClickable(true);
        aw.setOnClickListener(v -> host.show("trip"));
        miniCar = new VehicleInteractiveView(ui.ctx(), ui.p);
        miniCar.setCompact(true);
        aw.addView(miniCar, new LinearLayout.LayoutParams(ui.dp(46), ui.dp(56)));
        LinearLayout at = ui.col();
        at.setGravity(Gravity.CENTER_VERTICAL);
        alert = ui.text("", 18, ui.p.warn, true);
        alert.setSingleLine(true);
        alert.setEllipsize(android.text.TextUtils.TruncateAt.END);
        at.addView(alert, ui.matchW());
        alertSub = ui.label("");
        alertSub.setMaxLines(2);   // 1024x600: duas linhas curtas em vez de cortar ao lado do chip dos faróis
        alertSub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        alertSub.setTextSize(14);
        watchAlertSub();   // UX-09: autoSize manual por medição (base 12 sp) — a 2ª linha nunca é cortada
        at.addView(alertSub, ui.matchW());
        aw.addView(at, ui.margins(Ui.weight(1), 12, 0, 0, 0));
        lightsChip = ui.chip("Faróis: sem dado", ui.p.textDim, ui.p.surface2);   // faróis/setas; desconhecido nunca vira "apagado"
        lightsChip.setTextSize(14);
        lightsTone = null;   // chip novo: reaplica o fundo na 1ª atualização
        aw.addView(lightsChip, ui.margins(ui.wrap(), 8, 0, 0, 0));
        aw.addView(br.os308.shell.screens.diag.BlackBoxScreen.failureChip(host, ui), ui.margins(ui.wrap(), 8, 0, 0, 0));   // C15: atalho Registrar falha junto aos alertas
        aw.addView(alertChip = alertChipView(), ui.margins(ui.wrap(), 8, 0, 0, 0));   // UX-05: falha OBD/Bluetooth no mesmo canto de avisos
        aw.addView(diaryChip = diaryChipView(), ui.margins(ui.wrap(), 8, 0, 0, 0));   // C24 item 2: aviso do diário no mesmo canto de avisos
        // UX-09 (corte da 2ª linha em campo, vc43 #1): a altura acompanha o texto em vez de fixar 64 dp — nas escalas de
        // fonte 0,85/1,0/1,15/1,3 o cartão cresce até o conteúdo; 64 dp continua sendo o piso.
        aw.setMinimumHeight(ui.dp(64));
        left.addView(aw, ui.margins(new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT), 10, 4, 0, 4));
        LinearLayout metrics = ui.row();
        for (int i = 0; i < 4; i++) {
            if (i > 0) {
                View div = new View(ui.ctx());
                div.setBackgroundColor(ui.p.line);
                metrics.addView(div, ui.margins(new LinearLayout.LayoutParams(Math.max(1, ui.dp(1)), ui.dp(44)), 0, 0, 0, 0));
            }
            String id = th.heroMetrics.get(i);
            LinearLayout box = ui.col();
            box.setGravity(Gravity.CENTER_HORIZONTAL);
            LinearLayout vr = ui.row();
            vr.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            mv[i] = ui.text("—", 34, ui.p.text, true);
            vr.addView(mv[i]);
            TextView u = ui.text(" " + HeroMetrics.unit(id), 15, ui.p.textDim, false);
            u.setPadding(0, 0, 0, ui.dp(4));
            vr.addView(u);
            box.addView(vr);
            if (!"speed".equals(id)) {   // como na referência: "0 km/h" sem rótulo
                TextView lb = ui.label(HeroMetrics.label(id));
                lb.setGravity(Gravity.CENTER_HORIZONTAL);
                box.addView(lb, ui.matchW());
            }
            mt[i] = ui.text(br.os308.shell.vehicle.HeroProvenance.NONE, UiTokens.FONT_NOTE, ui.p.textDim, false);   // fonte/estado de ESTA métrica (C10: 10 -> 12 sp)
            mt[i].setGravity(Gravity.CENTER_HORIZONTAL);
            mt[i].setMaxLines(2);   // estado vem primeiro; 2 linhas evitam cortar a fonte
            mt[i].setEllipsize(android.text.TextUtils.TruncateAt.END);
            if (BuildConfig.IS_LAUNCHER) mt[i].setVisibility(View.GONE);   // Launcher (vc27 validada no carro): layout original, sem linha de proveniência
            box.addView(mt[i], ui.matchW());
            metrics.addView(box, Ui.weight(1));
        }
        left.addView(metrics, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(BuildConfig.IS_LAUNCHER ? 76 : 104)));   // 104 só na Eval (proveniência)
        root.addView(left, ui.margins(Ui.weight(1.55f), 8, 0, 14, 0));

        // ---- cartões da direita, na ordem do tema
        music = new MusicCard(ui, false, true);
        music.view.setPadding(music.view.getPaddingLeft(), ui.dp(8), music.view.getPaddingRight(), ui.dp(8));
        LinearLayout right = ui.col();
        cards = right;
        boolean first = true;
        for (String id : th.homeCards) {
            View card = "nav".equals(id) ? (navCardView = navCard()) : "media".equals(id) ? music.view : autoCard();
            float w = "nav".equals(id) ? wNav : "media".equals(id) ? wMedia : wAa;
            LinearLayout.LayoutParams lp = ui.margins(Ui.vweight(w), 0, first ? 0 : 10, 0, 0);
            if ("nav".equals(id) && th.fontScale > 1.05f) { wNav = 0f; card.setVisibility(View.GONE); }   // fonte grande: a altura vai para mídia e Android Auto; o Mapa segue no dock
            right.addView(card, lp);
            first = false;
        }
        tripCard = tripCard();
        int tripHeight = ui.dp(92 * Math.max(1f, th.fontScale));
        right.addView(tripCard, ui.margins(new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, tripHeight), 0, 10, 0, 0));
        strip = ui.row();   // atalhos configuráveis (Ajustes > Atalhos); lista vazia esconde a faixa
        right.addView(strip, ui.margins(new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(60)), 0, 10, 0, 0));
        refreshShortcuts();
        root.addView(right, Ui.weight(1));
        applyLogo();
        return root;
    }

    // ------------------------------------------------------------------ Textos do layout compacto (V3)

    /** Rótulo da métrica no V2 (spec: consumo, arrefecimento, viagem; "Viagem (OEM)" = Trip do carro, não "desde a partida"). */
    static String v2Label(String id) {
        switch (id) {
            case "coolant": return "Arrefecimento";
            case "trip": return "Viagem (OEM)";
            default: return HeroMetrics.label(id);
        }
    }

    private final String[] legendLabel = new String[MAXM], legendTag = new String[MAXM], legendText = new String[MAXM];

    /** Legenda de uma linha da métrica secundária do V2: "Autonomia · Carro · provável" (só remonta a string quando a origem muda). */
    private String legend(int i, String tag) {
        if (legendText[i] == null || !tag.equals(legendTag[i])) {
            legendTag[i] = tag;
            legendText[i] = tag.isEmpty() ? legendLabel[i] : legendLabel[i] + " · " + tag;
        }
        return legendText[i];
    }

    // ------------------------------------------------------------------ Cockpit V3 (Home de 3 colunas: velocidade/ECO | carro | Android Auto/viagem)
    // O layout "Cockpit V2" salvo na central renderiza esta Home (decisão do arquiteto 2026-12-11); o Clássico segue idêntico. A árvore de views mora
    // em CockpitV3Layout; aqui ficam só os dados: velocidade/autonomia (BoardModel), carroceria (VehicleBodyState), ECO (EcoWeekly, mesma
    // referência da tela de 7 dias) e "Minha viagem" (TripNowSource/TripNowPresenter, formatador único).
    private CockpitV3Layout v3;
    private SpeedArcView arc;
    private EcoLeafView ecoLeaf;
    private TextView ecoHeadline, ecoOrigin;
    private View ecoPanel;
    /** m.state do último modelo ECO (estado EXIBIDO, depois da histerese): "MELHOR", "NA REFERÊNCIA", "PIOR"... Lido pelos testes visuais (R2-05/06/07). */
    private String ecoStateName = "";
    private int ecoColor;
    private boolean ecoColorSet;
    private final br.os308.shell.vehicle.EcoWeekly.Display ecoDisplay = new br.os308.shell.vehicle.EcoWeekly.Display();
    private volatile br.os308.shell.vehicle.DailyEconomy.WeekRef baseline;
    private long baseVer = Long.MIN_VALUE, baseLedgerVer = Long.MIN_VALUE;
    private boolean baseWorld;   // mundo (simulado?) da última referência montada
    private int baseDay = -1;
    private boolean baseBusy;
    private static java.util.concurrent.ExecutorService baseBg;
    private final br.os308.shell.vehicle.TripNowSource tripNow = br.os308.shell.vehicle.TripNowSource.withSharedExecutor();
    private long tripNowAtMono;   // throttle de 1 s da viagem/ECO (o teste visual o congela com Long.MAX_VALUE)
    private boolean ecoDemoWas;
    // Cartão do AA como controle da fonte em execução (V3): o hub publica a fonte; a decisão é br.os308.shell.media.HomeMediaCardMode
    private br.os308.shell.media.MediaHub.NowPlaying lastNp;
    private br.os308.shell.media.HomeMediaCardMode.Mode srcMode = br.os308.shell.media.HomeMediaCardMode.Mode.AA;
    private String srcTitle = "", srcSub = "", pkgCached, pkgLabel = "";
    private final br.os308.shell.media.MediaHub.Listener mediaListener = np -> { lastNp = np; updateSource(); };
    private final Runnable demoApply = () -> {
        if (!shown || aaCard == null) return;
        aaCard.setDemo(demo() ? br.os308.shell.core.DemoState.media() : null);   // faixa SIMULADA do menu de demonstração; null = estado real
        updateAutoState();
        tripNowAtMono = 0;   // viagem/ECO da demonstração entram já (sem esperar o throttle de 1 s)
        VehicleSnapshot ls = VehicleApi.get().last();
        if (ls != null) onVehicle(ls);
    };
    private final br.os308.shell.core.DemoState.Listener demoListener = () -> uiHandler.post(demoApply);

    private View buildV3() {
        ThemeSpec th = ui.theme;
        metricIds = new String[] {"speed", "range"};
        v3 = new CockpitV3Layout(ui, th, new CockpitV3Layout.Nav() {
            @Override public void profiles() { host.show("profiles"); }
            @Override public void car() { host.show("trip"); }
            @Override public void tripCost() { host.show("tripcost"); }
        }, aaActions(), callActions(), msgActions());
        mv[0] = v3.speedNum;
        mt[0] = v3.speedTag;
        mv[1] = v3.rangeNum;
        legendLabel[1] = v2Label("range");
        mt[1] = v3.rangeLegend;
        Ui.setTextIfChanged(mt[1], legend(1, br.os308.shell.vehicle.HeroProvenance.NONE));
        arc = v3.arc;
        ecoLeaf = v3.ecoLeaf;
        ecoHeadline = v3.ecoHeadline;
        ecoOrigin = v3.ecoOrigin;
        ecoPanel = v3.ecoPanel;
        greet = v3.stage.greet;
        alert = v3.stage.alert;
        alertSub = v3.stage.alertSub;
        watchAlertSub();   // UX-09: mesma proteção da 2ª linha no painel de aberturas do palco (base 14 sp)
        lightsChip = v3.stage.lightsChip;
        lightsTone = null;   // chip novo: reaplica o fundo na 1ª atualização
        // C15: atalho Registrar falha no painel de alertas do palco (o lugar reservado do layout Clássico, sem redesenhar a Home)
        android.view.ViewGroup stagePanel = (android.view.ViewGroup) v3.stage.lightsChip.getParent();
        TextView failure = br.os308.shell.screens.diag.BlackBoxScreen.failureChip(host, ui);
        failure.setText("Anotar\nfalha");   // ação com nome (só o "⚠" parecia alerta ativo); a descrição "Registrar falha" continua
        failure.setSingleLine(false);
        ui.scaleText(failure, UiTokens.DRIVE_FONT_NOTE);
        failure.setMinHeight(ui.dp(UiTokens.DRIVE_TOUCH));
        failure.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        failure.setMinWidth(ui.dp(UiTokens.DRIVE_TOUCH));
        stagePanel.setPadding(ui.dp(12), ui.dp(8), ui.dp(8), ui.dp(8));   // devolve ao título das portas a largura que o rótulo ocupa
        stagePanel.addView(failure, ui.margins(ui.wrap(), 8, 0, 0, 0));
        // UX-05: chip discreto de falha OBD/Bluetooth ao lado dos avisos existentes; toque abre Conexões
        stagePanel.addView(alertChip = alertChipView(), ui.margins(ui.wrap(), 8, 0, 0, 0));
        // C24 item 2: chip do diário (manutenção) ao lado dos avisos; toque abre Manutenção
        stagePanel.addView(diaryChip = diaryChipView(), ui.margins(ui.wrap(), 8, 0, 0, 0));
        hero = v3.stage.hero();
        aaCard = v3.aaCard;
        callCard = v3.callCard;
        aaCard.setNavLine(false);   // o palco do carro já mostra a orientação
        v3.stage.setOnNavigationClick(v -> {   // mesmo caminho do dock Navegação: AA dividido se há sessão viva (ré/chamada: o gate do setAaMode)
            br.os308.shell.projection.EmbeddedAaProjection e = br.os308.shell.projection.ProjectionHub.get(host, host.prefs()).activeEmbedded();
            if (e != null && e.sessionLive()) host.setAaMode(br.os308.shell.projection.AaMode.SPLIT);
        });
        cards = v3.root;   // entrada em cascata das 3 colunas (modo condução: sem animação)
        bindEcoModel(br.os308.shell.widget.EcoPanelPresenter.ofWeekly(null, null, false));
        return v3.root;
    }

    /** Menu de demonstração ativo (só flavor eval): mídia, viagem e referência ECO SIMULADAS em memória; fora dele tudo é real. */
    private static boolean demo() { return BuildConfig.SIM_PANEL && br.os308.shell.core.DemoState.active(); }

    /** Demonstração com movimento leve (DemoState.lightMotion) ou "efeitos leves" do usuário: nada anima na Home. */
    private boolean lightMotion() { return br.os308.shell.core.Motion.light() || (demo() && br.os308.shell.core.DemoState.lightMotion()); }

    /** "Minha viagem" + ECO (1 Hz): o gravador (MyTripRecorder) é o mesmo da tela Viagens; ECO = EcoWeekly.evaluate com a referência semanal. */
    private void bindTripNow(br.os308.shell.vehicle.BoardModel board, br.os308.shell.vehicle.MyTrip cur, boolean simulated) {
        if (v3 == null) return;
        long mono = android.os.SystemClock.elapsedRealtime();
        if (tripNowAtMono != 0 && mono - tripNowAtMono < 1000) return;
        tripNowAtMono = mono;
        // demonstração: viagem aberta SIMULADA (DemoTripState, só memória) no lugar do gravador; a referência entra em bindEco
        br.os308.shell.vehicle.MyTrip demoTrip = demo() ? br.os308.shell.vehicle.DemoTripState.openTrip() : null;
        if (demoTrip != null) { cur = demoTrip; simulated = true; }
        int ver = br.os308.shell.vehicle.CalibrationLedger.version(host.prefs());
        if (ver != ledgerVer) { ledger = br.os308.shell.vehicle.CalibrationLedger.entries(host.prefs()); ledgerVer = ver; }
        br.os308.shell.vehicle.BoardModel.Reading sp = board.reading(br.os308.shell.vehicle.BoardModel.Metric.SPEED);
        long age = sp.value != null && sp.ageMs >= 0 ? sp.ageMs : -1;   // sem leitura de velocidade = frescor desconhecido (vencido), nunca "agora"
        v3.bindTrip(tripNow.model(cur, age, host.prefs(), br.os308.shell.vehicle.MyTripService.get().repo(),
                HeroMetrics.rangePresenter(board, mono), simulated, System.currentTimeMillis()));
        bindEco(tripNow.lastCurrent(), simulated, mono);
    }

    /** ECO: EcoWeekly.evaluate (referência = a da tela de 7 dias) -> apresentador puro -> views (texto só se mudou). */
    private void bindEco(br.os308.shell.vehicle.TripStats.Current tc, boolean simulated, long mono) {
        if (ecoLeaf == null) return;
        br.os308.shell.vehicle.DailyEconomy.WeekRef demoRef = demo() ? br.os308.shell.vehicle.DemoTripState.weekRef() : null;
        if (demoRef != null != ecoDemoWas) { ecoDemoWas = demoRef != null; ecoDisplay.reset(); }   // trocou de mundo: zera a histerese
        if (demoRef == null) refreshBaseline(simulated);   // referência real intacta: a demonstração nunca a sobrescreve
        bindEcoModel(br.os308.shell.widget.EcoPanelPresenter.ofWeekly(
                ecoDisplay.update(br.os308.shell.vehicle.EcoWeekly.evaluate(tc, demoRef != null ? demoRef : baseline, simulated)), tc, simulated));
    }

    /**
     * Semáforo da folha ECO (pedido do usuário, 2026-12-15): melhor que a média = verde ({@code ok}), na média = amarelo
     * ({@code warn}), pior = vermelho ({@code bad}); sem referência/aguardando/confiança baixa = neutro (nunca verde).
     */
    static int ecoColor(br.os308.shell.widget.EcoPanelPresenter.Tone tone, br.os308.shell.core.Palette p) {
        if (tone == null) return p.textDim;
        switch (tone) {
            case GOOD: return p.ok;
            case NORMAL: return p.warn;
            case WARN: return p.bad;
            default: return p.textDim;
        }
    }

    /** Aplica um modelo ECO: folha (forma = estado, a cor nunca é o único canal), texto grande (headline) e 1 linha de origem. */
    private void bindEcoModel(br.os308.shell.widget.EcoPanelPresenter.Model m) {
        int color = ecoColor(m.tone, ui.p);
        ecoLeaf.set(EcoLeafView.Mode.valueOf(m.shape.name()), color, m.valueKey);
        ecoStateName = m.state;
        Ui.setTextIfChanged(ecoHeadline, m.headline);
        if (!ecoColorSet || ecoColor != color) { ecoColor = color; ecoColorSet = true; ecoHeadline.setTextColor(color); }
        Ui.setTextIfChanged(ecoOrigin, m.origin);
        ui.markSim(ecoOrigin, ui.p.textDim);
        ecoPanel.setContentDescription(m.description);
    }

    /** Referência semanal (DailyEconomy.baseline): lida do banco FORA da thread principal; refeita só quando muda a versão do histórico, o livro de calibração ou o dia. */
    private void refreshBaseline(final boolean simulatedWorld) {
        br.os308.shell.vehicle.TripRepository repo = br.os308.shell.vehicle.MyTripService.get().repo();
        if (repo == null || baseBusy) return;
        // VC42 E1: a referência é do MESMO mundo da viagem atual (real×real, simulado×simulado); trocou o mundo = refaz e zera a histerese.
        // (baseline injetada pelo teste visual já traz o mundo; sem baseline vale o mundo usado no último build)
        boolean worldChanged = baseline != null ? baseline.simulated != simulatedWorld : baseVer != Long.MIN_VALUE && baseWorld != simulatedWorld;
        if (worldChanged) { ecoDisplay.reset(); baseVer = Long.MIN_VALUE; }
        final long ver = repo.version();
        java.util.Calendar cal = java.util.Calendar.getInstance();
        final int day = cal.get(java.util.Calendar.YEAR) * 400 + cal.get(java.util.Calendar.DAY_OF_YEAR);
        if (ver == baseVer && day == baseDay && ledgerVer == baseLedgerVer) return;
        baseBusy = true;
        final long lv = ledgerVer;
        final java.util.List<br.os308.shell.vehicle.CalibrationLedger.Entry> led = ledger;
        synchronized (HomeScreen.class) {
            if (baseBg == null) baseBg = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "home-eco-baseline");
                t.setDaemon(true);
                return t;
            });
        }
        baseBg.execute(() -> {
            br.os308.shell.vehicle.DailyEconomy.WeekRef b = null;
            try {
                b = br.os308.shell.vehicle.DailyEconomy.build(repo.listClosed(), System.currentTimeMillis(), java.util.TimeZone.getDefault(), led,
                        br.os308.shell.vehicle.EcoPolicy.DEFAULT, simulatedWorld).weekRef;
            } catch (RuntimeException e) {
                b = null;   // histórico ilegível: sem referência (SEM_HISTORICO), nunca número inventado
            }
            final br.os308.shell.vehicle.DailyEconomy.WeekRef fb = b;
            uiHandler.post(() -> { baseline = fb; baseWorld = simulatedWorld; baseVer = ver; baseDay = day; baseLedgerVer = lv; baseBusy = false; });
        });
    }

    private View navCard() {
        FrameLayout f = new FrameLayout(ui.ctx());
        f.setBackground(ui.cardBg(ui.p.surface));
        f.setClipToOutline(true);
        f.addView(new MapDecorView(ui.ctx(), ui.p), Ui.fill());
        TextView b = ui.text("Navegar", 22, ui.onPrimary(), true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(ui.primaryBg(26));
        b.setClickable(true);
        b.setOnClickListener(v -> host.show("nav"));
        b.setCompoundDrawablesWithIntrinsicBounds(new Icon(Icon.Kind.NAV, ui.onPrimary()), null, null, null);
        b.setCompoundDrawablePadding(ui.dp(10));
        b.setPadding(ui.dp(28), 0, ui.dp(28), 0);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewWrap.WRAP, ui.dp(48), Gravity.CENTER);
        f.addView(b, lp);
        return f;
    }

    private View tripCard;
    private LightsChip.Tone lightsTone;   // tom cujo fundo do chip de faróis já foi aplicado
    private TextView tripState, tripCoverage, tripKm, tripDur;
    private br.os308.shell.widget.StateLine tripEmpty;
    private View tripVals;
    private final br.os308.shell.widget.LiveDebounce[] heroLive = {new br.os308.shell.widget.LiveDebounce(2000, 1000), new br.os308.shell.widget.LiveDebounce(2000, 1000),
            new br.os308.shell.widget.LiveDebounce(2000, 1000), new br.os308.shell.widget.LiveDebounce(2000, 1000), new br.os308.shell.widget.LiveDebounce(2000, 1000)};
    private final String[] heroLast = new String[MAXM];
    private final String[] heroTagLast = new String[MAXM];
    private boolean speedShown;   // o número de velocidade exibido não é "—"

    /** "Minha viagem" na Home (emulador aprovado 2026-12-06): estado, km, duração e Detalhes (abre Carro > Viagens > Viagem atual). */
    private View tripCard() {
        LinearLayout c = ui.row();
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setBackground(ui.cardBg(ui.p.surface));
        c.setPadding(ui.dp(14), ui.dp(4), ui.dp(8), ui.dp(4));
        LinearLayout t = ui.col();
        TextView title = ui.text("Minha viagem", 16, ui.p.text, true);
        title.setSingleLine(true);
        t.addView(title);
        tripState = ui.text("Sem dado", 18, ui.p.text, true);
        tripState.setSingleLine(true);
        t.addView(tripState);
        tripCoverage = ui.text("Cobertura desconhecida", 18, ui.p.textDim, true);
        tripCoverage.setMaxLines(2);
        t.addView(tripCoverage);
        tripEmpty = new br.os308.shell.widget.StateLine(ui).compact();
        tripEmpty.setVisibility(View.GONE);
        t.addView(tripEmpty);
        c.addView(t, Ui.weight(1f));
        LinearLayout vals = ui.col();   // km em destaque, duração embaixo (1024x600: cabe ao lado do título sem quebrar)
        vals.setGravity(Gravity.END);
        tripVals = vals;
        tripKm = ui.text("—", 20, ui.p.text, true);
        tripKm.setSingleLine(true);
        vals.addView(tripKm);
        tripDur = ui.label("—");
        tripDur.setTextSize(16);
        tripDur.setSingleLine(true);
        vals.addView(tripDur);
        c.addView(vals, ui.margins(ui.wrap(), 6, 0, 8, 0));
        TextView b = ui.button("Detalhes", false, v -> { HistoryScreen.requestCurrent(); host.show("history"); });
        b.setTextSize(15);
        b.setPadding(ui.dp(4), 0, ui.dp(4), 0);
        c.addView(b, new LinearLayout.LayoutParams(ui.dp(90), ui.dp(48)));
        return c;
    }

    private void bindTripCard(br.os308.shell.vehicle.MyTrip t, br.os308.shell.vehicle.MyTripRecorder rec) {
        if (tripState == null) return;
        boolean none = t == null;
        tripState.setVisibility(none ? View.GONE : View.VISIBLE);
        tripCoverage.setVisibility(none ? View.GONE : View.VISIBLE);
        tripVals.setVisibility(none ? View.GONE : View.VISIBLE);
        tripEmpty.setVisibility(none ? View.VISIBLE : View.GONE);
        if (none) {
            if (rec == null) tripEmpty.set(br.os308.shell.widget.StateLine.Variant.UNAVAILABLE, "Sem viagem em andamento", "Histórico indisponível");
            else tripEmpty.set(br.os308.shell.widget.StateLine.Variant.EMPTY, "Sem viagem em andamento", "Aguardando início da viagem");
            Ui.setTextIfChanged(tripKm, "—");
            Ui.setTextIfChanged(tripDur, "—");
            return;
        }
        // mesmo MyTrip em distância, duração e marcas (TripPresenter: igual ao Histórico e à coluna do AA)
        br.os308.shell.widget.TripPresenter.MyTripView v = br.os308.shell.widget.TripPresenter.myTrip(t);
        Ui.setTextIfChanged(tripState, v.fuelBasis);
        Ui.setTextIfChanged(tripCoverage, "Cobertura " + v.coverageState.toLowerCase(java.util.Locale.ROOT));
        int qualityColor = v.legacy || v.partial || v.avgMark == br.os308.shell.widget.TripPresenter.Mark.UNAVAILABLE ? ui.p.warn : ui.p.ok;
        tripState.setTextColor(qualityColor);
        tripCoverage.setTextColor(qualityColor);
        Ui.setTextIfChanged(tripKm, v.distance);
        Ui.setTextIfChanged(tripDur, v.duration);
    }

    /**
     * Cartão do Android Auto (0.6.0). Sem sessão: estado e atalho para a tela Auto (campo 2026-12-04: abrir o HUR daqui roubava o USB
     * do motor embutido; o cartão abre a tela Auto do 308 OS). Com sessão (minimizada): navegação, mídia e Dividir/Abrir.
     */
    private View autoCard() {
        aaCard = new br.os308.shell.widget.AaHomeCard(ui, aaActions());
        aaCard.setOneLineIdle(true);
        return aaCard.view();
    }

    private br.os308.shell.widget.AaHomeCard.Actions aaActions() {
        return new br.os308.shell.widget.AaHomeCard.Actions() {
            @Override public void openAuto() { host.show("auto"); }
            @Override public void split() { host.setAaMode(br.os308.shell.projection.AaMode.SPLIT); }
            @Override public void open() { host.setAaMode(br.os308.shell.projection.AaMode.FULL); }
        };
    }

    /**
     * C19: atender/recusar pelos comandos Bluetooth EXISTENTES ({@code NwdMediaControl.btAnswer/btHangup}, ADR-008: o
     * Shell só escreve em hardware por serviço da NWD). O cartão só mostra os botões quando o Bluetooth confirma a
     * chamada — sem confirmação ele exibe "atenda no Android Auto".
     */
    private br.os308.shell.widget.CallCard.Actions callActions() {
        return new br.os308.shell.widget.CallCard.Actions() {
            @Override public void answer() { br.os308.shell.media.MediaHub.get(host).control().btAnswer(); }
            @Override public void hangup() { br.os308.shell.media.MediaHub.get(host).control().btHangup(); }
        };
    }

    // ---- C14/C15/C16: cartão do WhatsApp (só no V3). Ponte desligada = nada aqui roda nem agenda. Nome, número e texto de mensagem
    // nunca vão para log, caixa-preta ou exportação: ficam em memória (MessageInbox) e na view. ----
    private long msgSeq = -1;
    private boolean tripOverride, callShown, pendingListen;
    private long pendingListenAt;
    private br.os308.shell.widget.MessageCardModel.Notice msgNotice = br.os308.shell.widget.MessageCardModel.Notice.NONE;
    private long msgNoticeAt;
    private java.util.List<String> msgReplies = java.util.Collections.emptyList();
    private br.os308.shell.widget.MessageCardModel.Ui msgUi = br.os308.shell.widget.MessageCardModel.Ui.HIDDEN;
    private static final long MSG_RECHECK_MS = 1_000L, NOTICE_MS = 6_000L, LISTEN_WAIT_MS = 4_000L, VOICE_KEY_DELAY_MS = 800L;
    private final Runnable msgTick = new Runnable() {
        @Override public void run() {
            updateMessage();
            if (shown && host.prefs().phoneLinkEnabled()) uiHandler.postDelayed(this, MSG_RECHECK_MS);
        }
    };
    private final Runnable pendingListenTick = () -> { if (pendingListen) listenNow(); };
    private final Runnable voiceKeyTick = () -> {
        br.os308.shell.projection.EmbeddedAaProjection emb = br.os308.shell.projection.ProjectionHub.get(host, host.prefs()).activeEmbedded();
        if (emb != null) emb.sendKey(android.view.KeyEvent.KEYCODE_VOICE_ASSIST);   // rota de tecla que o motor já tem (AaEngineService.doKey -> assistente)
    };

    private br.os308.shell.widget.MessageCard.Actions msgActions() {
        return new br.os308.shell.widget.MessageCard.Actions() {
            @Override public void listen() { listenNow(); }
            @Override public void reply(int index) { replyNow(index); }
            @Override public void voiceReply() { voiceReplyNow(); }
            @Override public void showTrip() { tripOverride = true; updateMessage(); }   // "Viagem ›": a viagem volta na hora; mensagem nova traz o cartão de volta
        };
    }

    private void msgOnShow() {
        tripOverride = false;
        pendingListen = false;
        msgNotice = br.os308.shell.widget.MessageCardModel.Notice.NONE;
        br.os308.shell.core.Prefs pr = host.prefs();
        if (!pr.phoneLinkEnabled()) return;
        msgSeq = PhoneLinkService.inbox().announceSeq();   // o que já chegou antes não é lido sozinho ao abrir a Home
        msgReplies = br.os308.shell.link.PhoneScreenModel.replies(pr);
        uiHandler.removeCallbacks(msgTick);
        uiHandler.postDelayed(msgTick, MSG_RECHECK_MS);
    }

    private boolean reversingNow() {
        VehicleSnapshot ls = VehicleApi.get().last();
        VehicleSnapshot b = ls == null ? null : VehicleApi.get().bodyOr(ls);
        return b != null && Boolean.TRUE.equals(b.reverse);
    }

    private void updateMessage() {
        if (v3 == null) return;
        br.os308.shell.core.Prefs pr = host.prefs();
        if (!pr.phoneLinkEnabled()) { msgUi = br.os308.shell.widget.MessageCardModel.Ui.HIDDEN; v3.bindMessage(null); return; }
        long mono = android.os.SystemClock.elapsedRealtime();
        br.os308.shell.link.MessageInbox inbox = PhoneLinkService.inbox();
        boolean reversing = reversingNow();
        br.os308.shell.vehicle.BoardModel bm = br.os308.shell.vehicle.BoardFeed.get().model();
        br.os308.shell.vehicle.BoardModel.Reading sp = bm.readingAt(br.os308.shell.vehicle.BoardModel.Metric.SPEED, mono);
        boolean live = sp.state == br.os308.shell.vehicle.BoardModel.State.LIVE && sp.value != null;
        // frescor de 3 s: idade do dado + tempo desde o último update do modelo (readingAt só rebaixa depois do TTL da fonte, que é maior);
        // o msgTick de 1 s derruba o texto mesmo sem snapshot novo (feed congelado em 0 km/h não mantém o texto aberto)
        br.os308.shell.link.MessageCardPolicy.Level level = br.os308.shell.widget.MessageCardModel.level(reversing, callShown,
                live ? sp.value : null, sp.ageMs, bm.sinceUpdate(mono), sp.isSimulated(), br.os308.shell.link.PhoneScreenModel.textParked(pr));
        br.os308.shell.link.MessageSpeaker speaker = br.os308.shell.link.MessageSpeaker.peek();
        if (speaker != null && (reversing || callShown) && speaker.speaking()) speaker.interrupt();   // chamada e ré interrompem a leitura

        long seq = inbox.announceSeq();
        if (seq != msgSeq) {   // mensagem nova (não repetida, não silenciada): a viagem cede o lugar e, se ligado, lê sozinho
            msgSeq = seq;
            tripOverride = false;
            msgReplies = br.os308.shell.link.PhoneScreenModel.replies(pr);
            if (br.os308.shell.link.PhoneScreenModel.voice(pr)
                    && br.os308.shell.link.MessageCardPolicy.canSpeak(reversing, callShown, false, true)) {
                java.util.List<br.os308.shell.link.MessageInbox.Chat> cs = inbox.chats(mono);
                if (!cs.isEmpty()) speakChat(cs.get(0), false);
            }
        }
        if (msgNotice != br.os308.shell.widget.MessageCardModel.Notice.NONE && msgNotice != br.os308.shell.widget.MessageCardModel.Notice.SENDING
                && mono - msgNoticeAt > NOTICE_MS) msgNotice = br.os308.shell.widget.MessageCardModel.Notice.NONE;
        if (pendingListen && mono - pendingListenAt > LISTEN_WAIT_MS) pendingListen = false;
        speaker = br.os308.shell.link.MessageSpeaker.peek();
        msgUi = callShown || tripOverride ? br.os308.shell.widget.MessageCardModel.Ui.HIDDEN
                : br.os308.shell.widget.MessageCardModel.build(inbox.chats(mono), mono, level, false, msgNotice, msgReplies,
                        speaker != null && speaker.missing(), speaker != null && speaker.speaking());
        v3.bindMessage(msgUi);
    }

    /** Lê a conversa em foco. Voz pronta: fala. Medida e sem pt-BR (D2): abre o Android Auto. Ainda medindo: espera até 4 s. */
    private void listenNow() {
        br.os308.shell.link.MessageSpeaker sp = br.os308.shell.link.MessageSpeaker.get(host);
        if (sp.speaking()) { pendingListen = false; sp.interrupt(); updateMessage(); return; }   // segundo toque = parar
        long mono = android.os.SystemClock.elapsedRealtime();
        java.util.List<br.os308.shell.link.MessageInbox.Chat> cs = PhoneLinkService.inbox().chats(mono);
        if (cs.isEmpty() || !br.os308.shell.link.MessageCardPolicy.canSpeak(reversingNow(), callShown, true, false)) { pendingListen = false; return; }
        if (sp.voice() == br.os308.shell.link.MessageSpeaker.Voice.NAO_MEDIDA) sp.probe();
        if (sp.missing()) { pendingListen = false; host.setAaMode(br.os308.shell.projection.AaMode.FULL); updateMessage(); return; }
        if (!sp.usable()) {   // motor de voz ainda subindo
            if (!pendingListen) { pendingListen = true; pendingListenAt = mono; }
            uiHandler.removeCallbacks(pendingListenTick);
            uiHandler.postDelayed(pendingListenTick, 500L);
            return;
        }
        pendingListen = false;
        speakChat(cs.get(0), true);
        updateMessage();
    }

    private void speakChat(br.os308.shell.link.MessageInbox.Chat c, boolean tapped) {
        br.os308.shell.link.MessageSpeaker sp = br.os308.shell.link.MessageSpeaker.get(host);
        if (sp.voice() == br.os308.shell.link.MessageSpeaker.Voice.NAO_MEDIDA) sp.probe();
        if (sp.usable()) sp.speak(br.os308.shell.link.MessageCardPolicy.spoken(c));   // leitura automática com o motor ainda subindo: perde, nunca insiste
    }

    private void setNotice(br.os308.shell.widget.MessageCardModel.Notice n) {
        msgNotice = n;
        msgNoticeAt = android.os.SystemClock.elapsedRealtime();
        if (shown) updateMessage();
    }

    /** Resposta pronta: o id vale uma vez (segundo toque não envia) e só diz "Enviada ao celular" quando o pacote saiu. */
    private void replyNow(int index) {
        br.os308.shell.widget.MessageCardModel.Ui m = msgUi;
        if (!m.hasChat() || !m.repliesEnabled || index < 0 || index >= m.quick.length) return;
        br.os308.shell.link.LinkDriver d = PhoneLinkService.driver();
        if (d == null) { setNotice(br.os308.shell.widget.MessageCardModel.Notice.NO_LINK); return; }
        br.os308.shell.link.LinkDriver.Reply r = d.replyAsync(m.chatId, m.quick[index], sent -> uiHandler.post(() ->
                setNotice(sent ? br.os308.shell.widget.MessageCardModel.Notice.SENT : br.os308.shell.widget.MessageCardModel.Notice.FAILED)));
        if (r == br.os308.shell.link.LinkDriver.Reply.ENVIANDO) setNotice(br.os308.shell.widget.MessageCardModel.Notice.SENDING);
        else if (r == br.os308.shell.link.LinkDriver.Reply.SEM_ENLACE) setNotice(br.os308.shell.widget.MessageCardModel.Notice.NO_LINK);
        else updateMessage();   // SEM_ID: já usada; os botões ficam desabilitados até chegar mensagem nova
    }

    /** "Responder por voz": Android Auto em tela cheia e o assistente pela rota de tecla do motor. A central não reconhece voz. */
    private void voiceReplyNow() {
        host.setAaMode(br.os308.shell.projection.AaMode.FULL);
        uiHandler.removeCallbacks(voiceKeyTick);
        uiHandler.postDelayed(voiceKeyTick, VOICE_KEY_DELAY_MS);
    }

    /**
     * Com sessão viva o cartão do AA ganha altura (navegação + mídia + botões >= 48 dp, ~170 dp a 1024x600), o cartão decorativo do
     * mapa some e o do player encolhe; sem sessão tudo volta ao padrão do tema.
     */
    private void applyAaWeights(boolean live) {
        setWeight(aaCard.view(), live ? 1.7f : wAa);
        if (navCardView != null) { setWeight(navCardView, live ? 0f : wNav); navCardView.setVisibility(live || wNav == 0f ? View.GONE : View.VISIBLE); }
        if (music != null) { setWeight(music.view, live ? 0f : wMedia); music.view.setVisibility(live ? View.GONE : View.VISIBLE); }   // AA ao vivo: a mídia já está no cartão do AA (emulador aprovado)
    }

    private static void setWeight(View v, float w) {
        android.view.ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp instanceof LinearLayout.LayoutParams && ((LinearLayout.LayoutParams) lp).weight != w) {
            ((LinearLayout.LayoutParams) lp).weight = w;
            v.setLayoutParams(lp);
        }
    }

    /** Recria a faixa de atalhos a partir da preferência (apps desinstalados são ignorados). */
    private void refreshShortcuts() {
        if (strip == null) return;   // V3 não tem faixa de atalhos
        java.util.List<String> ids = host.prefs().shortcuts();
        if (!shortcutsDrawn.changed(new java.util.ArrayList<>(ids))) return;   // F18: reexibição não consulta o PackageManager
        strip.removeAllViews();
        int cap = Integer.MAX_VALUE;
        int n = 0;
        android.content.pm.PackageManager pm = host.getPackageManager();
        int added = 0;
        boolean missing = false;
        for (String id : ids) {
            if (added >= cap) break;
            String label;
            View.OnClickListener go;
            final String target = br.os308.shell.core.Shortcuts.target(id);
            if (br.os308.shell.core.Shortcuts.isApp(id)) {
                try { label = pm.getApplicationLabel(pm.getApplicationInfo(target, 0)).toString(); } catch (Exception e) { missing = true; continue; }
                go = v -> Apps.launch(host, target);
            } else {
                label = br.os308.shell.core.Shortcuts.screenLabel(target);
                go = v -> host.show(target);
            }
            TextView b = ui.button(label, false, go);
            ui.scaleText(b, label.length() > 9 ? 14 : 16);   // rótulo longo (ex.: Manutenção) cabe sem cortar
            b.setMaxLines(2);
            b.setEllipsize(android.text.TextUtils.TruncateAt.END);
            b.setPadding(ui.dp(2), ui.dp(6), ui.dp(2), ui.dp(6));
            strip.addView(b, ui.margins(Ui.weight(1), n == 0 ? 0 : 8, 0, 0, 0));
            n++;
            added++;
        }
        strip.setVisibility(n == 0 ? View.GONE : View.VISIBLE);
        if (missing) shortcutsDrawn.reset();
    }

    /**
     * Decide e aplica o modo do cartão (AA ou fonte em execução). Só no V3 (o Clássico já tem o cartão de mídia ao lado).
     * Fonte desconhecida/sem dados = AA. Barato: o cartão só repinta se algo mudou; sem alocação além do cache do rótulo do app.
     */
    private void updateSource() {
        if (v3 == null || aaCard == null) return;
        br.os308.shell.media.MediaHub.NowPlaying np = lastNp;
        br.os308.shell.media.HomeMediaCardMode.Mode m = np == null ? br.os308.shell.media.HomeMediaCardMode.Mode.AA
                : br.os308.shell.media.HomeMediaCardMode.fromPick(np.pick, np.playing, np.btControls,
                        br.os308.shell.media.MediaCommandRouter.shared().isAaPlaying(), srcMode);
        if (m == br.os308.shell.media.HomeMediaCardMode.Mode.AA) {
            srcMode = m;
            aaCard.setSource(m, null, null, null, false);
            return;
        }
        boolean live = np.pick != br.os308.shell.media.NwdMediaDecode.Pick.NONE;   // pausado sem metadados: mantém o último título
        if (live || m != srcMode) {
            srcTitle = np.title == null ? "" : np.title;
            srcSub = np.artist == null ? "" : np.artist;
            if (!live) { srcTitle = ""; srcSub = ""; }
        }
        srcMode = m;
        String label = "";
        if (m == br.os308.shell.media.HomeMediaCardMode.Mode.SESSION) label = appLabel(np.sessionPackage != null ? np.sessionPackage : np.app);
        boolean playing = live ? np.playing : false;
        aaCard.setSource(m, label, srcTitle, srcSub, playing);
    }

    private String appLabel(String pkg) {
        if (pkg == null) return "";
        if (pkg.equals(pkgCached)) return pkgLabel;
        pkgCached = pkg;
        try {
            android.content.pm.PackageManager pm = host.getPackageManager();
            pkgLabel = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (Exception e) {
            pkgLabel = "";
        }
        return pkgLabel;
    }

    private boolean hurInstalled() {
        if (hurInstalled == null) hurInstalled = Apps.installed(host, Apps.HUR);
        return hurInstalled;
    }

    private void updateAutoState() {
        if (aaCard == null || !shown) return;
        updateSource();   // antes do refresh: o estado do AA que chega agora já é desenhado no modo certo
        br.os308.shell.projection.EmbeddedAaProjection emb = br.os308.shell.projection.ProjectionHub.get(host, host.prefs()).activeEmbedded();
        aaCard.bind(emb);
        aaCard.setNotice(host.aaBlockNote());   // AA-01: motivo visível do bloqueio por ré/suspensão
        aaCard.refresh(emb != null ? UsbPhone.embeddedSubtitle(emb.state(), emb.detail(), UsbPresence.get(host).mode())
                : UsbPhone.subtitle(hurInstalled(), UsbPresence.get(host).mode()));
        if (v3 == null) applyAaWeights(aaCard.liveShown());   // V3: espaço do AA PERMANENTE (nada muda de tamanho quando o telefone conecta)
        updateNav(emb);
        updateCall(emb);
    }

    /**
     * C19: cartão de chamada (só no V3 — a coluna do mini-player). A fusão AA × Bluetooth em UMA chamada vem do backend
     * ({@code callUi}); a identidade do AA é o snapshot em memória do C18 ({@code PhoneStatus}), respeitando a chave
     * {@code PHONE_STATUS_ENABLED}: desligada, o cartão usa só o estado Bluetooth que já existe. Sem backend embutido
     * não há fonte nenhuma: sem cartão. Nome/número/foto nunca são logados. Main thread.
     */
    private void updateCall(br.os308.shell.projection.EmbeddedAaProjection emb) {
        if (v3 == null) return;
        br.os308.shell.widget.CallCardModel.Ui call = br.os308.shell.widget.CallCardModel.Ui.HIDDEN;
        if (emb != null) {
            AndroidAaEngine.PhoneStatus p = AndroidAaEngine.PhoneStatus.last();
            call = emb.callUi(br.os308.aaengine.EngineState.PHONE_STATUS_ENABLED, p.state, p.seconds, p.name, p.number, p.photoPath);
        }
        v3.bindCall(call);
        callShown = call.visible();
        updateMessage();   // C14: com chamada o cartão do WhatsApp cede (chamada > mensagem > viagem)
    }

    /**
     * Seta de manobra no palco (V3) e, nos dois layouts, o rearme da reavaliação enquanto há orientação (a linha do cartão Clássico também
     * vence por tempo). Só atualiza se o Model mudou; no eval a demonstração SIMULADA (fixa, já renderizada) substitui o real.
     */
    private void updateNav(br.os308.shell.projection.EmbeddedAaProjection emb) {
        uiHandler.removeCallbacks(navRecheck);
        br.os308.shell.navigation.NavigationUiPolicy.Model demoM = BuildConfig.SIM_PANEL ? br.os308.shell.core.DemoState.nav() : null;
        br.os308.shell.navigation.NavigationUiPolicy.Model m = demoM != null ? demoM
                : emb != null ? emb.navigationUi() : br.os308.shell.navigation.NavigationUiPolicy.Model.HIDDEN;
        if (v3 != null) v3.stage.setNavigation(m, !lightMotion());
        if (demoM == null && m.visible() && !m.stale) uiHandler.postDelayed(navRecheck, NAV_RECHECK_MS);
    }

    private void applyLogo() {
        if (logo == null) return;   // V2: o leão fica no topo do shell
        Bitmap b = BrandPack.get().logo(ui.p.dark);
        boolean on = ui.theme.logoHome && b != null;
        logo.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) logo.setImageBitmap(b);
    }

    @Override
    public void onShow() {
        if (music != null) music.attach();
        alertSampleAtMono = 0;   // UX-05: a primeira amostra do alerta entra já ao voltar para a Home
        refreshShortcuts();
        hero.onShow();
        if (entrance.take(host.driveActive())) {   // só na primeira exibição (F18) e nunca no modo condução
            Motion.enter(hero, -1, ui.dp(220));   // o carro entra deslizando
            Motion.cascade(cards, ui.dp(22));
        }
        shown = true;
        msgOnShow();
        ecoDisplay.reset();
        if (v3 != null) {   // mini-player e demonstração: ganchos de primeiro plano do AaHomeCard
            aaCard.setForeground(true);
            if (callCard != null) callCard.setForeground(true);
            if (BuildConfig.SIM_PANEL) br.os308.shell.core.DemoState.addListener(demoListener);
            aaCard.setDemo(demo() ? br.os308.shell.core.DemoState.media() : null);
            br.os308.shell.media.MediaHub.get(host).addListener(mediaListener);   // entrega o estado atual já (main thread)
        }
        uiHandler.postDelayed(usbAttach, Motion.AFTER_SWITCH_MS);   // F18: IPC fora do quadro da troca
        watched = br.os308.shell.projection.ProjectionHub.get(host, host.prefs()).activeEmbedded();
        if (watched != null) { watched.addListener(aaListener); watched.addInfoListener(infoTick); }   // cartão acompanha estado, mídia e navegação; removidos em onHide
        updateAutoState();   // o snapshot atual vem do MainActivity logo depois do onShow
    }

    @Override
    public void onHide() {
        if (music != null) music.detach();
        hero.onHide();
        Motion.reset(hero);
        if (cards != null) for (int i = 0; i < cards.getChildCount(); i++) Motion.reset(cards.getChildAt(i));   // cascata interrompida não segue escondida
        if (floor != null) floor.setSpeed(null);
        if (arc != null) arc.setSpeed(null);
        tripNowAtMono = 0;
        if (v3 != null) {   // nada anima fora de primeiro plano
            aaCard.setForeground(false);
            if (callCard != null) callCard.setForeground(false);
            br.os308.shell.core.DemoState.removeListener(demoListener);
            uiHandler.removeCallbacks(demoApply);
            br.os308.shell.media.MediaHub.get(host).removeListener(mediaListener);
            lastNp = null;
            srcMode = br.os308.shell.media.HomeMediaCardMode.Mode.AA;   // volta ao AA fora do primeiro plano (sem estado velho na próxima entrada)
            v3.stage.settle();
        }
        uiHandler.removeCallbacks(usbAttach);
        UsbPresence.get(host).detach(usbListener);
        shown = false;
        uiHandler.removeCallbacks(msgTick);
        uiHandler.removeCallbacks(pendingListenTick);
        uiHandler.removeCallbacks(autoStateTick);   // voiceKeyTick fica: "Responder por voz" troca de tela e ainda precisa mandar a tecla
        uiHandler.removeCallbacks(navRecheck);
        if (watched != null) { watched.removeListener(aaListener); watched.removeInfoListener(infoTick); watched = null; }
    }

    @Override
    public void onBrandChanged() {
        hero.refreshBrand();
        applyLogo();
    }

    @Override
    public void onVehicle(VehicleSnapshot s) {
        String who = host.prefs().profiles().active().name;
        Ui.setTextIfChanged(greet, br.os308.shell.core.Greeting.text(who, java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)));
        if (subtitle != null) {   // V2 não tem subtítulo: SIMULADO vai na pílula do topo, nas fontes das métricas, no ECO e na faixa de viagem
            String sub = ui.theme.text("home_title");
            Ui.setTextIfChanged(subtitle, s.simulated ? sub + " · " + ui.theme.text("sim_label") : sub);
        }
        VehicleSnapshot obd = br.os308.shell.vehicle.VehicleApi.get().lastObd();   // mix CAN + OBD
        long now = System.currentTimeMillis();
        br.os308.shell.vehicle.BoardModel board = br.os308.shell.vehicle.BoardFeed.get().model();   // mesma base das outras telas
        // carroceria (portas/ré/luzes) vem do CAN mesmo com o OBD-II ativo; motor/viagem, do modelo único (BoardModel)
        VehicleSnapshot bs = VehicleApi.get().bodyOr(s);
        br.os308.shell.vehicle.MyTripRecorder rec = br.os308.shell.vehicle.MyTripService.get().recorder();
        br.os308.shell.vehicle.MyTrip cur = rec == null ? null : rec.current();
        for (int i = 0; i < metricIds.length; i++) {
            String id = metricIds[i];
            long mono = android.os.SystemClock.elapsedRealtime();
            String hv = "mytrip_avg".equals(id) ? br.os308.shell.widget.TripPresenter.avgText(cur) : HeroMetrics.value(id, board, bs, obd, now, mono);
            // histerese: velocidade CAN em cruzeiro cruza o limite de 3 s e volta; "—" só após 2 s contínuos sem dado (só texto)
            boolean has = !"—".equals(hv);
            String tag = br.os308.shell.vehicle.HeroProvenance.tag(id, board, bs, obd, hv);
            if ("range".equals(id)) tag = rangeTag(board, mono, tag);   // autonomia retida: idade/origem do apresentador
            boolean held = false;
            if (heroLive[i].update(has, mono)) {
                if (has) { heroLast[i] = hv; heroTagLast[i] = tag; }
                else if (heroLast[i] != null) { hv = heroLast[i]; held = true; }
            }
            Ui.setTextIfChanged(mv[i], hv);
            if (i == 0) speedShown = !"—".equals(hv);
            String shownTag = held && heroTagLast[i] != null ? br.os308.shell.vehicle.HeroProvenance.held(heroTagLast[i]) : tag;
            Ui.setTextIfChanged(mt[i], v2 ? (i == 0 ? compactTag(shownTag) : legend(i, compactTag(shownTag))) : shownTag);
            ui.markSim(mt[i], ui.p.textDim);
        }
        bindTripCard(cur, rec);
        bindTripNow(board, cur, s.simulated);
        updateMessage();
        br.os308.shell.vehicle.BoardModel.Reading sp = board.reading(br.os308.shell.vehicle.BoardModel.Metric.SPEED);
        boolean spLive = sp.state == br.os308.shell.vehicle.BoardModel.State.LIVE && sp.value != null;
        Float spf = spLive ? Float.valueOf(sp.value.floatValue()) : null;
        if (floor != null) floor.setSpeed(spf);
        if (arc != null) {   // ao vivo: arco amortecido; vencido mas ainda exibido: congela esmaecido; sem leitura nenhuma: só a trilha (nunca "zero")
            if (spLive) arc.setSpeed(spf);
            else if (speedShown && arc.step() >= 0) arc.setStale(true);
            else arc.setSpeed(null);
        }
        VehicleBodyState body = VehicleBodyState.fromSnapshot(bs);
        if (miniCar != null) miniCar.setBodyState(body);
        LightsChip lc = LightsChip.of(body, LightsChip.probable(bs));
        Ui.setTextIfChanged(lightsChip, lc.text);
        lightsChip.setTextColor(lc.tone == LightsChip.Tone.ON ? ui.onPrimary() : ui.dimOnChip());
        if (lightsTone != lc.tone) {   // Drawable novo só quando o tom muda (nada de alocação/redesenho a cada snapshot)
            lightsTone = lc.tone;
            lightsChip.setBackground(lc.tone == LightsChip.Tone.ON ? ui.primaryBg(20) : ui.round(ui.p.surface2, 20));
        }
        hero.setBodyState(body);
        String health = ObdPause.apply(DataHealth.describe(bs), bs);   // OBD pausado por chamada não vira erro
        int cut = health.indexOf(10);   // primeira linha do resumo de saúde dos dados
        String h1 = shortHealth(cut < 0 ? health : health.substring(0, cut));
        int open = body.openMask();
        if (v3 != null) {   // palco do carro: só uma MUDANÇA REAL de abertura/luz anima (valor desconhecido nunca vira "fechado")
            int key = open | body.unknownMask() << 8 | (lc.tone.ordinal() + 1) << 16;
            v3.stage.applyState(key, open != 0, shown && !lightMotion());
        }
        if (open != 0) {                   // aberturas confirmadas por dado válido
            Ui.setTextIfChanged(alert, "⚠ " + VehicleBodyState.title(open));
            alert.setTextColor(spLive && sp.value > 5 ? ui.p.bad : ui.p.warn);
            alertSubDirty |= Ui.setTextIfChanged(alertSub, h1.isEmpty() ? "Toque para ver o veículo" : h1);
        } else if (body.allClosedConfirmed()) {
            boolean hood = body.hoodMonitored();            // capô não monitorado (nwd_can): nunca afirma o capô
            String note = VehicleBodyState.closedNote(hood);
            Ui.setTextIfChanged(alert, VehicleBodyState.closedTitleShort(hood));
            alert.setTextColor(ui.p.ok);
            String tail = bs.alerts.isEmpty() ? "Dado atual" : "⚠ " + bs.alerts.get(0).text;
            alertSubDirty |= Ui.setTextIfChanged(alertSub, note.isEmpty() ? tail : note + " · " + tail);   // ressalva primeiro: o corte (elipse) fica no fim
        } else {                           // nunca "tudo certo" sem evidência
            boolean all = body.unknownMask() == VehicleBodyState.ALL_OPENINGS_MASK;
            Ui.setTextIfChanged(alert, VehicleBodyState.unknownTitleShort(all));
            alert.setTextColor(ui.p.textDim);
            String note = doorsNote(body);   // o título já diz "sem dados": embaixo só o que ele não diz
            String why = note.endsWith("recente") ? "Sem leitura recente · " : note.endsWith("indisponível") ? "Indisponível · " : "";
            alertSubDirty |= Ui.setTextIfChanged(alertSub, why + (why.isEmpty() ? "Toque para detalhes" : "toque para detalhes"));
        }
        if (alertSubDirty) refitAlertSub();   // UX-09: 2 linhas inteiras em qualquer escala de fonte
        // C24 item 2: "parado" = velocidade REAL ao vivo (não simulada) ≤ Consumption.STOPPED_KMH, como no resto do app
        sampleHomeAlert(spLive && !sp.isSimulated() && sp.value <= Consumption.STOPPED_KMH);   // UX-05: idem, chip do diário no mesmo tick
    }

    private br.os308.shell.vehicle.RangePresenter.Freshness rangeFresh;
    private String rangeOrigin;

    /** Legenda da autonomia: ao vivo mantém a etiqueta de proveniência; retida/restaurada/sem leitura mostra a idade (VC41 A3). Loga só a TRANSIÇÃO (A1). */
    private String rangeTag(br.os308.shell.vehicle.BoardModel board, long mono, String liveTag) {
        br.os308.shell.vehicle.RangePresenter p = HeroMetrics.rangePresenter(board, mono);
        if (p.freshness != rangeFresh || !p.origin.equals(rangeOrigin)) {
            rangeFresh = p.freshness;
            rangeOrigin = p.origin;
            android.util.Log.i("Home", p.transitionNote());
        }
        if (p.freshness == br.os308.shell.vehicle.RangePresenter.Freshness.LIVE) return liveTag;
        return v2 ? p.shortText() : p.explanation;
    }

    /** Sem hifenização automática (API 23+): palavra nunca é partida ("indis-ponível").
     *  WrongConstant: o lint de compileSdk ≥ 29 exige LineBreaker.* (API 29), inexistente na API 25;
     *  Layout.BREAK_STRATEGY_SIMPLE tem o mesmo valor (0) e é a constante correta para API 23–28. */
    @android.annotation.SuppressLint("WrongConstant")
    private static void noHyphen(TextView t) {
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            t.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
            t.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        }
    }

    /** Etiqueta de origem curta para o layout V2 (coluna estreita): "Carro (original) — PROVÁVEL" vira "Carro · provável". */
    static String compactTag(String t) {
        if (t == null) return "";
        return t.replace("Carro (original) — PROVÁVEL", "Carro · provável")
                .replace("Carro (original) — NÃO VERIF.", "Carro · não verif.")
                .replace("Carro (original)", "Carro");
    }

    /** Nota curta do estado das portas sem leitura utilizável: nunca esconde a indisponibilidade (detalhe no toque). */
    static String doorsNote(VehicleBodyState b) {
        boolean stale = false, unavailable = false;
        for (VehicleBodyState.Opening o : VehicleBodyState.Opening.values()) {
            if (b.effective(o) != VehicleBodyState.Status.UNKNOWN) continue;
            VehicleBodyState.Quality q = b.quality(o);
            if (q == VehicleBodyState.Quality.UNAVAILABLE) unavailable = true;
            else if (q == VehicleBodyState.Quality.STALE) stale = true;
        }
        return unavailable ? "Portas: indisponível" : stale ? "Portas: sem leitura recente" : "Portas: sem dado";
    }

    /** Resumo de saúde dos dados em texto curto para a faixa Aberturas (o texto longo continua nas telas Carro/Diagnóstico). */
    static String shortHealth(String h) {
        if (h == null || h.isEmpty()) return "";
        if (h.startsWith("DESATUALIZADO")) return "Portas: sem leitura recente";
        if (h.startsWith("SEM DADOS") || h.startsWith("SEM DADO")) return "Portas: sem dados";
        if (h.startsWith("INDISPON")) return "Dados: indisponível na fonte";
        return h.length() > 40 ? h.substring(0, 39).trim() + "…" : h;
    }

    // ------------------------------------------------------------------ Alerta de conexões na Home (UX-05) e ajuste do resumo de aberturas (UX-09)

    /** Guarda o corpo base do resumo e reage a mudanças de largura: o reajuste manual mede o texto de novo. */
    private void watchAlertSub() {
        alertSubBasePx = alertSub.getPaint().getTextSize();
        alertSub.addOnLayoutChangeListener((v, nl, nt, nr, nb, ol, ot, or2, ob) -> {
            if (or2 - ol != nr - nl) alertSubDirty = true;   // largura mudou (chip de alerta, fonte, tema): refaz a medição
        });
    }

    /**
     * UX-09, autoSize MANUAL por medição de texto (sem libs): se o resumo não couber em 2 linhas na largura real,
     * reduz o corpo 1 sp por vez até caber (piso 10 sp). A altura do cartão é por conteúdo, então a 2ª linha nunca é
     * cortada em 1024x600 nem nas escalas de fonte 0,85/1,0/1,15/1,3; o que sobrar além disso vira elipse no fim.
     */
    private void refitAlertSub() {
        alertSubDirty = false;
        if (alertSub == null) return;
        CharSequence cs = alertSub.getText();
        if (cs == null || cs.length() == 0 || alertSub.getWidth() <= 0) return;
        alertSub.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, alertSubBasePx);   // recomeça sempre do corpo base do tema
        int w = alertSub.getWidth() - alertSub.getPaddingLeft() - alertSub.getPaddingRight();
        float spPx = ui.ctx().getResources().getDisplayMetrics().scaledDensity;
        while (alertSub.getTextSize() > 14f * spPx && measuredLines(alertSub, cs, w) > 2) {
            alertSub.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, alertSub.getTextSize() - spPx);
        }
    }

    /** Linhas que o texto ocupa na largura dada (medição com StaticLayout, sem renderizar nada). */
    private static int measuredLines(TextView t, CharSequence cs, int w) {
        android.text.StaticLayout fit = android.text.StaticLayout.Builder
                .obtain(cs, 0, cs.length(), t.getPaint(), Math.max(1, w))
                .setAlignment(android.text.Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, 1f)
                .setIncludePad(false)
                .build();
        return fit.getLineCount();
    }

    /** Chip discreto de falha OBD/Bluetooth no canto já usado para avisos; toque abre Conexões. */
    private TextView alertChipView() {
        TextView chip = ui.chip("", ui.p.bg, ui.p.warn);
        chip.setSingleLine(true);
        chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
        chip.setVisibility(View.GONE);
        Ui.minTouch(chip, ui.ctx());
        chip.setOnClickListener(v -> host.show("bluetooth"));
        return chip;
    }

    /** Chip PRÓPRIO do diário (C24 item 2): nunca reaproveita o de OBD/Bluetooth; toque abre Manutenção. */
    private TextView diaryChipView() {
        TextView chip = ui.chip("", ui.p.bg, ui.p.warn);
        chip.setSingleLine(true);
        chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
        chip.setVisibility(View.GONE);
        Ui.minTouch(chip, ui.ctx());
        chip.setOnClickListener(v -> host.show("maint"));
        return chip;
    }

    /**
     * C24 item 2: com a chave de Ajustes ligada e o carro PARADO (quem chama decide: velocidade REAL ao vivo ≤
     * {@code Consumption.STOPPED_KMH}), mostra o serviço mais urgente a {@link CarDiary#WARN_KM} km ou
     * {@link CarDiary#WARN_DAYS} dias do vencimento. Os statuses vêm do mesmo lugar da tela Manutenção
     * ({@link MaintenancePlan} do BoardFeed, hodômetro REAL); {@link CarDiary.Warning#NONE} ou chave desligada:
     * chip oculto. Andando (ou sem leitura ao vivo): nada aparece.
     */
    private void bindDiaryChip(boolean parado) {
        if (diaryChip == null) return;
        CarDiary.Warning w = CarDiary.Warning.NONE;
        if (host.prefs().diaryHomeEnabled() && parado) {
            MaintenancePlan plan = br.os308.shell.vehicle.BoardFeed.get().maintenance();
            if (plan != null) {
                long now = System.currentTimeMillis();
                w = CarDiary.warning(plan.evaluateAll(br.os308.shell.vehicle.BoardFeed.get().model().odometerKm(now), now), true);
            }
        }
        boolean show = w.visible();
        diaryChip.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            Ui.setTextIfChanged(diaryChip, w.chipText);
            diaryChip.setContentDescription(w.reason + ". Toque para abrir Manutenção.");
        }
    }

    private void bindAlertChip(HomeAlertModel.Alert a) {
        if (alertChip == null) return;
        boolean show = a != null && a.visible();
        alertChip.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            Ui.setTextIfChanged(alertChip, a.chipText);
            alertChip.setContentDescription(a.reason + ". Toque para abrir Conexões.");
        }
    }

    /** Provedor OBD-II real do processo (mesma busca da tela Conexões; leitura em memória, sem E/S). */
    private static Obd2VehicleProvider obdProvider(VehicleApi api) {
        if (api == null) return null;
        for (VehicleProvider p : api.providers()) if (p instanceof Obd2VehicleProvider) return (Obd2VehicleProvider) p;
        return null;
    }

    /**
     * UX-05: uma amostra dos sinais de OBD e Bluetooth para o alerta compartilhado (Home e Conexões). Só o adaptador
     * OBD Bluetooth real entra (replay/TCP não é falha de SPP); leitura que falha é UNKNOWN: sem sinal nunca é falha
     * nem recuperação. O chip aparece depois de N amostras ruins seguidas e some na primeira boa.
     * {@code parado} (C24 item 2): mesmo tick atualiza o chip do diário — carro parado (velocidade real ≤
     * {@code Consumption.STOPPED_KMH}), chave ligada e serviço perto do vencimento.
     */
    private void sampleHomeAlert(boolean parado) {
        long mono = android.os.SystemClock.elapsedRealtime();
        if (alertSampleAtMono != 0 && mono - alertSampleAtMono < 1000L) return;   // onVehicle chega a 4 Hz: amostra a 1 Hz
        alertSampleAtMono = mono;
        HomeAlertModel.Signal obd = HomeAlertModel.Signal.UNKNOWN;
        String obdWhy = "";
        Obd2VehicleProvider p = obdProvider(VehicleApi.peek());
        if (p != null && !p.isReplay() && p.status() == VehicleProvider.Status.AVAILABLE
                && Obd2VehicleProvider.TRANSPORT_BT.equals(host.prefs().getString(
                        Obd2VehicleProvider.KEY_TRANSPORT, Obd2VehicleProvider.TRANSPORT_TCP))) {
            Obd2VehicleProvider.ObdInfo info = p.lastInfo();
            obd = HomeAlertModel.obdSignal(p.linkState(), p.isReleased());
            obdWhy = HomeAlertModel.obdReason(info == null ? null : info.cause);
        }
        Boolean btOn = null;
        try {
            android.bluetooth.BluetoothAdapter ad = android.bluetooth.BluetoothAdapter.getDefaultAdapter();
            if (ad != null) btOn = ad.isEnabled();
        } catch (RuntimeException ignored) {   // sem permissão/leitura: UNKNOWN (nunca falha por omissão)
        }
        bindAlertChip(HomeAlertModel.shared().sample(obd, obdWhy, HomeAlertModel.btSignal(btOn),
                HomeAlertModel.BT_OFF_REASON, mono));
        bindDiaryChip(parado);
    }

    private static final class ViewGroup2 { static final int MATCH = android.view.ViewGroup.LayoutParams.MATCH_PARENT; }

    /** Evita importar ViewGroup só para a constante. */
    private static final class ViewWrap { static final int WRAP = android.view.ViewGroup.LayoutParams.WRAP_CONTENT; }
}
