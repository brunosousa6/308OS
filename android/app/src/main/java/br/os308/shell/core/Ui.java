package br.os308.shell.core;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.widget.Icon;

/**
 * Kit de UI programático (sem AndroidX, sem inflar XML) — leve para o T3/2 GB.
 * Tamanhos em dp; a central é mdpi (1 dp = 1 px), tela 1024×600.
 */
public final class Ui {
    public static final int RADIUS = 14;
    private final Context c;
    public final Palette p;
    public final ThemeSpec theme;

    public Ui(Context c, Palette p, ThemeSpec theme) { this.c = c; this.p = p; this.theme = theme; }

    public Ui(Context c, Palette p) { this(c, p, ThemeSpec.defaults()); }

    public Context ctx() { return c; }

    public int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    public GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    public TextView text(CharSequence s, float sp, int color, boolean bold) {
        return style(new TextView(c), s, sp, color, bold);
    }

    private TextView style(TextView t, CharSequence s, float sp, int color, boolean bold) {
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp * p.fontScale);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        t.setPadding(0, 0, 0, dp(2));   // sem a folga da fonte, a cedilha e a perna do g saíam cortadas em caixa justa
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    /** Mantém a escala definida no tema nas telas que ajustam texto após a criação. */
    public void scaleText(TextView view, float sp) {
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp * p.fontScale);
    }

    /**
     * Só troca o texto quando mudou: {@code setText} com o mesmo conteúdo ainda força medição/layout/redesenho (GPU Mali-400 da central),
     * então caminhos de 1-4 Hz usam este helper. Retorna true se trocou.
     */
    public static boolean setTextIfChanged(TextView t, CharSequence s) {
        if (android.text.TextUtils.equals(t.getText(), s)) return false;
        t.setText(s);
        return true;
    }

    public TextView title(CharSequence s) { return text(s, UiTokens.FONT_TITLE, p.text, true); }
    public TextView label(CharSequence s) { return text(s, UiTokens.FONT_SECONDARY, p.textDim, false); }
    public TextView body(CharSequence s) { return text(s, UiTokens.FONT_BODY, p.text, false); }

    public TextView big(CharSequence s, float sp) {
        TextView t = text(s, sp, p.text, true);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    public LinearLayout col() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public LinearLayout row() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    /** Cartão do tema: preenchimento translúcido, borda fina clara (border_dp 0 = sem contorno) e raio editáveis. */
    public GradientDrawable cardBg(int fill) {
        GradientDrawable g = new GradientDrawable();
        if (p.dark && !theme.isCockpitV2()) {   // vidro: leve clareada no canto superior esquerdo (Cockpit V2: cartão liso, um só preenchimento)
            g.setOrientation(GradientDrawable.Orientation.TL_BR);
            g.setColors(new int[] {lighten(fill), fill});
        } else g.setColor(fill);
        g.setCornerRadius(dp(p.radiusDp));
        if (p.borderDp > 0) g.setStroke(Math.max(1, dp(p.borderDp)), p.line);
        return g;
    }

    private static int lighten(int c) {
        int r = Math.min(255, (c >> 16 & 0xFF) + 22), g = Math.min(255, (c >> 8 & 0xFF) + 26), b = Math.min(255, (c & 0xFF) + 32);
        return (c & 0xFF000000) | r << 16 | g << 8 | b;
    }

    public LinearLayout card() {
        LinearLayout l = col();
        l.setBackground(cardBg(p.surface));
        l.setPadding(dp(18), dp(14), dp(18), dp(14));
        return l;
    }

    /** Botão grande (mín. 64 dp de altura) com feedback de toque leve. */
    public TextView button(CharSequence label, boolean primary, View.OnClickListener l) {
        TextView b = style(new TextView(c) {
            @Override public void setEnabled(boolean on) {      // desabilitado tem de parecer desabilitado
                super.setEnabled(on);
                setAlpha(on ? 1f : 0.4f);
            }
        }, label, 18, p.text, true);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(UiTokens.BUTTON));
        b.setPadding(dp(20), dp(UiTokens.SPACE_SM + 2), dp(20), dp(UiTokens.SPACE_SM + 2));
        setPrimary(b, primary);
        b.setClickable(true);
        b.setFocusable(true);
        b.setOnClickListener(l);
        press(b);
        return b;
    }

    /** Afunda de leve ao toque (nada no modo leve). */
    public static void press(View v) {
        if (Motion.light()) return;
        android.animation.StateListAnimator s = new android.animation.StateListAnimator();
        s.addState(new int[] {android.R.attr.state_pressed}, scale(v, 0.96f));
        s.addState(new int[0], scale(v, 1f));
        v.setStateListAnimator(s);
    }

    private static android.animation.Animator scale(View v, float k) {
        return android.animation.ObjectAnimator.ofPropertyValuesHolder(v, android.animation.PropertyValuesHolder.ofFloat("scaleX", k),
                android.animation.PropertyValuesHolder.ofFloat("scaleY", k)).setDuration(110);
    }

    /** Reaplica o destaque (ativo/inativo) de um botão já criado por {@link #button}. */
    public void setPrimary(TextView b, boolean primary) {
        b.setTextColor(primary ? onPrimary() : p.text);
        b.setBackground(ripple(primary ? primaryBg(Math.max(8, p.radiusDp - 4)) : tonalBg(Math.max(8, p.radiusDp - 4))));
    }

    /** Preenchimento de deslizante: o mesmo tom do botão ativo, com texto legível por cima. */
    public static int sliderFill(Palette p) { return p.dark ? primaryTop(p) : Palette.over(Palette.withAlpha(p.accent, 0x73), p.bgBottom); }

    /** Bloco do painel rápido: ícone em cima, nome embaixo; aceso quando ativo. */
    public TextView quickTile(Icon.Kind kind, CharSequence label, boolean on, View.OnClickListener l) {
        TextView t = button(label, on, l);
        scaleText(t, 15);
        t.setSingleLine(true);
        t.setMinHeight(dp(84));
        t.setPadding(dp(6), dp(14), dp(6), dp(10));
        Icon ic = new Icon(kind, on ? onPrimary() : p.text);
        ic.setBounds(0, 0, dp(30), dp(30));
        t.setCompoundDrawables(null, ic, null, null);
        return t;
    }

    /** Botão secundário: a cor de destaque bem fraca e um fio da mesma cor (o cinza cheio parecia desabilitado). */
    public GradientDrawable tonalBg(int radiusDp) {
        GradientDrawable g = round(Palette.withAlpha(p.accent, p.dark ? 0x24 : 0x1C), radiusDp);
        g.setStroke(Math.max(1, dp(1)), Palette.withAlpha(p.accent, p.dark ? 0x3A : 0x4D));
        return g;
    }

    /** Fundo de popup e painel: opaco (há conteúdo atrás), canto maior e fio claro. */
    public GradientDrawable sheetBg() {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                p.dark ? new int[] {lighten(Palette.opaque(p.bgTop)), Palette.opaque(p.bgTop)} : new int[] {Palette.opaque(p.bgTop), Palette.opaque(p.bgTop)});
        g.setCornerRadius(dp(24));
        g.setStroke(Math.max(1, dp(1)), Palette.withAlpha(p.text, 0x24));
        return g;
    }

    /**
     * Botão sobre o vídeo do Android Auto: pílula escura OPACA, ícone e texto brancos e contorno claro. Não usa a paleta: o fundo é
     * o mapa do telefone (claro ou escuro), não o tema do Shell.
     */
    public TextView videoButton(Icon.Kind kind, CharSequence label, View.OnClickListener l) {
        TextView b = style(new TextView(c), label, UiTokens.DRIVE_FONT_TEXT, 0xFFFFFFFF, true);
        GradientDrawable g = round(0xFF10182A, 28);
        g.setStroke(dp(2), 0xFFB9CCF2);
        b.setBackground(ripple(g));
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(UiTokens.TOUCH_PRIMARY));
        b.setPadding(dp(16), 0, dp(20), 0);
        Icon ic = new Icon(kind, 0xFFFFFFFF);
        ic.setBounds(0, 0, dp(26), dp(26));
        b.setCompoundDrawables(ic, null, null, null);
        b.setCompoundDrawablePadding(dp(8));
        b.setElevation(dp(6));
        b.setOnClickListener(l);
        press(b);
        return b;
    }

    private static RippleDrawable ripple(GradientDrawable g) { return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), g, null); }

    // ---- Base visual de 2026-12: destaque tonal e peças comuns. Tudo sai da paleta do tema (editável), sem cor fixa.

    /**
     * Fundo de destaque. No escuro, o azul do tema puxado para o fundo, com leve brilho em cima: o azul cheio ofuscava à noite e
     * disputava com os dados. No claro, a cor cheia do tema. O texto por cima é sempre {@link #onPrimary}.
     */
    public GradientDrawable primaryBg(int radiusDp) {
        if (!p.dark) return round(p.accent, radiusDp);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {primaryTop(p), primaryLow(p)});
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    static int primaryTop(Palette p) { return Palette.over(Palette.withAlpha(p.accent, primaryAlpha(p)), p.bgBottom); }

    static int primaryLow(Palette p) { return Palette.over(Palette.withAlpha(p.accent, primaryAlpha(p) * 5 / 6), p.bgBottom); }

    /** Força do destaque: a maior (até 60%) em que o texto claro ainda tem 4,5:1. Destaque claro (âmbar, turquesa, gelo) escurece mais. */
    private static int primaryAlpha(Palette p) {
        int a = 0x99;
        while (a > 0x40 && ThemeSpec.contrast(p.text, Palette.over(Palette.withAlpha(p.accent, a), p.bgBottom)) < 4.5) a -= 3;
        return a;
    }

    /** Texto e ícone sobre {@link #primaryBg}: o do tema com mais contraste no ponto mais claro do fundo. */
    public int onPrimary() { return onPrimary(p); }

    static int onPrimary(Palette p) {
        if (!p.dark) return p.accentText;
        int top = primaryTop(p);
        return ThemeSpec.contrast(p.text, top) >= ThemeSpec.contrast(p.accentText, top) ? p.text : p.accentText;
    }

    /** Título de seção: barra curta na cor de destaque e texto. */
    public LinearLayout section(CharSequence s) {
        LinearLayout r = row();
        View bar = new View(c);
        bar.setBackground(round(p.accent, 2));
        r.addView(bar, new LinearLayout.LayoutParams(dp(4), dp(18)));
        r.addView(text(s, UiTokens.FONT_CARD_TITLE, p.text, true), margins(wrap(), 10, 0, 0, 0));
        return r;
    }

    /** Selo de estado: texto na cor do estado sobre a mesma cor bem fraca. */
    public TextView pill(CharSequence s, int color) {
        TextView t = text(s, 14, color, true);
        t.setPadding(dp(10), dp(5), dp(10), dp(5));
        setPill(t, color);
        return t;
    }

    public void setPill(TextView t, int color) {
        if (Integer.valueOf(color).equals(t.getTag())) return;    // chamado a 1-4 Hz: só refaz o fundo quando a cor muda
        t.setTag(color);
        t.setTextColor(color);
        t.setBackground(round(Palette.withAlpha(color, 0x26), 14));
    }

    /** Ícone dentro de um quadrado arredondado com a cor bem fraca. */
    public ImageView iconBadge(Icon.Kind kind, int color, int sizeDp) {
        ImageView v = new ImageView(c);
        v.setImageDrawable(new Icon(kind, color));
        int pad = dp(sizeDp * 0.24f);
        v.setPadding(pad, pad, pad, pad);
        v.setBackground(round(Palette.withAlpha(color, 0x26), sizeDp / 4));
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return v;
    }

    /** Cartão de menu: ícone, título e uma linha de explicação. O cartão inteiro é o alvo de toque. */
    public LinearLayout tile(Icon.Kind kind, CharSequence title, CharSequence hint, View.OnClickListener l) {
        LinearLayout t = col();
        t.setBackground(ripple(cardBg(p.surface)));
        t.setPadding(dp(16), dp(14), dp(16), dp(12));
        LinearLayout head = row();
        head.addView(iconBadge(kind, p.accent, 40));
        TextView name = text(title, 19, p.text, true);
        name.setMaxLines(2);
        head.addView(name, margins(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 12, 0, 0, 0));
        t.addView(head, matchW());
        TextView sub = label(hint);
        sub.setMaxLines(2);
        t.addView(sub, margins(matchW(), 0, 10, 0, 0));
        t.setContentDescription(title + ". " + hint);
        t.setClickable(true);
        t.setFocusable(true);
        t.setOnClickListener(l);
        press(t);
        return t;
    }

    /** Linha de dado: nome e nota à esquerda, valor à direita. */
    public static final class DataRow {
        public final LinearLayout view;
        public final TextView name, note, value;
        DataRow(LinearLayout view, TextView name, TextView note, TextView value) {
            this.view = view;
            this.name = name;
            this.note = note;
            this.value = value;
        }
    }

    public DataRow dataRow(CharSequence name) {
        LinearLayout r = row();
        r.setMinimumHeight(dp(UiTokens.TOUCH_MIN));
        r.setPadding(0, dp(6), 0, dp(6));
        LinearLayout left = col();
        TextView n = text(name, UiTokens.FONT_BODY, p.text, false), note = label("");
        note.setVisibility(View.GONE);
        left.addView(n, matchW());
        left.addView(note, margins(matchW(), 0, 2, 0, 0));
        r.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView v = text("—", 20, p.text, true);
        r.addView(v, margins(wrap(), 12, 0, 0, 0));
        return new DataRow(r, n, note, v);
    }

    /** Fio entre linhas de um cartão. */
    public View divider() {
        View v = new View(c);
        v.setBackgroundColor(Palette.withAlpha(p.textDim, 0x26));
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        return v;
    }

    /** Interruptor em linha: nome e nota à esquerda, chave à direita. A linha inteira é o alvo (56 dp). */
    public static final class ToggleRow {
        public final LinearLayout view;
        public final TextView name, note;
        private final Switch knob;
        private boolean on;

        ToggleRow(LinearLayout view, TextView name, TextView note, Switch knob) {
            this.view = view;
            this.name = name;
            this.note = note;
            this.knob = knob;
        }

        public boolean on() { return on; }

        public void set(boolean v) {
            on = v;
            knob.set(v);
            view.setContentDescription(name.getText() + ": " + (v ? "ligado" : "desligado"));
        }

        /** null ou vazio esconde a nota. */
        public void note(CharSequence s) {
            boolean has = s != null && s.length() > 0;
            if (has) setTextIfChanged(note, s);
            note.setVisibility(has ? View.VISIBLE : View.GONE);
        }
    }

    /** Desenho da chave: trilho e bolinha, que desliza ao toque (parada no modo leve). */
    private static final class Switch extends View {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final int track, trackOn, dot, dotOn;
        private boolean on;
        private final Slider at = new Slider(this);

        Switch(Context c, Palette p) {
            super(c);
            track = Palette.withAlpha(p.textDim, 0x40);
            trackOn = p.accent;
            dot = p.textDim;
            dotOn = p.dark ? p.text : p.accentText;
        }

        void set(boolean v) { if (on != v) { on = v; at.to(v ? 1f : 0f); } }

        @Override protected void onDraw(android.graphics.Canvas k) {
            float h = getHeight(), w = getWidth(), r = h / 2;
            paint.setColor(on ? trackOn : track);
            k.drawRoundRect(0, 0, w, h, r, r, paint);
            paint.setColor(on ? dotOn : dot);
            k.drawCircle(r + (w - 2 * r) * at.value, r, r * 0.72f, paint);
        }
    }

    /** Posição animada de um desenho (chave, pílula): salta se a view ainda não está na tela ou no modo leve. */
    private static final class Slider {
        private final View v;
        private android.animation.ValueAnimator run;
        float value;

        Slider(View v) { this.v = v; }

        void to(float target) {
            if (run != null) run.cancel();
            if (Motion.light() || !v.isShown() || v.getWidth() == 0) { value = target; v.invalidate(); return; }
            run = android.animation.ValueAnimator.ofFloat(value, target).setDuration(Motion.Time.TOUCH);
            run.setInterpolator(new android.view.animation.DecelerateInterpolator(2f));
            run.addUpdateListener(a -> { value = (Float) a.getAnimatedValue(); v.invalidate(); });
            run.start();
        }
    }

    /** Linha da {@link Choice}: a pílula do item ativo desliza por trás dos textos. */
    private final class ChoiceRow extends LinearLayout {
        private final GradientDrawable pill = primaryBg(Math.max(6, p.radiusDp - 8));
        private final Slider at = new Slider(this);
        private boolean on;

        ChoiceRow() {
            super(c);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setWillNotDraw(false);
        }

        void move(int index) {
            boolean was = on;
            on = index >= 0;
            if (on && was) at.to(index);
            else { if (on) at.value = index; invalidate(); }
        }

        @Override protected void onDraw(android.graphics.Canvas k) {
            super.onDraw(k);
            if (!on || getChildCount() == 0) return;
            float w = (getWidth() - getPaddingLeft() - getPaddingRight()) / (float) getChildCount();
            int l = Math.round(getPaddingLeft() + w * at.value);
            pill.setBounds(l, getPaddingTop(), l + Math.round(w), getHeight() - getPaddingBottom());
            pill.draw(k);
        }
    }

    /** Texto de dado simulado, no mesmo roxo do selo e legível nos dois temas. */
    public int simText() { return p.dark ? br.os308.shell.widget.MetricCard.SIM_ON_DARK : br.os308.shell.widget.MetricCard.SIM_ON_LIGHT; }

    /** Linha que começa por SIMULADO fica roxa; as outras usam a cor normal. */
    public void markSim(TextView t, int normal) {
        int c = t.getText().toString().startsWith("SIMULADO") ? simText() : normal;
        if (t.getCurrentTextColor() != c) t.setTextColor(c);
    }

    /** Texto discreto sobre um selo cinza: o secundário do tema clareado (ou escurecido) até 4,5:1. */
    public int dimOnChip() { return dimOnChip(p); }

    static int dimOnChip(Palette p) {
        int bg = Palette.over(p.surface2, Palette.over(p.surface, p.dark ? p.bgTop : p.bgBottom)), c = p.textDim;
        for (int a = 0x18; a <= 0xFF && ThemeSpec.contrast(c, bg) < 4.8; a += 0x18) c = Palette.over(Palette.withAlpha(p.text, a), p.textDim);
        return c;
    }

    /** Selo de dado simulado: sempre roxo, porque laranja é alerta. */
    public TextView simPill() { return chip("SIMULADO", 0xFFFFFFFF, 0xFF8E2DA8); }

    /** Quem chama muda a preferência e depois {@link ToggleRow#set}. */
    public ToggleRow toggleRow(CharSequence name, CharSequence note, boolean on, View.OnClickListener l) {
        DataRow d = dataRow(name);
        d.view.removeView(d.value);
        d.view.setMinimumHeight(dp(UiTokens.TOUCH_PRIMARY));
        d.name.setPadding(0, 0, dp(12), dp(2));
        Switch k = new Switch(c, p);
        d.view.addView(k, new LinearLayout.LayoutParams(dp(52), dp(28)));
        d.view.setClickable(true);
        d.view.setFocusable(true);
        d.view.setOnClickListener(l);
        ToggleRow t = new ToggleRow(d.view, d.name, d.note, k);
        t.note(note);
        t.set(on);
        return t;
    }

    public interface Pick { void pick(int index); }

    /** Escolha de um entre poucos, em pílulas encostadas. */
    public final class Choice {
        public final LinearLayout view = new ChoiceRow();
        private final TextView[] items;
        private int active = -1;

        Choice(String[] labels, final Pick pick) {
            view.setBackground(round(Palette.withAlpha(p.text, 18), Math.max(8, p.radiusDp - 4)));
            view.setPadding(dp(4), dp(4), dp(4), dp(4));
            items = new TextView[labels.length];
            for (int i = 0; i < labels.length; i++) {
                final int at = i;
                items[i] = text(labels[i], UiTokens.FONT_BODY, p.textDim, true);
                items[i].setGravity(Gravity.CENTER);
                items[i].setPadding(dp(12), 0, dp(12), 0);
                items[i].setOnClickListener(v -> pick.pick(at));
                view.addView(items[i], new LinearLayout.LayoutParams(0, dp(UiTokens.TOUCH_MIN), 1));
            }
        }

        /** -1 = nenhum. */
        public void set(int index) {
            if (index == active) return;
            active = index;
            ((ChoiceRow) view).move(index);
            for (int i = 0; i < items.length; i++) {
                items[i].setTextColor(i == index ? onPrimary() : p.textDim);
                items[i].setSelected(i == index);
            }
        }
    }

    public Choice choice(String[] labels, int active, Pick pick) {
        Choice k = new Choice(labels, pick);
        k.set(active);
        return k;
    }

    /** Nada em repouso; acende na cor de destaque só durante o toque. */
    public RippleDrawable pressBg() { return new RippleDrawable(ColorStateList.valueOf(Palette.withAlpha(p.accent, 0x55)), null, round(0xFFFFFFFF, 14)); }

    /** Linha de menu ou lista de popup: texto à esquerda, 56 dp, só o toque acende (sem caixa cinza por item). */
    public TextView menuRow(CharSequence label, View.OnClickListener l) {
        TextView t = text(label, 18, p.text, true);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(dp(UiTokens.TOUCH_PRIMARY));
        t.setPadding(dp(16), dp(6), dp(16), dp(6));
        t.setBackground(pressBg());
        t.setClickable(true);
        t.setFocusable(true);
        t.setOnClickListener(l);
        return t;
    }

    public interface Build { View build(); }

    /** Bloco recolhido: o conteúdo técnico só é criado no primeiro toque. */
    public LinearLayout details(final CharSequence summary, final Build content) {
        final LinearLayout box = col();
        final TextView head = text("▸  " + summary, UiTokens.FONT_BODY, p.textDim, true);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setMinHeight(dp(UiTokens.TOUCH_PRIMARY));
        box.addView(head, matchW());
        final View[] made = new View[1];
        head.setOnClickListener(v -> {
            boolean open = made[0] == null || made[0].getVisibility() != View.VISIBLE;
            if (made[0] == null) box.addView(made[0] = content.build(), matchW());
            made[0].setVisibility(open ? View.VISIBLE : View.GONE);
            head.setText((open ? "▾  " : "▸  ") + summary);
        });
        return box;
    }

    /** Campo de texto com caixa visível e 56 dp. */
    public android.widget.EditText field(CharSequence hint) {
        android.widget.EditText e = new android.widget.EditText(c);
        e.setSingleLine(true);
        e.setHint(hint);
        e.setTextColor(p.text);
        e.setHintTextColor(p.textDim);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, UiTokens.FONT_BODY * p.fontScale);
        GradientDrawable g = round(Palette.withAlpha(p.text, 0x12), Math.max(8, p.radiusDp - 6));
        g.setStroke(Math.max(1, dp(1)), Palette.withAlpha(p.textDim, 0x66));
        e.setBackground(g);
        e.setMinHeight(dp(UiTokens.TOUCH_PRIMARY));
        e.setPadding(dp(14), 0, dp(14), 0);
        return e;
    }

    /** Tela ou cartão ainda sem dado: diz o que falta. Nunca um número. */
    public LinearLayout empty(Icon.Kind kind, CharSequence title, CharSequence hint) {
        LinearLayout e = col();
        e.setGravity(Gravity.CENTER);
        e.setPadding(dp(24), dp(20), dp(24), dp(20));
        e.addView(iconBadge(kind, p.textDim, 64));
        TextView t = text(title, 20, p.text, true), h = text(hint, 16, p.textDim, false);
        t.setGravity(Gravity.CENTER);
        h.setGravity(Gravity.CENTER);
        e.addView(t, margins(matchW(), 0, 14, 0, 0));
        e.addView(h, margins(matchW(), 0, 6, 0, 0));
        return e;
    }

    public TextView chip(CharSequence s, int fg, int bg) {
        TextView t = text(s, 14, fg, true);
        t.setPadding(dp(10), dp(4), dp(10), dp(4));
        t.setBackground(round(bg, 20));
        return t;
    }

    /** Define o rótulo de acessibilidade de um controle só de ícone. */
    public static <V extends View> V labelIcon(V v, String desc) {
        v.setContentDescription(desc);
        return v;
    }

    /** Garante área de toque mínima de 48 dp. */
    public static <V extends View> V minTouch(V v, Context ctx) {
        float d = ctx.getResources().getDisplayMetrics().density;
        v.setMinimumWidth(Math.round(UiTokens.TOUCH_MIN * d));
        v.setMinimumHeight(Math.round(UiTokens.TOUCH_MIN * d));
        return v;
    }

    public View space(int wDp, int hDp) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(wDp), dp(hDp)));
        return v;
    }

    public static LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, w);
    }

    public static LinearLayout.LayoutParams vweight(float w) {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, w);
    }

    public LinearLayout.LayoutParams margins(LinearLayout.LayoutParams lp, int l, int t, int r, int b) {
        lp.setMargins(dp(l), dp(t), dp(r), dp(b));
        return lp;
    }

    public static FrameLayout.LayoutParams fill() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    public LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public LinearLayout.LayoutParams matchW() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    /** Par rótulo/valor para painéis de dados. Retorna o TextView do valor para atualização. */
    public TextView metric(LinearLayout parent, String label, String unit) {
        LinearLayout box = col();
        box.addView(label(label));
        LinearLayout r = row();
        r.setGravity(Gravity.BOTTOM);
        TextView v = big("—", UiTokens.FONT_METRIC);
        r.addView(v);
        if (unit != null && !unit.isEmpty()) {
            TextView u = label(" " + unit);
            u.setPadding(dp(UiTokens.SPACE_XS), 0, 0, dp(UiTokens.SPACE_XS));
            r.addView(u);
        }
        box.addView(r);
        box.setPadding(0, dp(6), 0, dp(6));
        parent.addView(box, matchW());
        return v;
    }

    public static String fmt(Float f, int decimals) {
        if (f == null) return "—";
        return decimals == 0 ? String.valueOf(Math.round(f)) : String.format(java.util.Locale.US, "%." + decimals + "f", f).replace('.', ',');
    }
}
