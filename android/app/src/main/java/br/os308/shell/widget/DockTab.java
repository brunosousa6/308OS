package br.os308.shell.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/**
 * Aba do dock inferior: ícone + rótulo numa única View (antes eram LinearLayout + ImageView + TextView = 3 views por aba).
 * Posições calculadas em onSizeChanged/setActive; onDraw não aloca. O estado ativo só troca a cor (a pílula deslizante fica no MainActivity).
 */
public final class DockTab extends View {
    private final Icon icon;
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String label;
    private final int on, off, iconPx, gapPx;
    private boolean active;
    private float tx, ty;
    private int ix, iy;

    /** @param off cor da aba inativa (igual a {@code on} = sem diferença visual, como no Clássico). */
    public DockTab(Context c, Icon.Kind kind, String label, int on, int off, float textPx, int iconPx, int gapPx) {
        super(c);
        this.label = label;
        this.on = on;
        this.off = off;
        this.iconPx = iconPx;
        this.gapPx = gapPx;
        icon = new Icon(kind, off);
        text.setTextSize(textPx);
        text.setColor(off);
        setContentDescription(label);
        setClickable(true);
    }

    public void setActive(boolean a) {
        if (a == active) return;
        active = a;
        int col = a ? on : off;
        text.setColor(col);
        icon.setColor(col);
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float total = iconPx + gapPx + text.measureText(label);
        float x0 = (w - total) / 2f;
        ix = Math.round(x0);
        iy = (h - iconPx) / 2;
        icon.setBounds(ix, iy, ix + iconPx, iy + iconPx);
        tx = x0 + iconPx + gapPx;
        Paint.FontMetrics fm = text.getFontMetrics();
        ty = h / 2f - (fm.ascent + fm.descent) / 2f;
    }

    @Override
    protected void onDraw(Canvas c) {
        icon.draw(c);
        c.drawText(label, tx, ty, text);
    }
}
