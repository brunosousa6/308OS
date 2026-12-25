package br.os308.shell.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import br.os308.shell.core.Palette;
import br.os308.shell.core.Ui;

/** Deslizante grosso com ícone dentro (volume, brilho): a barra inteira é o alvo do toque e mostra o valor em %. */
public final class PillSlider extends View {
    public interface Change { void to(int value); }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF box = new RectF();
    private final Icon icon;
    private final int track, fill, max, iconPx;
    private final Change change;
    private int value;

    public PillSlider(Ui ui, Icon.Kind kind, String name, int max, int value, Change change) {
        super(ui.ctx());
        this.max = Math.max(1, max);
        this.value = Math.max(0, Math.min(this.max, value));
        this.change = change;
        track = Palette.withAlpha(ui.p.text, 0x1A);
        fill = Ui.sliderFill(ui.p);
        icon = new Icon(kind, ui.p.text);
        iconPx = ui.dp(26);
        label.setColor(ui.p.text);
        label.setTextSize(ui.dp(17));
        label.setTextAlign(Paint.Align.RIGHT);
        label.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        setContentDescription(name);
    }

    @Override public void setEnabled(boolean on) {
        super.setEnabled(on);
        setAlpha(on ? 1f : 0.4f);
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        box.set(0, 0, w, h);
        clip.reset();
        clip.addRoundRect(box, h * 0.36f, h * 0.36f, Path.Direction.CW);
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        c.save();
        c.clipPath(clip);
        paint.setColor(track);
        c.drawRect(0, 0, w, h, paint);
        paint.setColor(fill);
        c.drawRect(0, 0, w * (value / (float) max), h, paint);
        c.restore();
        int l = h / 3, t = (h - iconPx) / 2;
        icon.setBounds(l, t, l + iconPx, t + iconPx);
        icon.draw(c);
        c.drawText(Math.round(100f * value / max) + "%", w - h / 3f, h / 2f - (label.ascent() + label.descent()) / 2f, label);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                set(e.getX());
                return true;
            case MotionEvent.ACTION_MOVE:
                set(e.getX());
                return true;
            default:
                return true;
        }
    }

    private void set(float x) {
        int v = Math.round(max * Math.max(0f, Math.min(1f, x / Math.max(1, getWidth()))));
        if (v == value) return;
        value = v;
        invalidate();
        change.to(v);
    }
}
