package br.os308.shell.widget;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.core.Ui;
import br.os308.shell.core.UiTokens;

/**
 * Estado de UI (vazio, indisponível, carregando, simulado) com título curto e motivo opcional. Só apresentação: quem chama decide
 * quando o estado ocorre. Estático (sem animação). Views criadas uma vez; {@link #set} só troca textos.
 */
public final class StateLine extends LinearLayout {
    public enum Variant { EMPTY, UNAVAILABLE, LOADING, SIMULATED }

    private final Ui ui;
    private final TextView head, why;
    private final Icon icon;
    private boolean showIcon = true;

    /** Título padrão por variante (lógica pura, testável na JVM). */
    public static String headline(Variant v) {
        switch (v) {
            case EMPTY: return "Sem dados";
            case UNAVAILABLE: return "Indisponível";
            case LOADING: return "Carregando…";
            default: return "Simulado";
        }
    }

    /** Título: o personalizado (se não vazio) ou o padrão. */
    public static String headline(Variant v, String custom) {
        return custom == null || custom.trim().isEmpty() ? headline(v) : custom;
    }

    /** Motivo normalizado: null/vazio => sem linha de motivo. */
    public static String reason(String r) {
        return r == null || r.trim().isEmpty() ? null : r.trim();
    }

    public StateLine(Ui ui) {
        super(ui.ctx());
        this.ui = ui;
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        icon = new Icon(Icon.Kind.DIAG, ui.p.textDim);
        View iv = new View(ui.ctx());
        iv.setBackground(icon);
        addView(iv, new LayoutParams(ui.dp(32), ui.dp(32)));
        head = ui.text("", UiTokens.FONT_BODY, ui.p.text, true);
        head.setGravity(Gravity.CENTER);
        head.setSingleLine(true);
        addView(head, ui.margins(ui.wrap(), 0, 8, 0, 0));
        why = ui.label("");
        why.setGravity(Gravity.CENTER);
        why.setMaxLines(2);
        addView(why, ui.margins(ui.wrap(), 0, 4, 0, 0));
    }

    /** Cria já configurado. */
    public static StateLine of(Ui ui, Variant v, String title, String reason) {
        StateLine s = new StateLine(ui);
        s.set(v, title, reason);
        return s;
    }

    /** Versão compacta (cartões baixos): sem ícone, texto alinhado à esquerda. Chamar antes de {@link #set}. */
    public StateLine compact() {
        showIcon = false;
        setGravity(Gravity.START);
        head.setGravity(Gravity.START);
        why.setGravity(Gravity.START);
        return this;
    }

    public void set(Variant v, String title, String reason) {
        Ui.setTextIfChanged(head, headline(v, title));   // chamado a cada snapshot: texto igual não força novo layout
        int color = v == Variant.SIMULATED ? ui.p.warn : v == Variant.UNAVAILABLE ? ui.p.textDim : ui.p.text;
        head.setTextColor(color);
        String r = reason(reason);
        Ui.setTextIfChanged(why, r == null ? "" : r);
        why.setVisibility(r == null ? View.GONE : View.VISIBLE);
        // LOADING sem ícone de diagnóstico: só texto estático
        getChildAt(0).setVisibility(v == Variant.LOADING || !showIcon ? View.GONE : View.VISIBLE);
    }
}
