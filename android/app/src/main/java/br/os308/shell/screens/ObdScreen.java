package br.os308.shell.screens;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.DtcHistory;
import br.os308.shell.vehicle.EngineInfo;
import br.os308.shell.vehicle.ExtendedDiag;
import br.os308.shell.vehicle.ObdMetrics;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleProfile;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * Computador de bordo — "Motor (OBD-II)": todos os sinais do adaptador ELM327 (somente leitura, ADR-004) em 18
 * cartões, luz de injeção e códigos de falha (modo 03). Sem leitura = "—". Apagar códigos NÃO é feito pelo 308 OS.
 * Views criadas uma vez; a 1 Hz só trocam textos/cores.
 */
public final class ObdScreen extends Screen {
    private static final int COLS = 6;
    private final TextView[] values = new TextView[18], units = new TextView[18], labels = new TextView[18], status = new TextView[18];
    private TextView mil, codes, source, ext;

    public ObdScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Motor (OBD-II)"; }

    @Override
    protected View build() {
        LinearLayout root = ui.col();
        LinearLayout head = ui.row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(ui.text("Motor (OBD-II)", 24, ui.p.text, true));
        mil = ui.text("", 15, ui.p.textDim, true);
        mil.setPadding(ui.dp(16), 0, 0, 0);
        head.addView(mil, Ui.weight(1));
        source = ui.label("");
        source.setTextSize(12);
        source.setGravity(Gravity.END);
        head.addView(source, Ui.weight(1));
        root.addView(head, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(36)));

        List<ObdMetrics.Row> empty = ObdMetrics.rows(new VehicleSnapshot());
        for (int row = 0; row < 3; row++) {
            LinearLayout line = ui.row();
            line.setGravity(Gravity.NO_GRAVITY);
            for (int col = 0; col < COLS; col++) {
                int i = row * COLS + col;
                LinearLayout card = ui.card();
                card.setPadding(ui.dp(12), ui.dp(6), ui.dp(10), ui.dp(6));
                card.setGravity(Gravity.CENTER_VERTICAL);
                labels[i] = ui.label(empty.get(i).label);
                labels[i].setTextSize(12);
                labels[i].setSingleLine(true);
                card.addView(labels[i], ui.matchW());
                LinearLayout vr = ui.row();
                vr.setGravity(Gravity.BOTTOM);
                values[i] = ui.text("—", 30, ui.p.text, true);
                values[i].setSingleLine(true);
                vr.addView(values[i]);
                units[i] = ui.label(empty.get(i).unit);
                units[i].setTextSize(13);
                units[i].setPadding(ui.dp(4), 0, 0, ui.dp(4));
                vr.addView(units[i]);
                card.addView(vr, ui.matchW());
                status[i] = ui.label("");   // origem e estado (EngineInfo): ao vivo / vencido há N / sem leitura / não suportado
                status[i].setTextSize(10);
                status[i].setSingleLine(true);
                status[i].setEllipsize(android.text.TextUtils.TruncateAt.END);
                card.addView(status[i], ui.matchW());
                line.addView(card, ui.margins(Ui.weight(1), col == 0 ? 0 : 3, 0, col == COLS - 1 ? 0 : 3, 0));
            }
            root.addView(line, ui.margins(Ui.vweight(1), 0, row == 0 ? 4 : 6, 0, 0));
        }

        LinearLayout foot = ui.card();
        foot.setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8));
        codes = ui.text("Códigos de falha: sem leitura", 15, ui.p.text, true);
        foot.addView(codes, ui.matchW());
        ext = ui.label("");   // diagnóstico ampliado + histórico de DTC: só aparece com a chave ligada (Ajustes)
        ext.setTextSize(11);
        ext.setMaxLines(9);
        ext.setVisibility(View.GONE);
        foot.addView(ext, ui.matchW());
        TextView note = ui.label("Somente leitura pelo adaptador ELM327. Leitura ao vivo de rotação/velocidade/carga a cada ciclo; "
                + "os demais em rodízio. Apagar códigos não é feito pelo 308 OS.");
        note.setTextSize(11);
        foot.addView(note, ui.matchW());
        root.addView(foot, ui.margins(ui.matchW(), 0, 8, 0, 0));
        return root;
    }

    /** Diagnóstico ampliado (experimental): resumo do último ciclo + últimos DTC do histórico persistido. Oculto com a chave desligada. */
    private long extAtMs = Long.MIN_VALUE / 2;
    private String extRaw = null, extSummary = null, extHistText = "";

    private void showExtended() {
        if (!ExtendedDiag.enabled(host.prefs())) { ext.setVisibility(View.GONE); extSummary = null; return; }
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - extAtMs < 1000 && ext.getVisibility() == View.VISIBLE) return;   // no máx. 1x/s (nada de String por snapshot)
        extAtMs = now;
        String raw = host.prefs().getString(DtcHistory.KEY, "");
        if (!raw.equals(extRaw)) {           // histórico só é relido/parseado quando o texto persistido muda
            extRaw = raw;
            List<DtcHistory.Entry> h = DtcHistory.load(host.prefs());
            StringBuilder hb = new StringBuilder("\nHistórico de DTC: ").append(h.isEmpty() ? "vazio" : h.size() + " registro(s)");
            for (int i = 0; i < h.size() && i < 2; i++) hb.append("\n  ").append(DtcHistory.describe(h.get(i)));
            extHistText = hb.toString();
            extSummary = null;
        }
        String sum = ExtendedDiag.latestSummary();
        if (!sum.equals(extSummary)) {
            extSummary = sum;
            ext.setText((sum.isEmpty() ? "Diagnóstico ampliado (experimental): aguardando leitura do adaptador" : sum) + extHistText);
        }
        ext.setVisibility(View.VISIBLE);
    }

    @Override public void onShow() { onVehicle(VehicleApi.get().last()); }

    /** Lê o OBD (fonte ativa ou em paralelo), não o snapshot da fonte ativa. */
    private static VehicleSnapshot obdOr(VehicleSnapshot s) { VehicleSnapshot o = VehicleApi.get().lastObd(); return o != null ? o : s; }

    @Override
    public void onVehicle(VehicleSnapshot s) {
        if (values[0] == null) return;
        VehicleSnapshot active = s;
        VehicleSnapshot obd = VehicleApi.get().lastObd();
        s = obdOr(s);
        if (s == null) s = new VehicleSnapshot();
        List<VehicleSnapshot> srcs = new ArrayList<>();   // OBD-II primeiro, depois a fonte ativa (CAN)
        if (obd != null) srcs.add(obd);
        if (active != null && active != obd) srcs.add(active);
        List<EngineInfo.Row> rows = EngineInfo.rows(srcs, System.currentTimeMillis(), VehicleProfile.get());
        for (int i = 0; i < values.length && i < rows.size(); i++) {
            EngineInfo.Row r = rows.get(i);
            values[i].setText(r.value);
            values[i].setTextColor(r.tone == ObdMetrics.Tone.WARN ? ui.p.warn : r.tone == ObdMetrics.Tone.NONE ? ui.p.textDim : ui.p.text);
            status[i].setText(r.status);
            status[i].setTextColor(r.state == EngineInfo.State.LIVE ? ui.p.textDim : ui.p.warn);
        }
        mil.setText(ObdMetrics.milText(s));
        mil.setTextColor(Boolean.TRUE.equals(s.milOn) ? ui.p.warn : ui.p.textDim);
        codes.setText(s.dtcCodes == null ? "Códigos de falha: sem leitura"
                : s.dtcCodes.isEmpty() ? "Códigos de falha: nenhum" : "Códigos de falha: " + android.text.TextUtils.join("  ·  ", s.dtcCodes));
        codes.setTextColor(s.dtcCodes != null && !s.dtcCodes.isEmpty() ? ui.p.warn : ui.p.text);
        source.setText((s.simulated ? "SIMULADO · " : "") + "fonte: " + VehicleApi.get().active().description());
        showExtended();
    }
}
