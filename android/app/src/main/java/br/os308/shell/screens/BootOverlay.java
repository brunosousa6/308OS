package br.os308.shell.screens;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.core.BgDrawable;
import br.os308.shell.core.BrandPack;
import br.os308.shell.core.Palette;
import br.os308.shell.core.Ui;

/**
 * Tela de abertura do 308 OS (primeira abertura após o boot): logo do pacote de marca local (se existir e se o tema
 * permitir) com brilho, marca do tema e barra de progresso. Animação leve (~1,6 s, só alpha/escala).
 * A bootanimation do sistema (ROM) é um artefato separado: tools/gen_bootanimation.py --logo (ROM_BUILD_PLAN.md).
 */
public final class BootOverlay {
    private BootOverlay() {}

    public static void show(Activity a, FrameLayout root, Ui ui) {
        final Palette p = ui.p;
        final LinearLayout v = ui.col();
        v.setGravity(Gravity.CENTER);
        v.setBackground(new BgDrawable(p));
        v.setClickable(true);

        // brilho atrás do logo: degradê radial no destaque
        FrameLayout stage = new FrameLayout(a);
        View glow = new View(a);
        GradientDrawable g = new GradientDrawable();
        g.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        g.setGradientRadius(ui.dp(130));
        g.setColors(new int[] {Palette.withAlpha(p.glow, (int) (30 + 110 * p.glowK)), Palette.withAlpha(p.glow, 0)});
        glow.setBackground(g);
        stage.addView(glow, new FrameLayout.LayoutParams(ui.dp(260), ui.dp(260), Gravity.CENTER));
        final ImageView logo = new ImageView(a);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        stage.addView(logo, new FrameLayout.LayoutParams(ui.dp(150), ui.dp(150), Gravity.CENTER));
        v.addView(stage, new LinearLayout.LayoutParams(ui.dp(300), ui.dp(220)));
        final boolean wantLogo = ui.theme.logoBoot;
        Bitmap b = BrandPack.get().logo(p.night);
        logo.setVisibility(wantLogo && b != null ? View.VISIBLE : View.GONE);
        if (wantLogo && b != null) logo.setImageBitmap(b);
        final BrandPack.Listener late = () -> {
            Bitmap nb = BrandPack.get().logo(p.night);
            if (wantLogo && nb != null) { logo.setImageBitmap(nb); logo.setVisibility(View.VISIBLE); }
        };
        BrandPack.get().addListener(late);   // o pacote carrega em segundo plano: pode chegar durante a abertura

        TextView n = ui.text(ui.theme.text("brand"), 64, p.text, true);
        n.setGravity(Gravity.CENTER);
        v.addView(n, new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
        final View bar = new View(a);
        bar.setBackgroundColor(p.accent);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ui.dp(260), ui.dp(3));
        lp.topMargin = ui.dp(22);
        v.addView(bar, lp);
        final TextView step = ui.text("Iniciando 308 System", 15, p.textDim, false);
        LinearLayout.LayoutParams lp2 = ui.wrap();
        lp2.topMargin = ui.dp(14);
        v.addView(step, lp2);
        root.addView(v, Ui.fill());

        stage.setAlpha(0f);
        stage.setScaleX(0.92f);
        stage.setScaleY(0.92f);
        stage.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(600).start();
        n.setAlpha(0f);
        n.animate().alpha(1f).setStartDelay(250).setDuration(500).start();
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
        v.postDelayed(() -> v.animate().alpha(0f).setDuration(300).withEndAction(() -> {
            BrandPack.get().removeListener(late);
            root.removeView(v);
        }).start(), 1600);
    }
}
