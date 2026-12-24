package br.os308.shell.screens.diag;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;

import java.util.List;
import java.util.Locale;

import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.TripXrayModel.Tipo;
import br.os308.shell.vehicle.TripXrayModel.Trecho;

/** Cada trecho tem um alvo independente, inclusive paradas e lacunas. */
final class TripXrayTimelineView extends HorizontalScrollView {
    interface Listener { void onSelect(Trecho trecho); }

    private final Ui ui;
    private final LinearLayout bars;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Bar selected;

    TripXrayTimelineView(Ui ui) {
        super(ui.ctx());
        this.ui = ui;
        bars = ui.row();
        addView(bars, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));
        setHorizontalScrollBarEnabled(true);
        setScrollbarFadingEnabled(false);
        setBackground(ui.cardBg(ui.p.surface));
    }

    static int color(Ui ui, Tipo tipo) {
        switch (tipo) {
            case PARTIDA: return ui.p.warn;
            case URBANO: return ui.p.accent;
            case ESTRADA: return ui.p.ok;
            case MARCHA_LENTA: return ui.p.bad;
            default: return ui.p.textDim;
        }
    }

    void setData(List<Trecho> shown, List<Trecho> top, boolean time, Trecho selection, Listener listener) {
        bars.removeAllViews();
        selected = null;
        double maxRate = 1;
        double maxSpan = 0;
        for (Trecho t : shown) {
            if (t.litrosPor100Km != null) maxRate = Math.max(maxRate, t.litrosPor100Km);
            maxSpan = Math.max(maxSpan, span(t, time));
        }
        for (Trecho t : shown) {
            double span = span(t, time);
            // A barra é proporcional no eixo escolhido. Apenas o alvo tem um mínimo de 48 dp.
            int width = ui.dp(maxSpan == 0 ? 0 : (float) (160 * span / maxSpan));
            Bar bar = new Bar(t, width, maxRate, top.contains(t), time && t.duracaoMs == null);
            bars.addView(bar, new LinearLayout.LayoutParams(Math.max(ui.dp(48), width), LayoutParams.MATCH_PARENT));
            bar.setFocusable(true);
            bar.setOnClickListener(v -> {
                select(bar);
                listener.onSelect(t);
            });
            if (t == selection) select(bar);
        }
    }

    private void select(Bar bar) {
        if (selected != null) selected.setSelected(false);
        selected = bar;
        bar.setSelected(true);
        bar.invalidate();
    }

    private static double span(Trecho t, boolean time) {
        if (time) return t.duracaoMs == null ? 0 : t.duracaoMs;
        double km = t.segmento.km;
        return km > 0 && !Double.isInfinite(km) ? km : 0;
    }

    private final class Bar extends View {
        private final Trecho trecho;
        private final int barWidth;
        private final double maxRate;
        private final boolean ranked, unknownTime;
        private final String index;

        Bar(Trecho trecho, int barWidth, double maxRate, boolean ranked, boolean unknownTime) {
            super(ui.ctx());
            this.trecho = trecho;
            this.barWidth = barWidth;
            this.maxRate = maxRate;
            this.ranked = ranked;
            this.unknownTime = unknownTime;
            index = String.valueOf(trecho.segmento.idx + 1);
            setContentDescription("Trecho " + index + ", " + TripXrayScreen.typeLabel(trecho.tipo)
                    + (ranked ? ", entre os três maiores consumos" : "")
                    + (trecho.litrosPor100Km == null ? ", taxa indisponível"
                    : String.format(new Locale("pt", "BR"), ", %.2f litros por 100 quilômetros", trecho.litrosPor100Km))
                    + (unknownTime ? ", duração desconhecida" : ""));
        }

        @Override protected void onDraw(Canvas canvas) {
            float center = getWidth() / 2f;
            float bottom = getHeight() - ui.dp(28);
            float height = bottom - ui.dp(12);
            float width = Math.max(ui.dp(2), barWidth - ui.dp(2));
            float left = center - width / 2;
            float right = center + width / 2;
            boolean gap = trecho.tipo == Tipo.SEM_SINAL || trecho.litrosPor100Km == null || unknownTime;
            float y = trecho.litrosPor100Km == null ? bottom - ui.dp(16)
                    : bottom - (float) (height * (trecho.litrosPor100Km / maxRate));

            paint.setColor(ui.p.line);
            canvas.drawLine(0, bottom, getWidth(), bottom, paint);
            paint.setColor(color(ui, trecho.tipo));
            if (gap) {
                canvas.save();
                canvas.clipRect(left, y, right, bottom);
                float h = bottom - y;
                for (float x = left - h; x < right; x += ui.dp(6)) {
                    canvas.drawLine(x, bottom, x + h, y, paint);
                }
                canvas.restore();
            } else {
                canvas.drawRect(left, y, right, bottom, paint);
            }
            if (ranked) {
                paint.setColor(ui.p.text);
                canvas.drawCircle(center, y - ui.dp(5), ui.dp(3), paint);
            }
            paint.setColor(ui.p.text);
            paint.setTextSize(ui.dp(14) * ui.p.fontScale);
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(index, center, getHeight() - ui.dp(12), paint);
            if (isSelected() || isFocused()) {
                paint.setColor(ui.p.accent);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(ui.dp(2));
                canvas.drawRect(ui.dp(2), ui.dp(2), getWidth() - ui.dp(2), getHeight() - ui.dp(8), paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }

        @Override public void setSelected(boolean selected) {
            super.setSelected(selected);
            invalidate();
        }
    }
}
