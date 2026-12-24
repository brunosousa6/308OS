package br.os308.shell.screens;

import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Apps;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.core.UiTokens;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.vehicle.Consumption;
import br.os308.shell.vehicle.VehicleBodyState;
import br.os308.shell.widget.VehicleInteractiveView;
import br.os308.shell.widget.Icon;
import br.os308.shell.widget.MapDecorView;
import br.os308.shell.widget.MusicCard;

/**
 * Tela dividida (aba Mapa): mapa | mídia + carro. NÃO há fonte de rota/manobra no Shell, então o cartão do mapa mostra
 * o estado vazio honesto "Sem rota ativa" e abre o app de navegação por intent pública. O Android 7 suporta
 * multi-janela; se o firmware NWD permitir, o mapa abre ao lado (comportamento real: verificar na central).
 * O botão "Layout" alterna a largura do mapa (largo/equilibrado).
 */
public final class SplitScreen extends Screen {
    private static final String PREF_WIDE = "split_wide";
    private MusicCard music;
    private VehicleInteractiveView car;
    private TextView avg, fuel, status, avgLabel, avgSource;
    private LinearLayout root;
    private View mapCard, sideCol;

    public SplitScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return ui.theme.text("split_title"); }

    private static final String[] NAV_APPS = {Apps.MAPS, Apps.WAZE, Apps.IGO, Apps.MIUDRIVE};

    private String firstNavApp() {
        for (String p : NAV_APPS) if (Apps.installed(host, p)) return p;
        return null;
    }

    @Override
    protected View build() {
        LinearLayout page = ui.col();
        LinearLayout head = ui.row();
        head.addView(ui.text(ui.theme.text("split_title"), 34, ui.p.text, true), ui.margins(Ui.weight(1), 10, 0, 0, 0));
        TextView layout = ui.button("Layout", false, v -> {
            host.prefs().putBool(PREF_WIDE, !host.prefs().getBool(PREF_WIDE, true));
            applyWeights();
        });
        layout.setMinHeight(ui.dp(UiTokens.TOUCH_PRIMARY));
        layout.setTextSize(16);
        layout.setCompoundDrawablesWithIntrinsicBounds(new Icon(Icon.Kind.SPLIT, ui.p.text), null, null, null);
        layout.setCompoundDrawablePadding(ui.dp(8));
        head.addView(layout, new LinearLayout.LayoutParams(ui.dp(150), ui.dp(UiTokens.TOUCH_PRIMARY)));
        page.addView(head, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(UiTokens.TOUCH_PRIMARY)));

        root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);
        music = new MusicCard(ui, false, true);
        sideCol = null;
        LinearLayout side = ui.col();
        boolean mapFirst = true;
        for (String id : ui.theme.splitCards) {
            if ("map".equals(id)) {
                mapCard = mapCard();
                if (side.getChildCount() == 0 && root.getChildCount() == 0) mapFirst = true;
                root.addView(mapCard, ui.margins(Ui.weight(1.25f), 0, 0, 12, 0));
            } else if ("media".equals(id)) {
                side.addView(music.view, ui.margins(Ui.vweight(1f), 0, side.getChildCount() > 0 ? 10 : 0, 0, 0));
            } else {
                side.addView(carCard(), ui.margins(Ui.vweight(1f), 0, side.getChildCount() > 0 ? 10 : 0, 0, 0));
            }
        }
        if (side.getChildCount() > 0) {
            sideCol = side;
            root.addView(side, Ui.weight(1));
        }
        applyWeights();
        page.addView(root, Ui.vweight(1));
        return page;
    }

    private void applyWeights() {
        if (mapCard == null || sideCol == null) return;
        boolean wide = host.prefs().getBool(PREF_WIDE, true);
        ((LinearLayout.LayoutParams) mapCard.getLayoutParams()).weight = wide ? 1.25f : 1f;
        mapCard.requestLayout();
    }

    private View mapCard() {
        FrameLayout f = new FrameLayout(ui.ctx());
        f.setBackground(ui.cardBg(ui.p.surface));
        f.setClipToOutline(true);
        f.addView(new MapDecorView(ui.ctx(), ui.p), Ui.fill());
        LinearLayout c = ui.col();
        c.setGravity(Gravity.CENTER);
        c.setBackground(ui.cardBg(ui.p.rail));
        c.setPadding(ui.dp(24), ui.dp(18), ui.dp(24), ui.dp(18));
        c.addView(ui.text("Sem rota ativa", 24, ui.p.text, true));
        TextView sub = ui.label("O Shell não recebe rota nem manobra: use o app de navegação.");
        sub.setGravity(Gravity.CENTER);
        c.addView(sub, ui.margins(ui.matchW(), 0, 4, 0, 12));
        String nav = firstNavApp();
        TextView open = ui.button(nav == null ? "Nenhum app de navegação" : "Abrir navegação", nav != null,
                v -> Apps.launchAdjacent(host, firstNavApp(), host.isInMultiWindowMode()));
        open.setEnabled(nav != null);
        open.setAlpha(nav != null ? 1f : 0.5f);
        open.setMinHeight(ui.dp(52));
        c.addView(open, ui.matchW());
        TextView choose = ui.button("Escolher app", false, v -> host.show("navapps"));
        choose.setMinHeight(ui.dp(48));
        c.addView(choose, ui.margins(ui.matchW(), 0, 8, 0, 0));
        status = ui.label("");
        status.setTextSize(14);
        status.setGravity(Gravity.CENTER);
        c.addView(status, ui.margins(ui.matchW(), 0, 8, 0, 0));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ui.dp(360), android.view.ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        f.addView(c, lp);
        return f;
    }

    private View carCard() {
        LinearLayout card = ui.card();
        LinearLayout r = ui.row();
        car = new VehicleInteractiveView(ui.ctx(), ui.p);   // mesmo renderer do popup/Carro, modo compacto
        car.setCompact(true);
        r.addView(car, ui.margins(Ui.weight(1.3f), 0, 0, 8, 0));
        View d = new View(ui.ctx());
        d.setBackgroundColor(ui.p.line);
        r.addView(d, new LinearLayout.LayoutParams(Math.max(1, ui.dp(1)), android.view.ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout m = ui.col();
        m.setPadding(ui.dp(14), 0, 0, 0);
        m.setGravity(Gravity.CENTER_VERTICAL);
        avg = ui.text("—", 30, ui.p.text, true);
        m.addView(avg);
        avgLabel = ui.label("Consumo médio (km/L)");
        m.addView(avgLabel);
        avgSource = ui.text("", 14, ui.p.textDim, true);   // fonte/grau/frescor da média; 2 linhas se precisar, sem reduzir a fonte
        avgSource.setMaxLines(2); avgSource.setEllipsize(android.text.TextUtils.TruncateAt.END);
        m.addView(avgSource);
        fuel = ui.text("—", 30, ui.p.text, true);
        m.addView(fuel, ui.margins(ui.wrap(), 0, 12, 0, 0));
        m.addView(ui.label("Combustível (%)"));
        r.addView(m, Ui.weight(1));
        card.addView(r, Ui.vweight(1));
        return card;
    }

    private boolean ticking;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!ticking) return;
            // só apresentação (V6F-01): reclassifica a idade com o relógio atual; não chama onVehicle/update/viagem/gráficos
            refreshAvg();
            root.postDelayed(this, 1000);
        }
    };

    /** Média + fonte/grau/frescor, relidas do modelo (mesma lógica pura do AA). */
    private void refreshAvg() {
        if (avg == null) return;
        br.os308.shell.vehicle.BoardModel bm = br.os308.shell.vehicle.BoardFeed.get().model();
        String[] t = br.os308.shell.widget.TripPresenter.splitAvg(bm.readingAt(br.os308.shell.vehicle.BoardModel.Metric.AVG, br.os308.shell.vehicle.MonoClock.ELAPSED.nowMs()), bm.raise());
        avg.setText(t[0]);
        if (avgLabel != null) avgLabel.setText(t[1]);
        if (avgSource != null) avgSource.setText(t[2]);
    }

    @Override
    public void onShow() {
        ticking = true;
        root.removeCallbacks(tick);
        root.postDelayed(tick, 1000);
        music.attach();
        if (status != null) {
            status.setText(host.isInMultiWindowMode() ? "Multi-janela ativa: o mapa abrirá ao lado"
                    : "Multi-janela inativa: abre em tela cheia (habilitação na central a verificar)");
        }
        VehicleSnapshot s = VehicleApi.get().last();
        if (s != null) onVehicle(s);
    }

    @Override
    public void onHide() {
        ticking = false;
        root.removeCallbacks(tick);
        music.detach();
    }

    @Override
    public void onVehicle(VehicleSnapshot s) {
        // base única: consumo médio do BoardModel; nível de combustível do CAN, senão do OBD-II (o que houver de real); carroceria do CAN
        VehicleSnapshot bs = VehicleApi.get().bodyOr(s);
        refreshAvg();
        if (fuel != null) {
            VehicleSnapshot obd = VehicleApi.get().lastObd();
            Float lvl = bs.fuelLevelPct != null ? bs.fuelLevelPct : (obd != null && obd.simulated == bs.simulated ? obd.fuelLevelPct : null);
            fuel.setText(Ui.fmt(br.os308.shell.vehicle.SignalPresentation.validTankPct(lvl), 0));   // R8: sem leitura válida = "—", nunca 0
        }
        if (car != null) car.setBodyState(VehicleBodyState.fromSnapshot(bs));
    }
}
