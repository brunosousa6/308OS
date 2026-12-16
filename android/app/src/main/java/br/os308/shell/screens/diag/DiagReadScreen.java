package br.os308.shell.screens.diag;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.ScrollHint;

/** Base das telas de diagnóstico T09: somente leitura, texto rolável, atualiza em onShow e a ~1 Hz em onVehicle. */
abstract class DiagReadScreen extends Screen {
    private TextView body;
    protected LinearLayout card;
    private VehicleSnapshot last;

    DiagReadScreen(MainActivity h, Ui ui) { super(h, ui); }

    /** Texto do corpo (linhas separadas por \n). Sem E/S pesada: roda na thread principal. */
    protected abstract String render(VehicleSnapshot s);

    /** Gancho para botões extras acima do corpo. */
    protected void addActions(LinearLayout parent) { }

    protected abstract String subtitle();

    @Override
    protected View build() {
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);
        card = ui.card();
        card.addView(ui.chip("SOMENTE LEITURA · diagnóstico", ui.p.bg, ui.p.warn), ui.margins(ui.matchW(), 0, 0, 0, 10));
        TextView sub = ui.label(subtitle());
        sub.setTextSize(15);
        card.addView(sub, ui.margins(ui.matchW(), 0, 0, 0, 10));
        addActions(card);
        body = ui.body("");
        body.setTextSize(16);
        card.addView(body, ui.margins(ui.matchW(), 0, 6, 0, 0));
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(card);
        root.addView(ScrollHint.wrap(ui, sv), Ui.weight(1));
        refresh();
        return root;
    }

    protected final void refresh() {
        if (body != null) Ui.setTextIfChanged(body, render(last));
    }

    @Override public void onShow() { refresh(); }

    @Override public void onVehicle(VehicleSnapshot s) {
        last = s;
        refresh();
    }
}
