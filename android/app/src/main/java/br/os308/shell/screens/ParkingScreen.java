package br.os308.shell.screens;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleBodyState;
import br.os308.shell.vehicle.VehicleBodyState.Level;
import br.os308.shell.vehicle.VehicleBodyState.Sector;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.VehicleGeometry;
import br.os308.shell.widget.VehicleInteractiveView;

/**
 * Estacionamento: subfluxo do Carro (não é aba). Reutiliza o carro vetorial com camada de sensores. Mostra NÍVEIS por
 * setor (não metros: não há fonte validada de distância). Setor sem dado é "desconhecido" e NUNCA "livre".
 */
public final class ParkingScreen extends Screen {
    private VehicleInteractiveView car;
    private TextView front, rear, note, source, sim;

    public ParkingScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Estacionamento"; }

    @Override
    protected View build() {
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);
        LinearLayout left = ui.card();
        car = new VehicleInteractiveView(ui.ctx(), ui.p);
        car.setLayers(VehicleGeometry.LAYER_SHADOW | VehicleGeometry.LAYER_SENSORS);
        left.addView(car, Ui.vweight(1));
        root.addView(left, ui.margins(Ui.weight(0.9f), 0, 0, 12, 0));

        LinearLayout info = ui.card();
        LinearLayout head = ui.row();
        head.addView(ui.title("Sensores de estacionamento"), Ui.weight(1));
        sim = ui.chip(ui.theme.text("sim_label").toUpperCase(java.util.Locale.getDefault()), 0xFFFFFFFF, 0xFF8E2DA8);
        head.addView(sim);
        info.addView(head, ui.matchW());
        info.addView(ui.label("Frente (esquerda → direita)"), ui.margins(ui.matchW(), 0, 12, 0, 0));
        front = ui.text("", 19, ui.p.text, true);
        info.addView(front, ui.margins(ui.matchW(), 0, 2, 0, 0));
        info.addView(ui.label("Traseira (esquerda → direita)"), ui.margins(ui.matchW(), 0, 12, 0, 0));
        rear = ui.text("", 19, ui.p.text, true);
        info.addView(rear, ui.margins(ui.matchW(), 0, 2, 0, 0));
        note = ui.text("", 16, ui.p.warn, true);
        info.addView(note, ui.margins(ui.matchW(), 0, 14, 0, 0));
        info.addView(ui.label("Anéis acesos = nível de proximidade (longe, médio, perto, crítico). Tracejado = desconhecido: "
                + "sem dado NÃO significa livre. Não são metros: não há fonte validada de distância."), ui.margins(ui.matchW(), 0, 14, 0, 0));
        source = ui.label("");
        info.addView(source, ui.margins(ui.matchW(), 0, 8, 0, 0));
        View fill = new View(ui.ctx());
        info.addView(fill, Ui.vweight(1));
        info.addView(ui.button("Voltar ao Carro", false, v -> host.show("trip")), ui.matchW());
        root.addView(info, Ui.weight(1));
        return root;
    }

    private static String name(Level l) {
        switch (l) {
            case NONE: return "sem obstáculo";
            case FAR: return "longe";
            case MID: return "médio";
            case NEAR: return "perto";
            case CRITICAL: return "crítico";
            default: return "desconhecido";
        }
    }

    private static String line(VehicleBodyState b, int from) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            if (i > 0) sb.append("  ·  ");
            sb.append(name(b.sensor(Sector.values()[from + i])));
        }
        return sb.toString();
    }

    @Override
    public void onShow() {
        VehicleSnapshot s = VehicleApi.get().last();
        if (s != null) onVehicle(s);
    }

    @Override
    public void onVehicle(VehicleSnapshot s) {
        VehicleSnapshot bs = VehicleApi.get().bodyOr(s);   // sensores vêm do CAN mesmo com o OBD-II ativo
        VehicleBodyState b = VehicleBodyState.fromSnapshot(bs);
        car.setBodyState(b);
        front.setText(line(b, 0));
        rear.setText(line(b, 4));
        boolean any = b.anySensorKnown();
        boolean allKnown = true;
        for (Sector sec : Sector.values()) if (b.sensor(sec) == Level.UNKNOWN) allKnown = false;
        note.setText(!any ? "Sem dados dos sensores nesta fonte: não é possível afirmar que está livre."
                : allKnown ? "" : "Alguns setores sem dado: desconhecido não significa livre.");
        note.setVisibility(note.length() == 0 ? View.GONE : View.VISIBLE);
        sim.setVisibility(bs.simulated ? View.VISIBLE : View.GONE);
        String src = bs.source == null || bs.source.isEmpty() ? VehicleApi.get().active().description()
                : bs.source.startsWith("nwd_can") ? VehicleApi.get().nwdCan().description() : VehicleApi.get().active().description();
        source.setText("Fonte: " + src + (bs.simulated ? "  ·  DADOS SIMULADOS" : ""));
    }
}
