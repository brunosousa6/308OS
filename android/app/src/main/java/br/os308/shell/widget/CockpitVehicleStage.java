package br.os308.shell.widget;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.core.Motion;
import br.os308.shell.core.Palette;
import br.os308.shell.core.ThemeSpec;
import br.os308.shell.core.Ui;
import br.os308.shell.navigation.NavigationUiPolicy;

/**
 * Coluna central da Home Cockpit V3: o 308 como elemento principal. De cima para baixo: cumprimento (toque abre Perfis), palco do carro
 * ({@link CarHero} sobre luz ambiente e piso de luz, ESTÁTICOS: gradientes montados em onSizeChanged, nada de blur nem sombra dinâmica) e,
 * ABAIXO do carro (nunca sobre ele), o painel de aberturas + faróis (toque abre o Carro).
 *
 * <p>Animação: só quando chega uma mudança REAL de abertura/luz/trava ({@link #applyState}): a luz de alerta troca de alpha em 260 ms e o painel
 * faz um fade curto. Primeira leitura, repetição do mesmo estado, fora de primeiro plano ou modo leve = nada anima. Sem rodas girando nem
 * movimento inventado. O que o painel diz (aberto/fechado/sem dado) vem do {@code VehicleBodyState} pela Home: valor desconhecido nunca
 * é desenhado como "fechado" aqui.
 */
public final class CockpitVehicleStage extends LinearLayout {
    private static final int FADE_MS = 220, GLOW_MS = 260;

    public final TextView greet, alert, alertSub, lightsChip;
    private final CarHero hero;
    private final Glow ambient, warnGlow;
    private final View status;
    // orientação de navegação (faixa no topo do carFrame): só desenha o Model que a Home entrega, nunca lê o AA
    private final LinearLayout navStrip;
    private final NavigationArrowView navArrow;
    private final TextView navDist, navTitle, navRoad, navSim;
    private NavigationUiPolicy.Model navModel = NavigationUiPolicy.Model.HIDDEN;
    /** Faixa de orientação (dp) e reserva fixa do topo do carro: o carro não se move com ou sem seta (ver CockpitV3Layout). */
    public static final int NAV_STRIP_DP = 64, HERO_RESERVE_DP = 68;
    private int stateKey;
    private boolean stateSet;
    private float warnTarget;

    public CockpitVehicleStage(Ui ui, ThemeSpec th, View.OnClickListener onGreet, View.OnClickListener onStatus) {
        super(ui.ctx());
        setOrientation(VERTICAL);
        Palette p = ui.p;

        greet = ui.text(th.text("home_title"), 22, p.text, true);
        greet.setSingleLine(true);
        greet.setGravity(Gravity.CENTER);
        greet.setMinHeight(ui.dp(48));   // alvo de toque >= 48 dp: abre Perfis
        greet.setClickable(true);
        greet.setOnClickListener(onGreet);
        addView(greet, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        FrameLayout carFrame = new FrameLayout(ui.ctx());
        ambient = new Glow(ui.ctx(), p.glow, 0x22 + (int) (0x2C * Math.min(1f, p.glowK)), 0x26);
        warnGlow = new Glow(ui.ctx(), p.warn, 0x30, 0x2A);
        warnGlow.setAlpha(0f);
        carFrame.addView(ambient, Ui.fill());
        carFrame.addView(warnGlow, Ui.fill());
        hero = new CarHero(ui.ctx(), p, th);
        hero.setInsets(ui.dp(HERO_RESERVE_DP), 0);   // topo reservado SEMPRE (com ou sem seta): a geometria do carro é constante
        carFrame.addView(hero, Ui.fill());

        navStrip = ui.row();
        navStrip.setGravity(Gravity.CENTER_VERTICAL);
        navStrip.setBackground(ui.cardBg(navFill(p)));
        navStrip.setPadding(ui.dp(8), ui.dp(4), ui.dp(10), ui.dp(4));
        navStrip.setClickable(true);   // INVISIBLE não recebe toque: sem orientação nada é capturado
        navArrow = new NavigationArrowView(ui.ctx(), p);
        navStrip.addView(navArrow, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
        LinearLayout nt = ui.col();
        nt.setGravity(Gravity.CENTER_VERTICAL);
        // linha 1: distância grande + título; linha 2: rua (reticências) + chip SIMULADO. Alturas e largura da distância vêm da fonte (fontScale)
        // e ficam FIXAS: setText a cada manobra só invalida (sem requestLayout do palco).
        navDist = ui.text("", 22, p.text, true);
        navDist.setSingleLine(true);
        navDist.setEllipsize(android.text.TextUtils.TruncateAt.END);
        int distW = (int) Math.ceil(Math.max(navDist.getPaint().measureText("Em 9,9 km"), navDist.getPaint().measureText("Em 999 m"))) + ui.dp(4);
        LinearLayout l1 = ui.row();
        l1.setGravity(Gravity.CENTER_VERTICAL);
        l1.addView(navDist, new LinearLayout.LayoutParams(distW, lineH(navDist)));
        navTitle = ui.text("", 14, p.textDim, false);
        navTitle.setSingleLine(true);
        navTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        l1.addView(navTitle, ui.margins(new LinearLayout.LayoutParams(0, lineH(navTitle), 1f), 6, 0, 0, 0));
        nt.addView(l1, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, lineH(navDist)));
        navRoad = ui.text("", 14, p.textDim, false);
        navRoad.setSingleLine(true);
        navRoad.setEllipsize(android.text.TextUtils.TruncateAt.END);
        navSim = ui.chip("SIMULADO", 0xFFFFFFFF, 0xFF8E2DA8);
        navSim.setTextSize(14);
        navSim.setPadding(ui.dp(6), ui.dp(1), ui.dp(6), ui.dp(1));
        navSim.setVisibility(View.GONE);
        int l2h = Math.max(lineH(navRoad), lineH(navSim) + ui.dp(2));
        LinearLayout l2 = ui.row();
        l2.setGravity(Gravity.CENTER_VERTICAL);
        l2.addView(navRoad, new LinearLayout.LayoutParams(0, lineH(navRoad), 1f));
        l2.addView(navSim, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, lineH(navSim) + ui.dp(2)), 6, 0, 0, 0));
        nt.addView(l2, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, l2h));
        navStrip.addView(nt, ui.margins(Ui.weight(1f), 8, 0, 0, 0));
        FrameLayout.LayoutParams nlp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, ui.dp(NAV_STRIP_DP),
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        nlp.leftMargin = ui.dp(10);
        nlp.rightMargin = ui.dp(10);
        carFrame.addView(navStrip, nlp);
        navStrip.setVisibility(View.INVISIBLE);   // reserva o espaço sem evento: nada salta quando a orientação chega
        addView(carFrame, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        // aberturas e faróis: estado real das portas, toque abre o Carro
        LinearLayout panel = ui.row();
        panel.setBackground(ui.cardBg(p.surface));
        panel.setPadding(ui.dp(16), ui.dp(8), ui.dp(12), ui.dp(8));
        panel.setGravity(Gravity.CENTER_VERTICAL);
        panel.setClickable(true);
        panel.setOnClickListener(onStatus);
        LinearLayout at = ui.col();
        at.setGravity(Gravity.CENTER_VERTICAL);
        alert = ui.text("", 17, p.warn, true);
        alert.setMaxLines(2);   // "Porta do motorista aberta" não cabe numa linha ao lado dos faróis, e aviso não se corta
        alert.setEllipsize(android.text.TextUtils.TruncateAt.END);
        at.addView(alert, ui.matchW());
        alertSub = ui.label("");
        alertSub.setMaxLines(2);   // o texto de ressalva é composto: cortar o fim, nunca o estado
        alertSub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        noHyphen(alert);
        noHyphen(alertSub);
        at.addView(alertSub, ui.matchW());
        // UX-09 (vc43 #1): o piso do painel é MEDIDO na fonte ativa (linha de estado + 2 do resumo + preenchimento):
        // a 2ª linha nunca fica cortada nas escalas 0,85–1,3 e a altura real continua por conteúdo (wrap).
        panel.setMinimumHeight(Math.max(ui.dp(60), lineH(alert) + 2 * lineH(alertSub) + ui.dp(16)));
        panel.addView(at, Ui.weight(1f));
        lightsChip = ui.chip("Faróis: sem dado", ui.dimOnChip(), p.surface2);   // faróis/setas; desconhecido nunca vira "apagado"
        lightsChip.setTextSize(14);
        lightsChip.setMaxLines(2);
        lightsChip.setMaxWidth(ui.dp(130));
        lightsChip.setGravity(Gravity.CENTER);
        noHyphen(lightsChip);
        panel.addView(lightsChip, ui.margins(ui.wrap(), 8, 0, 0, 0));
        status = panel;
        addView(panel, ui.margins(new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT), 0, 6, 0, 0));
    }

    public CarHero hero() { return hero; }

    /**
     * Fundo da faixa: a cor do cartão JÁ composta sobre o fundo, opaca. {@code surface} é translúcida (branco a 8% no cockpit escuro):
     * trocar só o alfa dela dava uma faixa branca com texto branco.
     */
    public static int navFill(Palette p) { return Palette.over(p.surface, Palette.opaque(p.bg)); }

    /** Toque na orientação (a Home abre o AA dividido pelo caminho do dock Navegação). */
    public void setOnNavigationClick(View.OnClickListener l) { navStrip.setOnClickListener(l); }

    /** Altura de uma linha do texto (px), da fonte já escalada: caixas fixas não cortam com fontScale. */
    private static int lineH(TextView t) {
        android.graphics.Paint.FontMetrics fm = t.getPaint().getFontMetrics();
        return (int) Math.ceil(fm.descent - fm.ascent) + 2;
    }

    /** Faixa de orientação e painel de aberturas (testes visuais medem sobreposição). */
    public View navView() { return navStrip; }

    public View statusView() { return status; }

    /** Modelo mostrado agora (testes visuais). */
    public NavigationUiPolicy.Model navigation() { return navModel; }

    /**
     * Mostra a orientação de navegação. Só mexe nas views se o modelo MUDOU; a seta só anima quando muda a manobra (eventKey). Oculto =
     * INVISIBLE (a geometria do palco não muda). Nunca chama requestLayout por tique: os textos têm tamanho fixo.
     */
    public void setNavigation(NavigationUiPolicy.Model m, boolean animate) {
        if (m == null) m = NavigationUiPolicy.Model.HIDDEN;
        if (m.equals(navModel)) return;
        navModel = m;
        if (!m.visible()) {
            navArrow.setModel(m, false);
            navStrip.setVisibility(View.INVISIBLE);
            navStrip.setContentDescription(null);
            return;
        }
        navArrow.setModel(m, animate);
        boolean hasDist = !m.distanceText.isEmpty();
        if ((navDist.getVisibility() == View.VISIBLE) != hasDist) navDist.setVisibility(hasDist ? View.VISIBLE : View.GONE);
        Ui.setTextIfChanged(navDist, m.distanceText);
        Ui.setTextIfChanged(navTitle, m.title);
        Ui.setTextIfChanged(navRoad, m.road);
        navRoad.setVisibility(m.road.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        navSim.setVisibility(m.simulated ? View.VISIBLE : View.GONE);
        navStrip.setAlpha(m.stale ? 0.6f : 1f);
        navStrip.setContentDescription(m.contentDescription());
        navStrip.setVisibility(View.VISIBLE);
    }

    /**
     * Aplica o estado da carroceria já resumido pela Home. {@code key} identifica o conjunto (aberturas, desconhecidos, tom dos faróis): só uma
     * MUDANÇA dele anima. {@code warn} = há abertura confirmada (acende a luz de alerta).
     */
    public void applyState(int key, boolean warn, boolean animate) {
        if (stateSet && key == stateKey) return;
        boolean first = !stateSet;
        stateSet = true;
        stateKey = key;
        float a = warn ? 1f : 0f;
        warnTarget = a;
        warnGlow.animate().cancel();
        status.animate().cancel();
        if (first || !animate || Motion.light() || !isShown()) {
            warnGlow.setAlpha(a);
            status.setAlpha(1f);
            return;
        }
        warnGlow.animate().alpha(a).setDuration(GLOW_MS);
        status.setAlpha(0.35f);
        status.animate().alpha(1f).setDuration(FADE_MS);
    }

    /** Fora de primeiro plano: assenta qualquer transição em curso no estado final (nada continua animando). */
    public void settle() {
        warnGlow.animate().cancel();
        status.animate().cancel();
        status.setAlpha(1f);
        navArrow.settle();
        if (stateSet) warnGlow.setAlpha(warnTarget);
    }

    /** Sem hifenização automática (API 23+): palavra nunca é partida. Constante 0 = BREAK_STRATEGY_SIMPLE / HYPHENATION_FREQUENCY_NONE. */
    @SuppressLint("WrongConstant")
    public static void noHyphen(TextView t) {
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            t.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
            t.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        }
    }

    /** Luz ambiente (disco suave atrás do carro) + piso de luz (elipse achatada sob ele). Gradientes estáticos; nada alocado em onDraw. */
    private static final class Glow extends View {
        private final int color, ambientAlpha, floorAlpha;
        private final Paint ambientPaint = new Paint(Paint.ANTI_ALIAS_FLAG), floorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF floor = new RectF();
        private float cx, cy, r;

        Glow(Context c, int color, int ambientAlpha, int floorAlpha) {
            super(c);
            this.color = color;
            this.ambientAlpha = ambientAlpha;
            this.floorAlpha = floorAlpha;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override public boolean hasOverlappingRendering() { return false; }   // alpha vira fator do paint: sem camada fora de tela

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            if (w <= 0 || h <= 0) return;
            cx = w / 2f;
            cy = h * 0.5f;
            r = w * 0.5f;   // elipse que morre exatamente na borda: o disco maior era cortado e virava um retângulo atrás do carro
            int c0 = (color & 0x00FFFFFF) | (ambientAlpha << 24);
            ambientPaint.setShader(new RadialGradient(cx, cy, r, c0, color & 0x00FFFFFF, Shader.TileMode.CLAMP));
            Matrix e = new Matrix();
            e.setScale(1f, h / (float) w, cx, cy);
            ambientPaint.getShader().setLocalMatrix(e);
            // piso: elipse achatada na base da foto (foto ~96% da largura, proporção ~1,54; base a ~0,86 da meia altura da foto)
            float photoH = Math.min(w * 0.96f / 1.54f, h * 0.96f);
            float fy = h * 0.5f + photoH * 0.43f, rx = w * 0.46f, ry = rx * 0.17f;
            floor.set(cx - rx, fy - ry, cx + rx, fy + ry);
            int f0 = (color & 0x00FFFFFF) | (floorAlpha << 24);
            floorPaint.setShader(new RadialGradient(cx, fy, rx, f0, color & 0x00FFFFFF, Shader.TileMode.CLAMP));
            Matrix m = new Matrix();
            m.setScale(1f, ry / rx, cx, fy);
            floorPaint.getShader().setLocalMatrix(m);
        }

        @Override
        protected void onDraw(Canvas c) {
            if (r <= 0f) return;
            c.drawRect(0, 0, getWidth(), getHeight(), ambientPaint);
            c.drawOval(floor, floorPaint);
        }
    }
}
