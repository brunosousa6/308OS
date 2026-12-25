package br.os308.shell.core;

import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;

/**
 * Movimento do Shell: entradas curtas e canceláveis (alpha/translação), que sempre terminam no estado final.
 * Modo leve desliga tudo. Só propriedades compostas pela GPU; nada aqui é contínuo.
 *
 * <p>C31 — padrão único de tempos ({@link Time}) e plano por modo ({@link Plan}): toque 180 ms, entrada 240 ms,
 * cartão 280 ms, saída 90 ms; dirigindo só transparência em 120 ms; deslize de entrada 40 dp.
 */
public final class Motion {
    private static volatile boolean light;
    /** Pílulas saltam em vez de deslizar: a última troca foi direta (Android Auto, quadro lento) ou o carro está andando. */
    private static volatile boolean calm;
    private static final DecelerateInterpolator OUT = new DecelerateInterpolator(2.4f);

    private Motion() {}

    /** Tempos (ms) e distâncias (dp) únicos da 1.1 — toda animação do Shell sai daqui (C31). */
    public static final class Time {
        /** Toque: pílula do dock/segmentos e press de botão. */
        public static final int TOUCH = 180;
        /** Entrada de tela (no cruzamento, a antiga sai em {@link #EXIT}). */
        public static final int ENTER = 240;
        /** Cartão: cascata de filhos numa tela. */
        public static final int CARD = 280;
        /** Saída da tela antiga no cruzamento. */
        public static final int EXIT = 90;
        /** Condução: só transparência, sem deslize. */
        public static final int DRIVE = 120;
        /** Deslize horizontal da entrada, em dp. */
        public static final int SLIDE_DP = 40;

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

        /** Entrada de tela: leve nada; dirigindo só transparência (120 ms); normal alpha + deslize (240 ms). */
        public static Plan enter(boolean driving, boolean light) {
            if (light) return new Plan(false, false, 0);
            return driving ? new Plan(true, false, Time.DRIVE) : new Plan(true, true, Time.ENTER);
        }

        /** Saída no cruzamento: leve nada (troca seca); nos demais modos só transparência (90 ms), sem deslize. */
        public static Plan exit(boolean light) {
            return light ? new Plan(false, false, 0) : new Plan(true, false, Time.EXIT);
        }

        /** Toque (pílula deslizante): leve salta na hora; nos demais modos desliza em 180 ms. */
        public static Plan touch(boolean light) {
            return light ? new Plan(false, false, 0) : new Plan(true, true, Time.TOUCH);
        }

        /** Toque com a central ocupada: troca direta ou carro andando também saltam, para não somar quadros à troca. */
        public static Plan touch(boolean light, boolean calm) { return touch(light || calm); }

        /** Cartão (cascata): leve nada; nos demais modos sobe em 280 ms. */
        public static Plan card(boolean light) {
            return light ? new Plan(false, false, 0) : new Plan(true, true, Time.CARD);
        }
    }

    /** Quadro acima disto (ms) = a central já está no limite: a troca seguinte é direta, sem animação (C31). */
    public static final long JANK_MS = 32;

    /**
     * Decisão pura (C31): troca direta (sem animação) em modo leve, com o vídeo do Android Auto na tela, ou se o quadro recente
     * passou de {@link #JANK_MS}. Falso = pode animar (o plano por modo ainda decide normal x dirigindo).
     */
    public static boolean directSwitch(boolean light, boolean aaOnScreen, long recentFrameMs) {
        return light || aaOnScreen || recentFrameMs > JANK_MS;
    }

    /**
     * Medidor puro de duração de quadro (C31), alimentado por Choreographer.FrameCallback só durante a animação.
     * Guarda o pior quadro recente por {@link #STALE_MS}; depois disso vale 0 (sem informação = pode animar).
     * Sem alocação por quadro; sem android.*.
     */
    public static final class FrameGauge {
        public static final long STALE_MS = 1500;
        private long prevNs;
        private long worstMs;
        private long worstAtMs = Long.MIN_VALUE;

        /** Nova série de quadros: o primeiro quadro só marca a hora (o intervalo desde a série anterior não é quadro). */
        public void begin() { prevNs = 0; }

        public void onFrame(long frameTimeNanos, long nowMs) {
            if (prevNs != 0) {
                long d = (frameTimeNanos - prevNs) / 1000000L;
                if (d >= worstMs || nowMs - worstAtMs > STALE_MS) { worstMs = d; worstAtMs = nowMs; }
            }
            prevNs = frameTimeNanos;
        }

        /** Pior quadro (ms) dos últimos {@link #STALE_MS}; 0 se não houve medida recente. */
        public long recentMs(long nowMs) {
            return worstAtMs != Long.MIN_VALUE && nowMs - worstAtMs <= STALE_MS ? worstMs : 0;
        }
    }

    /**
     * Sequência pura da troca de tela (C31): PREPARAR (inflar, bind, onShow, measure/layout da tela nova — a ÚNICA
     * fase com layout/inflação) -> ANIMAR (camada de hardware ligada; só propriedades compostas pela GPU, zero layout)
     * -> FINALIZAR (camada NONE, retira a antiga). Troca nova durante ANIMAR finaliza a anterior antes de preparar.
     * Sem android.*: o MainActivity entrega o {@link Host}; os testes entregam um falso.
     */
    public static final class Switcher {
        public enum Phase { IDLE, PREPARAR, ANIMAR, FINALIZAR }

        public interface Host {
            /** Inflar/montar, bind, onShow/onVehicle, measure+layout. Nada disso pode ocorrer depois. */
            void prepare();
            /** LAYER_TYPE_HARDWARE nas telas envolvidas. */
            void layerOn();
            /** Dispara os animadores (alpha/translação). Sem requestLayout, sem inflação. */
            void animate();
            /** LAYER_TYPE_NONE nas telas envolvidas (fim ou cancelamento). */
            void layerOff();
            /** Retira a tela antiga e deixa-a limpa (opaca, em zero). */
            void finish();
        }

        private Phase phase = Phase.IDLE;
        private Host active;
        private int layoutsInAnimation;
        private boolean prepass;   // o addView do PREPARAR deixa 1 passe de layout pendente na janela; já medido, não conta

        public Phase phase() { return phase; }

        /** Layouts vistos enquanto ANIMAR (meta: 0). Zerado a cada troca. */
        public int layoutsInAnimation() { return layoutsInAnimation; }

        /** Chamado pelo observador de layout da janela: conta só se estiver animando. */
        public void noteLayout() {
            if (phase != Phase.ANIMAR) return;
            if (prepass) { prepass = false; return; }
            layoutsInAnimation++;
        }

        /** Executa a troca. {@code animate} falso = troca direta (nada de camada nem animador). Retorna se animou. */
        public boolean switchTo(Host h, boolean animate) {
            if (phase == Phase.ANIMAR) finishAnimation();   // troca rápida: a anterior encerra AGORA, camada NONE
            layoutsInAnimation = 0;
            active = h;
            phase = Phase.PREPARAR;
            h.prepare();
            if (!animate) {
                phase = Phase.FINALIZAR;
                h.finish();
                phase = Phase.IDLE;
                active = null;
                return false;
            }
            phase = Phase.ANIMAR;
            prepass = true;
            h.layerOn();
            h.animate();
            return true;
        }

        /** A animação terminou (fim normal). Sem efeito se já foi encerrada por uma nova troca. */
        public void animationEnded() { if (phase == Phase.ANIMAR) finishAnimation(); }

        private void finishAnimation() {
            Host h = active;
            phase = Phase.FINALIZAR;
            h.layerOff();
            h.finish();
            phase = Phase.IDLE;
            active = null;
        }
    }

    /** Espera para trabalho que pode ficar para depois do cruzamento (F18): maior que a entrada e a saída de tela. */
    public static final long AFTER_SWITCH_MS = 300;

    /** Animação de entrada só na primeira exibição de cada montagem da tela (F18); dirigindo, nenhuma. Puro. */
    public static final class FirstShow {
        private boolean shown;
        /** build(): views novas voltam a ter primeira exibição. */
        public void reset() { shown = false; }
        public boolean take(boolean driving) {
            boolean first = !shown;
            shown = true;
            return first && !driving;
        }
    }

    /** Guarda o último valor desenhado: reexibição sem mudança não remonta views (F18). Puro. */
    public static final class Unchanged {
        private Object last;
        public void reset() { last = null; }
        /** true quando {@code v} difere do anterior (e passa a ser o anterior). {@code v} não pode ser mutado depois. */
        public boolean changed(Object v) {
            if (v.equals(last)) return false;
            last = v;
            return true;
        }
    }

    /**
     * Altura que o conteúdo terá depois do próximo layout, quando a barra de abas aparece ou some na mesma troca (F18):
     * medir a tela nova já nessa altura evita refazer o layout no primeiro quadro animado.
     */
    public static int heightAfterBar(int height, boolean barBefore, boolean barAfter, int barSpace) {
        return barBefore == barAfter ? height : barAfter ? height - barSpace : height + barSpace;
    }

    public static void setLight(boolean l) { light = l; }

    public static boolean light() { return light; }

    /** Definido a cada troca de tela, antes de posicionar a pílula (campo F18, 2026-12-21). */
    public static void setCalm(boolean c) { calm = c; }

    /** Sentido da entrada: +1 vem da direita, -1 da esquerda, 0 só aparece. Aba desconhecida (-1) não desloca. */
    public static int direction(int fromTab, int toTab) {
        return fromTab < 0 || toTab < 0 ? 0 : Integer.compare(toTab, fromTab);
    }

    /** Camada de hardware só enquanto anima (C31): ligada no início da troca, NONE no fim ou no cancelamento. */
    public static void layer(View v, boolean on) {
        v.setLayerType(on ? View.LAYER_TYPE_HARDWARE : View.LAYER_TYPE_NONE, null);
    }

    /** Estado final limpo: sem animação, sem camada, opaca, em zero. */
    public static void reset(View v) {
        layer(v, false);
        resetProps(v);
    }

    /** Cancela a animação e zera propriedades, sem mexer na camada (a troca de tela liga a camada antes de animar). */
    private static void resetProps(View v) {
        v.animate().cancel();
        v.setAlpha(1f);
        v.setTranslationX(0f);
        v.setTranslationY(0f);
    }

    /** Entrada de tela no modo normal (chamadas antigas, de telas que não conhecem a condução). */
    public static void enter(View v, int dir, int px) { enter(v, dir, px, false); }

    /** Entrada de tela pelo plano do modo: normal alpha + deslize (240 ms); dirigindo só transparência (120 ms); leve nada. */
    public static void enter(View v, int dir, int px, boolean driving) {
        Plan p = Plan.enter(driving, light);
        resetProps(v);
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

    /** Filhos sobem em cascata: um cartão por vez (280 ms cada, começo defasado). */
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

    /** Popup e painel: nasce de {@code (px, py)} e cresce de 92% com leve passada do ponto; dirigindo só transparência; leve nada. */
    public static void pop(View v, float px, float py, boolean driving) {
        Plan p = Plan.enter(driving, light);
        v.animate().cancel();
        v.setAlpha(p.animated ? 0f : 1f);
        v.setPivotX(px);
        v.setPivotY(py);
        v.setScaleX(p.slide ? 0.92f : 1f);
        v.setScaleY(p.slide ? 0.92f : 1f);
        if (!p.animated) return;
        v.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(p.duration)
                .setInterpolator(p.slide ? new android.view.animation.OvershootInterpolator(1.1f) : OUT);
    }

    public static void slideTo(View v, float x) {
        Plan p = Plan.touch(light, calm);
        v.animate().cancel();
        if (!p.animated || v.getWidth() == 0) v.setTranslationX(x);
        else v.animate().translationX(x).setStartDelay(0).setDuration(p.duration).setInterpolator(OUT);
    }
}
