package br.os308.shell.widget;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.core.Motion;
import br.os308.shell.core.Palette;
import br.os308.shell.core.Ui;

/** Abas internas de um grupo de telas, com destaque deslizante. {@link #bind} troca o grupo; destino = id de tela. */
public final class SegmentBar extends FrameLayout {
    /** Destino = id de tela; `anchor` é a aba tocada, para o aviso de bloqueio nascer perto do toque (C31). */
    public interface Nav { void go(String key, View anchor); }

    private static final String[][] CAR = {{"bordo", "Painel"}, {"trip", "Veículo"}, {"tripab", "Computador"},
            {"obd", "Motor"}, {"car_more", "Mais"}};   // a Caixa CAN (técnica, desligada de fábrica) fica no menu do "Mais"
    private static final String[][] MEDIA = {{"music", "Mídia"}, {"radio", "Rádio"}, {"bluetooth", "Telefone"}, {"eq", "Som"}, {"player", "Arquivos"}};
    private final Ui ui;
    private final View pill;
    private final LinearLayout row;
    private String[][] group;
    private int active = -1;

    public SegmentBar(Context c, Ui ui) {
        super(c);
        this.ui = ui;
        setBackground(ui.round(Palette.withAlpha(ui.p.text, 18), ui.p.radiusDp));
        setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        pill = new View(c);
        pill.setBackground(ui.round(Palette.withAlpha(ui.p.glow, 90), Math.max(8, ui.p.radiusDp - 3)));
        addView(pill, new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));
        row = ui.row();
        addView(row, Ui.fill());
        row.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (r - l != or - ol) v.post(this::place); });
    }

    /** Grupo da tela, ou null (sem abas). Puro. */
    public static String[][] groupOf(String key) {
        if (isCarMore(key)) return CAR;
        for (String[][] g : new String[][][] {CAR, MEDIA}) if (indexIn(g, key) >= 0) return g;
        return null;
    }

    public static int indexIn(String[][] g, String key) {
        if (isCarMore(key)) key = "car_more";
        for (int i = 0; i < g.length; i++) if (g[i][0].equals(key)) return i;
        return -1;
    }

    private static boolean isCarMore(String key) {
        return "canbox".equals(key) || "charts".equals(key) || "maint".equals(key) || "diag".equals(key)
                || "bordoraw".equals(key) || "rom".equals(key) || "parking".equals(key)
                || "calib".equals(key) || "blackbox".equals(key)
                || "perf".equals(key) || "kit".equals(key)
                || "elechealth".equals(key) || "enginehealth".equals(key) || "brakes".equals(key) || "climate".equals(key)
                || "tyres".equals(key) || "wheelctl".equals(key) || "tripxray".equals(key);   // sem as abas, estas telas não tinham saída   // C06: calibração e caixa-preta ficam no grupo Mais
    }

    /** Mostra o grupo da tela `key`; devolve false (e some) se ela não tem abas. */
    public boolean bind(String key, Nav nav) {
        String[][] g = groupOf(key);
        setVisibility(g == null ? GONE : VISIBLE);
        if (g == null) { active = -1; return false; }
        if (g != group) {
            group = g;
            active = -1;
            row.removeAllViews();
            for (String[] s : g) {
                TextView t = ui.text(s[1], 17, ui.p.textDim, true);
                t.setGravity(Gravity.CENTER);
                t.setMinHeight(ui.dp(56));
                t.setOnClickListener(v -> nav.go("car_more".equals(s[0]) ? "diag" : s[0], v));
                row.addView(t, Ui.weight(1));
            }
        }
        int was = active;
        active = indexIn(g, key);
        for (int i = 0; i < row.getChildCount(); i++) ((TextView) row.getChildAt(i)).setTextColor(i == active ? ui.p.text : ui.p.textDim);
        if (was >= 0) place(); else post(this::jump);
        return true;
    }

    private void jump() { pill.animate().cancel(); if (size()) pill.setTranslationX(row.getChildAt(active).getLeft()); }

    private void place() { if (size()) Motion.slideTo(pill, row.getChildAt(active).getLeft()); }

    private boolean size() {
        if (active < 0 || active >= row.getChildCount() || row.getWidth() == 0) return false;
        int w = row.getWidth() / row.getChildCount();
        if (pill.getLayoutParams().width != w) { pill.getLayoutParams().width = w; pill.requestLayout(); }
        return true;
    }
}
