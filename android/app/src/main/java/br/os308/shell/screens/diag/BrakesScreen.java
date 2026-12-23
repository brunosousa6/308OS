package br.os308.shell.screens.diag;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Palette;
import br.os308.shell.core.Ui;
import br.os308.shell.kit.BrakeStatus;
import br.os308.shell.kit.KitHub;
import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleSnapshot;

/** K12: Freios. Só leitura do que o kit já ouviu; não cria o hub nem abre rede. */
public final class BrakesScreen extends DiagReadScreen {
    private static BrakeStatus.History history;
    private static boolean installed;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            handler.postDelayed(this, 1000);
        }
    };
    private final TextView[] rows = new TextView[BrakeStatus.Item.values().length];
    private TextView message, simChip;
    private CarView car;

    public BrakesScreen(MainActivity h, Ui ui) {
        super(h, ui);
        if (KitHub.peek() != null) install(h.getApplicationContext());   // kit desligado: nenhum ouvinte
    }

    /** Um alimentador por processo (como em Saúde elétrica): conta também com outra tela ou app na frente. */
    private static synchronized void install(Context app) {
        if (installed) return;
        installed = true;
        VehicleApi.get().addListener(snapshot -> feed(app));
    }

    /** Uma instância por processo, para a tela e o alimentador não se sobrescreverem. */
    private static synchronized BrakeStatus.History history(Context context) {
        if (history == null) {
            SharedPreferences prefs = context.getApplicationContext()
                    .getSharedPreferences("brake_history", Context.MODE_PRIVATE);
            history = new BrakeStatus.History(new BrakeStatus.History.Persistence() {
                @Override public String load() { return prefs.getString("state", null); }
                @Override public void save(String text) { prefs.edit().putString("state", text).apply(); }
            });
        }
        return history;
    }

    /** Barato; sem hub não grava nada. */
    private static BrakeStatus feed(Context context) {
        KitHub hub = KitHub.peek();
        long mono = MonoClock.ELAPSED.nowMs();
        BrakeStatus status = BrakeStatus.read(hub == null ? null : hub.store(), mono);
        history(context).observe(status, System.currentTimeMillis(), mono);
        return status;
    }

    @Override public String title() { return "Freios"; }

    @Override protected String subtitle() { return "O que o kit ouve dos freios. Ele só vê os sensores de trás."; }

    @Override protected void addActions(LinearLayout parent) {
        LinearLayout chips = ui.row();
        chips.addView(ui.chip("A CONFIRMAR NO CARRO", ui.p.bg, ui.p.warn), ui.wrap());
        simChip = ui.chip("SIMULADO", 0xFFFFFFFF, 0xFF8E2DA8);
        simChip.setVisibility(View.GONE);
        chips.addView(simChip, ui.margins(ui.wrap(), 10, 0, 0, 0));
        parent.addView(chips, ui.margins(ui.matchW(), 0, 0, 0, 8));

        LinearLayout split = ui.row();
        car = new CarView(ui.ctx(), ui.p);
        split.addView(car, new LinearLayout.LayoutParams(ui.dp(230), ui.dp(270)));
        LinearLayout list = ui.col();
        for (int i = 0; i < rows.length; i++) {
            rows[i] = ui.body("");
            rows[i].setTextSize(19);
            list.addView(rows[i], ui.margins(ui.matchW(), 0, 0, 0, 8));
        }
        message = ui.body("");
        message.setTextSize(17);
        list.addView(message, ui.margins(ui.matchW(), 0, 6, 0, 0));
        split.addView(list, ui.margins(Ui.weight(1), 18, 0, 0, 0));
        parent.addView(split, ui.matchW());
    }

    @Override protected String render(VehicleSnapshot snapshot) {
        BrakeStatus status = feed(ui.ctx());
        for (BrakeStatus.Item item : BrakeStatus.Item.values()) {
            BrakeStatus.State state = status.state(item);
            TextView row = rows[item.ordinal()];
            Ui.setTextIfChanged(row, item.label + ": " + state.label);
            row.setTextColor(state == BrakeStatus.State.DEFEITO ? ui.p.bad
                    : state == BrakeStatus.State.OK ? ui.p.ok : ui.p.textDim);
        }
        Ui.setTextIfChanged(message, status.message());
        simChip.setVisibility(status.simulated ? View.VISIBLE : View.GONE);
        car.set(status.state(BrakeStatus.Item.SENSOR_TE), status.state(BrakeStatus.Item.SENSOR_TD));
        return "Histórico (só dado real do carro)\n" + history(ui.ctx()).describe();
    }

    /** O dado do kit vence sozinho: sem este tique um "ok" velho ficaria na tela se o carro parasse de publicar. */
    @Override public void onShow() {
        if (KitHub.peek() != null) install(host.getApplicationContext());
        handler.removeCallbacks(tick);
        tick.run();
    }

    @Override public void onHide() { handler.removeCallbacks(tick); }

    /** Carro visto de cima, frente para cima. Só as rodas de trás mudam; as da frente são sempre neutras. */
    private static final class CarView extends View {
        private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint solid = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dashed = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF hull = new RectF();
        private final RectF[] wheels = {new RectF(), new RectF(), new RectF(), new RectF()}; // DE, DD, TE, TD
        private final Path[] outlines = {new Path(), new Path(), new Path(), new Path()};
        private final Palette pal;
        private final float density;
        private BrakeStatus.State left = BrakeStatus.State.SEM_DADO, right = BrakeStatus.State.SEM_DADO;

        CarView(Context c, Palette p) {
            super(c);
            pal = p;
            density = c.getResources().getDisplayMetrics().density;
            body.setStyle(Paint.Style.STROKE);
            body.setStrokeWidth(2 * density);
            body.setColor(p.textDim);
            solid.setStyle(Paint.Style.STROKE);
            solid.setStrokeWidth(3 * density);
            dashed.setStyle(Paint.Style.STROKE);
            dashed.setStrokeWidth(2 * density);
            dashed.setColor(p.textDim);
            dashed.setPathEffect(new DashPathEffect(new float[]{6 * density, 4 * density}, 0));
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(14 * density);
        }

        void set(BrakeStatus.State l, BrakeStatus.State r) {
            if (l == left && r == right) return;
            left = l;
            right = r;
            setContentDescription("Sensor traseiro esquerdo " + l.label + ", sensor traseiro direito " + r.label);
            invalidate();
        }

        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            hull.set(w * 0.27f, h * 0.10f, w * 0.73f, h * 0.90f);
            float wheelW = w * 0.14f, wheelH = h * 0.18f;
            for (int i = 0; i < 4; i++) {
                float x = i % 2 == 0 ? w * 0.11f : w * 0.75f;
                float y = i < 2 ? h * 0.19f : h * 0.63f;
                wheels[i].set(x, y, x + wheelW, y + wheelH);
                outlines[i].reset();
                outlines[i].addRoundRect(wheels[i], 8 * density, 8 * density, Path.Direction.CW);
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f, h = getHeight();
            canvas.drawRoundRect(hull, 34 * density, 34 * density, body);
            text.setColor(pal.textDim);
            canvas.drawText("FRENTE", cx, h * 0.07f, text);
            canvas.drawText("o kit não vê", cx, h * 0.27f, text);
            canvas.drawText("as da frente", cx, h * 0.34f, text);
            canvas.drawText("TRÁS", cx, h * 0.97f, text);
            canvas.drawPath(outlines[0], body);
            canvas.drawPath(outlines[1], body);
            wheel(canvas, 2, left);
            wheel(canvas, 3, right);
        }

        private void wheel(Canvas canvas, int i, BrakeStatus.State state) {
            RectF r = wheels[i];
            float y = r.centerY() + 5 * density;
            if (state == BrakeStatus.State.DEFEITO) {
                fill.setColor(pal.bad);
                canvas.drawPath(outlines[i], fill);
                text.setColor(0xFFFFFFFF);
                canvas.drawText("!", r.centerX(), y, text);
            } else if (state == BrakeStatus.State.OK) {
                solid.setColor(pal.ok);
                canvas.drawPath(outlines[i], solid);
                text.setColor(pal.ok);
                canvas.drawText("ok", r.centerX(), y, text);
            } else {
                canvas.drawPath(outlines[i], dashed);
                text.setColor(pal.textDim);
                canvas.drawText("?", r.centerX(), y, text);
            }
        }
    }
}
