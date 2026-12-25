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
    private TextView autoBtn;
    private boolean autoLive;
    private final UsbPresence.Listener usbListener = m -> updateAuto();

    public NavScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Navegação"; }

    @Override
    protected View build() {
        LinearLayout root = ui.row();
        LinearLayout apps = ui.card();
        apps.addView(ui.title("Navegação"));
        apps.addView(ui.label("Escolha o app de mapas."), ui.margins(ui.matchW(), 0, 6, 0, 12));
        String[][] list = {{"Google Maps", Apps.MAPS}, {"Waze", Apps.WAZE}, {"iGO Primo (offline)", Apps.IGO}, {"MiuDrive", Apps.MIUDRIVE}};
        int found = 0;
        for (String[] a : list) {
            if (!Apps.installed(host, a[1])) continue;   // app que não existe na central não vira botão apagado
            apps.addView(ui.button(a[0], found++ == 0, v -> Apps.launch(host, a[1])), ui.margins(ui.matchW(), 0, 0, 0, 10));
        }
        if (found == 0) apps.addView(ui.empty(br.os308.shell.widget.Icon.Kind.NAV, "Nenhum app de mapas", "Use o mapa offline ou o do Android Auto."), ui.matchW());
        // Android Auto: a tela do motor embutido; abrir outro receptor roubaria o USB dele
        // com sessão do AA viva o mesmo botão volta à projeção (sem ocupar mais altura nesta tela, que não rola)
        autoBtn = ui.button("Android Auto", false, v -> {
            if (autoLive) host.setAaMode(br.os308.shell.projection.AaMode.SPLIT);   // o gate de ré/chamada é do setAaMode
            else host.show("auto");
        });
        apps.addView(autoBtn, ui.margins(ui.matchW(), 0, 0, 0, 4));
        autoSub = ui.label("");
        autoSub.setSingleLine(true);   // só cabe uma linha aqui
        autoSub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        apps.addView(autoSub, ui.matchW());
        root.addView(apps, ui.margins(Ui.weight(1), 0, 0, 12, 0));

        LinearLayout dest = ui.card();
        dest.addView(ui.title("Destinos"));
        dest.addView(ui.label("Configure os endereços em Ajustes (com o veículo parado)."), ui.margins(ui.matchW(), 0, 6, 0, 12));
        dest.addView(ui.button("Casa", true, v -> Apps.navigate(host, host.prefs().homeAddress())), ui.margins(ui.matchW(), 0, 0, 0, 10));
        dest.addView(ui.button("Trabalho", false, v -> Apps.navigate(host, host.prefs().workAddress())), ui.margins(ui.matchW(), 0, 0, 0, 10));
        dest.addView(ui.button("Posto de combustível próximo", false, v -> Apps.navigate(host, "posto de combustível")), ui.margins(ui.matchW(), 0, 0, 0, 10));
        dest.addView(ui.button("Mapa offline + Carro", false, v -> host.show("nav")), ui.margins(ui.matchW(), 0, 0, 0, 10));
        dest.addView(ui.button("Mapa + mídia", false, v -> host.show("splitmedia")), ui.matchW());
        root.addView(dest, Ui.weight(1));
        return root;
    }

    private void updateAuto() {
        if (autoSub != null) autoSub.setText(UsbPhone.connected(UsbPresence.get(host).mode()) ? "Celular conectado" : "Conecte o celular pelo cabo USB");
        if (autoBtn != null) {
            br.os308.shell.projection.EmbeddedAaProjection e = br.os308.shell.projection.ProjectionHub.get(host, host.prefs()).activeEmbedded();
            autoLive = e != null && e.sessionLive();
            autoBtn.setText(autoLive ? "Voltar ao Android Auto" : "Android Auto");
        }
    }

    @Override public void onShow() { UsbPresence.get(host).attach(usbListener); updateAuto(); }

    @Override public void onHide() { UsbPresence.get(host).detach(usbListener); }
}
