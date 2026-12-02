package br.os308.shell.core;

import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;

/**
 * Movimento do Shell: entradas curtas e canceláveis (alpha/translação), que sempre terminam no estado final.
 * Modo leve desliga tudo. Só propriedades compostas pela GPU; nada aqui é contínuo.
 */
public final class Motion {
    private static volatile boolean light;
    private static final DecelerateInterpolator OUT = new DecelerateInterpolator(2.4f);

    private Motion() {}

    public static void setLight(boolean l) { light = l; }

    public static boolean light() { return light; }

    /** Sentido da entrada: +1 vem da direita, -1 da esquerda, 0 só aparece. Aba desconhecida (-1) não desloca. */
    public static int direction(int fromTab, int toTab) {
        return fromTab < 0 || toTab < 0 ? 0 : Integer.compare(toTab, fromTab);
    }

    public static void reset(View v) {
        v.animate().cancel();
        v.setAlpha(1f);
        v.setTranslationX(0f);
        v.setTranslationY(0f);
    }

    public static void enter(View v, int dir, int px) {
        reset(v);
        if (light) return;
        v.setAlpha(0f);
        v.setTranslationX(dir * px);
        v.animate().alpha(1f).translationX(0f).setStartDelay(0).setDuration(300).setInterpolator(OUT);
    }

    /** Filhos sobem em cascata. */
    public static void cascade(ViewGroup g, int px) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            reset(v);
            if (light) continue;
            v.setAlpha(0f);
            v.setTranslationY(px);
            v.animate().alpha(1f).translationY(0f).setStartDelay(60 + 55L * i).setDuration(380).setInterpolator(OUT);
        }
    }

    public static void slideTo(View v, float x) {
        v.animate().cancel();
        if (light || v.getWidth() == 0) v.setTranslationX(x);
        else v.animate().translationX(x).setStartDelay(0).setDuration(360).setInterpolator(OUT);
    }
}
