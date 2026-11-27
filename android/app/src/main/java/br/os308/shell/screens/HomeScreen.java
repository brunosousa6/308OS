package br.os308.shell.screens;

import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Apps;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.DataHealth;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.CarView;
import br.os308.shell.widget.Icon;
import br.os308.shell.widget.MusicCard;

/** Tela inicial: carro + dados essenciais | mídia | navegação e atalhos. Poucos toques para tudo. */
public final class HomeScreen extends Screen {
    private TextView speed, range, temp, fuel, alert;
    private CarView car;
    private MusicCard music;

    public HomeScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Início"; }

    @Override
    protected View build() {
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);

        // coluna 1 — veículo
        LinearLayout carCard = ui.card();
        carCard.setClickable(true);
        carCard.setOnClickListener(v -> host.show("trip"));
        carCard.addView(ui.label("Peugeot 308"));
        car = new CarView(ui.ctx(), ui.p);
        carCard.addView(car, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(150)));
        LinearLayout r1 = ui.row();
        LinearLayout a = ui.col(), b = ui.col();
        speed = ui.metric(a, "Velocidade", "km/h");
        temp = ui.metric(a, "Motor", "°C");
        range = ui.metric(b, "Autonomia", "km");
        fuel = ui.metric(b, "Combustível", "%");
        r1.addView(a, Ui.weight(1));
        r1.addView(b, Ui.weight(1));
        carCard.addView(r1, ui.matchW());
        alert = ui.text("", 15, ui.p.warn, true);
        carCard.addView(alert, ui.margins(ui.matchW(), 0, 6, 0, 0));
        root.addView(carCard, ui.margins(Ui.weight(1.05f), 0, 0, 12, 0));

        // coluna 2 — mídia
        music = new MusicCard(ui, false);
        LinearLayout mid = ui.col();
        mid.addView(music.view, ui.matchW());
        LinearLayout srcRow = ui.row();
        srcRow.addView(ui.button("Spotify", false, v -> Apps.launch(host, Apps.SPOTIFY)), Ui.weight(1));
        srcRow.addView(ui.button("Rádio", false, v -> Apps.launch(host, Apps.NWD_RADIO)), ui.margins(Ui.weight(1), 10, 0, 0, 0));
        mid.addView(srcRow, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(72)), 0, 12, 0, 0));
        LinearLayout srcRow2 = ui.row();
        srcRow2.addView(ui.button("Bluetooth", false, v -> Apps.launch(host, Apps.NWD_BT_MUSIC)), Ui.weight(1));
        srcRow2.addView(ui.button("Equalizador", false, v -> host.show("eq")), ui.margins(Ui.weight(1), 10, 0, 0, 0));
        mid.addView(srcRow2, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(72)), 0, 10, 0, 0));
        root.addView(mid, ui.margins(Ui.weight(1.15f), 0, 0, 12, 0));

        // coluna 3 — navegação e atalhos
        LinearLayout right = ui.col();
        right.addView(tile(Icon.Kind.NAV, "Navegar", "Maps · Waze · iGO", true, v -> host.show("nav")), ui.margins(Ui.vweight(1.4f), 0, 0, 0, 10));
        LinearLayout g = ui.row();
        g.addView(tile(Icon.Kind.AUTO, "Android Auto", null, false, v -> host.show("auto")), Ui.weight(1));
        g.addView(tile(Icon.Kind.SPLIT, "Dividida", null, false, v -> host.show("split")), ui.margins(Ui.weight(1), 10, 0, 0, 0));
        right.addView(g, ui.margins(Ui.vweight(1), 0, 0, 0, 10));
        LinearLayout g2 = ui.row();
        g2.addView(tile(Icon.Kind.DIAG, "Diagnóstico", null, false, v -> host.show("diag")), Ui.weight(1));
        g2.addView(tile(Icon.Kind.APPS, "Apps", null, false, v -> host.show("apps")), ui.margins(Ui.weight(1), 10, 0, 0, 0));
        right.addView(g2, Ui.vweight(1));
        root.addView(right, Ui.weight(0.9f));
        return root;
    }

    private View tile(Icon.Kind k, String title, String sub, boolean primary, View.OnClickListener l) {
        LinearLayout t = ui.col();
        t.setGravity(Gravity.CENTER);
        t.setBackground(ui.round(primary ? ui.p.accent : ui.p.surface, 14));
        ImageView iv = new ImageView(ui.ctx());
        iv.setImageDrawable(new Icon(k, primary ? ui.p.accentText : ui.p.text));
        t.addView(iv, new LinearLayout.LayoutParams(ui.dp(primary ? 48 : 34), ui.dp(primary ? 48 : 34)));
        TextView tt = ui.text(title, primary ? 22 : 16, primary ? ui.p.accentText : ui.p.text, true);
        tt.setGravity(Gravity.CENTER);
        tt.setPadding(0, ui.dp(8), 0, 0);
        t.addView(tt);
        if (sub != null) {
            TextView st = ui.text(sub, 14, primary ? 0xCCFFFFFF : ui.p.textDim, false);
            st.setGravity(Gravity.CENTER);
            t.addView(st);
        }
        t.setClickable(true);
        t.setOnClickListener(l);
        return t;
    }

    @Override public void onShow() { music.attach(); }
    @Override public void onHide() { music.detach(); }

    @Override
    public void onVehicle(VehicleSnapshot s) {
        speed.setText(Ui.fmt(s.speedKmh, 0));
        range.setText(Ui.fmt(s.rangeKm, 0));
        temp.setText(Ui.fmt(s.coolantTempC, 0));
        fuel.setText(Ui.fmt(s.fuelLevelPct, 0));
        car.setDoors(s.doors);
        String health = DataHealth.describe(s);
        if (!health.isEmpty()) {       // dado ausente/desatualizado tem prioridade sobre alertas: nunca parecer "tudo certo"
            int nl = health.indexOf('\n');
            alert.setText("⚠ " + (nl < 0 ? health : health.substring(0, nl)));
            alert.setTextColor(ui.p.warn);
            return;
        }
        alert.setText(s.alerts.isEmpty() ? "" : "⚠ " + s.alerts.get(0).text);
        alert.setTextColor(!s.alerts.isEmpty() && s.alerts.get(0).level == VehicleSnapshot.Alert.Level.CRITICAL ? ui.p.bad : ui.p.warn);
    }
}
