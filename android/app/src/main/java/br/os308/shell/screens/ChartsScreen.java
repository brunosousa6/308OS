package br.os308.shell.screens;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.SensorCharts;
import br.os308.shell.vehicle.SeriesBuffer;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * Gráficos de sensores (últimos 1/5/15 min, 1 amostra/s) a partir de {@link SensorCharts}. Só dado REAL e atual: dado
 * simulado nunca é gravado (a tela avisa), dado ausente/vencido aparece como LACUNA (a linha quebra, nunca vira zero).
 * O desenho não aloca: arrays e Paints criados uma vez; textos são montados a 1 Hz em {@code refresh}, não em onDraw.
 */
public final class ChartsScreen extends Screen {
    private static final String[] SHORT = {"Rotação", "Velocidade", "Líquido", "MAP", "Admissão", "Tensão", "Consumo"};
    private static final int[] WINDOWS = {60, 300, 900};
    private static final String[] WIN_NAMES = {"1 min", "5 min", "15 min"};

    private final TextView[] kindBtn = new TextView[SensorCharts.Kind.values().length];
    private final TextView[] winBtn = new TextView[WINDOWS.length];
    private final float[] buf = new float[SeriesBuffer.CAPACITY];
    private ChartView chart;
    private TextView title, info, note;
    private int kind, win = 1;

    public ChartsScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Gráficos"; }

    @Override
    protected View build() {
        LinearLayout root = ui.col();
        LinearLayout head = ui.row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        title = ui.text("Gráficos de sensores", 24, ui.p.text, true);
        head.addView(title, Ui.weight(1));
        for (int i = 0; i < WINDOWS.length; i++) {
            final int idx = i;
            winBtn[i] = ui.button(WIN_NAMES[i], false, v -> { win = idx; refresh(); });
            winBtn[i].setMinHeight(ui.dp(44));
            head.addView(winBtn[i], ui.margins(new LinearLayout.LayoutParams(ui.dp(92), ui.dp(44)), 6, 0, 0, 0));
        }
        root.addView(head, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(48)));

        LinearLayout kinds = ui.row();
        for (int i = 0; i < kindBtn.length; i++) {
            final int idx = i;
            kindBtn[i] = ui.button(SHORT[i], false, v -> { kind = idx; refresh(); });
            kindBtn[i].setMinHeight(ui.dp(44));
            kindBtn[i].setSingleLine(true);
            kindBtn[i].setPadding(ui.dp(4), ui.dp(8), ui.dp(4), ui.dp(8));
            kinds.addView(kindBtn[i], ui.margins(Ui.weight(1), i == 0 ? 0 : 6, 0, 0, 0));
        }
        root.addView(kinds, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(46)), 0, 4, 0, 6));

        LinearLayout card = ui.card();
        card.setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8));
        chart = new ChartView(ui.ctx(), ui);
        card.addView(chart, Ui.vweight(1));
        info = ui.text("", 15, ui.p.text, true);
        card.addView(info, ui.margins(ui.matchW(), 0, 6, 0, 0));
        note = ui.label("");
        note.setTextSize(13);
        card.addView(note, ui.matchW());
        root.addView(card, Ui.vweight(1));
        return root;
    }

    @Override public void onShow() { if (chart != null) refresh(); }

    private long lastRefreshMs = Long.MIN_VALUE / 2;

    /** No máx. 1x/s (a série tem 1 amostra por segundo; refazer textos a cada snapshot só aloca String à toa). */
    @Override public void onVehicle(VehicleSnapshot s) {
        if (chart == null || android.os.SystemClock.elapsedRealtime() - lastRefreshMs < 1000) return;
        refresh();
    }

    private void refresh() {
        lastRefreshMs = android.os.SystemClock.elapsedRealtime();
        for (int i = 0; i < kindBtn.length; i++) styleBtn(kindBtn[i], i == kind);
        for (int i = 0; i < winBtn.length; i++) styleBtn(winBtn[i], i == win);
        SensorCharts.Kind k = SensorCharts.Kind.values()[kind];
        SensorCharts sc = SensorCharts.get();
        long now = System.currentTimeMillis();
        int count = WINDOWS[win];
        int valid = sc.series(k).window(now, count, buf);
        chart.set(buf, count, valid, k, WIN_NAMES[win], sc.simulatedSeen());
        title.setText(k.label + " (" + k.unit + ")");
        if (sc.simulatedSeen()) {
            info.setText("Fonte SIMULADA ativa: nada é gravado nos gráficos");
            info.setTextColor(ui.p.warn);
        } else if (valid == 0) {
            info.setText("Sem dados nesta janela");
            info.setTextColor(ui.p.textDim);
        } else {
            float last = sc.series(k).latest(now, 5);
            String cur = Float.isNaN(last) ? "sem leitura agora" : "agora " + BoardModel.formatDec(last, k.decimals) + " " + k.unit;
            info.setText(cur + "  ·  mín " + BoardModel.formatDec(chart.min(), k.decimals) + "  ·  máx " + BoardModel.formatDec(chart.max(), k.decimals)
                    + "  ·  " + valid + " de " + count + " s com dado");
            info.setTextColor(Float.isNaN(last) ? ui.p.warn : ui.p.text);
        }
        note.setText((host.prefs().drivingEnabled() ? "Marcha estimada: " + br.os308.shell.vehicle.DrivingFeed.get().gearText() + ". " : "") + "Só dado real e atual; lacunas = sem leitura (nunca zero). A fonte é a mesma do restante do Shell (CAN/OBD-II). "
                + "Histórico de até 15 min, apagado ao reiniciar.");
    }

    private void styleBtn(TextView b, boolean on) {
        b.setBackground(ui.round(on ? ui.p.accent : ui.p.surface2, 14));
        b.setTextColor(on ? ui.p.accentText : ui.p.text);
    }

    /** Gráfico de linha: lacunas (NaN) quebram a linha. Sem alocação em onDraw. */
    static final class ChartView extends View {
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), grid = new Paint(), txt = new Paint(Paint.ANTI_ALIAS_FLAG),
                dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[] data = new float[SeriesBuffer.CAPACITY];
        private final float[] pts = new float[SeriesBuffer.CAPACITY * 4];
        private final float pad, textPx;
        private int count, valid;
        private float lo, hi;
        private String loTxt = "", hiTxt = "", startTxt = "", endTxt = "agora", empty = "";

        ChartView(Context c, Ui ui) {
            super(c);
            pad = ui.dp(6);
            textPx = ui.dp(12);
            line.setColor(ui.p.accent);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(ui.dp(2));
            dot.setColor(ui.p.accent);
            grid.setColor(ui.p.line);
            grid.setStrokeWidth(1);
            txt.setColor(ui.p.textDim);
            txt.setTextSize(textPx);
        }

        float min() { return lo; }

        float max() { return hi; }

        /** 1 Hz: copia a janela, calcula a escala e monta os textos (aqui pode alocar; onDraw não). */
        void set(float[] src, int n, int validCount, SensorCharts.Kind k, String winName, boolean sim) {
            count = Math.min(n, data.length);
            System.arraycopy(src, 0, data, 0, count);
            valid = validCount;
            float mn = Float.MAX_VALUE, mx = -Float.MAX_VALUE;
            for (int i = 0; i < count; i++) {
                float v = data[i];
                if (Float.isNaN(v)) continue;
                if (v < mn) mn = v;
                if (v > mx) mx = v;
            }
            if (valid == 0 || mn > mx) {
                mn = 0;
                mx = 1;
            }
            lo = mn;
            hi = mx;
            float span = Math.max(mx - mn, k.decimals == 0 ? 1f : 0.2f), m = span * 0.08f;
            axisLo = mn - m;
            axisHi = mn + span + m;
            loTxt = BoardModel.formatDec(axisLo, k.decimals);
            hiTxt = BoardModel.formatDec(axisHi, k.decimals);
            startTxt = "-" + winName;
            empty = sim ? "SIMULADO: sem gravação" : "sem dados";
            invalidate();
        }

        private float axisLo, axisHi = 1;

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float left = pad + txt.measureText(hiTxt.length() >= loTxt.length() ? hiTxt : loTxt) + pad, right = w - pad, top = pad + textPx * 0.5f,
                    bottom = h - pad - textPx - pad;
            if (right <= left || bottom <= top) return;
            for (int g = 0; g <= 2; g++) {
                float y = top + (bottom - top) * g / 2f;
                cv.drawLine(left, y, right, y, grid);
            }
            txt.setTextAlign(Paint.Align.RIGHT);
            cv.drawText(hiTxt, left - pad, top + textPx * 0.35f, txt);
            cv.drawText(loTxt, left - pad, bottom + textPx * 0.35f, txt);
            txt.setTextAlign(Paint.Align.LEFT);
            cv.drawText(startTxt, left, h - pad, txt);
            txt.setTextAlign(Paint.Align.RIGHT);
            cv.drawText(endTxt, right, h - pad, txt);
            if (valid == 0 || count < 2) {
                txt.setTextAlign(Paint.Align.CENTER);
                cv.drawText(empty, (left + right) / 2f, (top + bottom) / 2f, txt);
                return;
            }
            float dx = (right - left) / (count - 1), sy = (bottom - top) / (axisHi - axisLo);
            int n = 0;
            for (int i = 0; i < count; i++) {
                float v = data[i];
                if (Float.isNaN(v)) continue;
                float x = left + dx * i, y = bottom - (v - axisLo) * sy;
                boolean nextOk = i + 1 < count && !Float.isNaN(data[i + 1]);
                boolean prevOk = i > 0 && !Float.isNaN(data[i - 1]);
                if (nextOk) {
                    pts[n++] = x;
                    pts[n++] = y;
                    pts[n++] = left + dx * (i + 1);
                    pts[n++] = bottom - (data[i + 1] - axisLo) * sy;
                } else if (!prevOk) {
                    cv.drawCircle(x, y, line.getStrokeWidth() * 1.2f, dot);   // amostra isolada entre lacunas
                }
            }
            if (n > 0) cv.drawLines(pts, 0, n, line);
        }
    }
}
