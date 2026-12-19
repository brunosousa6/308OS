package br.os308.shell.widget;

import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.core.Ui;
import br.os308.shell.radar.RadarAlertPolicy;
import br.os308.shell.radar.RadarFeed;

/**
 * C23: faixa de aviso de radar (1 linha grande: tipo + limite + distância; embaixo, fixa e pequena, a atribuição da base
 * comunitária). Fica no topo do root, sobre qualquer tela do Shell (Home, mapa, projeção do Android Auto embutida) sem janela de
 * sistema e sem permissão nova. Não captura toque (a tela de baixo continua responsiva). Sem alocação por frame: os fundos e
 * os dois textos são criados uma vez e a linha grande só muda quando muda.
 */
public final class RadarChip {
    private static final int INFO_BG = 0xFFB26A00, SLOW_BG = 0xFFC62828;   // âmbar / vermelho: contraste alto com texto branco
    /** Atribuição ODbL (ADR-025) + aviso do card C23, fixa. */
    public static final String NOTE = "Base comunit\u00E1ria Pardal (ODbL) \u00B7 siga a placa";
    private final LinearLayout box;
    private final TextView line;
    private final GradientDrawable infoBg, slowBg;
    private RadarAlertPolicy.Level shown = RadarAlertPolicy.Level.NONE;

    public RadarChip(Ui ui) {
        box = new LinearLayout(ui.ctx());
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(ui.dp(24), ui.dp(8), ui.dp(24), ui.dp(6));
        line = ui.text("", 28, 0xFFFFFFFF, true);
        line.setGravity(Gravity.CENTER);
        line.setSingleLine(true);
        box.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView note = ui.text(NOTE, 14, 0xFFFFFFFF, false);
        note.setGravity(Gravity.CENTER);
        note.setSingleLine(true);
        box.addView(note, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        infoBg = ui.round(INFO_BG, 14);
        slowBg = ui.round(SLOW_BG, 14);
        box.setBackground(infoBg);
        box.setClickable(false);
        box.setFocusable(false);
        box.setVisibility(View.GONE);
    }

    public View view() { return box; }

    public FrameLayout.LayoutParams layoutParams(Ui ui) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = ui.dp(68);   // logo abaixo da barra superior (60-64 dp)
        return lp;
    }

    /** {@code visible} falso (ré/câmera) ou aviso NONE/vazio escondem. */
    public void show(RadarAlertPolicy.Alert a, boolean visible) {
        String t = visible ? RadarFeed.chipText(a) : "";
        if (t.isEmpty()) {
            if (shown != RadarAlertPolicy.Level.NONE) { shown = RadarAlertPolicy.Level.NONE; box.setVisibility(View.GONE); }
            return;
        }
        if (a.level != shown) box.setBackground(a.level == RadarAlertPolicy.Level.SLOW_DOWN ? slowBg : infoBg);
        shown = a.level;
        Ui.setTextIfChanged(line, t);
        if (box.getVisibility() != View.VISIBLE) box.setVisibility(View.VISIBLE);
    }

    public boolean isShowing() { return shown != RadarAlertPolicy.Level.NONE; }
}
