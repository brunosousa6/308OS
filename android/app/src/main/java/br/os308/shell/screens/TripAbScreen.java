package br.os308.shell.screens;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.BoardFeed;
import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.RaiseTrip;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.RaiseNote;

/** Leitura independente dos contadores Trip A/B originais; não altera nem reinicia o painel do carro. */
public final class TripAbScreen extends Screen {
    private boolean tripB;
    private TextView[] values = new TextView[3], units = new TextView[3], details = new TextView[3];
    private int shownTab = -1;   // aba cujo destaque já foi aplicado (-1 = nenhuma)
    private TextView title, source, tabA, tabB;

    public TripAbScreen(MainActivity host, Ui ui) { super(host, ui); }

    @Override public String title() { return "Computador original"; }

    private TextView button(String text, View.OnClickListener action) {
        TextView b = ui.button(text, false, action);
        b.setTextSize(18);
        b.setMinHeight(ui.dp(64));
        return b;
    }

    @Override protected View build() {
        shownTab = -1;   // botões novos: o destaque da aba ativa precisa ser reaplicado
        LinearLayout root = ui.col();
        LinearLayout head = ui.row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        title = ui.text("Computador original", 26, ui.p.text, true);
        head.addView(title);
        head.addView(new View(ui.ctx()), Ui.weight(1f));
        tabA = button("Trip A", v -> { tripB = false; refresh(); });
        head.addView(tabA, new LinearLayout.LayoutParams(ui.dp(140), ui.dp(64)));
        tabB = button("Trip B", v -> { tripB = true; refresh(); });
        head.addView(tabB, ui.margins(new LinearLayout.LayoutParams(ui.dp(140), ui.dp(64)), 8, 0, 0, 0));
        root.addView(head, ui.matchW());

        source = ui.label("Origem: computador original do Peugeot · somente leitura");
        source.setTextSize(18);
        root.addView(source, ui.margins(ui.matchW(), 0, 8, 0, 8));

        LinearLayout metrics = ui.row();
        String[] labels = {"Distância", "Consumo médio", "Velocidade média"};
        for (int i = 0; i < labels.length; i++) {
            LinearLayout card = ui.col();
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setBackground(ui.cardBg(ui.p.surface));
            card.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
            TextView label = ui.text(labels[i], 18, ui.p.textDim, true);
            card.addView(label, ui.matchW());
            LinearLayout vr = ui.row();
            vr.setGravity(Gravity.BOTTOM);
            values[i] = ui.text("—", 40, ui.p.text, true);
            vr.addView(values[i]);
            units[i] = ui.label("");
            units[i].setTextSize(20);
            units[i].setPadding(ui.dp(8), 0, 0, ui.dp(6));
            vr.addView(units[i]);
            card.addView(vr, ui.matchW());
            details[i] = ui.text("sem dado", 16, ui.p.textDim, false);   // C10: estado/idade/grau; "Peugeot original (Raise) • restaurado há N min (idade aproximada) • provável" ~4 linhas a 16 sp
            details[i].setMaxLines(4);
            details[i].setEllipsize(android.text.TextUtils.TruncateAt.END);
            card.addView(details[i], ui.matchW());
            metrics.addView(card, ui.margins(Ui.weight(1f), i == 0 ? 0 : 8, 0, i == 2 ? 0 : 8, 0));
        }
        root.addView(metrics, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(170)));   // 170 dp (era 190): rótulo 22 + valor 43 + 4 linhas de 16 sp (~76) + margens = ~165 dp

        TextView note = ui.label("Valores vencidos ou restaurados mostram a idade. Simulado vem sempre identificado.");
        note.setTextSize(14);
        note.setSingleLine(true);
        root.addView(note, ui.margins(ui.matchW(), 8, 0, 0, 0));
        refresh();
        return root;
    }

    @Override public void onShow() { BoardFeed.get().refresh(); refresh(); }
    @Override public void onVehicle(VehicleSnapshot snapshot) { refresh(); }

    private void refresh() {
        if (values[0] == null) return;
        RaiseTrip r = BoardFeed.get().model().raise();
        RaiseTrip.Item[] items = tripB
                ? new RaiseTrip.Item[]{r.bKm, r.bAvg, r.bSpeed}
                : new RaiseTrip.Item[]{r.aKm, r.aAvg, r.aSpeed};
        Ui.setTextIfChanged(title, "Computador original · Trip " + (tripB ? "B" : "A"));
        if (shownTab != (tripB ? 1 : 0)) {   // setPrimary cria Drawables novos: só na troca de aba, não a cada snapshot
            shownTab = tripB ? 1 : 0;
            ui.setPrimary(tabA, !tripB);
            ui.setPrimary(tabB, tripB);
        }
        Ui.setTextIfChanged(source, "Origem: Peugeot original (Raise) · somente leitura"
                + (r.anyFd() || r.validated() ? " · formato confirmado em campo" : " · EXPERIMENTAL"));
        source.setTextColor(r.anyFd() || r.validated() ? ui.p.textDim : ui.p.warn);
        for (int i = 0; i < items.length; i++) {
            RaiseTrip.Item item = items[i];
            boolean old = RaiseNote.isOld(item);
            boolean dual = !tripB && i == 1 && item.fd && item.value != null;
            Ui.setTextIfChanged(values[i], dual ? BoardModel.formatDec(item.value, 2) : item.display());
            String unit = item.unitKnown ? item.unitText() : "";
            if (dual) unit += "\n" + BoardModel.formatDec(item.raw, 1) + " L/100 km";
            units[i].setTextSize(dual ? 16 : 20);
            Ui.setTextIfChanged(units[i], unit);
            values[i].setTextColor(item.state == BoardModel.State.LIVE ? ui.p.text : old || item.simulated ? ui.p.warn : ui.p.textDim);
            Ui.setTextIfChanged(details[i], RaiseNote.itemLabel(item));
            details[i].setTextColor(item.simulated || old || item.experimental ? ui.p.warn : ui.p.textDim);
        }
    }
}
