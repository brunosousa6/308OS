package br.os308.shell.widget;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import br.os308.shell.core.Ui;

/**
 * Menu suspenso que NÃO rouba o foco da janela do Shell. O {@link android.widget.PopupMenu} do framework abre uma janela focável:
 * a Activity perde o foco, o sistema reexibe as barras de status/navegação (modo imersivo) e elas invadem o topo do Shell
 * (campo vc31, Painel › Opções). Aqui o popup é não focável: o foco e as flags imersivas da Activity ficam intactos e, ao
 * fechar, não há nada a restaurar. Fecha ao escolher um item, ao tocar fora (o toque também chega à tela de baixo) ou por
 * {@link #dismiss()} (a tela chama em onHide).
 */
public class ImmersiveMenu {
    /** Único menu aberto (referência fraca): o Voltar da Activity o fecha primeiro e consome o evento. */
    private static java.lang.ref.WeakReference<ImmersiveMenu> open;

    /** true se havia menu aberto (agora fechado): quem trata o Voltar deve parar aí. */
    public static boolean dismissOpen() {
        ImmersiveMenu m = open == null ? null : open.get();
        open = null;
        if (m == null || !m.isShowing()) return false;
        m.dismiss();
        return true;
    }

    private PopupWindow window;

    public boolean isShowing() { return window != null && window.isShowing(); }

    public void dismiss() {
        if (window != null) { window.dismiss(); window = null; }
    }

    /** Abre o menu sob {@code anchor}, alinhado à direita dele. {@code actions[i]} roda ao escolher {@code labels[i]}. */
    public void show(final Ui ui, View anchor, String[] labels, final Runnable[] actions) {
        dismissOpen();   // nunca dois menus abertos
        dismiss();
        LinearLayout col = ui.col();
        col.setBackground(ui.sheetBg());   // opaco: o popup fica sobre os cartões
        col.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
        for (int i = 0; i < labels.length; i++) {
            final Runnable action = actions[i];
            if (i > 0) col.addView(ui.divider(), ui.margins(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1))), 12, 0, 12, 0));
            col.addView(ui.menuRow(labels[i], v -> { dismiss(); action.run(); }), ui.matchW());
        }
        final int w = ui.dp(320);
        PopupWindow pw = new PopupWindow(col, w, ViewGroup.LayoutParams.WRAP_CONTENT, false);   // false = não focável
        pw.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        pw.setOutsideTouchable(true);
        pw.setClippingEnabled(true);
        window = pw;
        open = new java.lang.ref.WeakReference<>(this);
        pw.setAnimationStyle(0);
        pw.setElevation(ui.dp(12));
        pw.showAsDropDown(anchor, anchor.getWidth() - w, ui.dp(4), Gravity.START);
        br.os308.shell.core.Motion.pop(col, w, 0, false);   // nasce do canto do botão que abriu
    }
}
