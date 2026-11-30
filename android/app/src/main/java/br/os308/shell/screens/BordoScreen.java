package br.os308.shell.screens;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.BoardFeed;
import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.MetricCard;

/**
 * Computador de bordo (PDF pág. 4): cartões 2x4 com a ORIGEM de cada leitura embaixo. Seleção por métrica (CAN primeiro,
 * OBD-II onde a caixa não entrega, Estimado só com base validada, senão "—") feita por {@link BoardModel}; esta tela só
 * apresenta. Consumo sempre em km/L. Fonte simulada aparece rotulada SIMULADO em cada cartão e no selo do topo.
 * Os valores brutos da NWD (sem unidade) continuam na tela "Dados brutos (CAN)".
 */
public final class BordoScreen extends Screen {
    private final MetricCard[] cards = new MetricCard[BoardModel.Metric.values().length];
    private TextView source, simChip;

    public BordoScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Computador de bordo"; }

    @Override
    protected View build() {
        LinearLayout root = ui.col();
        LinearLayout head = ui.row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(ui.text("Computador de bordo", 30, ui.p.text, true));
        simChip = ui.chip(ui.theme.text("sim_label").toUpperCase(Locale.getDefault()), 0xFFFFFFFF, 0xFF8E2DA8);
        simChip.setVisibility(View.GONE);
        head.addView(simChip, ui.margins(ui.wrap(), 12, 0, 0, 0));
        source = ui.label("");
        source.setTextSize(13);
        source.setGravity(Gravity.END);
        head.addView(source, ui.margins(Ui.weight(1), 12, 0, 0, 0));
        root.addView(head, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(44)));

        BoardModel.Metric[] ms = BoardModel.Metric.values();
        for (int row = 0; row < 2; row++) {
            LinearLayout line = ui.row();
            line.setGravity(Gravity.NO_GRAVITY);
            for (int col = 0; col < 4; col++) {
                BoardModel.Metric m = ms[row * 4 + col];
                cards[m.ordinal()] = new MetricCard(ui, m.label, false);
                line.addView(cards[m.ordinal()].view, ui.margins(Ui.weight(1), col == 0 ? 0 : 5, 0, col == 3 ? 0 : 5, 0));
            }
            root.addView(line, ui.margins(Ui.vweight(1), 0, row == 0 ? 8 : 10, 0, 0));
        }

        LinearLayout foot = ui.row();
        TextView note = ui.label("Origem por leitura: CAN primeiro; OBD-II onde a caixa não entrega (rotação e temperatura do motor); "
                + "Estimado só com base validada; \"—\" = sem leitura válida. Valores brutos da NWD (sem unidade) não viram km/L. "
                + "A viagem local só acumula com o Shell aberto.");
        note.setTextSize(11);
        foot.addView(note, Ui.weight(1));
        TextView raw = ui.button("Dados brutos (CAN)", false, v -> host.show("bordoraw"));
        raw.setMinHeight(ui.dp(44));
        raw.setTextSize(15);
        foot.addView(raw, ui.margins(new LinearLayout.LayoutParams(ui.dp(190), ui.dp(44)), 12, 0, 0, 0));
        TextView reset = ui.button("Zerar viagem local", false, v -> {
            BoardFeed.get().model().resetLocalTrip();
            refresh();
        });
        reset.setMinHeight(ui.dp(44));
        reset.setTextSize(15);
        foot.addView(reset, ui.margins(new LinearLayout.LayoutParams(ui.dp(190), ui.dp(44)), 8, 0, 0, 0));
        root.addView(foot, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(48)), 0, 8, 0, 0));
        return root;
    }

    @Override public void onShow() {
        BoardFeed.get().refresh();
        refresh();
    }

    @Override public void onVehicle(VehicleSnapshot s) { refresh(); }

    private void refresh() {
        if (source == null) return;
        BoardModel model = BoardFeed.get().model();
        boolean sim = false;
        for (BoardModel.Metric m : BoardModel.Metric.values()) {
            BoardModel.Reading r = model.reading(m);
            cards[m.ordinal()].bind(r);
            if (r.isSimulated()) sim = true;
        }
        VehicleApi api = VehicleApi.get();
        simChip.setVisibility(sim || api.active().isSimulated() ? View.VISIBLE : View.GONE);
        source.setText("Fonte ativa: " + api.active().description());
    }
}
