package br.os308.shell.screens;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Apps;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.MusicCard;

/**
 * Tela dividida: navegação | música + veículo.
 * O Android 7 suporta multi-janela; se o firmware NWD permitir, o mapa abre ao lado (FLAG_ACTIVITY_LAUNCH_ADJACENT).
 * Caso contrário, o painel esquerdo oferece abrir o mapa em tela cheia. Comportamento real: verificar na central.
 */
public final class SplitScreen extends Screen {
    private MusicCard music;
    private TextView speed, temp, range, avg, status;

    public SplitScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Tela dividida"; }

    @Override
    protected View build() {
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);
        LinearLayout nav = ui.card();
        nav.setGravity(Gravity.CENTER);
        nav.addView(ui.title("Navegação"));
        status = ui.label("");
        status.setGravity(Gravity.CENTER);
        nav.addView(status, ui.margins(ui.matchW(), 0, 8, 0, 16));
        nav.addView(ui.button("Abrir Google Maps ao lado", true, v -> Apps.launchAdjacent(host, Apps.MAPS, host.isInMultiWindowMode())), ui.margins(ui.matchW(), 0, 0, 0, 10));
        nav.addView(ui.button("Abrir Waze ao lado", false, v -> Apps.launchAdjacent(host, Apps.WAZE, host.isInMultiWindowMode())), ui.matchW());
        root.addView(nav, ui.margins(Ui.weight(1.2f), 0, 0, 12, 0));

        LinearLayout side = ui.col();
        music = new MusicCard(ui, false);
        side.addView(music.view, ui.matchW());
        LinearLayout veh = ui.card();
        LinearLayout r = ui.row();
        LinearLayout a = ui.col(), b = ui.col();
        speed = ui.metric(a, "Velocidade", "km/h");
        temp = ui.metric(a, "Motor", "°C");
        range = ui.metric(b, "Autonomia", "km");
        avg = ui.metric(b, "Consumo médio", "L/100");
        r.addView(a, Ui.weight(1));
        r.addView(b, Ui.weight(1));
        veh.addView(r, ui.matchW());
        side.addView(veh, ui.margins(Ui.vweight(1), 0, 12, 0, 0));
        root.addView(side, Ui.weight(1));
        return root;
    }

    @Override
    public void onShow() {
        music.attach();
        status.setText(host.isInMultiWindowMode() ? "Multi-janela ativa: o mapa abrirá ao lado"
                : "Multi-janela inativa: o mapa abrirá em tela cheia (habilitação na central a verificar)");
    }

    @Override public void onHide() { music.detach(); }

    @Override
    public void onVehicle(VehicleSnapshot s) {
        speed.setText(Ui.fmt(s.speedKmh, 0));
        temp.setText(Ui.fmt(s.coolantTempC, 0));
        range.setText(Ui.fmt(s.rangeKm, 0));
        avg.setText(Ui.fmt(s.avgConsumptionL100, 1));
    }
}
