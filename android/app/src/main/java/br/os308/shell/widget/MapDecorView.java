package br.os308.shell.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import br.os308.shell.core.Palette;

/**
 * Mapa estilizado DECORATIVO (ruas em linhas finas). Não mostra rota, posição nem manobra: não há fonte real
 * de navegação aqui, então nada é simulado como se fosse. Tudo é desenhado a partir de um Path criado em onSizeChanged.
 */
public final class MapDecorView extends View {
    private final Paint street = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint main = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path streets = new Path();
    private final Path avenue = new Path();

    public MapDecorView(Context c, Palette p) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        street.setStyle(Paint.Style.STROKE);
        street.setStrokeWidth(1.5f * d);
        street.setColor(Palette.withAlpha(p.glow, p.night ? 70 : 90));
        main.setStyle(Paint.Style.STROKE);
        main.setStrokeWidth(3f * d);
        main.setStrokeCap(Paint.Cap.ROUND);
        main.setColor(Palette.withAlpha(p.glow, p.night ? 110 : 130));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        streets.reset();
        avenue.reset();
        for (int i = 1; i < 5; i++) {      // grade levemente inclinada
            float x = w * i / 5f;
            streets.moveTo(x - h * 0.15f, h);
            streets.lineTo(x + h * 0.15f, 0);
        }
        for (int j = 1; j < 4; j++) {
            float y = h * j / 4f;
            streets.moveTo(0, y + h * 0.06f);
            streets.quadTo(w * 0.5f, y - h * 0.10f, w, y + h * 0.04f);
        }
        avenue.moveTo(w * 0.62f, h);
        avenue.quadTo(w * 0.55f, h * 0.45f, w * 0.78f, 0);
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawPath(streets, street);
        c.drawPath(avenue, main);
    }
}
