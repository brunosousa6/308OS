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
        mt[i] = ui.text(br.os308.shell.vehicle.HeroProvenance.NONE, UiTokens.FONT_NOTE, ui.p.textDim, false);
        mt[i].setGravity(align);
        mt[i].setMaxLines(2);
        mt[i].setEllipsize(android.text.TextUtils.TruncateAt.END);
        box.addView(mt[i], ui.matchW());
        return box;
    }

    private View buildV2() {
        ThemeSpec th = ui.theme;
        metricIds = new String[] {"speed", "range", "consumption_avg", "coolant", "trip"};
        wNav = 0.33f; wMedia = 0.39f; wAa = 0.27f;   // spec: Navegação ~33% | Mídia ~39% | Android Auto ~23-27%
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);

        // ---- esquerda (~56%): palco com a foto, velocidade/autonomia laterais, 3 métricas, DESDE A PARTIDA
        LinearLayout left = ui.col();
        FrameLayout stage = new FrameLayout(ui.ctx());
        floor = new StageView(ui.ctx(), ui.p);
        hero = new CarHero(ui.ctx(), ui.p, th);
        hero.setInsets(ui.dp(44), ui.dp(100));   // reserva o topo para título e aberturas; a foto não é redimensionada além disso
        stage.addView(floor, Ui.fill());
        stage.addView(hero, Ui.fill());
        LinearLayout titles = ui.col();
        greet = ui.text(th.text("home_title"), 24, ui.p.text, true);
        greet.setSingleLine(true);
        greet.setMinHeight(ui.dp(48));   // alvo de toque >= 48 dp: abre Perfis
        greet.setGravity(Gravity.CENTER_VERTICAL);
        greet.setOnClickListener(v -> host.show("profiles"));
        titles.addView(greet, ui.wrap());
        subtitle = ui.text("", 15, ui.p.textDim, false);
        subtitle.setSingleLine(true);
        titles.addView(subtitle, ui.margins(ui.wrap(), 2, 0, 0, 0));
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(ViewWrap.WRAP, ViewWrap.WRAP, Gravity.TOP | Gravity.START);
        tp.leftMargin = ui.dp(8);
        stage.addView(titles, tp);
        // aberturas e faróis: estado real das portas, toque abre o Carro
        LinearLayout aw = ui.col();
        aw.setBackground(ui.cardBg(ui.p.surface));
        aw.setPadding(ui.dp(12), ui.dp(4), ui.dp(12), ui.dp(4));
        aw.setMinimumHeight(ui.dp(56));
        aw.setGravity(Gravity.CENTER_VERTICAL);
        aw.setClickable(true);
        aw.setOnClickListener(v -> host.show("trip"));
        alert = ui.text("", 16, ui.p.warn, true);
        alert.setSingleLine(true);
        alert.setEllipsize(android.text.TextUtils.TruncateAt.END);
        aw.addView(alert, ui.matchW());
        alertSub = ui.label("");
        alertSub.setMaxLines(2);
        alertSub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        alertSub.setTextSize(12);
        aw.addView(alertSub, ui.matchW());
        lightsChip = ui.chip("Faróis: sem dado", ui.p.textDim, ui.p.surface2);
        lightsChip.setTextSize(13);
        lightsTone = null;
        LinearLayout awCol = ui.col();
        awCol.addView(aw, ui.matchW());
        awCol.addView(lightsChip, ui.margins(ui.wrap(), 0, 6, 0, 0));
        FrameLayout.LayoutParams ap = new FrameLayout.LayoutParams(ui.dp(250), ViewWrap.WRAP, Gravity.TOP | Gravity.END);
        stage.addView(awCol, ap);
        // velocidade e autonomia: indicadores grandes nos cantos de baixo do palco (fora do carro)
        FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(ViewWrap.WRAP, ViewWrap.WRAP, Gravity.BOTTOM | Gravity.START);
        sl.leftMargin = ui.dp(8);
        stage.addView(metricBox(0, 38, Gravity.START), sl);
        FrameLayout.LayoutParams sr = new FrameLayout.LayoutParams(ViewWrap.WRAP, ViewWrap.WRAP, Gravity.BOTTOM | Gravity.END);
        sr.rightMargin = ui.dp(8);
        stage.addView(metricBox(1, 38, Gravity.END), sr);
        left.addView(stage, Ui.vweight(1));

        LinearLayout metrics = ui.row();   // consumo | arrefecimento | viagem (OEM)
        metrics.setBackground(ui.cardBg(ui.p.surface));
        metrics.setPadding(ui.dp(6), ui.dp(4), ui.dp(6), ui.dp(4));
        for (int i = 2; i < 5; i++) {
            if (i > 2) {
                View div = new View(ui.ctx());
                div.setBackgroundColor(ui.p.line);
                metrics.addView(div, new LinearLayout.LayoutParams(Math.max(1, ui.dp(1)), ui.dp(52)));   // altura fixa: MATCH_PARENT num pai WRAP estica a linha
            }
            metrics.addView(metricBox(i, 26, Gravity.CENTER_HORIZONTAL), new LinearLayout.LayoutParams(0, ViewWrap.WRAP, 1f));
        }
        left.addView(metrics, ui.margins(new LinearLayout.LayoutParams(ViewGroup2.MATCH, ViewWrap.WRAP), 0, 8, 0, 0));
        since = new br.os308.shell.widget.SinceStartCard(ui, new br.os308.shell.widget.SinceStartCard.Actions() {
            @Override public void toggleUnit() {
                host.prefs().putBool(KEY_SINCE_L100, !host.prefs().getBool(KEY_SINCE_L100, false));
                sinceAtMono = 0;
                VehicleSnapshot s = VehicleApi.get().last();
                if (s != null) onVehicle(s);
            }
            // ENTRADA PARA "Viagens e Custos" (tela UI02, chave "tripcost"): detalhes da viagem atual e histórico/custos
            @Override public void openDetails() { host.show("tripcost"); }
        });
        left.addView(since.view, ui.margins(new LinearLayout.LayoutParams(ViewGroup2.MATCH, ViewWrap.WRAP), 0, 8, 0, 0));
        root.addView(left, ui.margins(Ui.weight(1.27f), 0, 0, 12, 0));

        // ---- direita (~44%): Navegação | Mídia | Android Auto
        LinearLayout right = ui.col();
        cards = right;
        navCardView = navPanelV2();
        right.addView(navCardView, Ui.vweight(wNav));
        music = new MusicCard(ui, false, true);
        music.view.setPadding(music.view.getPaddingLeft(), ui.dp(8), music.view.getPaddingRight(), ui.dp(8));
        right.addView(music.view, ui.margins(Ui.vweight(wMedia), 0, 10, 0, 0));
        right.addView(autoCard(), ui.margins(Ui.vweight(wAa), 0, 10, 0, 0));
        root.addView(right, Ui.weight(1f));
        return root;
    }

    /** Navegação: "Para onde vamos?" (mapa offline) + Abrir mapas e os atalhos configurados. Casa/Trabalho: não existem favoritos no app (pendência). */
    private View navPanelV2() {
        LinearLayout c = ui.col();
        c.setBackground(ui.cardBg(ui.p.surface));
        c.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        c.setGravity(Gravity.CENTER_VERTICAL);
        TextView cta = ui.text("Para onde vamos?", 20, ui.p.accentText, true);
        cta.setGravity(Gravity.CENTER);
        cta.setBackground(ui.round(ui.p.accent, 26));
        cta.setClickable(true);
        cta.setOnClickListener(v -> host.show("nav"));
        cta.setCompoundDrawablesWithIntrinsicBounds(new Icon(Icon.Kind.NAV, ui.p.accentText), null, null, null);
        cta.setCompoundDrawablePadding(ui.dp(10));
        cta.setPadding(ui.dp(20), 0, ui.dp(20), 0);
        c.addView(cta, new LinearLayout.LayoutParams(ViewGroup2.MATCH, ui.dp(52)));
        strip = ui.row();
        c.addView(strip, ui.margins(new LinearLayout.LayoutParams(ViewGroup2.MATCH, ui.dp(48)), 0, 8, 0, 0));
        refreshShortcuts();
        return c;
    }

    /** UI01: DESDE A PARTIDA a partir de TripStats.current (viagem aberta do gravador; nunca Trip A/B OEM). Throttle de 1 s; sem preço padrão. */
    private void bindSinceStart(br.os308.shell.vehicle.BoardModel board, br.os308.shell.vehicle.MyTrip cur) {
        if (since == null) return;
        long mono = android.os.SystemClock.elapsedRealtime();
        if (sinceAtMono != 0 && mono - sinceAtMono < 1000) return;
        sinceAtMono = mono;
        int ver = br.os308.shell.vehicle.CalibrationLedger.version(host.prefs());
        if (ver != ledgerVer) { ledger = br.os308.shell.vehicle.CalibrationLedger.entries(host.prefs()); ledgerVer = ver; }
        br.os308.shell.vehicle.BoardModel.Reading sp = board.reading(br.os308.shell.vehicle.BoardModel.Metric.SPEED);
        long age = sp.value != null && sp.ageMs >= 0 ? sp.ageMs : -1;   // sem leitura de velocidade = frescor desconhecido (vencido), nunca "agora"
        since.bind(br.os308.shell.vehicle.TripStats.current(cur, age, ledger), host.prefs().getBool(KEY_SINCE_L100, false));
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
        int cap = v2 ? 2 : Integer.MAX_VALUE;   // V2: "Abrir mapas" + os 2 primeiros atalhos configurados (Ajustes > Atalhos)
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
        Bitmap b = BrandPack.get().logo(ui.p.night);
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
        floor.setSpeed(null);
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
        String sub = v2 ? "Peugeot 308 · Active 2015" : ui.theme.text("home_title");
        Ui.setTextIfChanged(subtitle, s.simulated ? sub + " · " + ui.theme.text("sim_label") : sub);
        VehicleSnapshot obd = br.os308.shell.vehicle.VehicleApi.get().lastObd();   // mix CAN + OBD
        long now = System.currentTimeMillis();
        br.os308.shell.vehicle.BoardModel board = br.os308.shell.vehicle.BoardFeed.get().model();   // mesma base das outras telas
        // carroceria (portas/ré/luzes) vem do CAN mesmo com o OBD-II ativo; motor/viagem, do modelo único (BoardModel)
        VehicleSnapshot bs = VehicleApi.get().bodyOr(s);
        br.os308.shell.vehicle.MyTripRecorder rec = br.os308.shell.vehicle.MyTripService.get().recorder();
        br.os308.shell.vehicle.MyTrip cur = rec == null ? null : rec.current();
        for (int i = 0; i < metricIds.length; i++) {
            String id = metricIds[i];
            String hv = "mytrip_avg".equals(id) ? br.os308.shell.widget.TripPresenter.avgText(cur) : HeroMetrics.value(id, board, bs, obd, now);
            // histerese: velocidade CAN em cruzeiro cruza o limite de 3 s e volta; "—" só após 2 s contínuos sem dado (só texto)
            long mono = android.os.SystemClock.elapsedRealtime();
            boolean has = !"—".equals(hv);
            String tag = br.os308.shell.vehicle.HeroProvenance.tag(id, board, bs, obd, hv);
            boolean held = false;
            if (heroLive[i].update(has, mono)) {
                if (has) { heroLast[i] = hv; heroTagLast[i] = tag; }
                else if (heroLast[i] != null) { hv = heroLast[i]; held = true; }
            }
            Ui.setTextIfChanged(mv[i], hv);
            Ui.setTextIfChanged(mt[i], held && heroTagLast[i] != null ? br.os308.shell.vehicle.HeroProvenance.held(heroTagLast[i]) : tag);
        }
        bindTripCard(cur, rec);
        bindSinceStart(board, cur);
        br.os308.shell.vehicle.BoardModel.Reading sp = board.reading(br.os308.shell.vehicle.BoardModel.Metric.SPEED);
        boolean spLive = sp.state == br.os308.shell.vehicle.BoardModel.State.LIVE && sp.value != null;
        floor.setSpeed(spLive ? Float.valueOf(sp.value.floatValue()) : null);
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
            Ui.setTextIfChanged(alert, body.unknownMask() == VehicleBodyState.ALL_OPENINGS_MASK ? "Aberturas: sem dados" : "Aberturas: parte sem dados");
            alert.setTextColor(ui.p.textDim);
            Ui.setTextIfChanged(alertSub, doorsNote(body) + " · toque para detalhes");   // curto e SEMPRE explícito; o detalhe longo fica na tela Carro
        }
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
