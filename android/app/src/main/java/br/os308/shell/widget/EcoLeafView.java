package br.os308.shell.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import br.os308.shell.core.Palette;

/**
 * Folha do selo ECO (Home Cockpit V2): glifo desenhado em código, sem ativo, sem animação, sem sombra/blur. O ESTADO sai pela GEOMETRIA, não só pela cor
 * (a cor sozinha nunca informa): cheia = ECO+, meia folha = NORMAL, contorno com "!" = ALTO CONSUMO, contorno tracejado = sem referência /
 * aguardando / estimado sem calibração. O texto, o número e a origem ficam em TextViews ao lado (quem monta). Só invalida quando modo ou cor mudam;
 * Paint/Path alocados uma vez.
 */
public final class EcoLeafView extends View {
    public enum Mode { FULL, HALF, ALERT, NEUTRAL }

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final int SOFT_ALPHA = 70, DISC_ALPHA = 0x2B;
    private final Paint soft = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cut =new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);   // disco translúcido na cor do estado atrás da folha
    private final int veinBase;
    private final Path leaf = new Path();
    private final DashPathEffect dash = new DashPathEffect(new float[] {2.2f, 1.6f}, 0f);
    private Mode mode = Mode.NEUTRAL;
    private int color;

    /** @param veinColor cor do fundo sob a folha (o veio da folha cheia é "recortado" com ela). */
    public EcoLeafView(Context c, int color, int veinColor) {
        super(c);
        this.color = color;
        this.veinBase = veinColor;
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(color);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeWidth(2.1f);   // unidades de 24: com a folha >= 24 dp o traço fica >= 2 dp
        stroke.setColor(color);
        soft.setStyle(Paint.Style.FILL);
        soft.setColor(color);
        soft.setAlpha(SOFT_ALPHA);
        cut.setStyle(Paint.Style.STROKE);
        cut.setStrokeCap(Paint.Cap.ROUND);
        cut.setStrokeWidth(1.5f);
        disc.setStyle(Paint.Style.FILL);
        disc.setColor(Palette.withAlpha(color, DISC_ALPHA));
        cut.setColor(Palette.over(Palette.withAlpha(color, DISC_ALPHA), veinColor));
        leaf.moveTo(4f, 21f);
        leaf.cubicTo(2.5f, 10f, 9f, 3f, 21f, 3f);
        leaf.cubicTo(21f, 14.5f, 14f, 21f, 4f, 21f);
        leaf.close();
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);   // o texto ao lado descreve o estado
    }

    /** Muda a folha; sem mudança real não invalida (nenhum redesenho a 1 Hz com o mesmo estado). */
    public void set(Mode m, int newColor) {
        if (m == mode && newColor == color) return;
        mode = m;
        color = newColor;
        fill.setColor(newColor);
        stroke.setColor(newColor);
        soft.setColor(newColor);
        soft.setAlpha(SOFT_ALPHA);
        disc.setColor(Palette.withAlpha(newColor, DISC_ALPHA));
        cut.setColor(Palette.over(Palette.withAlpha(newColor, DISC_ALPHA), veinBase));   // o veio "recortado" acompanha o disco do estado
        invalidate();
    }

    public Mode mode() { return mode; }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float u = Math.min(w, h) / 24f;
        c.drawCircle(w / 2f, h / 2f, 12f * u, disc);
        c.save();
        c.translate(w / 2f, h / 2f);   // folha a 64% dentro do disco (o disco ocupa a caixa toda)
        c.scale(u * 0.64f, u * 0.64f);
        c.translate(-12f, -12f);
        switch (mode) {
            case FULL:
                c.drawPath(leaf, fill);
                c.drawLine(4f, 21f, 15f, 10f, cut);
                break;
            case HALF:
                stroke.setPathEffect(null);
                c.drawPath(leaf, stroke);
                c.save();
                c.clipRect(0f, 0f, 12f, 24f);
                c.drawPath(leaf, fill);
                c.restore();
                c.drawLine(4f, 21f, 15f, 10f, stroke);
                break;
            case ALERT:
                stroke.setPathEffect(null);
                c.drawPath(leaf, stroke);
                c.drawLine(12.5f, 7.5f, 12.5f, 13f, stroke);
                c.drawPoint(12.5f, 16f, stroke);
                break;
            default:
                c.drawPath(leaf, soft);   // aguardando/sem referência: preenchimento suave, para não parecer ícone vazio
                stroke.setPathEffect(dash);
                c.drawPath(leaf, stroke);
                stroke.setPathEffect(null);
                break;
        }
        c.restore();
    }
}
