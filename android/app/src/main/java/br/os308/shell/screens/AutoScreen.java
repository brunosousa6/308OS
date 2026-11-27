package br.os308.shell.screens;

import android.view.View;
import android.widget.LinearLayout;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Apps;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;

/** 308 Connect — Android Auto via Headunit Reloaded (receptor instalado na central). */
public final class AutoScreen extends Screen {
    public AutoScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Android Auto"; }

    @Override
    protected View build() {
        LinearLayout root = ui.row();
        LinearLayout main = ui.card();
        main.addView(ui.title("Android Auto"));
        boolean hur = Apps.installed(host, Apps.HUR);
        main.addView(ui.body(hur ? "Receptor: Headunit Reloaded instalado." : "Headunit Reloaded não encontrado nesta central."),
                ui.margins(ui.matchW(), 0, 10, 0, 16));
        View b = ui.button("Iniciar Android Auto", true, v -> Apps.launch(host, Apps.HUR));
        b.setEnabled(hur);
        b.setAlpha(hur ? 1 : 0.5f);
        main.addView(b, ui.matchW());
        main.addView(ui.label("Com fio (USB): caminho recomendado — mais estável no Allwinner T3."), ui.margins(ui.matchW(), 0, 16, 0, 0));
        main.addView(ui.label("Sem fio: limitado — Wi-Fi XR829 provavelmente só 2,4 GHz (hipótese a confirmar)."), ui.margins(ui.matchW(), 0, 6, 0, 0));
        root.addView(main, ui.margins(Ui.weight(1.3f), 0, 0, 12, 0));

        LinearLayout tips = ui.card();
        tips.addView(ui.title("Conexão"));
        tips.addView(ui.button("Bluetooth (telefone NWD)", false, v -> Apps.launch(host, Apps.NWD_PHONE)), ui.margins(ui.matchW(), 0, 10, 0, 0));
        tips.addView(ui.button("Ajustes de Wi-Fi", false, v -> Apps.start(host, new android.content.Intent(android.provider.Settings.ACTION_WIFI_SETTINGS))), ui.margins(ui.matchW(), 0, 10, 0, 0));
        tips.addView(ui.button("Ajustes de Bluetooth", false, v -> Apps.start(host, new android.content.Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS))), ui.margins(ui.matchW(), 0, 10, 0, 0));
        root.addView(tips, Ui.weight(1));
        return root;
    }
}
