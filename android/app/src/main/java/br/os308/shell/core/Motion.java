package br.os308.shell.core;

import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;

/**
 * Movimento do Shell: entradas curtas e canceláveis (alpha/translação), que sempre terminam no estado final.
 * Modo leve desliga tudo. Só propriedades compostas pela GPU; nada aqui é contínuo.
 *
 * <p>C31 — padrão único de tempos ({@link Time}) e plano por modo ({@link Plan}): toque 110 ms, entrada 160 ms,
 * cartão 220 ms, saída 90 ms; dirigindo só transparência em 100 ms; deslize de entrada 24 dp.
 */
public final class Motion {
    private static volatile boolean light;
    private static final DecelerateInterpolator OUT = new DecelerateInterpolator(2.4f);

    private Motion() {}

    /** Tempos (ms) e distâncias (dp) únicos da 1.1 — toda animação do Shell sai daqui (C31). */
    public static final class Time {
        /** Toque: pílula do dock/segmentos e press de botão. */
        public static final int TOUCH = 110;
        /** Entrada de tela (no cruzamento, a antiga sai em {@link #EXIT}). */
        public static final int ENTER = 160;
        /** Cartão: cascata de filhos numa tela. */
        public static final int CARD = 220;
        /** Saída da tela antiga no cruzamento. */
        public static final int EXIT = 90;
        /** Condução: só transparência, sem deslize. */
        public static final int DRIVE = 100;
        /** Deslize horizontal da entrada, em dp. */
        public static final int SLIDE_DP = 24;

        private Time() {}
    }

    /**
     * Plano puro (C31): qual animação, em que modo — normal, dirigindo, leve. Sem android.*, testável na JVM
     * (MotionPlanTest). {@code animated} falso = nada a animar (modo leve): o estado final vale no mesmo instante.
     */
    public static final class Plan {
        public final boolean animated;
        /** true = alpha com deslize; false = só transparência. */
        public final boolean slide;
        public final long duration;

        private Plan(boolean animated, boolean slide, long duration) {
            this.animated = animated;
            this.slide = slide;
            this.duration = duration;
        }

        /** Entrada de tela: leve nada; dirigindo só transparência (100 ms); normal alpha + deslize (160 ms). */
        public static Plan enter(boolean driving, boolean light) {
            if (light) return new Plan(false, false, 0);
            return driving ? new Plan(true, false, Time.DRIVE) : new Plan(true, true, Time.ENTER);
        }

        /** Saída no cruzamento: leve nada (troca seca); nos demais modos só transparência (90 ms), sem deslize. */
        public static Plan exit(boolean light) {
            return light ? new Plan(false, false, 0) : new Plan(true, false, Time.EXIT);
        }

        /** Toque (pílula deslizante): leve salta na hora; nos demais modos desliza em 110 ms. */
        public static Plan touch(boolean light) {
            return light ? new Plan(false, false, 0) : new Plan(true, true, Time.TOUCH);
        }

        /** Cartão (cascata): leve nada; nos demais modos sobe em 220 ms. */
        public static Plan card(boolean light) {
            return light ? new Plan(false, false, 0) : new Plan(true, true, Time.CARD);
        }
    }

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

    /** Entrada de tela no modo normal (chamadas antigas, de telas que não conhecem a condução). */
    public static void enter(View v, int dir, int px) { enter(v, dir, px, false); }

    /** Entrada de tela pelo plano do modo: normal alpha + deslize (160 ms); dirigindo só transparência (100 ms); leve nada. */
    public static void enter(View v, int dir, int px, boolean driving) {
        Plan p = Plan.enter(driving, light);
        reset(v);
        if (!p.animated) return;
        v.setAlpha(0f);
        if (p.slide) {
            v.setTranslationX(dir * px);
            v.animate().alpha(1f).translationX(0f).setStartDelay(0).setDuration(p.duration).setInterpolator(OUT);
        } else {
            v.animate().alpha(1f).setStartDelay(0).setDuration(p.duration).setInterpolator(OUT);
        }
    }

    /**
     * Saída da tela antiga no cruzamento (C31): só transparência, 90 ms, a partir do estado em que estiver (troca
     * rápida não espera e não pisca). Modo leve: nada — quem chama retira a view na hora.
     */
    public static void exit(View v) {
        Plan p = Plan.exit(light);
        v.animate().cancel();
        if (!p.animated) return;
        v.animate().alpha(0f).setStartDelay(0).setDuration(p.duration).setInterpolator(OUT);
    }

    /** Filhos sobem em cascata: um cartão por vez (220 ms cada, começo defasado). */
    public static void cascade(ViewGroup g, int px) {
        Plan p = Plan.card(light);
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            reset(v);
            if (!p.animated) continue;
            v.setAlpha(0f);
            v.setTranslationY(px);
            v.animate().alpha(1f).translationY(0f).setStartDelay(60 + 55L * i).setDuration(p.duration).setInterpolator(OUT);
        }
    }

    public static void slideTo(View v, float x) {
        Plan p = Plan.touch(light);
        v.animate().cancel();
        if (!p.animated || v.getWidth() == 0) v.setTranslationX(x);
        else v.animate().translationX(x).setStartDelay(0).setDuration(p.duration).setInterpolator(OUT);
    }
}
