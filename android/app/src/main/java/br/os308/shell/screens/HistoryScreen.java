package br.os308.shell.screens;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.BoardFeed;
import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.RaiseTrip;
import br.os308.shell.widget.RaiseNote;
import br.os308.shell.vehicle.TripHistory;
import br.os308.shell.vehicle.TripRecorder;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * Histórico de viagens (esquerda: computador de bordo ORIGINAL da caixa Raise, lado a lado e sem misturar com a estimativa;
 * direita: viagens gravadas pelo 308 OS). Combustível/custo são ESTIMATIVAS (vazão de ar + premissas do perfil) e ficam "—"
 * sem cobertura; viagem simulada nunca é gravada. O Raise é EXPERIMENTAL enquanto o perfil não o declarar validado.
 */
public final class HistoryScreen extends Screen {
    private final SimpleDateFormat dayFmt = new SimpleDateFormat("dd/MM HH:mm", Locale.ROOT), hourFmt = new SimpleDateFormat("HH:mm", Locale.ROOT);
    private final Date tmp = new Date();
    private LinearLayout raiseBox, listBox;
    private TextView raiseHead, summary, openTrip, clearBtn;
    private boolean confirmClear;
    private int shownCount = -1;
    private long shownLast = -1;

    public HistoryScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Histórico de viagens"; }

    @Override
    protected View build() {
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);

        LinearLayout left = ui.card();
        left.addView(ui.text("Computador original (Raise)", 20, ui.p.text, true));
        raiseHead = ui.label("");
        raiseHead.setTextSize(12);
        left.addView(raiseHead, ui.margins(ui.matchW(), 0, 2, 0, 6));
        raiseBox = ui.col();
        ScrollView ls = new ScrollView(ui.ctx());
        ls.addView(raiseBox);
        left.addView(ls, Ui.vweight(1));
        root.addView(left, ui.margins(Ui.weight(1f), 0, 0, 12, 0));

        LinearLayout right = ui.card();
        LinearLayout head = ui.row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(ui.text("Viagens gravadas", 20, ui.p.text, true), Ui.weight(1));
        clearBtn = ui.button("Apagar histórico", false, v -> clear());
        clearBtn.setMinHeight(ui.dp(48));   // alvo de toque >= 48 dp
        head.addView(clearBtn, new LinearLayout.LayoutParams(ui.dp(190), ui.dp(48)));
        right.addView(head, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(50)));
        summary = ui.label("");
        summary.setTextSize(13);
        right.addView(summary, ui.margins(ui.matchW(), 0, 2, 0, 0));
        openTrip = ui.text("", 14, ui.p.accent, true);
        right.addView(openTrip, ui.margins(ui.matchW(), 0, 2, 0, 4));
        listBox = ui.col();
        ScrollView rs = new ScrollView(ui.ctx());
        rs.addView(listBox);
        right.addView(rs, Ui.vweight(1));
        TextView foot = ui.label("Combustível, litros e custo são ESTIMATIVAS do 308 OS (vazão de ar e premissas do perfil), "
                + "não leitura do carro; \"—\" = sem dado suficiente. Viagens curtas (< 0,5 km ou < 1 min) e simuladas não são gravadas.");
        foot.setTextSize(11);
        right.addView(foot, ui.margins(ui.matchW(), 4, 0, 0, 0));
        root.addView(right, Ui.weight(1.5f));
        return root;
    }

    @Override public void onShow() { if (listBox != null) { confirmClear = false; shownCount = -1; refresh(); } }

    @Override public void onVehicle(VehicleSnapshot s) { if (listBox != null) refresh(); }

    private void clear() {
        TripHistory h = BoardFeed.get().tripHistory();
        if (h == null || h.size() == 0) return;
        if (!confirmClear) {
            confirmClear = true;
            clearBtn.setText("Confirmar: apagar tudo");
            return;
        }
        h.clear();
        confirmClear = false;
        shownCount = -1;
        refresh();
    }

    private void refresh() {
        refreshRaise();
        TripHistory h = BoardFeed.get().tripHistory();
        TripRecorder rec = BoardFeed.get().model().recorder();
        long now = System.currentTimeMillis();
        openTrip.setText(rec.active() ? "Viagem em andamento: " + BoardModel.formatDec(rec.openKm(), 1) + " km, desde " + hour(rec.startMs())
                + " (entra no histórico ao terminar)" : "");
        clearBtn.setText(confirmClear ? "Confirmar: apagar tudo" : "Apagar histórico");
        if (h == null) {
            summary.setText("Histórico indisponível");
            return;
        }
        List<TripHistory.Entry> list = h.recent();
        long last = list.isEmpty() ? 0 : list.get(0).startMs;
        if (list.size() == shownCount && last == shownLast) return;   // nada mudou: não reconstruir a lista
        shownCount = list.size();
        shownLast = last;
        double km = 0;
        for (TripHistory.Entry e : list) km += e.km;
        summary.setText(list.isEmpty() ? "Nenhuma viagem gravada ainda. A viagem começa acima de " + (int) TripRecorder.START_KMH
                + " km/h e termina após 10 min parado ou com a ignição desligada."
                : list.size() + " viagem(ns) · " + BoardModel.formatDec(km, 1) + " km no total");
        listBox.removeAllViews();
        for (TripHistory.Entry e : list) addRow(e);
    }

    private String hour(long ms) {
        tmp.setTime(ms);
        return hourFmt.format(tmp);
    }

    private void addRow(TripHistory.Entry e) {
        LinearLayout row = ui.col();
        row.setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(6));
        row.setBackground(ui.round(br.os308.shell.core.Palette.withAlpha(ui.p.text, 14), 12));
        tmp.setTime(e.startMs);
        String when = dayFmt.format(tmp) + " → " + hour(e.endMs);
        row.addView(ui.text(when + "  ·  " + BoardModel.formatDec(e.km, 1) + " km  ·  " + mins(e.durationMs()) + "  ·  "
                + BoardModel.formatDec(e.avgSpeedKmh(), 0) + " km/h médios", 16, ui.p.text, true), ui.matchW());
        Double c = e.avgKmPerL(), l = e.liters(), cost = e.cost();
        TextView t2 = ui.label("Consumo est. " + (c == null ? "—" : BoardModel.formatDec(c, 1) + " km/L") + "  ·  "
                + (l == null ? "— L" : BoardModel.formatDec(l, 1) + " L") + "  ·  "
                + (cost == null ? "custo —" : "R$ " + BoardModel.formatDec(cost, 2)) + "  ·  " + TripHistory.srcLabel(e.distSrc));
        t2.setTextSize(13);
        row.addView(t2, ui.matchW());
        listBox.addView(row, ui.margins(ui.matchW(), 0, 0, 0, 6));
    }

    private static String mins(long ms) {
        long m = Math.max(1, Math.round(ms / 60000.0));
        return m >= 60 ? (m / 60) + " h " + (m % 60) + " min" : m + " min";
    }

    private void refreshRaise() {
        RaiseTrip r = BoardFeed.get().model().raise();
        RaiseTrip.Item[] items = {r.inst, r.range, r.aAvg, r.aSpeed, r.aKm, r.bAvg, r.bSpeed, r.bKm};
        raiseHead.setText(r.empty() ? (r.everReceived ? "Os quadros ficaram velhos; nada é exibido como atual." : "Nenhum quadro 0x33–0x35 recebido: ative o registro NWD em Ajustes. Experimental: não confirmado no carro.")
                : (r.validated() || r.anyFd() ? "Computador de bordo ORIGINAL do carro (formato confirmado em campo)." : "EXPERIMENTAL: ainda não confirmado no carro; só exibição, não entra no consumo do Shell.")
                + (r.cfg.unit == RaiseTrip.Unit.UNKNOWN && !r.anyFd() ? " Unidade do consumo: a confirmar com o painel." : ""));
        if (raiseBox.getChildCount() != items.length) {
            raiseBox.removeAllViews();
            for (int i = 0; i < items.length; i++) {
                LinearLayout it = ui.col();
                it.addView(ui.text("", 16, ui.p.text, true));
                TextView lab = ui.label("");
                lab.setTextSize(11);
                it.addView(lab);
                raiseBox.addView(it, ui.margins(ui.matchW(), 0, 0, 0, 6));
            }
        }
        for (int i = 0; i < items.length; i++) {
            RaiseTrip.Item it = items[i];
            LinearLayout box = (LinearLayout) raiseBox.getChildAt(i);
            TextView v = (TextView) box.getChildAt(0), lab = (TextView) box.getChildAt(1);
            String unit = it.unitText();
            boolean old = RaiseNote.isOld(it);   // valor antigo: marcado e apagado, nunca como atual
            v.setText(it.name + ": " + it.display() + (unit.isEmpty() ? "" : " " + unit) + (old ? " (antigo)" : ""));
            v.setTextColor(it.state == BoardModel.State.LIVE ? ui.p.text : ui.p.textDim);
            lab.setText(RaiseNote.itemLabel(it));
            lab.setTextColor(it.simulated || old ? ui.p.warn : ui.p.textDim);
        }
    }
}
