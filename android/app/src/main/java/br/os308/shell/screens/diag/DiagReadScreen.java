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

/** Base das telas de diagnóstico T09: somente leitura, conteúdo rolável, atualiza em onShow e a ~1 Hz em onVehicle. */
abstract class DiagReadScreen extends Screen {
    private TextView body;
    private boolean built;
    protected LinearLayout card;
    private VehicleSnapshot last;

    DiagReadScreen(MainActivity h, Ui ui) { super(h, ui); }

    /** Texto do corpo (linhas separadas por \n) das telas só de texto. Sem E/S pesada: roda na thread principal. */
    protected String render(VehicleSnapshot s) { return ""; }

    /** Cria o conteúdo uma vez. O padrão é um texto corrido alimentado por {@link #render}. */
    protected void buildBody(LinearLayout parent) {
        body = ui.body("");
        body.setTextSize(16);
        parent.addView(body, ui.margins(ui.matchW(), 0, 6, 0, 0));
    }

    /** Só troca texto/cor do que foi criado em {@link #buildBody}. {@code s} é nulo antes do primeiro dado. */
    protected void bind(VehicleSnapshot s) {
        if (body != null) Ui.setTextIfChanged(body, render(s));
    }

    /** Gancho para botões extras acima do corpo. */
    protected void addActions(LinearLayout parent) { }

    protected abstract String subtitle();

    @Override
    protected View build() {
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);
        card = ui.card();
        LinearLayout head = ui.row();
        head.addView(ui.pill("SOMENTE LEITURA · diagnóstico", ui.p.textDim), ui.wrap());
        TextView sub = ui.label(subtitle());
        sub.setTextSize(15);
        head.addView(sub, ui.margins(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1), 12, 0, 0, 0));
        card.addView(head, ui.margins(ui.matchW(), 0, 0, 0, 10));
        addActions(card);
        buildBody(card);
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(card);
        root.addView(ScrollHint.wrap(ui, sv), Ui.weight(1));
        built = true;
        refresh();
        return root;
    }

    protected final void refresh() {
        if (built) bind(last);
    }

    @Override public void onShow() { refresh(); }

    @Override public void onVehicle(VehicleSnapshot s) {
        last = s;
        refresh();
    }
}
