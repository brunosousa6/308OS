package br.os308.shell.screens;

import android.os.SystemClock;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.ScrollHint;

/**
 * "Calibração" (C06): o painel de calibração do consumo (referência OEM Trip A) como tela própria do grupo
 * Carro &gt; Mais. C07: painel vivo — atualiza a cada 2 s, só com a tela visível.
 */
public final class CalibrationScreen extends Screen {
    private CalibrationPanel panel;
    private long lastRefreshMs = Long.MIN_VALUE / 2;

    public CalibrationScreen(MainActivity host, Ui ui) { super(host, ui); }

    @Override public String title() { return "Calibração"; }

    @Override
    protected View build() {
        LinearLayout body = ui.card();
        panel = new CalibrationPanel(host, ui);
        body.addView(panel.build());
        ScrollView scroll = new ScrollView(ui.ctx());
        scroll.setFillViewport(true);
        scroll.addView(body);
        return ScrollHint.wrap(ui, scroll);
    }

    @Override public void onShow() {
        lastRefreshMs = Long.MIN_VALUE / 2;   // atualiza imediatamente ao (re)abrir a tela
        if (panel != null) panel.refresh();
    }

    /** Atualiza a cada 2 s, só com a tela visível (onVehicle do Screen chega ~1 Hz apenas enquanto visível). */
    @Override public void onVehicle(VehicleSnapshot s) {
        long now = SystemClock.elapsedRealtime();
        if (now - lastRefreshMs < CalibrationPanel.REFRESH_MS) return;
        lastRefreshMs = now;
        panel.refresh();
    }
}
