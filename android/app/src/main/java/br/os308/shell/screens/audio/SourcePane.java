package br.os308.shell.screens.audio;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import br.os308.shell.core.Ui;

/** Aba "Fonte atual": por fonte, se o DSP está REALMENTE no caminho do áudio (ver {@link SourceStatus}). */
public final class SourcePane {
    private static final int N = 4;
    private final Ui ui;
    private final ScrollView root;
    private final TextView[] badge = new TextView[N], text = new TextView[N], use = new TextView[N];
    private final String[] shown = new String[N];

    public SourcePane(Ui ui) {
        this.ui = ui;
        root = new ScrollView(ui.ctx());
        LinearLayout col = ui.col();
        root.addView(col);
        SourceStatus.Source[] src = SourceStatus.Source.values();
        for (int i = 0; i < N; i++) {
            LinearLayout card = ui.card();
            card.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(10));
            LinearLayout head = ui.row();
            head.addView(ui.text(src[i].label, 19, ui.p.text, true), ui.wrap());
            use[i] = ui.text("EM USO", 12, ui.p.accentText, true);
            use[i].setBackground(ui.round(ui.p.accent, 20));
            use[i].setPadding(ui.dp(10), ui.dp(3), ui.dp(10), ui.dp(3));
            use[i].setVisibility(View.GONE);
            head.addView(use[i], ui.margins(ui.wrap(), 10, 0, 0, 0));
            View sp = new View(ui.ctx());
            head.addView(sp, Ui.weight(1));
            badge[i] = ui.text("", 13, ui.p.text, true);
            badge[i].setPadding(ui.dp(12), ui.dp(4), ui.dp(12), ui.dp(4));
            head.addView(badge[i], ui.wrap());
            card.addView(head, ui.matchW());
            text[i] = ui.text("", 16, ui.p.textDim, false);
            card.addView(text[i], ui.margins(ui.matchW(), 0, 4, 0, 0));
            col.addView(card, ui.margins(ui.matchW(), 0, i == 0 ? 0 : 8, 0, 0));
        }
    }

    public View view() { return root; }

    /** Atualiza os cartões (na ordem de {@link SourceStatus.Source}); só mexe nas views que mudaram. */
    public void update(SourceStatus[] all) {
        for (int i = 0; i < N && i < all.length; i++) {
            SourceStatus s = all[i];
            String key = s.level + "|" + s.inUse + "|" + s.text;
            if (key.equals(shown[i])) continue;
            shown[i] = key;
            int color;
            switch (s.level) {
                case ACTIVE: color = ui.p.ok; break;
                case BYPASS: case UNKNOWN: case READY: color = ui.p.warn; break;
                default: color = ui.p.textDim; break;
            }
            badge[i].setText(s.badge());
            badge[i].setTextColor(s.level == SourceStatus.Level.NONE || s.level == SourceStatus.Level.IDLE ? ui.p.text : ui.p.accentText);
            badge[i].setBackground(ui.round(s.level == SourceStatus.Level.NONE || s.level == SourceStatus.Level.IDLE ? ui.p.surface2 : color, 20));
            text[i].setText(s.text);
            use[i].setVisibility(s.inUse ? View.VISIBLE : View.GONE);
        }
    }
}
