package br.os308.shell.screens;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.core.Ui;

/**
 * Tela de inicialização do 308 OS (primeira abertura após o boot). Animação leve (~1,6 s, só alpha/escala).
 * A bootanimation do sistema (ROM) é um artefato separado: assets/bootanimation (ROM_BUILD_PLAN.md).
 */
public final class BootOverlay {
    private BootOverlay() {}

    public static void show(Activity a, FrameLayout root, Ui ui) {
        final LinearLayout v = ui.col();
        v.setGravity(Gravity.CENTER);
        v.setBackgroundColor(0xFF07090C);
        v.setClickable(true);
        LinearLayout logo = ui.row();
        logo.setGravity(Gravity.CENTER);
        TextView n = ui.text("308", 88, 0xFFFFFFFF, true);
        TextView os = ui.text(" OS", 88, 0xFF3D8BFF, false);
        logo.addView(n);
        logo.addView(os);
        v.addView(logo);
        final View bar = new View(a);
        bar.setBackgroundColor(0xFF3D8BFF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ui.dp(260), ui.dp(3));
        lp.topMargin = ui.dp(24);
        v.addView(bar, lp);
        final TextView step = ui.text("Iniciando 308 System", 15, 0xFF8A93A3, false);
        LinearLayout.LayoutParams lp2 = ui.wrap();
        lp2.topMargin = ui.dp(14);
        v.addView(step, lp2);
        root.addView(v, Ui.fill());

        logo.setAlpha(0f);
        logo.setScaleX(0.92f);
        logo.setScaleY(0.92f);
        logo.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(600).start();
        bar.setScaleX(0f);
        bar.setPivotX(0);
        final String[] steps = {"Iniciando 308 System", "308 Vehicle API", "308 Media", "308 Shell"};
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f).setDuration(1300);
        va.addUpdateListener(an -> {
            float f = (float) an.getAnimatedValue();
            bar.setScaleX(f);
            step.setText(steps[Math.min(steps.length - 1, (int) (f * steps.length))]);
        });
        va.start();
        v.postDelayed(() -> v.animate().alpha(0f).setDuration(300).withEndAction(() -> root.removeView(v)).start(), 1600);
    }
}
