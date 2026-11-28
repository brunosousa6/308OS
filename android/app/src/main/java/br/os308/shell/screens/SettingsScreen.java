package br.os308.shell.screens;

import android.content.Intent;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import br.os308.shell.BuildConfig;
import br.os308.shell.MainActivity;
import br.os308.shell.core.Apps;
import br.os308.shell.core.Prefs;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleProvider;
import br.os308.shell.vehicle.VehicleSnapshot;

/** Configurações do 308 OS. Campos de texto só com o veículo parado (redução de distração). */
public final class SettingsScreen extends Screen {
    private EditText home, work;
    private TextView moving;
    private final java.util.Map<VehicleProvider, TextView> sourceButtons = new java.util.LinkedHashMap<>();

    public SettingsScreen(MainActivity h, Ui ui) { super(h, ui); }

    /** Destaca só o provider ativo (pode ter mudado no clique ou fora desta tela). */
    private void refreshSourceButtons() {
        VehicleProvider active = VehicleApi.get().active();
        for (java.util.Map.Entry<VehicleProvider, TextView> e : sourceButtons.entrySet()) {
            ui.setPrimary(e.getValue(), e.getKey() == active);
            e.getValue().setAlpha(e.getKey().status() == VehicleProvider.Status.AVAILABLE ? 1f : 0.55f);
        }
    }

    @Override public String title() { return "Ajustes"; }

    @Override
    protected View build() {
        LinearLayout root = ui.row();
        LinearLayout left = ui.card();
        left.addView(ui.title("Aparência"));
        LinearLayout th = ui.row();
        String[][] themes = {{"Dia", Prefs.THEME_DAY}, {"Noite", Prefs.THEME_NIGHT}, {"Auto", Prefs.THEME_AUTO}};
        for (String[] t : themes) {
            boolean on = host.prefs().theme().equals(t[1]);
            th.addView(ui.button(t[0], on, v -> { host.prefs().setTheme(t[1]); host.applyTheme(); }), ui.margins(Ui.weight(1), 0, 0, 8, 0));
        }
        left.addView(th, ui.margins(ui.matchW(), 0, 10, 0, 8));
        left.addView(ui.button("Personalizar aparência (tema)", false, v -> host.show("theme")), ui.margins(ui.matchW(), 0, 0, 0, 12));
        android.graphics.Bitmap logo = br.os308.shell.core.BrandPack.get().logo(ui.p.night);
        if (ui.theme.logoAbout && logo != null) {   // Sobre: logo do pacote de marca local, quando existir
            android.widget.ImageView iv = new android.widget.ImageView(ui.ctx());
            iv.setImageBitmap(logo);
            iv.setScaleType(android.widget.ImageView.ScaleType.FIT_START);
            left.addView(iv, ui.margins(new LinearLayout.LayoutParams(ui.dp(120), ui.dp(48)), 0, 0, 0, 8));
        }

        left.addView(ui.title("Fonte de dados do veículo"));
        sourceButtons.clear();
        for (VehicleProvider p : VehicleApi.get().providers()) {
            boolean active = VehicleApi.get().active() == p;
            TextView b = ui.button(p.description(), active, v -> {
                if (!VehicleApi.get().select(p.id())) Toast.makeText(host, "Indisponível: " + p.description(), Toast.LENGTH_LONG).show();
                else host.prefs().setVehicleSource(p.id());
                refreshSourceButtons();   // a view fica em cache: o destaque precisa ser reaplicado
            });
            sourceButtons.put(p, b);
            b.setAlpha(p.status() == VehicleProvider.Status.AVAILABLE ? 1f : 0.55f);
            left.addView(b, ui.margins(ui.matchW(), 0, 8, 0, 0));
        }
        if (BuildConfig.SIM_PANEL) {   // laboratório (eval): painel de simulação manual; não existe no launcher
            left.addView(ui.button("Painel de simulação (SIMULADO)", false, v -> host.show("simpanel")), ui.margins(ui.matchW(), 0, 8, 0, 0));
        }
        ScrollView sl = new ScrollView(ui.ctx());
        sl.addView(left);
        root.addView(sl, ui.margins(Ui.weight(1), 0, 0, 12, 0));

        LinearLayout right = ui.card();
        right.addView(ui.title("Destinos"));
        moving = ui.text("", 14, ui.p.warn, true);
        right.addView(moving);
        home = field("Endereço de casa", host.prefs().homeAddress());
        work = field("Endereço do trabalho", host.prefs().workAddress());
        right.addView(home, ui.margins(ui.matchW(), 0, 8, 0, 0));
        right.addView(work, ui.margins(ui.matchW(), 0, 8, 0, 0));
        right.addView(ui.button("Salvar destinos", false, v -> {
            host.prefs().setAddresses(home.getText().toString(), work.getText().toString());
            Toast.makeText(host, "Salvo", Toast.LENGTH_SHORT).show();
        }), ui.margins(ui.matchW(), 0, 8, 0, 16));
        right.addView(ui.title("Sistema"));
        right.addView(ui.button("Definir 308 OS como tela inicial", true, v -> Apps.start(host, new Intent(Settings.ACTION_HOME_SETTINGS))), ui.margins(ui.matchW(), 0, 8, 0, 0));
        right.addView(ui.button("Configurações do Android", false, v -> Apps.start(host, new Intent(Settings.ACTION_SETTINGS))), ui.margins(ui.matchW(), 0, 8, 0, 0));
        right.addView(ui.button("Ajustes do veículo (NWD)", false, v -> Apps.launch(host, Apps.CAR_SETTING)), ui.margins(ui.matchW(), 0, 8, 0, 0));
        right.addView(ui.button("Áudio do sistema (NWD)", false, v -> Apps.launch(host, Apps.NWD_AUDIO)), ui.margins(ui.matchW(), 0, 8, 0, 0));
        right.addView(ui.label("308 OS Shell " + BuildConfig.VERSION_NAME + " · API mínima 25 · ARMv7"), ui.margins(ui.matchW(), 0, 12, 0, 0));
        ScrollView sr = new ScrollView(ui.ctx());
        sr.addView(right);
        root.addView(sr, Ui.weight(1));
        return root;
    }

    private EditText field(String hint, String value) {
        EditText e = new EditText(ui.ctx());
        e.setHint(hint);
        e.setText(value);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS);
        e.setTextColor(ui.p.text);
        e.setHintTextColor(ui.p.textDim);
        e.setTextSize(18);
        return e;
    }

    @Override
    public void onShow() { refreshSourceButtons(); }

    @Override
    public void onVehicle(VehicleSnapshot s) {
        boolean m = s.isMoving();
        home.setEnabled(!m);
        work.setEnabled(!m);
        moving.setText(m ? "Edição disponível com o veículo parado" : "");
    }
}
