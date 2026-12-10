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
    private TextView rom, obd, nwd, can;
    private String canText;
    private long canAtMs;

    public RomScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "ROM e serviços"; }

    private TextView section(LinearLayout to, String name) {
        TextView t = ui.title(name);
        t.setTextSize(20);
        to.addView(t);
        TextView body = ui.label("");
        body.setTextSize(16);
        to.addView(body, ui.margins(ui.matchW(), 0, 6, 0, 16));
        return body;
    }

    private View column(LinearLayout content) {
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(content);
        return sv;
    }

    @Override
    protected View build() {
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);
        LinearLayout left = ui.card();
        obd = section(left, "OBD-II por camadas");
        root.addView(column(left), ui.margins(Ui.weight(1), 0, 0, 12, 0));
        LinearLayout right = ui.card();
        nwd = section(right, "Estado informado pela NWD");
        can = section(right, "Perfil CAN do Info Car (somente leitura)");
        rom = section(right, "Imagem e recursos");
        root.addView(column(right), Ui.weight(1));
        refresh();
        return root;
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
        if (rom == null) return;
        RomInfo info = RomInfo.get(host);
        RomFeatures f = info.features;
        set(rom, info.text());
        set(obd, f.enabled(RomFeatures.Feature.OBD_PIPELINE)
                ? SystemObserver.get().pipeline().text(MonoClock.SYSTEM.nowMs()) : "Desligado pelas flags da ROM.");
        set(nwd, f.enabled(RomFeatures.Feature.NWD_STATE) ? NwdSystemState.text(this::setting) : "Desligado pelas flags da ROM.");
        set(can, f.enabled(RomFeatures.Feature.NWD_STATE) ? canProfileText() : "Desligado pelas flags da ROM.");
    }

    /** Perfil CAN (Settings.System; sem arquivo, sem E/S na thread de UI), relido a cada 10 s no máximo. */
    private String canProfileText() {
        long now = MonoClock.SYSTEM.nowMs();
        if (canText == null || now - canAtMs > 10_000 || now < canAtMs) {
            canText = CanProfile.read(new CanProfile.AndroidSource(host.getContentResolver(), Emulator.is()), false).text();
            canAtMs = now;
        }
        return canText;
    }

    /** Só repinta quando muda: o texto é longo e o passo é de 1 s. */
    private static void set(TextView t, String s) {
        if (!s.contentEquals(t.getText())) t.setText(s);
    }
}
