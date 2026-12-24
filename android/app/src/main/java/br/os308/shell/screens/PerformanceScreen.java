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
import br.os308.shell.widget.Icon;
import br.os308.shell.widget.ScrollHint;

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
    private final TextView[] lastRough = new TextView[KINDS.length];
    private final TextView[] bestRough = new TextView[KINDS.length];
    private View empty, dataScroll;
    private LinearLayout data;
    private LinearLayout content;
    private View blocked;
    private TextView history, gear;
    private long lastRefreshMs;

    public PerformanceScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Desempenho"; }

    @Override
    protected View build() {
        LinearLayout root = ui.col();

        blocked = ui.empty(Icon.Kind.TIMER, "Disponível com o carro parado", "Pare o carro para ver os tempos medidos.");
        root.addView(blocked, Ui.vweight(1));

        content = ui.col();
        LinearLayout head = ui.row();
        head.addView(ui.section("Desempenho"), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        gear = ui.pill("", ui.p.textDim);
        head.addView(gear, ui.wrap());
        content.addView(head, ui.margins(ui.matchW(), 0, 0, 0, 8));

        empty = ui.empty(Icon.Kind.TIMER, "Nenhuma medida ainda",
                "Os tempos de 0 a 60, 0 a 100, 60 a 100 e a frenagem de 100 a 0 aparecem aqui, com o carro parado, "
                        + "depois de medidos. Precisa de leitura de velocidade.");
        content.addView(empty, Ui.vweight(1));

        data = ui.col();
        LinearLayout cards = ui.row();
        cards.setGravity(Gravity.NO_GRAVITY);
        for (int i = 0; i < KINDS.length; i++) {
            LinearLayout card = ui.card();
            card.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
            card.addView(ui.text(NAMES[i], 17, ui.p.text, true), ui.matchW());
            card.addView(small("Última"), ui.margins(ui.matchW(), 0, 8, 0, 0));
            lastTime[i] = ui.big("—", 40);
            card.addView(lastTime[i], ui.margins(ui.matchW(), 0, 2, 0, 0));
            lastInfo[i] = small("");
            card.addView(lastInfo[i], ui.margins(ui.matchW(), 0, 2, 0, 0));
            lastRough[i] = ui.pill("medida grosseira", ui.p.textDim);
            card.addView(lastRough[i], ui.margins(ui.wrap(), 0, 4, 0, 0));
            card.addView(ui.divider(), ui.margins(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1))), 0, 8, 0, 8));
            card.addView(small("Melhor"), ui.matchW());
            bestTime[i] = ui.big("—", 28);
            card.addView(bestTime[i], ui.margins(ui.matchW(), 0, 2, 0, 0));
            bestInfo[i] = small("");
            card.addView(bestInfo[i], ui.margins(ui.matchW(), 0, 2, 0, 0));
            bestRough[i] = ui.pill("medida grosseira", ui.p.textDim);
            card.addView(bestRough[i], ui.margins(ui.wrap(), 0, 4, 0, 0));
            cards.addView(card, ui.margins(new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.MATCH_PARENT, 1), i == 0 ? 0 : 8, 0, 0, 0));
        }
        data.addView(cards, ui.matchW());

        LinearLayout box = ui.card();
        box.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
        box.addView(small("Histórico recente"), ui.matchW());
        history = ui.text("", 15, ui.p.text, false);
        box.addView(history, ui.margins(ui.matchW(), 0, 4, 0, 0));
        data.addView(box, ui.margins(ui.matchW(), 0, 8, 0, 0));
        ScrollView scroll = new ScrollView(ui.ctx());
        scroll.addView(data);
        dataScroll = ScrollHint.wrap(ui, scroll);
        content.addView(dataScroll, Ui.vweight(1));

        root.addView(content, Ui.vweight(1));
        update(true);
        return root;
    }

    @Override public void onShow() { update(true); }

    @Override public void onVehicle(VehicleSnapshot s) { update(false); }

    private TextView small(String s) { return ui.text(s, 14, ui.p.textDim, false); }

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
        boolean any = false;
        for (int i = 0; i < KINDS.length; i++) {
            List<DrivingFeed.Run> runs = feed.runs(KINDS[i]);
            DrivingFeed.Run best = feed.best(KINDS[i]);
            any |= !runs.isEmpty() || best != null;
            fill(lastTime[i], lastInfo[i], lastRough[i], runs.isEmpty() ? null : runs.get(0));
            fill(bestTime[i], bestInfo[i], bestRough[i], best);
            if (i > 0) all.append('\n');
            all.append(NAMES[i]).append(": ");
            if (runs.isEmpty()) all.append(NONE);
            for (int j = 0; j < runs.size() && j < HISTORY; j++) {
                DrivingFeed.Run r = runs.get(j);
                if (j > 0) all.append("  ·  ");
                all.append(dec(r.seconds)).append(" s (").append(date.format(new Date(r.atWallMs))).append(')');
            }
        }
        empty.setVisibility(any ? View.GONE : View.VISIBLE);
        dataScroll.setVisibility(any ? View.VISIBLE : View.GONE);
        Ui.setTextIfChanged(history, all.toString());
        Ui.setTextIfChanged(gear, "Marcha estimada: " + feed.gearText());
    }

    private void fill(TextView time, TextView info, TextView rough, DrivingFeed.Run r) {
        rough.setVisibility(r != null && r.rough ? View.VISIBLE : View.GONE);
        if (r == null) {
            Ui.setTextIfChanged(time, "—");
            Ui.setTextIfChanged(info, NONE);
            return;
        }
        Ui.setTextIfChanged(time, dec(r.seconds) + " s");
        Ui.setTextIfChanged(info, "entre " + dec(r.minSeconds) + " e " + dec(r.maxSeconds) + "\n" + date.format(new Date(r.atWallMs)));
    }

    private static String dec(double v) { return String.format(PT_BR, "%.1f", v); }
}
