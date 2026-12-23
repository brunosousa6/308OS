package br.os308.shell.screens.diag;

import android.text.format.DateFormat;

import java.util.List;
import java.util.Locale;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.DrivingFeed;
import br.os308.shell.vehicle.EngineHealth;
import br.os308.shell.vehicle.VehicleSnapshot;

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

    @Override protected String render(VehicleSnapshot snapshot) {
        List<EngineHealth.Trip> trips = DrivingFeed.get().healthTrips();
        StringBuilder body = new StringBuilder("Achados\n");
        List<EngineHealth.Finding> findings = DrivingFeed.get().healthFindings();
        for (EngineHealth.Finding f : findings) body.append(EngineHealth.text(f)).append('\n');
        if (trips.size() < MIN_TRIPS) {
            body.append("juntando dados: ").append(trips.size()).append(" viagens");
        } else if (findings.isEmpty()) {
            body.append("Nenhuma mudança apontada. Cada medida só é comparada com viagens suficientes de combustível parecido.");
        }
        body.append("\n\nÚltimas viagens");
        if (trips.isEmpty()) return body.append("\nNenhuma viagem registrada.").toString();
        // A lista vem da mais antiga para a mais nova.
        for (int i = trips.size() - 1; i >= Math.max(0, trips.size() - SHOWN); i--) {
            EngineHealth.Trip t = trips.get(i);
            body.append("\n\n").append(DateFormat.format("dd/MM HH:mm", t.endedAtMs))
                    .append(" · etanol ").append(t.ethanolPct < 0 || t.ethanolPct > 100 ? "sem dado" : t.ethanolPct + "%")
                    .append(" · correção longa ").append(number("%+.1f%%", t.longTrim))
                    .append("\naté 75 °C ").append(duration(t.warmupS))
                    .append(" · máxima ").append(number("%.0f °C", t.maxWaterC))
                    .append(" · oscilação da lenta ").append(number("%.0f rpm", t.idleJitter));
        }
        return body.toString();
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
