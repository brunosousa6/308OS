package br.os308.shell.widget;

import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import br.os308.shell.core.Palette;
import br.os308.shell.core.Ui;

/**
 * Indicador de rolagem para listas longas: barra sempre visível + degradê na borda inferior + seta enquanto houver
 * conteúdo abaixo. Some sozinho quando o fim é alcançado ou o conteúdo cabe. Só reage a layout/rolagem (nunca por frame).
 */
public final class ScrollHint {
    private ScrollHint() {}

    /** Envolve o {@code sv} num FrameLayout que já traz o indicador; devolver este FrameLayout no lugar do ScrollView. */
    public static FrameLayout wrap(Ui ui, ScrollView sv) {
        FrameLayout box = new FrameLayout(ui.ctx());
        sv.setVerticalScrollBarEnabled(true);
        sv.setScrollbarFadingEnabled(false);
        sv.setScrollBarStyle(View.SCROLLBARS_INSIDE_OVERLAY);
        box.addView(sv, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        final View fade = new View(ui.ctx());
        fade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {Palette.withAlpha(ui.p.bgBottom, 0), Palette.withAlpha(ui.p.bgBottom, 230)}));
        fade.setClickable(false);
        box.addView(fade, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, ui.dp(40), Gravity.BOTTOM));
        // só a seta: o selo "mais" ficava por cima da última linha
        final TextView more = ui.text("▾", 18, ui.p.textDim, true);
        more.setContentDescription("há mais conteúdo abaixo");
        FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        mlp.bottomMargin = 0;
        box.addView(more, mlp);
        final Runnable upd = () -> {
            int v = sv.canScrollVertically(1) ? View.VISIBLE : View.GONE;
            if (fade.getVisibility() != v) { fade.setVisibility(v); more.setVisibility(v); }
        };
        sv.setOnScrollChangeListener((x, sx, sy, ox, oy) -> upd.run());
        sv.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override public void onGlobalLayout() { upd.run(); }
        });
        fade.setVisibility(View.GONE);
        more.setVisibility(View.GONE);
        return box;
    }
}
