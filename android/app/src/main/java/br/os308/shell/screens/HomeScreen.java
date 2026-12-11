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
import br.os308.shell.core.Palette;
import br.os308.shell.core.Screen;
import br.os308.shell.core.ThemeSpec;
import br.os308.shell.core.Ui;
import br.os308.shell.core.UiTokens;
import br.os308.shell.projection.UsbPhone;
import br.os308.shell.projection.UsbPresence;
import br.os308.shell.vehicle.DataHealth;
import br.os308.shell.vehicle.HeroMetrics;
import br.os308.shell.vehicle.LightsChip;
import br.os308.shell.vehicle.VehicleApi;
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
 * Início: hero (título do tema, subtítulo "Simulação", foto decorativa, widget de aberturas, 4 métricas) | cartões configuráveis
 * (Navegar, mídia, Android Auto) na ordem do tema. Valores ausentes aparecem como "—"; DESATUALIZADO/SEM DADOS
 * continuam visíveis na linha de aviso.
 */
public final class HomeScreen extends Screen {
    private TextView greet, subtitle, alert, alertSub, autoState;
    private VehicleInteractiveView miniCar;
    private ImageView logo;
    private CarHero hero;
    private StageView floor;
    private LinearLayout cards, strip;
    private TextView lightsChip;
    private MusicCard music;
    private static final int MAXM = 5;   // Clássico: 4 métricas do tema; Cockpit V2: velocidade, autonomia + 3 no rodapé
    private final TextView[] mv = new TextView[MAXM];
    private final TextView[] mt = new TextView[MAXM];   // proveniência por métrica (fonte + estado)
    private String[] metricIds;
    private boolean v2;   // layout Cockpit V2 (ThemeSpec.layout); Clássico segue idêntico
    private br.os308.shell.widget.SinceStartCard since;   // UI01: só no V2
    private long sinceAtMono;
    private java.util.List<br.os308.shell.vehicle.CalibrationLedger.Entry> ledger = new java.util.ArrayList<>();
    private int ledgerVer = -1;
    public static final String KEY_SINCE_L100 = "since_start_l100";   // preferência do bloco DESDE A PARTIDA (false = km/L)
    private float wNav = 0.8f, wMedia = 1.4f, wAa = 0.7f;
    private final UsbPresence.Listener usbListener = m -> updateAutoState();
    private final android.os.Handler uiHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable autoStateTick = this::updateAutoState;
    private boolean shown;
    private br.os308.shell.projection.EmbeddedAaProjection watched;   // backend em que o ouvinte abaixo está registrado
    private br.os308.shell.widget.AaHomeCard aaCard;   // 0.6.0: cartão do AA (estado, navegação, mídia, Dividir/Abrir)
    private View navCardView;
    private final Runnable infoTick = () -> { uiHandler.removeCallbacks(autoStateTick); uiHandler.post(autoStateTick); };
    // O estado do motor pode mudar fora da thread principal: sempre reposta no Handler principal (coalescendo)
    private final br.os308.shell.projection.ProjectionBackend.Listener aaListener = (st, d) -> {
        uiHandler.removeCallbacks(autoStateTick);
        uiHandler.post(autoStateTick);
    };

    public HomeScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Início"; }

    @Override
    protected View build() {
        v2 = ui.theme.isCockpitV2();
        return v2 ? buildV2() : buildClassic();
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
        alertSub.setTextSize(12);
        at.addView(alertSub, ui.matchW());
        aw.addView(at, ui.margins(Ui.weight(1), 12, 0, 0, 0));
        lightsChip = ui.chip("Faróis: sem dado", ui.p.textDim, ui.p.surface2);   // faróis/setas; desconhecido nunca vira "apagado"
        lightsChip.setTextSize(14);
        lightsTone = null;   // chip novo: reaplica o fundo na 1ª atualização
        aw.addView(lightsChip, ui.margins(ui.wrap(), 8, 0, 0, 0));
        left.addView(aw, ui.margins(new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(64)), 10, 4, 0, 4));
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
            float w = "nav".equals(id) ? 0.8f : "media".equals(id) ? 1.4f : 0.7f;
            LinearLayout.LayoutParams lp = ui.margins(Ui.vweight(w), 0, first ? 0 : 10, 0, 0);
            right.addView(card, lp);
            first = false;
        }
        tripCard = tripCard();
        int tripHeight = ui.dp(92 * Math.max(1f, th.fontScale));
        right.addView(tripCard, ui.margins(new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, tripHeight), 0, 10, 0, 0));
        strip = ui.row();   // atalhos configuráveis (Ajustes > Atalhos); lista vazia esconde a faixa
        right.addView(strip, ui.margins(new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(68)), 0, 10, 0, 0));
        refreshShortcuts();
        root.addView(right, Ui.weight(1));
        applyLogo();
        return root;
    }

    // ------------------------------------------------------------------ Cockpit V2 (UI03 + UI01)

    /** Rótulo da métrica no V2 (spec: consumo, arrefecimento, viagem; "Viagem (OEM)" = Trip do carro, não "desde a partida"). */
    static String v2Label(String id) {
        switch (id) {
            case "coolant": return "Arrefecimento";
            case "trip": return "Viagem (OEM)";
            default: return HeroMetrics.label(id);
        }
    }

    /** Célula de métrica: valor, unidade, rótulo e proveniência (fonte + estado) desta leitura. */
    private LinearLayout metricBox(int i, int valueSp, int align) {
        String id = metricIds[i];
        LinearLayout box = ui.col();
        box.setGravity(align);
        LinearLayout vr = ui.row();
        vr.setGravity(Gravity.BOTTOM | align);
        mv[i] = ui.text("—", valueSp, ui.p.text, true);
        mv[i].setSingleLine(true);
        vr.addView(mv[i]);
        TextView u = ui.text(" " + HeroMetrics.unit(id), 14, ui.p.textDim, false);
        u.setPadding(0, 0, 0, ui.dp(4));
        vr.addView(u);
        box.addView(vr);
        TextView lb = ui.label(v2Label(id));
        lb.setGravity(align);
        lb.setSingleLine(true);
        box.addView(lb, ui.matchW());
        mt[i] = ui.text(br.os308.shell.vehicle.HeroProvenance.NONE, 13, ui.p.textDim, false);   // microtexto de proveniência: 13 sp (técnico), 1 linha; o estado vem primeiro
        mt[i].setGravity(align);
        mt[i].setMaxLines(1);
        mt[i].setEllipsize(android.text.TextUtils.TruncateAt.END);
        box.addView(mt[i], ui.matchW());
        return box;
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

    /** Métrica secundária do V2: valor + unidade e UMA linha de legenda (rótulo · fonte/estado). 3 views em vez de 6. */
    private LinearLayout metricBoxV2(int i, int valueSp) {
        String id = metricIds[i];
        LinearLayout box = ui.col();
        LinearLayout vr = ui.row();
        vr.setGravity(Gravity.BOTTOM);
        mv[i] = ui.text("—", valueSp, ui.p.text, true);
        mv[i].setSingleLine(true);
        vr.addView(mv[i]);
        TextView u = ui.text(" " + HeroMetrics.unit(id), 14, ui.p.textDim, false);
        u.setPadding(0, 0, 0, ui.dp(4));
        vr.addView(u);
        box.addView(vr);
        legendLabel[i] = v2Label(id);
        mt[i] = ui.text(legend(i, br.os308.shell.vehicle.HeroProvenance.NONE), 13, ui.p.textDim, false);
        mt[i].setMaxLines(2);   // quebra só quando precisa: o qualificador de origem/estado (fim do texto) nunca é cortado numa linha só
        mt[i].setEllipsize(android.text.TextUtils.TruncateAt.END);
        box.addView(mt[i], ui.matchW());
        return box;
    }

    // Cockpit V2 (R2): grade instrumental em 3 faixas que atravessam a largura (A: foto | velocímetro | ECO; B: DESDE A PARTIDA; C: serviços).
    // O eixo antigo "carro 56% + 3 caixas à direita" acabou; a foto é secundária e a velocidade, a média, o ECO e o custo dominam.
    private static final int V2_SERVICES_DP = 140, V2_SERVICES_AA_LIVE_DP = 190;
    private SpeedArcView arc;
    private EcoLeafView ecoLeaf;
    private TextView ecoState, ecoNumber, ecoReason, ecoOrigin;
    private View ecoPanel, servicesRow;
    private final br.os308.shell.vehicle.EcoWeekly.Display ecoDisplay = new br.os308.shell.vehicle.EcoWeekly.Display();
    private volatile br.os308.shell.vehicle.DailyEconomy.WeekRef baseline;
    private long baseVer = Long.MIN_VALUE, baseLedgerVer = Long.MIN_VALUE;
    private boolean baseWorld;   // mundo (simulado?) da última referência montada
    private int baseDay = -1;
    private boolean baseBusy;
    private static java.util.concurrent.ExecutorService baseBg;

    private View buildV2() {
        ThemeSpec th = ui.theme;
        metricIds = new String[] {"speed", "range", "coolant"};   // consumo médio e "Viagem (OEM)" saíram: a média única é a do bloco DESDE A PARTIDA
        wNav = 1f; wMedia = 1.35f; wAa = 0.85f;   // faixa de serviços: pesos HORIZONTAIS
        LinearLayout root = ui.col();
        root.setGravity(Gravity.NO_GRAVITY);

        // ---- faixa A: foto (secundária) | velocímetro + autonomia/arrefecimento | painel ECO
        LinearLayout bandA = ui.row();
        bandA.addView(heroColumnV2(th), ui.margins(Ui.weight(0.26f), 0, 0, 8, 0));   // foto é secundária: cede largura ao ECO (velocímetro não perde)
        bandA.addView(speedColumnV2(), ui.margins(Ui.weight(0.41f), 0, 0, 8, 0));
        bandA.addView(ecoPanelV2(), Ui.weight(0.33f));   // ECO mais largo: título, estado/número e a explicação cabem sem quebrar em 4 linhas
        root.addView(bandA, Ui.vweight(1f));

        // ---- faixa B: DESDE A PARTIDA em largura total
        since = new br.os308.shell.widget.SinceStartCard(ui, new br.os308.shell.widget.SinceStartCard.Actions() {
            @Override public void toggleUnit() {
                host.prefs().putBool(KEY_SINCE_L100, !host.prefs().getBool(KEY_SINCE_L100, false));
                sinceAtMono = 0;
                VehicleSnapshot s = VehicleApi.get().last();
                if (s != null) onVehicle(s);
            }
            // ENTRADA PARA "Viagens e Custos" (tela UI02, chave "tripcost"): 1 toque a partir da Home
            @Override public void openDetails() { host.show("tripcost"); }
        });
        root.addView(since.view, ui.margins(new LinearLayout.LayoutParams(ViewGroup2.MATCH, ViewWrap.WRAP), 0, 8, 0, 0));

        // ---- faixa C: serviços lado a lado (Navegação | Mídia | Android Auto)
        LinearLayout svc = ui.row();
        svc.setGravity(Gravity.NO_GRAVITY);
        servicesRow = svc;
        cards = svc;
        navCardView = navPanelV2();
        svc.addView(navCardView, Ui.weight(wNav));
        music = new MusicCard(ui, false, true);
        music.view.setPadding(music.view.getPaddingLeft(), ui.dp(8), music.view.getPaddingRight(), ui.dp(8));
        svc.addView(music.view, ui.margins(Ui.weight(wMedia), 8, 0, 0, 0));
        svc.addView(autoCard(), ui.margins(Ui.weight(wAa), 8, 0, 0, 0));
        root.addView(svc, ui.margins(new LinearLayout.LayoutParams(ViewGroup2.MATCH, ui.dp(V2_SERVICES_DP)), 0, 8, 0, 0));
        return root;
    }

    /** Foto do 308 (hero secundário) com o cumprimento por cima do canto livre, e a linha de aberturas/faróis ABAIXO da foto (nunca sobre ela). */
    private View heroColumnV2(ThemeSpec th) {
        LinearLayout col = ui.col();
        FrameLayout stage = new FrameLayout(ui.ctx());
        android.graphics.drawable.GradientDrawable aura = new android.graphics.drawable.GradientDrawable();   // vinheta: halo azul suave atrás do carro (um drawable, sem sombra)
        aura.setGradientType(android.graphics.drawable.GradientDrawable.RADIAL_GRADIENT);
        aura.setGradientRadius(ui.dp(72));   // <= meia altura da palco: o halo some antes da borda (nenhum retângulo visível)
        aura.setGradientCenter(0.5f, 0.55f);
        aura.setColors(new int[] {Palette.withAlpha(ui.p.glow, (int) (0x0C + 0x28 * ui.p.glowK)), Palette.withAlpha(ui.p.glow, 0)});
        stage.setBackground(aura);
        hero = new CarHero(ui.ctx(), ui.p, th);
        hero.setInsets(ui.dp(8), ui.dp(100));
        FrameLayout.LayoutParams hlp = Ui.fill();
        hlp.leftMargin = ui.dp(12);   // desloca a foto para a direita do cumprimento (o canto livre da foto é o de cima à esquerda)
        stage.addView(hero, hlp);
        greet = ui.text(th.text("home_title"), 17, ui.p.textDim, true);
        greet.setSingleLine(true);
        greet.setMinHeight(ui.dp(48));   // alvo de toque >= 48 dp: abre Perfis
        greet.setGravity(Gravity.CENTER_VERTICAL);
        greet.setOnClickListener(v -> host.show("profiles"));
        stage.addView(greet, new FrameLayout.LayoutParams(ViewWrap.WRAP, ViewWrap.WRAP, Gravity.TOP | Gravity.START));
        col.addView(stage, Ui.vweight(1f));
        // aberturas e faróis: estado real das portas, toque abre o Carro
        LinearLayout aw = ui.row();
        aw.setBackground(ui.cardBg(ui.p.surface));
        aw.setPadding(ui.dp(16), ui.dp(8), ui.dp(12), ui.dp(8));
        aw.setMinimumHeight(ui.dp(56));
        aw.setGravity(Gravity.CENTER_VERTICAL);
        aw.setClickable(true);
        aw.setOnClickListener(v -> host.show("trip"));
        LinearLayout at = ui.col();
        at.setGravity(Gravity.CENTER_VERTICAL);
        alert = ui.text("", 16, ui.p.warn, true);
        alert.setMaxLines(2);   // sonda vc42: coluna da foto (0,26) cortava "Aberturas fechadas" em 1 linha
        alert.setEllipsize(android.text.TextUtils.TruncateAt.END);
        at.addView(alert, ui.matchW());
        alertSub = ui.label("");
        alertSub.setMaxLines(2);   // piso 14 sp; 2 linhas porque o texto de ressalva é composto (cortar o fim, nunca o estado)
        alertSub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        noHyphen(alert);
        noHyphen(alertSub);
        at.addView(alertSub, ui.matchW());
        aw.addView(at, Ui.weight(1f));
        lightsChip = ui.chip("Faróis: sem dado", ui.p.textDim, ui.p.surface2);
        lightsChip.setTextSize(14);
        lightsChip.setMaxLines(2);              // "Faróis ligados (provável)" quebra em 2 linhas em vez de roubar a largura do texto
        lightsChip.setMaxWidth(ui.dp(120));
        lightsChip.setGravity(Gravity.CENTER);
        noHyphen(lightsChip);
        lightsTone = null;
        aw.addView(lightsChip, ui.margins(ui.wrap(), 6, 0, 0, 0));
        col.addView(aw, ui.margins(new LinearLayout.LayoutParams(ViewGroup2.MATCH, ViewWrap.WRAP), 0, 8, 0, 0));
        return col;
    }

    /** Velocímetro: arco com brilho + o maior número da tela; autonomia e arrefecimento ao lado, cada um com valor e 1 linha de legenda. */
    private View speedColumnV2() {
        LinearLayout row = ui.row();
        row.setBackground(ui.cardBg(ui.p.surface));
        row.setPadding(ui.dp(8), ui.dp(8), ui.dp(16), ui.dp(8));
        FrameLayout gauge = new FrameLayout(ui.ctx());
        arc = new SpeedArcView(ui.ctx(), Palette.withAlpha(ui.p.text, 0x22), ui.p.accent, Palette.withAlpha(ui.p.glow, (int) (0x14 + 0x50 * ui.p.glowK)), ui.dp(10));
        gauge.addView(arc, Ui.fill());
        LinearLayout num = ui.col();
        num.setGravity(Gravity.CENTER_HORIZONTAL);
        mv[0] = ui.text("—", 72, ui.p.text, true);
        mv[0].setSingleLine(true);
        num.addView(mv[0]);
        num.addView(ui.text(HeroMetrics.unit("speed"), 16, ui.p.textDim, false));   // unidade abaixo do número: 3 dígitos cabem dentro do anel
        mt[0] = ui.text(br.os308.shell.vehicle.HeroProvenance.NONE, 13, ui.p.textDim, false);
        mt[0].setGravity(Gravity.CENTER_HORIZONTAL);
        mt[0].setMaxLines(1);
        mt[0].setEllipsize(android.text.TextUtils.TruncateAt.END);
        num.addView(mt[0], ui.margins(ui.matchW(), 0, 4, 0, 0));
        FrameLayout.LayoutParams np = new FrameLayout.LayoutParams(ViewWrap.WRAP, ViewWrap.WRAP, Gravity.CENTER);
        np.topMargin = ui.dp(8);
        gauge.addView(num, np);
        row.addView(gauge, Ui.weight(1f));
        LinearLayout side = ui.col();
        side.setGravity(Gravity.CENTER_VERTICAL);
        side.addView(metricBoxV2(1, 32), ui.matchW());
        side.addView(metricBoxV2(2, 32), ui.margins(ui.matchW(), 0, 16, 0, 0));
        row.addView(side, ui.margins(Ui.weight(1f), 8, 0, 0, 0));
        return row;
    }

    /** Painel ECO: folha (forma = estado) + estado + número + motivo + origem; toque abre Viagens e Custos. */
    private View ecoPanelV2() {
        LinearLayout c = ui.card();
        c.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        c.setClickable(true);
        c.setOnClickListener(v -> host.show("tripcost"));
        TextView head = ui.text("ECO · nesta viagem", 14, ui.p.textDim, true);
        head.setSingleLine(true);
        c.addView(head, ui.matchW());
        LinearLayout row = ui.row();
        row.setGravity(Gravity.CENTER_VERTICAL);
        ecoLeaf = new EcoLeafView(ui.ctx(), ui.p.textDim, Palette.over(ui.p.surface, ui.p.bgBottom));
        row.addView(ecoLeaf, new LinearLayout.LayoutParams(ui.dp(64), ui.dp(64)));   // disco na cor do estado: card aguardando não fica vazio
        LinearLayout t = ui.col();
        t.setPadding(ui.dp(8), 0, 0, 0);
        ecoState = ui.text("AGUARDANDO DADOS", 16, ui.p.textDim, true);
        ecoState.setMaxLines(2);
        ecoState.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.addView(ecoState, ui.matchW());
        ecoNumber = ui.text("—", 36, ui.p.text, true);
        ecoNumber.setSingleLine(true);
        t.addView(ecoNumber, ui.matchW());
        row.addView(t, Ui.weight(1f));
        c.addView(row, ui.margins(ui.matchW(), 0, 8, 0, 0));
        ecoReason = ui.text("", 14, ui.p.text, false);
        ecoReason.setMaxLines(2);
        ecoReason.setEllipsize(android.text.TextUtils.TruncateAt.END);
        c.addView(ecoReason, ui.margins(ui.matchW(), 0, 8, 0, 0));
        ecoOrigin = ui.text("", 13, ui.p.textDim, false);   // microlegenda de origem/referência (13 sp); 2 linhas porque termina em qualificadores de honestidade ("estimado", "confiança baixa") que a elipse não pode cortar
        ecoOrigin.setMaxLines(2);
        noHyphen(ecoOrigin);
        ecoOrigin.setEllipsize(android.text.TextUtils.TruncateAt.END);
        ecoOrigin.setGravity(Gravity.BOTTOM);   // ocupa o resto da altura e fica colada na base do painel (sem View espaçadora)
        c.addView(ecoOrigin, ui.margins(Ui.vweight(1f), 0, 4, 0, 0));
        ecoPanel = c;
        bindEcoModel(br.os308.shell.widget.EcoPanelPresenter.ofWeekly(null, null, false));
        return c;
    }

    /** Navegação: "Para onde vamos?" (mapa offline) + Abrir mapas e 1 atalho configurado. Casa/Trabalho: não existem favoritos no app (pendência). */
    private View navPanelV2() {
        LinearLayout c = ui.col();
        c.setBackground(ui.cardBg(ui.p.surface));
        c.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(8));
        c.setGravity(Gravity.CENTER_VERTICAL);
        TextView cta = ui.text("Para onde vamos?", 18, ui.p.accentText, true);
        cta.setGravity(Gravity.CENTER);
        cta.setBackground(ui.round(ui.p.accent, 26));
        cta.setClickable(true);
        cta.setOnClickListener(v -> host.show("nav"));
        cta.setCompoundDrawablesWithIntrinsicBounds(new Icon(Icon.Kind.NAV, ui.p.accentText), null, null, null);
        cta.setCompoundDrawablePadding(ui.dp(8));
        cta.setPadding(ui.dp(14), 0, ui.dp(14), 0);
        c.addView(cta, new LinearLayout.LayoutParams(ViewGroup2.MATCH, ui.dp(52)));
        strip = ui.row();
        c.addView(strip, ui.margins(new LinearLayout.LayoutParams(ViewGroup2.MATCH, ui.dp(48)), 0, 8, 0, 0));
        refreshShortcuts();
        return c;
    }

    /** UI01 + ECO: DESDE A PARTIDA a partir de TripStats.current (viagem aberta do gravador; nunca Trip A/B OEM). Throttle de 1 s; sem preço padrão. */
    private void bindSinceStart(br.os308.shell.vehicle.BoardModel board, br.os308.shell.vehicle.MyTrip cur, boolean simulated) {
        if (since == null) return;
        long mono = android.os.SystemClock.elapsedRealtime();
        if (sinceAtMono != 0 && mono - sinceAtMono < 1000) return;
        sinceAtMono = mono;
        int ver = br.os308.shell.vehicle.CalibrationLedger.version(host.prefs());
        if (ver != ledgerVer) { ledger = br.os308.shell.vehicle.CalibrationLedger.entries(host.prefs()); ledgerVer = ver; }
        br.os308.shell.vehicle.BoardModel.Reading sp = board.reading(br.os308.shell.vehicle.BoardModel.Metric.SPEED);
        long age = sp.value != null && sp.ageMs >= 0 ? sp.ageMs : -1;   // sem leitura de velocidade = frescor desconhecido (vencido), nunca "agora"
        br.os308.shell.vehicle.TripStats.Current tc = br.os308.shell.vehicle.TripStats.current(cur, age, ledger);
        since.bind(tc, host.prefs().getBool(KEY_SINCE_L100, false));
        bindEco(tc, simulated, mono);
    }

    /** ECO: EcoWeekly.evaluate (referência = a da tela de 7 dias) -> apresentador puro -> views (texto só se mudou). */
    private void bindEco(br.os308.shell.vehicle.TripStats.Current tc, boolean simulated, long mono) {
        if (ecoLeaf == null) return;
        refreshBaseline(simulated);
        bindEcoModel(br.os308.shell.widget.EcoPanelPresenter.ofWeekly(ecoDisplay.update(br.os308.shell.vehicle.EcoWeekly.evaluate(tc, baseline, simulated)), tc, simulated));
    }

    private void bindEcoModel(br.os308.shell.widget.EcoPanelPresenter.Model m) {
        int color;
        switch (m.tone) {
            case GOOD: color = ui.p.ok; break;
            case NORMAL: color = ui.p.accent; break;
            case WARN: color = ui.p.warn; break;
            default: color = ui.p.textDim; break;   // neutro: sem referência, aguardando ou confiança baixa (nunca verde)
        }
        ecoLeaf.set(EcoLeafView.Mode.valueOf(m.shape.name()), color);
        Ui.setTextIfChanged(ecoState, m.state);
        ecoState.setTextColor(color);
        Ui.setTextIfChanged(ecoNumber, m.number);
        Ui.setTextIfChanged(ecoReason, m.reason);
        // AA ao vivo esconde a linha do motivo (applyAaWeights): sem número, o motivo ("faltam 0,7 km ou 1 min") sobe para a linha
        // de origem, senão o card fica só "AGUARDANDO VIAGEM —" e parece quebrado (campo 2026-12-11).
        boolean reasonHidden = ecoReason.getVisibility() != View.VISIBLE;
        boolean noNumber = m.number == null || m.number.length() == 0 || "—".equals(m.number);
        String origin = reasonHidden && noNumber && m.reason != null && m.reason.length() > 0
                ? m.reason + (m.origin == null || m.origin.length() == 0 ? "" : " · " + m.origin) : m.origin;
        Ui.setTextIfChanged(ecoOrigin, origin);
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
        TextView b = ui.text("Navegar", 22, ui.p.accentText, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(ui.round(ui.p.accent, 26));
        b.setClickable(true);
        b.setOnClickListener(v -> host.show("nav"));
        b.setCompoundDrawablesWithIntrinsicBounds(new Icon(Icon.Kind.NAV, ui.p.accentText), null, null, null);
        b.setCompoundDrawablePadding(ui.dp(10));
        b.setPadding(ui.dp(28), 0, ui.dp(28), 0);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewWrap.WRAP, ui.dp(52), Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        lp.bottomMargin = ui.dp(18);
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
        aaCard = new br.os308.shell.widget.AaHomeCard(ui, new br.os308.shell.widget.AaHomeCard.Actions() {
            @Override public void openAuto() { host.show("auto"); }
            @Override public void split() { host.setAaMode(br.os308.shell.projection.AaMode.SPLIT); }
            @Override public void open() { host.setAaMode(br.os308.shell.projection.AaMode.FULL); }
        });
        return aaCard.view();
    }

    /**
     * Com sessão viva o cartão do AA ganha altura (navegação + mídia + botões >= 48 dp, ~170 dp a 1024x600), o cartão decorativo do
     * mapa some e o do player encolhe; sem sessão tudo volta ao padrão do tema.
     */
    private void applyAaWeights(boolean live) {
        if (v2) {   // faixa de serviços horizontal: AA ao vivo ganha altura e a faixa inteira; Navegação e Mídia somem (como no Clássico)
            android.view.ViewGroup.LayoutParams lp = servicesRow.getLayoutParams();
            int h = ui.dp(live ? V2_SERVICES_AA_LIVE_DP : V2_SERVICES_DP);
            if (lp.height != h) {
                lp.height = h;
                servicesRow.setLayoutParams(lp);
                ui.scaleText(mv[0], live ? 56 : 72);   // faixa A encolhe (~172 dp): 3 dígitos a 72 sp invadiriam o anel; só troca quando a altura muda
            }
            navCardView.setVisibility(live ? View.GONE : View.VISIBLE);
            music.view.setVisibility(live ? View.GONE : View.VISIBLE);
            ecoReason.setVisibility(live ? View.GONE : View.VISIBLE);   // altura da faixa A encolhe: o motivo some, estado/número/origem ficam
            // AA inativo (sem sessão): o cartão encolhe e Navegação/Mídia ficam com a largura; sem "buraco" de um terço da faixa
            setWeight(aaCard.view(), live ? 1f : wAa);
            return;
        }
        setWeight(aaCard.view(), live ? (v2 ? 1f : 1.7f) : wAa);
        if (navCardView != null) { setWeight(navCardView, live ? 0f : wNav); navCardView.setVisibility(live ? View.GONE : View.VISIBLE); }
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
        strip.removeAllViews();
        int cap = v2 ? 1 : Integer.MAX_VALUE;   // V2 (bloco estreito da faixa de serviços): "Abrir mapas" + o 1º atalho configurado (Ajustes > Atalhos)
        int n = 0;
        if (v2) {
            TextView maps = ui.button("Abrir mapas", false, v -> host.show("navapps"));
            ui.scaleText(maps, 15);
            maps.setMinHeight(ui.dp(48));
            maps.setPadding(ui.dp(4), 0, ui.dp(4), 0);
            strip.addView(maps, Ui.weight(1));
            n = 1;
        }
        java.util.List<String> ids = host.prefs().shortcuts();
        android.content.pm.PackageManager pm = host.getPackageManager();
        int added = 0;
        for (String id : ids) {
            if (added >= cap) break;
            String label;
            View.OnClickListener go;
            final String target = br.os308.shell.core.Shortcuts.target(id);
            if (br.os308.shell.core.Shortcuts.isApp(id)) {
                try { label = pm.getApplicationLabel(pm.getApplicationInfo(target, 0)).toString(); } catch (Exception e) { continue; }
                go = v -> Apps.launch(host, target);
            } else {
                label = br.os308.shell.core.Shortcuts.screenLabel(target);
                go = v -> host.show(target);
            }
            TextView b = ui.button(label, false, go);
            ui.scaleText(b, label.length() > 9 ? 13 : v2 ? 15 : 16);   // rótulo longo (ex.: Manutenção) cabe sem cortar
            b.setMaxLines(2);
            b.setEllipsize(android.text.TextUtils.TruncateAt.END);
            if (v2) { b.setMinHeight(ui.dp(48)); b.setPadding(ui.dp(2), 0, ui.dp(2), 0); }
            else b.setPadding(ui.dp(2), ui.dp(6), ui.dp(2), ui.dp(6));
            strip.addView(b, ui.margins(Ui.weight(1), n == 0 ? 0 : 8, 0, 0, 0));
            n++;
            added++;
        }
        strip.setVisibility(n == 0 ? View.GONE : View.VISIBLE);
    }

    private void updateAutoState() {
        if (aaCard == null || !shown) return;
        br.os308.shell.projection.EmbeddedAaProjection emb = br.os308.shell.projection.ProjectionHub.get(host, host.prefs()).activeEmbedded();
        aaCard.bind(emb);
        aaCard.setNotice(host.aaBlockNote());   // AA-01: motivo visível do bloqueio por ré/suspensão
        aaCard.refresh(emb != null ? UsbPhone.embeddedSubtitle(emb.state(), emb.detail(), UsbPresence.get(host).mode())
                : UsbPhone.subtitle(Apps.installed(host, Apps.HUR), UsbPresence.get(host).mode()));
        applyAaWeights(aaCard.liveShown());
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
        music.attach();
        refreshShortcuts();
        hero.onShow();
        Motion.enter(hero, -1, ui.dp(220));   // o carro entra deslizando
        if (!host.driveActive()) Motion.cascade(cards, ui.dp(22));   // modo condução: sem animação de entrada
        shown = true;
        ecoDisplay.reset();
        UsbPresence.get(host).attach(usbListener);   // leitura passiva da lista USB; sem openDevice/permissão
        watched = br.os308.shell.projection.ProjectionHub.get(host, host.prefs()).activeEmbedded();
        if (watched != null) { watched.addListener(aaListener); watched.addInfoListener(infoTick); }   // cartão acompanha estado, mídia e navegação; removidos em onHide
        updateAutoState();
        VehicleSnapshot s = VehicleApi.get().last();
        if (s != null) onVehicle(s);
    }

    @Override
    public void onHide() {
        music.detach();
        hero.onHide();
        Motion.reset(hero);
        if (floor != null) floor.setSpeed(null);
        if (arc != null) arc.setSpeed(null);
        sinceAtMono = 0;
        UsbPresence.get(host).detach(usbListener);
        shown = false;
        uiHandler.removeCallbacks(autoStateTick);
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
            String shownTag = held && heroTagLast[i] != null ? br.os308.shell.vehicle.HeroProvenance.held(heroTagLast[i]) : tag;
            Ui.setTextIfChanged(mt[i], v2 ? (i == 0 ? compactTag(shownTag) : legend(i, compactTag(shownTag))) : shownTag);
        }
        bindTripCard(cur, rec);
        bindSinceStart(board, cur, s.simulated);
        br.os308.shell.vehicle.BoardModel.Reading sp = board.reading(br.os308.shell.vehicle.BoardModel.Metric.SPEED);
        boolean spLive = sp.state == br.os308.shell.vehicle.BoardModel.State.LIVE && sp.value != null;
        Float spf = spLive ? Float.valueOf(sp.value.floatValue()) : null;
        if (floor != null) floor.setSpeed(spf);
        if (arc != null) arc.setSpeed(spf);
        VehicleBodyState body = VehicleBodyState.fromSnapshot(bs);
        if (miniCar != null) miniCar.setBodyState(body);
        LightsChip lc = LightsChip.of(body, LightsChip.probable(bs));
        Ui.setTextIfChanged(lightsChip, lc.text);
        lightsChip.setTextColor(lc.tone == LightsChip.Tone.ON ? ui.p.accentText : ui.p.textDim);
        if (lightsTone != lc.tone) {   // Drawable novo só quando o tom muda (nada de alocação/redesenho a cada snapshot)
            lightsTone = lc.tone;
            lightsChip.setBackground(ui.round(lc.tone == LightsChip.Tone.ON ? ui.p.accent : ui.p.surface2, 20));
        }
        hero.setBodyState(body);
        String health = ObdPause.apply(DataHealth.describe(bs), bs);   // OBD pausado por chamada não vira erro
        int cut = health.indexOf(10);   // primeira linha do resumo de saúde dos dados
        String h1 = shortHealth(cut < 0 ? health : health.substring(0, cut));
        int open = body.openMask();
        if (open != 0) {                   // aberturas confirmadas por dado válido
            Ui.setTextIfChanged(alert, "⚠ " + VehicleBodyState.title(open));
            alert.setTextColor(spLive && sp.value > 5 ? ui.p.bad : ui.p.warn);
            Ui.setTextIfChanged(alertSub, h1.isEmpty() ? "Toque para ver o veículo" : h1);
        } else if (body.allClosedConfirmed()) {
            boolean hood = body.hoodMonitored();            // capô não monitorado (nwd_can): nunca afirma o capô
            String note = VehicleBodyState.closedNote(hood);
            Ui.setTextIfChanged(alert, VehicleBodyState.closedTitleShort(hood));
            alert.setTextColor(ui.p.ok);
            String tail = bs.alerts.isEmpty() ? "Dado atual" : "⚠ " + bs.alerts.get(0).text;
            Ui.setTextIfChanged(alertSub, note.isEmpty() ? tail : note + " · " + tail);   // ressalva primeiro: o corte (elipse) fica no fim
        } else {                           // nunca "tudo certo" sem evidência
            boolean all = body.unknownMask() == VehicleBodyState.ALL_OPENINGS_MASK;
            Ui.setTextIfChanged(alert, v2 ? "Aberturas" : all ? "Aberturas: sem dados" : "Aberturas: parte sem dados");
            alert.setTextColor(ui.p.textDim);
            if (v2) {   // card estreito ao lado do chip: título + estado curto; o detalhe vai no toque (Carro)
                Ui.setTextIfChanged(alertSub, all ? "Sem leitura" : "Parte sem leitura");
            } else {
                Ui.setTextIfChanged(alertSub, doorsNote(body) + " · toque para detalhes");   // curto e SEMPRE explícito; o detalhe longo fica na tela Carro
            }
        }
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

    private static final class ViewGroup2 { static final int MATCH = android.view.ViewGroup.LayoutParams.MATCH_PARENT; }

    /** Evita importar ViewGroup só para a constante. */
    private static final class ViewWrap { static final int WRAP = android.view.ViewGroup.LayoutParams.WRAP_CONTENT; }
}
