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
    private int stateKey;
    private boolean stateSet;
    private float warnTarget;

    public CockpitVehicleStage(Ui ui, ThemeSpec th, View.OnClickListener onGreet, View.OnClickListener onStatus) {
        super(ui.ctx());
        setOrientation(VERTICAL);
        Palette p = ui.p;

        greet = ui.text(th.text("home_title"), 17, p.textDim, true);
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
        hero.setInsets(0, 0);
        carFrame.addView(hero, Ui.fill());
        addView(carFrame, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        // aberturas e faróis: estado real das portas, toque abre o Carro
        LinearLayout panel = ui.row();
        panel.setBackground(ui.cardBg(p.surface));
        panel.setPadding(ui.dp(16), ui.dp(8), ui.dp(12), ui.dp(8));
        panel.setMinimumHeight(ui.dp(60));
        panel.setGravity(Gravity.CENTER_VERTICAL);
        panel.setClickable(true);
        panel.setOnClickListener(onStatus);
        LinearLayout at = ui.col();
        at.setGravity(Gravity.CENTER_VERTICAL);
        alert = ui.text("", 17, p.warn, true);
        alert.setMaxLines(1);
        alert.setEllipsize(android.text.TextUtils.TruncateAt.END);
        at.addView(alert, ui.matchW());
        alertSub = ui.label("");
        alertSub.setMaxLines(2);   // o texto de ressalva é composto: cortar o fim, nunca o estado
        alertSub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        noHyphen(alert);
        noHyphen(alertSub);
        at.addView(alertSub, ui.matchW());
        panel.addView(at, Ui.weight(1f));
        lightsChip = ui.chip("Faróis: sem dado", p.textDim, p.surface2);   // faróis/setas; desconhecido nunca vira "apagado"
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
            cy = h * 0.48f;
            r = Math.min(w * 0.62f, h * 0.78f);
            int c0 = (color & 0x00FFFFFF) | (ambientAlpha << 24);
            ambientPaint.setShader(new RadialGradient(cx, cy, r, c0, color & 0x00FFFFFF, Shader.TileMode.CLAMP));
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
            c.drawCircle(cx, cy, r, ambientPaint);
            c.drawOval(floor, floorPaint);
        }
    }
}
