package br.os308.shell.projection;

import android.app.Activity;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;

/**
 * Modo imersivo da janela do Shell e diagnóstico de sobreposição na projeção do Android Auto (API 25: flags de View, sem
 * WindowInsetsController). NÃO desativa o SystemUI: só pede as flags e as reaplica quando o sistema as perde.
 *
 * <p>Campo 2026-12-05: pequenos botões de navegação apareceram sobre a projeção (canto superior esquerdo). ATENÇÃO ao que o log
 * prova e ao que NÃO prova:
 * <ul>
 *   <li>Os registros de tag {@value #TAG} mostram só o estado DESTA janela (flags pedidas/efetivas, foco, área visível). No
 *       imersivo "sticky" a barra transitória de um deslize na borda NÃO limpa as flags nem dispara o listener e some sozinha em
 *       ~3 s; portanto "flags ocultas + foco + quadro inteiro" NÃO exclui o SystemUI. Nas NWD os botões ficam na barra do topo, então
 *       uma barra transitória é uma causa plausível (<b>não verificado</b>).</li>
 *   <li>Sobreposições da NWD costumam ser janelas sem foco: não haverá linha de "foco perdido".</li>
 *   <li>A atribuição vem do {@code dumpsys window windows} tirado COM os botões visíveis: persistir além de ~5 s exclui a barra
 *       transitória do imersivo; janela de tipo 2000/2019 do systemui no topo = SystemUI; tipos 2002/2003/2006/2010 de um pacote
 *       da NWD = sobreposição da NWD.</li>
 * </ul>
 * O log ao entrar na projeção sai em 0 s, +1 s e +6 s (as flags efetivas chegam depois do pedido; +6 s separa o transitório do
 * persistente).
 */
public final class AaImmersive {
    public static final String TAG = "308os.aa";

    /** Mesmas flags de antes (MainActivity.applyImmersive), agora com nome. */
    @SuppressWarnings("InlinedApi")
    public static final int FLAGS = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN
            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;

    /** Bits que, se o sistema os limpar, indicam barra visível. */
    public static final int HIDE_BITS = View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN;

    /** Espera antes de reaplicar (mesmo valor do OHU: LegacyImmersivePolicy.REHIDE_DELAY_MS). */
    public static final long REHIDE_DELAY_MS = 2000L;
    /** Intervalo mínimo entre reaplicações disparadas pelo listener: nunca vira laço se algo reabrir a barra à força. */
    public static final long MIN_REAPPLY_INTERVAL_MS = 1500L;

    /** true se o sistema mostrou a barra (limpou HIDE_NAVIGATION e/ou FULLSCREEN). */
    public static boolean barsShown(int visibility) { return (visibility & HIDE_BITS) != HIDE_BITS; }

    /** Limitador de reaplicação: permite no máximo uma por {@link #MIN_REAPPLY_INTERVAL_MS}. Tempo injetado (testável). */
    public static final class Limiter {
        private long last = Long.MIN_VALUE;
        public boolean allow(long nowMs) {
            if (last != Long.MIN_VALUE && nowMs - last < MIN_REAPPLY_INTERVAL_MS) return false;
            last = nowMs;
            return true;
        }
    }

    /** Nomes das flags presentes, para o log (puro). */
    public static String describe(int v) {
        StringBuilder b = new StringBuilder("0x").append(Integer.toHexString(v)).append('[');
        append(b, v, View.SYSTEM_UI_FLAG_HIDE_NAVIGATION, "HIDE_NAV");
        append(b, v, View.SYSTEM_UI_FLAG_FULLSCREEN, "FULLSCREEN");
        append(b, v, View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY, "STICKY");
        append(b, v, View.SYSTEM_UI_FLAG_IMMERSIVE, "IMMERSIVE");
        append(b, v, View.SYSTEM_UI_FLAG_LAYOUT_STABLE, "L_STABLE");
        append(b, v, View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION, "L_HIDE_NAV");
        append(b, v, View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN, "L_FULLSCREEN");
        return b.append(']').toString();
    }

    private static void append(StringBuilder b, int v, int flag, String name) {
        if ((v & flag) == 0) return;
        if (b.charAt(b.length() - 1) != '[') b.append('|');
        b.append(name);
    }

    private final Activity act;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Limiter limiter = new Limiter();
    private final Rect frame = new Rect();     // reutilizado: o diagnóstico não aloca por chamada
    private boolean projecting;
    private boolean rehidePending;

    private final Runnable diagLater1 = new Runnable() { @Override public void run() { if (projecting) diag("+1 s"); } };
    private final Runnable diagLater6 = new Runnable() { @Override public void run() { if (projecting) diag("+6 s"); } };

    private final Runnable rehide = new Runnable() {
        @Override public void run() {
            rehidePending = false;
            if (!projecting) return;
            if (!limiter.allow(android.os.SystemClock.elapsedRealtime())) {
                Log.i(TAG, "reaplicação do imersivo adiada (limite de frequência)");
                return;
            }
            apply();
            diag("reaplicado");
        }
    };

    public AaImmersive(Activity activity) { this.act = activity; }

    /** Liga o listener de mudanças de visibilidade da barra (chamar depois do setContentView). */
    public void install() {
        if (Build.VERSION.SDK_INT < 19) return;
        act.getWindow().getDecorView().setOnSystemUiVisibilityChangeListener(new View.OnSystemUiVisibilityChangeListener() {
            @Override public void onSystemUiVisibilityChange(int visibility) { onVisibility(visibility); }
        });
    }

    /** Pede o modo imersivo "sticky" (API 19+). Idempotente e barato. */
    public void apply() {
        if (Build.VERSION.SDK_INT < 19) return;
        act.getWindow().getDecorView().setSystemUiVisibility(FLAGS);
    }

    /** Projeção do AA em tela cheia ligada/desligada: ao ligar, registra o estado inicial para o diagnóstico de campo. */
    public void setProjecting(boolean on) {
        projecting = on;
        handler.removeCallbacks(diagLater1);
        handler.removeCallbacks(diagLater6);
        if (!on) { handler.removeCallbacks(rehide); rehidePending = false; return; }
        diag("entrada na projeção");
        handler.postDelayed(diagLater1, 1000L);
        handler.postDelayed(diagLater6, 6000L);
    }

    /**
     * Cancela tudo o que está agendado (reaplicação e diagnósticos tardios): o Handler da main seguraria a Activity parada/destruída.
     * Não muda {@code projecting}: ao voltar, o listener de visibilidade agenda de novo (por isso rehidePending zera).
     */
    public void cancelPending() {
        handler.removeCallbacks(rehide);
        handler.removeCallbacks(diagLater1);
        handler.removeCallbacks(diagLater6);
        rehidePending = false;
    }

    /** Fim de vida da Activity: cancela o agendado e solta o listener da decor (que referencia este objeto). */
    public void release() {
        projecting = false;
        cancelPending();
        if (Build.VERSION.SDK_INT >= 19) act.getWindow().getDecorView().setOnSystemUiVisibilityChangeListener(null);
    }

    public boolean projecting() { return projecting; }

    /** onWindowFocusChanged: com foco, reaplica sempre; durante a projeção registra também a perda (indício de outra janela por cima). */
    public void onFocus(boolean hasFocus) {
        if (hasFocus) apply();
        if (projecting) diag(hasFocus ? "foco recebido" : "foco perdido");
    }

    /** A Surface do AA foi (re)criada ou mudou: reaplica e registra. */
    public void onSurface() {
        apply();
        if (projecting) diag("surface criada/alterada");
    }

    private void onVisibility(int visibility) {
        if (!projecting) return;
        Log.i(TAG, "visibilidade do sistema mudou: " + describe(visibility) + " barras=" + (barsShown(visibility) ? "visíveis" : "ocultas"));
        if (barsShown(visibility) && !rehidePending) {
            rehidePending = true;
            handler.postDelayed(rehide, REHIDE_DELAY_MS);
        }
    }

    /** Registro único de diagnóstico (tag 308os.aa). Sem alocação de objetos novos além da String do log. */
    public void diag(String why) {
        View d = act.getWindow().getDecorView();
        int requested = d.getSystemUiVisibility();
        int effective = d.getWindowSystemUiVisibility();
        d.getWindowVisibleDisplayFrame(frame);
        Log.i(TAG, "imersivo[" + why + "] pedido=" + describe(requested) + " efetivo=" + describe(effective)
                + " foco=" + act.hasWindowFocus() + " visivel=" + frame.left + "," + frame.top + "," + frame.right + "," + frame.bottom
                + " decor=" + d.getWidth() + "x" + d.getHeight()
                + " winFlags=0x" + Integer.toHexString(act.getWindow().getAttributes().flags)
                + " sdk=" + Build.VERSION.SDK_INT);
    }
}
