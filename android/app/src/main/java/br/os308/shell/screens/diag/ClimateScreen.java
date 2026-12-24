package br.os308.shell.screens.diag;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.kit.ClimateLog;
import br.os308.shell.kit.KitHub;
import br.os308.shell.kit.KitSignal;
import br.os308.shell.kit.KitStore;
import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.widget.Icon;

/**
 * "Ar" (K17): só medir. Cabine, umidade, duas saídas, diferença cabine-saída e 30 minutos de curva. Nenhum comando e nenhum
 * diagnóstico. Só lê o hub do kit que já existe ({@link KitHub#peek}); não cria hub nem abre rede.
 */
public final class ClimateScreen extends Screen {
    private static final KitSignal[] TEMPS = {KitSignal.CABINE_C, KitSignal.SAIDA_1, KitSignal.SAIDA_2};   // ordem do ClimateLog
    private static final String[] NAMES = {"Cabine", "Saída 1", "Saída 2"};
    private static final String[] TILES = {"Cabine", "Umidade", "Saída 1", "Saída 2", "Cabine − saída 1 | 2"};
    private static final long COLLECT_MS = 2000;

    /** Um histórico e um coletor por processo, sem referência à Activity: a curva continua com outra tela aberta. */
    private static final ClimateLog LOG = new ClimateLog();
    private static Handler collector;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            handler.postDelayed(this, 1000);
        }
    };
    private final TextView[] value = new TextView[TILES.length];
    private final float[] buf = new float[ClimateLog.SLOTS];
    private TextView status, sim;
    private LinearLayout chartCard, emptyState;
    private ChartView chart;

    public ClimateScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Ar"; }

    @Override
    protected View build() {
        install();
        LinearLayout root = ui.col();
        LinearLayout head = ui.row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(ui.text("Ar-condicionado · só medição", 22, ui.p.text, true), Ui.weight(1));
        sim = ui.simPill();
        sim.setVisibility(View.GONE);
        head.addView(sim);
        root.addView(head, ui.matchW());

        LinearLayout tiles = ui.row();
        tiles.setGravity(Gravity.NO_GRAVITY);
        for (int i = 0; i < TILES.length; i++) {
            LinearLayout tile = ui.card();
            tile.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
            tile.addView(ui.label(TILES[i]), ui.matchW());
            value[i] = ui.big("—", i == TILES.length - 1 ? 30 : 36);
            value[i].setSingleLine(true);
            tile.addView(value[i], ui.margins(ui.matchW(), 0, 6, 0, 0));
            tiles.addView(tile, ui.margins(Ui.weight(i == TILES.length - 1 ? 1.5f : 1), i == 0 ? 0 : 8, 0, 0, 0));
        }
        root.addView(tiles, ui.margins(ui.matchW(), 0, 8, 0, 0));

        status = ui.text("", 18, ui.p.text, true);
        root.addView(status, ui.margins(ui.matchW(), 0, 8, 0, 8));

        chartCard = ui.card();
        chartCard.setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8));
        int[] colors = {ui.p.text, ui.p.accent, ui.p.ok};   // laranja fica só para alerta
        LinearLayout legend = ui.row();
        for (int i = 0; i < NAMES.length; i++) {
            legend.addView(ui.text("■ " + NAMES[i] + " (°C)", 14, colors[i], true), ui.margins(
                    new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT), 0, 0, 16, 0));
        }
        chartCard.addView(legend, ui.matchW());
        chart = new ChartView(ui.ctx(), ui, colors);
        chartCard.addView(chart, Ui.vweight(1));
        root.addView(chartCard, ui.margins(Ui.vweight(1), 0, 8, 0, 0));
        emptyState = ui.empty(Icon.Kind.FAN, "Sem o módulo do ar", "Ligue o módulo do ar e autorize-o em Kit do carro.");
        emptyState.setVisibility(View.GONE);
        root.addView(emptyState, Ui.vweight(1));
        return root;
    }

    @Override public void onShow() {
        handler.removeCallbacks(tick);
        tick.run();
    }

    @Override public void onHide() { handler.removeCallbacks(tick); }

    private static synchronized void install() {
        if (collector != null) return;
        collector = new Handler(Looper.getMainLooper());
        collector.post(new Runnable() {
            @Override public void run() {
                sample(MonoClock.ELAPSED.nowMs());
                collector.postDelayed(this, COLLECT_MS);
            }
        });
    }

    private static void sample(long now) {
        KitHub hub = KitHub.peek();
        if (hub == null) return;
        KitStore store = hub.store();
        for (int i = 0; i < TEMPS.length; i++) {
            KitStore.Reading r = store.read(TEMPS[i], now);
            if (r.live()) LOG.add(i, r.value.floatValue(), now - r.ageMs, r.simulated);
        }
    }

    private void refresh() {
        if (status == null) return;
        long now = MonoClock.ELAPSED.nowMs();
        sample(now);
        KitHub hub = KitHub.peek();
        KitStore.Reading cabin = read(hub, KitSignal.CABINE_C, now), humidity = read(hub, KitSignal.CABINE_UR, now),
                out1 = read(hub, KitSignal.SAIDA_1, now), out2 = read(hub, KitSignal.SAIDA_2, now);
        set(value[0], temp(cabin));
        set(value[1], humidity != null && humidity.live() ? Math.round(humidity.value) + " %" : "—");
        set(value[2], temp(out1));
        set(value[3], temp(out2));
        String d1 = diff(cabin, out1), d2 = diff(cabin, out2);
        set(value[4], "—".equals(d1) && "—".equals(d2) ? "—" : d1 + " | " + d2 + " °C");

        // módulo falando com sensor em falha não é "sem módulo"
        boolean module = live(cabin) || live(humidity) || live(out1) || live(out2)
                || (hub != null && hub.store().online("ar", now));
        boolean simulated = LOG.simulated() || (live(humidity) && humidity.simulated);
        sim.setVisibility(simulated ? View.VISIBLE : View.GONE);

        String text = "sem o módulo do ar";
        if (module) {
            // a frase fala da saída mais fria agora
            int coldest = -1;
            if (live(out1)) coldest = ClimateLog.OUT_1;
            if (live(out2) && (coldest < 0 || out2.value < out1.value)) coldest = ClimateLog.OUT_2;
            String phrase = coldest < 0 ? null : LOG.phrase(coldest, now);
            text = phrase == null ? "" : phrase;
        }
        set(status, text);
        int statusColor = module ? ui.p.text : ui.p.textDim;
        if (status.getCurrentTextColor() != statusColor) status.setTextColor(statusColor);
        chart.set(LOG, now, buf);
        boolean nothing = !module && chart.valid == 0;   // com histórico, a curva fica mesmo com o módulo fora
        chartCard.setVisibility(nothing ? View.GONE : View.VISIBLE);
        emptyState.setVisibility(nothing ? View.VISIBLE : View.GONE);
        status.setVisibility(nothing || text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private static KitStore.Reading read(KitHub hub, KitSignal s, long now) {
        return hub == null ? null : hub.store().read(s, now);
    }

    private static boolean live(KitStore.Reading r) { return r != null && r.live(); }

    private static String temp(KitStore.Reading r) {
        return live(r) ? BoardModel.formatDec(r.value.floatValue(), 1) + " °C" : "—";
    }

    private static String diff(KitStore.Reading cabin, KitStore.Reading out) {
        return live(cabin) && live(out) ? BoardModel.formatDec((float) (cabin.value - out.value), 1) : "—";
    }

    private static void set(TextView v, String s) { Ui.setTextIfChanged(v, s); }

    /** Três linhas no mesmo eixo de °C; buraco quebra a linha. Arrays e Paints criados uma vez: onDraw não aloca. */
    private static final class ChartView extends View {
        private final Paint[] line = new Paint[ClimateLog.SERIES];
        private final Paint grid = new Paint(), txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[][] data = new float[ClimateLog.SERIES][ClimateLog.SLOTS];
        private final float[] pts = new float[ClimateLog.SLOTS * 4];
        private final float pad, textPx;
        private int valid;
        private float lo, hi = 1;
        private String loTxt = "", hiTxt = "";

        ChartView(Context c, Ui ui, int[] colors) {
            super(c);
            pad = ui.dp(6);
            textPx = ui.dp(14);
            for (int s = 0; s < line.length; s++) {
                line[s] = new Paint(Paint.ANTI_ALIAS_FLAG);
                line[s].setColor(colors[s]);
                line[s].setStrokeWidth(ui.dp(2));
                line[s].setStrokeCap(Paint.Cap.ROUND);
                java.util.Arrays.fill(data[s], Float.NaN);
            }
            grid.setColor(ui.p.line);
            grid.setStrokeWidth(1);
            txt.setColor(ui.p.textDim);
            txt.setTextSize(textPx);
        }

        void set(ClimateLog log, long now, float[] tmp) {
            float mn = Float.MAX_VALUE, mx = -Float.MAX_VALUE;
            valid = 0;
            for (int s = 0; s < data.length; s++) {
                valid += log.window(s, now, tmp);
                System.arraycopy(tmp, 0, data[s], 0, tmp.length);
                for (float v : tmp) {
                    if (Float.isNaN(v)) continue;
                    mn = Math.min(mn, v);
                    mx = Math.max(mx, v);
                }
            }
            if (valid > 0) {
                float span = Math.max(mx - mn, 5f), mid = (mx + mn) / 2f;
                lo = mid - span * 0.55f;
                hi = mid + span * 0.55f;
                loTxt = BoardModel.formatDec(lo, 0);
                hiTxt = BoardModel.formatDec(hi, 0);
            } else {
                loTxt = "";
                hiTxt = "";
            }
            invalidate();
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float left = pad * 2 + textPx * 2, right = w - pad, top = pad + textPx * 0.5f, bottom = h - pad - textPx - pad;
            if (right <= left || bottom <= top) return;
            for (int g = 0; g <= 2; g++) {
                float y = top + (bottom - top) * g / 2f;
                cv.drawLine(left, y, right, y, grid);
            }
            txt.setTextAlign(Paint.Align.RIGHT);
            cv.drawText(hiTxt, left - pad, top + textPx * 0.35f, txt);
            cv.drawText(loTxt, left - pad, bottom + textPx * 0.35f, txt);
            cv.drawText("agora", right, h - pad, txt);
            txt.setTextAlign(Paint.Align.LEFT);
            cv.drawText("-30 min", left, h - pad, txt);
            if (valid == 0) {
                txt.setTextAlign(Paint.Align.CENTER);
                cv.drawText("sem dados", (left + right) / 2f, (top + bottom) / 2f, txt);
                return;
            }
            float dx = (right - left) / (ClimateLog.SLOTS - 1), sy = (bottom - top) / (hi - lo);
            for (int s = 0; s < data.length; s++) {
                float[] d = data[s];
                int n = 0;
                for (int i = 0; i < d.length; i++) {
                    float v = d[i];
                    if (Float.isNaN(v)) continue;
                    float x = left + dx * i, y = bottom - (v - lo) * sy;
                    if (i + 1 < d.length && !Float.isNaN(d[i + 1])) {
                        pts[n++] = x;
                        pts[n++] = y;
                        pts[n++] = x + dx;
                        pts[n++] = bottom - (d[i + 1] - lo) * sy;
                    } else if (i == 0 || Float.isNaN(d[i - 1])) {
                        cv.drawCircle(x, y, line[s].getStrokeWidth() * 1.2f, line[s]);   // amostra isolada entre buracos
                    }
                }
                if (n > 0) cv.drawLines(pts, 0, n, line[s]);
            }
        }
    }
}
