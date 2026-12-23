package br.os308.shell.screens;

import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import br.os308.shell.MainActivity;
import br.os308.shell.core.DriveMode;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.BoardFeed;
import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.DrivingFeed;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * Desempenho (K03): resultados de 0 a 60, 0 a 100, 60 a 100 e frenagem 100 a 0, somente leitura.
 * Com o carro andando a tela mostra apenas o aviso de indisponibilidade: sem contagem, alerta ou som.
 */
public final class PerformanceScreen extends Screen {
    private static final int[] KINDS = {DrivingFeed.RUN_0_60, DrivingFeed.RUN_0_100,
            DrivingFeed.RUN_60_100, DrivingFeed.RUN_BRAKE};
    private static final String[] NAMES = {"0 a 60", "0 a 100", "60 a 100", "Frenagem 100 a 0"};
    private static final int HISTORY = 4;
    private static final String NONE = "sem medida ainda";
    private static final Locale PT_BR = new Locale("pt", "BR");

    private final DriveMode drive = new DriveMode();   // regra do modo condução, sempre em AUTO nesta tela
    private final SimpleDateFormat date = new SimpleDateFormat("dd/MM HH:mm", PT_BR);
    private final TextView[] lastTime = new TextView[KINDS.length];
    private final TextView[] lastInfo = new TextView[KINDS.length];
    private final TextView[] bestTime = new TextView[KINDS.length];
    private final TextView[] bestInfo = new TextView[KINDS.length];
    private LinearLayout content;
    private TextView blocked, history, gear;
    private long lastRefreshMs;

    public PerformanceScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Desempenho"; }

    @Override
    protected View build() {
        LinearLayout root = ui.col();

        blocked = ui.text("disponível com o carro parado", 24, ui.p.textDim, false);
        blocked.setGravity(Gravity.CENTER);
        root.addView(blocked, Ui.vweight(1));

        content = ui.col();
        content.addView(ui.text("Desempenho", 24, ui.p.text, true), ui.margins(ui.matchW(), 0, 0, 0, 8));

        LinearLayout cards = ui.row();
        cards.setGravity(Gravity.NO_GRAVITY);
        for (int i = 0; i < KINDS.length; i++) {
            LinearLayout card = ui.card();
            card.setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10));
            card.addView(ui.text(NAMES[i], 17, ui.p.text, true), ui.matchW());
            card.addView(small("Última"), ui.margins(ui.matchW(), 0, 8, 0, 0));
            lastTime[i] = ui.text("", 16, ui.p.text, true);
            card.addView(lastTime[i], ui.margins(ui.matchW(), 0, 4, 0, 0));
            lastInfo[i] = small("");
            card.addView(lastInfo[i], ui.margins(ui.matchW(), 0, 2, 0, 0));
            card.addView(small("Melhor"), ui.margins(ui.matchW(), 0, 10, 0, 0));
            bestTime[i] = ui.text("", 16, ui.p.text, true);
            card.addView(bestTime[i], ui.margins(ui.matchW(), 0, 4, 0, 0));
            bestInfo[i] = small("");
            card.addView(bestInfo[i], ui.margins(ui.matchW(), 0, 2, 0, 0));
            cards.addView(card, ui.margins(new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.MATCH_PARENT, 1), i == 0 ? 0 : 8, 0, 0, 0));
        }
        content.addView(cards, ui.matchW());

        LinearLayout box = ui.card();
        box.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
        box.addView(small("Histórico recente"), ui.matchW());
        history = ui.text("", 14, ui.p.text, false);
        box.addView(history, ui.margins(ui.matchW(), 0, 4, 0, 0));
        ScrollView scroll = new ScrollView(ui.ctx());
        scroll.addView(box);
        content.addView(scroll, ui.margins(Ui.vweight(1), 0, 8, 0, 0));

        gear = ui.text("", 16, ui.p.text, true);
        content.addView(gear, ui.margins(ui.matchW(), 0, 8, 0, 0));

        root.addView(content, Ui.vweight(1));
        update(true);
        return root;
    }

    @Override public void onShow() { update(true); }

    @Override public void onVehicle(VehicleSnapshot s) { update(false); }

    private TextView small(String s) { return ui.text(s, 13, ui.p.textDim, false); }

    /** Alterna a trava na hora; os textos são refeitos no máximo 1x/s. */
    private void update(boolean force) {
        if (content == null) return;
        long now = SystemClock.elapsedRealtime();
        boolean moving = moving(now);
        int want = moving ? View.GONE : View.VISIBLE;
        if (content.getVisibility() != want) {
            content.setVisibility(want);
            force = true;
        }
        blocked.setVisibility(moving ? View.VISIBLE : View.GONE);
        if (moving || (!force && now - lastRefreshMs < 1000)) return;
        lastRefreshMs = now;
        render();
    }

    /** Regra do DriveMode; sem velocidade conhecida o estado anterior é mantido (não inventa parada). */
    private boolean moving(long now) {
        BoardModel.Reading sp = BoardFeed.get().model().reading(BoardModel.Metric.SPEED);
        boolean live = sp.state == BoardModel.State.LIVE && sp.value != null;
        Float kmh = live ? Float.valueOf(sp.value.floatValue()) : null;
        boolean active = drive.update(DriveMode.AUTO, kmh, live, now);
        if (!live) return active || host.driveActive();
        return active || kmh > DriveMode.EXIT_KMH;
    }

    private void render() {
        DrivingFeed feed = DrivingFeed.get();
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < KINDS.length; i++) {
            List<DrivingFeed.Run> runs = feed.runs(KINDS[i]);
            fill(lastTime[i], lastInfo[i], runs.isEmpty() ? null : runs.get(0));
            fill(bestTime[i], bestInfo[i], feed.best(KINDS[i]));
            if (i > 0) all.append('\n');
            all.append(NAMES[i]).append(": ");
            if (runs.isEmpty()) all.append(NONE);
            for (int j = 0; j < runs.size() && j < HISTORY; j++) {
                DrivingFeed.Run r = runs.get(j);
                if (j > 0) all.append("  ·  ");
                all.append(dec(r.seconds)).append(" s (").append(date.format(new Date(r.atWallMs))).append(')');
            }
        }
        Ui.setTextIfChanged(history, all.toString());
        Ui.setTextIfChanged(gear, "Marcha estimada: " + feed.gearText());
    }

    private void fill(TextView time, TextView info, DrivingFeed.Run r) {
        if (r == null) {
            Ui.setTextIfChanged(time, NONE);
            Ui.setTextIfChanged(info, "");
            return;
        }
        Ui.setTextIfChanged(time, dec(r.seconds) + " s\n(entre " + dec(r.minSeconds) + " e " + dec(r.maxSeconds) + ")");
        Ui.setTextIfChanged(info, date.format(new Date(r.atWallMs)) + (r.rough ? "\nmedida grosseira" : ""));
    }

    private static String dec(double v) { return String.format(PT_BR, "%.1f", v); }
}
