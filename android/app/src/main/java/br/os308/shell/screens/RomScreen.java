package br.os308.shell.screens;

import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Emulator;
import br.os308.shell.core.RomFeatures;
import br.os308.shell.core.RomInfo;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.CanProfile;
import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.vehicle.NwdSystemState;
import br.os308.shell.vehicle.SystemObserver;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * ROM e serviços: qual imagem está rodando, quais recursos ela liga, onde o OBD parou e o que a NWD informa.
 * Tela só de leitura: nenhum botão envia comando, grava configuração ou abre canal.
 */
public final class RomScreen extends Screen {
    private TextView rom, obd, nwd, can;   // técnico: só existe depois de abrir "Detalhes técnicos"
    private Ui.DataRow sumObd, sumNwd, sumCan, sumRom;
    private TextView simBadge;
    private String canText, canSummary;
    private long canAtMs;

    public RomScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "ROM e serviços"; }

    private TextView section(LinearLayout to, String name) {
        to.addView(ui.section(name), ui.margins(ui.matchW(), 0, 8, 0, 0));
        TextView body = ui.label("");
        body.setTextSize(16);
        to.addView(body, ui.margins(ui.matchW(), 0, 6, 0, 8));
        return body;
    }

    private Ui.DataRow summary(LinearLayout to, String name) {
        Ui.DataRow d = ui.dataRow(name);
        d.note.setVisibility(View.VISIBLE);
        to.addView(d.view, ui.matchW());
        return d;
    }

    private View technical() {
        LinearLayout box = ui.col();
        obd = section(box, "OBD-II por camadas");
        nwd = section(box, "Estado informado pela NWD");
        can = section(box, "Perfil CAN do Info Car (somente leitura)");
        rom = section(box, "Imagem e recursos");
        refresh();
        return box;
    }

    @Override
    protected View build() {
        LinearLayout card = ui.card();
        LinearLayout p = ui.col();
        LinearLayout head = ui.row();
        head.addView(ui.section("Resumo (só leitura)"), Ui.weight(1f));
        simBadge = ui.simPill();
        simBadge.setVisibility(View.GONE);
        head.addView(simBadge);
        p.addView(head, ui.matchW());
        LinearLayout cols = ui.row();
        cols.setGravity(Gravity.NO_GRAVITY);
        cols.setBaselineAligned(false);
        LinearLayout left = ui.col(), right = ui.col();
        sumObd = summary(left, "Carro responde ao OBD-II");
        sumNwd = summary(left, "Fonte de áudio (NWD)");
        sumCan = summary(right, "Perfil CAN do Info Car");
        sumRom = summary(right, "Recursos da ROM");
        cols.addView(left, ui.margins(Ui.weight(1), 0, 0, 12, 0));
        cols.addView(right, ui.margins(Ui.weight(1), 12, 0, 0, 0));
        p.addView(cols, ui.matchW());
        p.addView(ui.divider(), ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(1)), 0, 8, 0, 0));
        p.addView(ui.details("Detalhes técnicos", this::technical), ui.matchW());
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(p);
        card.addView(sv, Ui.vweight(1));
        refresh();
        return card;
    }

    @Override public void onShow() { refresh(); }

    @Override public void onVehicle(VehicleSnapshot s) { refresh(); }

    private String setting(String key) {
        try {
            return Settings.System.getString(host.getContentResolver(), key);
        } catch (RuntimeException e) {   // provider indisponível: "sem dado"
            return null;
        }
    }

    private void refresh() {
        if (sumObd == null) return;
        RomInfo info = RomInfo.get(host);
        RomFeatures f = info.features;
        String off = "Desligado pelas flags da ROM.";
        boolean obdOn = f.enabled(RomFeatures.Feature.OBD_PIPELINE), nwdOn = f.enabled(RomFeatures.Feature.NWD_STATE);
        String obdText = obdOn ? SystemObserver.get().pipeline().text(MonoClock.SYSTEM.nowMs()) : off;
        String nwdText = nwdOn ? NwdSystemState.text(this::setting) : off;
        String canFull = nwdOn ? canProfileText() : off;

        // resumo: só repete linhas do texto técnico; sem a linha, fica o traço
        Ui.setTextIfChanged(sumObd.value, obdOn ? line(obdText, "Carro responde: ", "—") : "desligado");
        Ui.setTextIfChanged(sumObd.note, obdOn ? obdText.startsWith("Sem amostra") ? obdText : line(obdText, "Motivo: ", "") : off);
        Ui.setTextIfChanged(sumNwd.value, nwdOn ? line(nwdText, "Fonte: ", "—") : "desligado");
        Ui.setTextIfChanged(sumNwd.note, nwdOn ? "Energia (MCU): " + line(nwdText, "Energia (MCU): ", "—") : off);
        Ui.setTextIfChanged(sumCan.value, nwdOn ? stateText(line(canFull, "Estado: ", "—").split(" ")[0]) : "desligado");
        Ui.setTextIfChanged(sumCan.note, nwdOn ? canSummary : off);
        String mismatch = f.mismatch(info.propRom);
        Ui.setTextIfChanged(sumRom.value, mismatch != null ? "DIVERGÊNCIA" : "—");
        Ui.setTextIfChanged(sumRom.note, mismatch != null ? mismatch : "ROM 308 OS: "
                + (info.propRom == null || info.propRom.isEmpty() ? "não declarada" : info.propRom));
        sumRom.value.setVisibility(mismatch != null ? View.VISIBLE : View.GONE);
        sumRom.value.setTextColor(ui.p.warn);
        simBadge.setVisibility(obdText.startsWith("SIMULADO") || canFull.startsWith("SIMULADO") ? View.VISIBLE : View.GONE);

        if (rom == null) return;
        set(rom, info.text());
        set(obd, obdText);
        set(nwd, nwdText);
        set(can, canFull);
    }

    /** Nome do estado do perfil CAN em português; o nome cru fica nos detalhes técnicos. */
    private static String stateText(String state) {
        for (CanProfile.State s : CanProfile.State.values()) {
            if (!s.name().equals(state)) continue;
            switch (s) {
                case LIDO: return "lido";
                case NAO_SUPORTADO: return "não suportado";
                default: return state.toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
            }
        }
        return "—";
    }

    private static String line(String text, String prefix, String missing) {
        for (String l : text.split("\n")) if (l.startsWith(prefix)) return l.substring(prefix.length());
        return missing;
    }

    /** Perfil CAN (Settings.System; sem arquivo, sem E/S na thread de UI), relido a cada 10 s no máximo. */
    private String canProfileText() {
        long now = MonoClock.SYSTEM.nowMs();
        if (canText == null || now - canAtMs > 10_000 || now < canAtMs) {
            CanProfile profile = CanProfile.read(new CanProfile.AndroidSource(host.getContentResolver(), Emulator.is()), false);
            canText = profile.text();
            canSummary = profile.summary();
            canAtMs = now;
        }
        return canText;
    }

    /** Só repinta quando muda: o texto é longo e o passo é de 1 s. */
    private static void set(TextView t, String s) {
        if (!s.contentEquals(t.getText())) t.setText(s);
    }
}
