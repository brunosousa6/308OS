package br.os308.shell.screens;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Apps;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.projection.UsbPhone;
import br.os308.shell.projection.UsbPresence;

/** 308 Navigation — atalhos para os apps de navegação instalados; destinos salvos. */
public final class NavScreen extends Screen {
    private TextView autoSub;
    private final UsbPresence.Listener usbListener = m -> updateAuto();

    public NavScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Navegação"; }

    @Override
    protected View build() {
        LinearLayout root = ui.row();
        LinearLayout apps = ui.card();
        apps.addView(ui.title("Navegação"));
        apps.addView(ui.label("Abre o app escolhido. Navegação offline: iGO Primo (mapas locais)."), ui.margins(ui.matchW(), 0, 6, 0, 12));
        String[][] list = {{"Google Maps", Apps.MAPS}, {"Waze", Apps.WAZE}, {"iGO Primo (offline)", Apps.IGO}, {"MiuDrive", Apps.MIUDRIVE}};
        for (String[] a : list) {
            boolean inst = Apps.installed(host, a[1]);
            View b = ui.button(a[0] + (inst ? "" : "  (não instalado)"), inst && a[1].equals(Apps.MAPS), v -> Apps.launch(host, a[1]));
            b.setAlpha(inst ? 1f : 0.5f);
            apps.addView(b, ui.margins(ui.matchW(), 0, 0, 0, 10));
        }
        // Android Auto: abre o Headunit Reloaded em tela cheia (o Shell só abre; não lê o estado do HUR)
        boolean hur = Apps.installed(host, Apps.HUR);
        View auto = ui.button("Android Auto" + (hur ? "" : "  (não instalado)"), false, v -> Apps.launch(host, Apps.HUR));
        auto.setAlpha(hur ? 1f : 0.5f);
        apps.addView(auto, ui.margins(ui.matchW(), 0, 0, 0, 4));
        autoSub = ui.label("");
        apps.addView(autoSub, ui.matchW());
        root.addView(apps, ui.margins(Ui.weight(1), 0, 0, 12, 0));

        LinearLayout dest = ui.card();
        dest.addView(ui.title("Destinos"));
        dest.addView(ui.label("Configure os endereços em Ajustes (com o veículo parado)."), ui.margins(ui.matchW(), 0, 6, 0, 12));
        dest.addView(ui.button("Casa", true, v -> Apps.navigate(host, host.prefs().homeAddress())), ui.margins(ui.matchW(), 0, 0, 0, 10));
        dest.addView(ui.button("Trabalho", false, v -> Apps.navigate(host, host.prefs().workAddress())), ui.margins(ui.matchW(), 0, 0, 0, 10));
        dest.addView(ui.button("Posto de combustível próximo", false, v -> Apps.navigate(host, "posto de combustível")), ui.margins(ui.matchW(), 0, 0, 0, 10));
        dest.addView(ui.button("Mapa offline + Carro", false, v -> host.show("nav")), ui.margins(ui.matchW(), 0, 0, 0, 10));
        dest.addView(ui.button("Mapa + mídia (ilustrativo)", false, v -> host.show("splitmedia")), ui.matchW());
        root.addView(dest, Ui.weight(1));
        return root;
    }

    private void updateAuto() {
        if (autoSub != null) autoSub.setText(UsbPhone.subtitle(Apps.installed(host, Apps.HUR), UsbPresence.get(host).mode()));
    }

    @Override public void onShow() { UsbPresence.get(host).attach(usbListener); }

    @Override public void onHide() { UsbPresence.get(host).detach(usbListener); }
}
