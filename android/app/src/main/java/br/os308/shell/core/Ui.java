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
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp * p.fontScale);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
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
        t.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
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
        TextView b = text(label, 18, primary ? p.accentText : p.text, true);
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
        b.setBackground(ripple(primary ? primaryBg(Math.max(8, p.radiusDp - 4)) : cardBg(p.surface2)));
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

    static int primaryTop(Palette p) { return Palette.over(Palette.withAlpha(p.accent, 0x99), p.bgBottom); }

    static int primaryLow(Palette p) { return Palette.over(Palette.withAlpha(p.accent, 0x80), p.bgBottom); }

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
        r.addView(text(s, 18, p.text, true), margins(wrap(), 10, 0, 0, 0));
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
        TextView t = text(s, 13, fg, true);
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
