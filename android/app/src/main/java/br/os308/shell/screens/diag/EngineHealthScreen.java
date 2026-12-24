package br.os308.shell.screens.diag;

import android.text.format.DateFormat;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.DrivingFeed;
import br.os308.shell.vehicle.EngineHealth;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.Icon;

/** K05: tendência do motor contra o costume do próprio carro. Somente leitura; não aponta peça. */
public final class EngineHealthScreen extends DiagReadScreen {
    /** Espelha MIN_HISTORY + STREAK de EngineHealth (package-private lá). */
    private static final int MIN_TRIPS = 9;
    private static final int SHOWN = 10;
    private static final Locale PT = new Locale("pt", "BR");

    public EngineHealthScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Saúde do motor"; }

    @Override protected String subtitle() {
        return "A comparação é do carro com ele mesmo; não aponta peça.";
    }

    private TextView state, findingsText;
    private View empty, legend;
    private final View[] tripBox = new View[SHOWN];
    private final Ui.DataRow[] tripRow = new Ui.DataRow[SHOWN];

    @Override protected void buildBody(LinearLayout parent) {
        LinearLayout head = ui.row();
        head.addView(ui.section("Achados"), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        state = ui.pill("", ui.p.textDim);
        head.addView(state, ui.wrap());
        parent.addView(head, ui.matchW());
        findingsText = ui.body("");
        parent.addView(findingsText, ui.margins(ui.matchW(), 0, 8, 0, 0));
        parent.addView(ui.section("Últimas viagens"), ui.margins(ui.matchW(), 0, 16, 0, 4));
        legend = ui.label("Número à direita: correção longa");
        parent.addView(legend, ui.matchW());
        empty = ui.empty(Icon.Kind.ENGINE, "Nenhuma viagem registrada.",
                "Cada viagem com leitura do motor vira uma linha aqui. A comparação começa com " + MIN_TRIPS + " viagens.");
        parent.addView(empty, ui.matchW());
        for (int i = 0; i < SHOWN; i++) {
            LinearLayout box = ui.col();
            box.addView(ui.divider());
            tripRow[i] = ui.dataRow("");
            tripRow[i].note.setVisibility(View.VISIBLE);
            box.addView(tripRow[i].view, ui.matchW());
            tripBox[i] = box;
            parent.addView(box, ui.matchW());
        }
    }

    @Override protected void bind(VehicleSnapshot snapshot) {
        List<EngineHealth.Trip> trips = DrivingFeed.get().healthTrips();
        List<EngineHealth.Finding> findings = DrivingFeed.get().healthFindings();
        StringBuilder found = new StringBuilder();
        for (EngineHealth.Finding f : findings) {
            if (found.length() > 0) found.append('\n');
            found.append(EngineHealth.text(f));
        }
        boolean gathering = trips.size() < MIN_TRIPS;
        if (!gathering && findings.isEmpty()) {
            found.append("Nenhuma mudança apontada. Cada medida só é comparada com viagens suficientes de combustível parecido.");
        }
        Ui.setTextIfChanged(findingsText, found.toString());
        findingsText.setVisibility(found.length() == 0 ? View.GONE : View.VISIBLE);
        Ui.setTextIfChanged(state, gathering ? "juntando dados: " + trips.size() + " viagens"
                : findings.isEmpty() ? "sem achado" : findings.size() == 1 ? "1 achado" : findings.size() + " achados");
        ui.setPill(state, findings.isEmpty() ? ui.p.textDim : ui.p.warn);
        empty.setVisibility(trips.isEmpty() ? View.VISIBLE : View.GONE);
        legend.setVisibility(trips.isEmpty() ? View.GONE : View.VISIBLE);
        // A lista vem da mais antiga para a mais nova.
        for (int i = 0; i < SHOWN; i++) {
            int at = trips.size() - 1 - i;
            tripBox[i].setVisibility(at >= 0 ? View.VISIBLE : View.GONE);
            if (at < 0) continue;
            EngineHealth.Trip t = trips.get(at);
            Ui.setTextIfChanged(tripRow[i].name, DateFormat.format("dd/MM HH:mm", t.endedAtMs)
                    + " · etanol " + (t.ethanolPct < 0 || t.ethanolPct > 100 ? "sem dado" : t.ethanolPct + "%"));
            Ui.setTextIfChanged(tripRow[i].note, "até 75 °C " + duration(t.warmupS)
                    + " · máxima " + number("%.0f °C", t.maxWaterC)
                    + " · oscilação da lenta " + number("%.0f rpm", t.idleJitter));
            Ui.setTextIfChanged(tripRow[i].value, t.longTrim == null ? "—" : number("%+.1f%%", t.longTrim));
        }
    }

    private static String number(String pattern, Double value) {
        return value == null ? "sem dado" : String.format(PT, pattern, value);
    }

    private static String duration(Double seconds) {
        if (seconds == null) return "sem dado";
        long s = Math.round(seconds);
        return String.format(PT, "%d min %02d s", s / 60, s % 60);
    }
}
